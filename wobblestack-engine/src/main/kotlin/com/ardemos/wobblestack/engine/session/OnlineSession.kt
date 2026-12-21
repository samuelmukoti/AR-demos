package com.ardemos.wobblestack.engine.session

import com.ardemos.core.logic.TimeSource
import com.ardemos.wobblestack.engine.protocol.MoveLog
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.MixHash
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.engine.transport.GameTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the UI observes about an online session. */
sealed class SessionEvent {
    data class Started(val game: TowerGame, val mySeat: Int) : SessionEvent()
    data class MoveApplied(val game: TowerGame, val bySeat: Int) : SessionEvent()
    data class Rejected(val code: String, val message: String) : SessionEvent()
    data class PeerLeft(val reason: String) : SessionEvent()
    /** The match ended. [end] says how, [winners] who won (empty for a connection problem). */
    data class Finished(
        val game: TowerGame,
        val end: OnlineSession.GameEnd? = null,
        val winners: List<Int> = emptyList(),
    ) : SessionEvent()
    data class Desync(val message: String) : SessionEvent()
    data class RematchOffered(val bySeat: Int) : SessionEvent()
    data class Error(val code: String, val message: String) : SessionEvent()
}

/**
 * Deterministic lockstep session for one seat (2 players; host = seat 0). Both devices run the
 * same [TowerGame] from the same seed and exchange only inputs; every move carries a state hash
 * which the receiver validates. A mismatch, or a peer that is ahead of us (seen in its moves or
 * its keep-alive), triggers a sync: the peer sends its full move log, which we replay
 * append-only from our own seed. A sync that does not heal ends the match as a connection
 * problem. Silence from the peer for [RulesConfig.forfeitMillis] forfeits.
 *
 * Peer input is never trusted for anything but its own moves: a resign always means the peer
 * resigned, game_start is accepted only while waiting for one, and sync_state only when we
 * asked for it. All mutable state is guarded by one mutex, so any dispatcher may drive it.
 *
 * Steadiness is self-reported by each client; this is a friendly-play Beta, not a ranked mode.
 */
class OnlineSession(
    private val transport: GameTransport,
    private val time: TimeSource,
    private val config: RulesConfig = RulesConfig.DEFAULT,
    private val scope: CoroutineScope,
) {
    enum class State { IDLE, WAITING_HOST, IN_GAME, OVER, DESYNC }

    /** Result of an ended session, for the UI result card. */
    sealed class GameEnd {
        data class Collapsed(val loserSeat: Int) : GameEnd()
        data class Resigned(val loserSeat: Int) : GameEnd()
        /** The loser went silent or disconnected. */
        data class Forfeit(val loserSeat: Int) : GameEnd()
        data object ConnectionProblem : GameEnd()
    }

    var state: State = State.IDLE
        private set

    var game: TowerGame? = null
        private set

    var mySeat: Int = -1
        private set

    /** Names shown in the game (host first). Set them before starting if the lobby knows them. */
    var playerNames: List<String> = listOf("Host", "Guest")

    private val peerSeat: Int get() = 1 - mySeat
    private var isHost = false
    private val moves = mutableListOf<Move>()
    private var lastPeerActivity: Long = 0
    private var syncInFlight = false
    private var failedSyncs = 0
    private var ended = false
    private var currentSeed = 0L
    private var currentFirstSeat = 0
    private var myRematch = false
    private var peerRematch = false
    private val lock = Mutex()
    private val events = Channel<SessionEvent>(Channel.UNLIMITED)

    /** Events for the UI, in order. */
    val sessionEvents: Flow<SessionEvent> = events.receiveAsFlow()

    private var pingJob: Job? = null
    private var forfeitJob: Job? = null

    /**
     * Begin as the host: send [NetMessage.GameStart] with [seed]. Call after the relay reports
     * `room_joined` (frames sent before the guest joins are dropped by the relay).
     * [firstSeat] is whose turn it is first (0 or 1).
     */
    suspend fun startAsHost(seed: Long, firstSeat: Int = 0, towerLevels: Int = config.towerLevels) = lock.withLock {
        require(state == State.IDLE || state == State.OVER) { "session already started" }
        isHost = true
        mySeat = 0
        startGameLocked(seed, firstSeat)
        transport.send(
            NetMessage.GameStart(seed = seed, rulesVersion = config.fingerprint(), firstSeat = firstSeat, towerLevels = towerLevels),
        )
    }

    /** Join by room code: wait for the host's game_start. */
    suspend fun join() = lock.withLock {
        // Idempotent: with an unconfined pump the host's game_start may already have arrived.
        if (state != State.IDLE) return@withLock
        state = State.WAITING_HOST
        mySeat = 1
        lastPeerActivity = time.now()
    }

    /** My seat pulls [blockId] at [steadiness]; validates against my engine and sends. */
    suspend fun pull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): MoveResult = lock.withLock {
        val g = game
        if (g == null || state != State.IN_GAME) return@withLock MoveResult.Rejected("no game in progress")
        if (g.currentSeat != mySeat) {
            emitError("NOT_YOUR_TURN", "it is seat ${g.currentSeat}'s turn")
            return@withLock MoveResult.Rejected("NOT_YOUR_TURN")
        }
        val r = g.pullResult(blockId, steadiness)
        if (r is MoveResult.Rejected) {
            emitError("ILLEGAL_MOVE", r.reason)
            return@withLock r
        }
        val move = Move.Pull(g.moveIndex, mySeat, blockId, steadiness)
        val hash = stateOf(r).stateHash()
        sendSafely(NetMessage.Pull(moveIndex = move.moveIndex, seat = mySeat, blockId = blockId.index, steadiness = steadiness, stateHash = hash))
        applyLocal(move, stateOf(r))
        r
    }

    /**
     * My seat places at [slot]; validates, applies locally and sends. The place reuses the pull's
     * steadiness (it is in the log), so [steadiness] is ignored; kept for source compatibility.
     */
    suspend fun place(slot: Int, @Suppress("UNUSED_PARAMETER") steadiness: Double = config.steadinessNeutral): MoveResult = lock.withLock {
        val g = game
        if (g == null || state != State.IN_GAME) return@withLock MoveResult.Rejected("no game in progress")
        if (g.currentSeat != mySeat) {
            emitError("NOT_YOUR_TURN", "it is seat ${g.currentSeat}'s turn")
            return@withLock MoveResult.Rejected("NOT_YOUR_TURN")
        }
        val r = g.placeResult(slot)
        if (r is MoveResult.Rejected) {
            emitError("ILLEGAL_MOVE", r.reason)
            return@withLock r
        }
        val move = Move.Place(g.moveIndex, mySeat, slot)
        sendSafely(NetMessage.Place(moveIndex = move.moveIndex, seat = mySeat, slot = slot, stateHash = stateOf(r).stateHash()))
        applyLocal(move, stateOf(r))
        r
    }

    /** I resign. */
    suspend fun resign() = lock.withLock {
        if (mySeat < 0 || state != State.IN_GAME) return@withLock
        sendSafely(NetMessage.Resign(seat = mySeat))
        finishLocked(GameEnd.Resigned(mySeat))
    }

    /** I accept or decline a rematch. When both accept, the host starts a new game. */
    suspend fun rematch(accept: Boolean) = lock.withLock {
        myRematch = accept
        sendSafely(NetMessage.Rematch(accept = accept))
        maybeRestartLocked()
    }

    /**
     * Read frames from the transport until it closes. Call once per session in a coroutine. It
     * keeps running after a game ends so a rematch can start; it never throws for network errors.
     */
    suspend fun pump() {
        try {
            transport.incoming.collect { msg -> lock.withLock { onMessage(msg) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lock.withLock { connectionLost("connection error: ${e.message ?: e::class.simpleName}") }
            return
        }
        lock.withLock { connectionLost("connection closed") }
    }

    /* ------------------------------------------------------------------------------------- */

    private fun connectionLost(reason: String) {
        pingJob?.cancel(); forfeitJob?.cancel()
        if (state == State.IN_GAME) {
            finishLocked(GameEnd.ConnectionProblem)
        }
        events.trySend(SessionEvent.PeerLeft(reason))
    }

    private fun startGameLocked(seed: Long, firstSeat: Int) {
        currentSeed = seed
        currentFirstSeat = firstSeat
        moves.clear()
        ended = false
        syncInFlight = false
        failedSyncs = 0
        myRematch = false
        peerRematch = false
        game = TowerGame.newGame(seed, config, playerNames.take(2).let { if (it.size == 2) it else listOf("Host", "Guest") }, firstSeat)
        state = State.IN_GAME
        lastPeerActivity = time.now()
        events.trySend(SessionEvent.Started(game!!, mySeat))
        startPingLoop()
        startForfeitWatch()
    }

    private suspend fun sendSafely(msg: NetMessage) {
        try {
            transport.send(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            events.trySend(SessionEvent.Error("SEND_FAILED", e.message ?: "could not send"))
        }
    }

    private fun applyLocal(move: Move, newState: TowerState) {
        val g = game ?: return
        moves += move
        val updated = TowerGame.fromMoves(currentSeed, g.config, g.players, moves.toList(), currentFirstSeat)
        game = updated
        if (newState.collapsed) finishLocked(GameEnd.Collapsed(newState.loserSeat))
        else events.trySend(SessionEvent.MoveApplied(updated, move.seat))
    }

    private suspend fun onMessage(msg: NetMessage) {
        if (state == State.DESYNC) return
        lastPeerActivity = time.now()
        if (state == State.OVER) {
            // After a game only lobby-level traffic matters: rematch, a new game_start, keep-alive.
            when (msg) {
                is NetMessage.Rematch -> onRematch(msg)
                is NetMessage.GameStart -> onGameStart(msg)
                is NetMessage.Ping -> sendSafely(NetMessage.Pong(ts = msg.ts))
                is NetMessage.PeerLeft -> events.trySend(SessionEvent.PeerLeft(msg.reason))
                is NetMessage.SyncRequest -> onSyncRequest()
                else -> {}
            }
            return
        }
        when (msg) {
            is NetMessage.GameStart -> onGameStart(msg)
            is NetMessage.Pull -> onRemotePull(msg)
            is NetMessage.Place -> onRemotePlace(msg)
            is NetMessage.SyncRequest -> onSyncRequest()
            is NetMessage.SyncState -> onSyncState(msg)
            is NetMessage.Resign -> onResign()
            is NetMessage.Rematch -> onRematch(msg)
            is NetMessage.Ping -> {
                sendSafely(NetMessage.Pong(ts = msg.ts, moveIndex = game?.moveIndex ?: -1, stateHash = game?.stateHash() ?: 0))
                checkPeerPosition(msg.moveIndex, msg.stateHash)
            }
            is NetMessage.Pong -> checkPeerPosition(msg.moveIndex, msg.stateHash)
            is NetMessage.PeerLeft -> {
                events.trySend(SessionEvent.PeerLeft(msg.reason))
                if (state == State.IN_GAME) finishLocked(GameEnd.Forfeit(peerSeat))
            }
            is NetMessage.Preview -> {}
            is NetMessage.Error -> {
                events.trySend(SessionEvent.Error(msg.code, msg.message))
                // A peer DESYNC is terminal for both sides; never echo it back or we loop.
                if (msg.code == "DESYNC") markDesync(msg.message, echo = false)
            }
            else -> {} // relay lobby frames (room_created, room_joined, hello acks) are not ours
        }
    }

    private suspend fun onGameStart(msg: NetMessage.GameStart) {
        val waiting = state == State.WAITING_HOST || state == State.IDLE || (state == State.OVER && !isHost)
        if (isHost || !waiting) {
            rejectRemote("ILLEGAL_MOVE", "unexpected game_start")
            return
        }
        if (msg.rulesVersion != config.fingerprint() || msg.towerLevels != config.towerLevels) {
            sendSafely(NetMessage.Error(code = "BAD_VERSION", message = "Your opponent has a different game version"))
            events.trySend(SessionEvent.Error("BAD_VERSION", "Your opponent has a different version of Wobblestack. Update both apps."))
            return
        }
        if (msg.firstSeat !in 0..1) { rejectRemote("ILLEGAL_MOVE", "bad firstSeat"); return }
        mySeat = 1
        startGameLocked(msg.seed, msg.firstSeat)
    }

    private suspend fun onRemotePull(msg: NetMessage.Pull) {
        val g = game ?: return
        if (syncInFlight) return // the coming sync_state already contains this move
        if (msg.moveIndex < g.moveIndex) return // stale duplicate
        if (msg.moveIndex > g.moveIndex) { requestSync(); return }
        if (msg.seat != peerSeat || msg.seat != g.currentSeat) {
            rejectRemote("NOT_YOUR_TURN", "seat ${msg.seat} moved out of turn")
            return
        }
        val blockId = BlockId(msg.blockId / 3, msg.blockId % 3)
        val r = g.pullResult(blockId, msg.steadiness)
        if (r is MoveResult.Rejected) { rejectRemote("ILLEGAL_MOVE", r.reason); return }
        if (stateOf(r).stateHash() != msg.stateHash) { requestSync(); return }
        applyLocal(Move.Pull(msg.moveIndex, msg.seat, blockId, msg.steadiness), stateOf(r))
    }

    private suspend fun onRemotePlace(msg: NetMessage.Place) {
        val g = game ?: return
        if (syncInFlight) return
        if (msg.moveIndex < g.moveIndex) return
        if (msg.moveIndex > g.moveIndex) { requestSync(); return }
        if (msg.seat != peerSeat || msg.seat != g.currentSeat) {
            rejectRemote("NOT_YOUR_TURN", "seat ${msg.seat} moved out of turn")
            return
        }
        val r = g.placeResult(msg.slot)
        if (r is MoveResult.Rejected) { rejectRemote("ILLEGAL_MOVE", r.reason); return }
        if (stateOf(r).stateHash() != msg.stateHash) { requestSync(); return }
        applyLocal(Move.Place(msg.moveIndex, msg.seat, msg.slot), stateOf(r))
    }

    /** Keep-alive carries the peer's position, so a lost final frame is noticed and healed. */
    private suspend fun checkPeerPosition(peerMoveIndex: Int, peerHash: Long) {
        val g = game ?: return
        if (state != State.IN_GAME || peerMoveIndex < 0 || syncInFlight) return
        if (peerMoveIndex > g.moveIndex) requestSync()
        else if (peerMoveIndex == g.moveIndex && peerHash != 0L && peerHash != g.stateHash()) requestSync()
    }

    private fun stateOf(r: MoveResult): TowerState = when (r) {
        is MoveResult.Ok -> r.state
        is MoveResult.Collapsed -> r.state
        is MoveResult.Rejected -> error("unreachable")
    }

    private suspend fun rejectRemote(code: String, message: String) {
        sendSafely(NetMessage.Error(code = code, message = message))
        events.trySend(SessionEvent.Rejected(code, message))
    }

    private suspend fun requestSync() {
        if (syncInFlight) return
        if (failedSyncs >= MAX_FAILED_SYNCS) { markDesync("could not resynchronise", echo = true); return }
        syncInFlight = true
        sendSafely(NetMessage.SyncRequest(haveMoveIndex = game?.moveIndex ?: 0))
    }

    private suspend fun onSyncRequest() {
        val g = game ?: return
        val logs = moves.map { m ->
            when (m) {
                is Move.Pull -> MoveLog(m.moveIndex, m.seat, "pull", m.blockId.index, m.steadiness)
                is Move.Place -> MoveLog(m.moveIndex, m.seat, "place", m.slot)
            }
        }
        sendSafely(NetMessage.SyncState(seed = currentSeed, moves = logs, stateHash = g.stateHash()))
    }

    private suspend fun onSyncState(msg: NetMessage.SyncState) {
        val g = game ?: return
        if (!syncInFlight) return // unsolicited: ignore
        syncInFlight = false
        if (msg.seed != currentSeed) { markDesync("peer changed the seed", echo = true); return }
        val replay = msg.moves.mapNotNull { log ->
            when (log.kind) {
                "pull" -> Move.Pull(log.moveIndex, log.seat, BlockId(log.blockOrSlot / 3, log.blockOrSlot % 3), log.steadiness)
                "place" -> Move.Place(log.moveIndex, log.seat, log.blockOrSlot)
                else -> null
            }
        }
        // Append-only: the peer may only add moves after ours, never rewrite them.
        if (replay.size < moves.size || replay.subList(0, moves.size) != moves) {
            failedSyncs++
            if (failedSyncs >= MAX_FAILED_SYNCS) markDesync("peer history differs", echo = true)
            return
        }
        // The appended moves must all be the peer's own.
        if (replay.drop(moves.size).any { it.seat != peerSeat }) {
            markDesync("peer sent moves for my seat", echo = true)
            return
        }
        val (rebuilt, failure) = TowerGame.replay(currentSeed, g.config, g.players, replay, currentFirstSeat)
        if (failure is MoveResult.Rejected || (msg.stateHash != 0L && rebuilt.stateHash() != msg.stateHash)) {
            failedSyncs++
            if (failedSyncs >= MAX_FAILED_SYNCS) markDesync("synced state differs", echo = true)
            return
        }
        failedSyncs = 0
        val added = replay.size - moves.size
        moves.clear(); moves += replay
        game = rebuilt
        if (rebuilt.state.collapsed) finishLocked(GameEnd.Collapsed(rebuilt.state.loserSeat))
        else if (added > 0) events.trySend(SessionEvent.MoveApplied(rebuilt, peerSeat))
    }

    private fun onResign() {
        // A resign frame can only ever mean the sender resigned.
        if (state == State.IN_GAME) finishLocked(GameEnd.Resigned(peerSeat))
    }

    private suspend fun onRematch(msg: NetMessage.Rematch) {
        peerRematch = msg.accept
        if (msg.accept) events.trySend(SessionEvent.RematchOffered(peerSeat))
        maybeRestartLocked()
    }

    private suspend fun maybeRestartLocked() {
        if (!isHost || state != State.OVER || !myRematch || !peerRematch) return
        val seed = MixHash.hashParts(currentSeed, 0x5EED_0F_5EEDL)
        val first = 1 - currentFirstSeat // alternate who starts
        startGameLocked(seed, first)
        sendSafely(NetMessage.GameStart(seed = seed, rulesVersion = config.fingerprint(), firstSeat = first, towerLevels = config.towerLevels))
    }

    private suspend fun markDesync(message: String, echo: Boolean) {
        if (state == State.DESYNC) return
        state = State.DESYNC
        ended = true
        pingJob?.cancel(); forfeitJob?.cancel()
        if (echo) sendSafely(NetMessage.Error(code = "DESYNC", message = message))
        events.trySend(SessionEvent.Desync(message))
        game?.let { events.trySend(SessionEvent.Finished(it, GameEnd.ConnectionProblem, emptyList())) }
    }

    private fun emitError(code: String, message: String) {
        events.trySend(SessionEvent.Error(code, message))
    }

    private fun finishLocked(end: GameEnd) {
        if (ended) return
        ended = true
        state = State.OVER
        pingJob?.cancel()
        forfeitJob?.cancel()
        val g0 = game ?: return
        val g = when (end) {
            is GameEnd.Resigned -> g0.resigned(end.loserSeat)
            is GameEnd.Forfeit -> g0.resigned(end.loserSeat)
            else -> g0
        }
        game = g
        val winners = when (end) {
            is GameEnd.Collapsed -> listOf(1 - end.loserSeat)
            is GameEnd.Resigned -> listOf(1 - end.loserSeat)
            is GameEnd.Forfeit -> listOf(1 - end.loserSeat)
            GameEnd.ConnectionProblem -> emptyList()
        }
        events.trySend(SessionEvent.Finished(g, end, winners))
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (true) {
                delay(config.pingMillis)
                val msg = lock.withLock {
                    if (state != State.IN_GAME) null
                    else NetMessage.Ping(ts = time.now(), moveIndex = game?.moveIndex ?: -1, stateHash = game?.stateHash() ?: 0)
                } ?: break
                try { transport.send(msg) } catch (e: CancellationException) { throw e } catch (_: Exception) { break }
            }
        }
    }

    private fun startForfeitWatch() {
        forfeitJob?.cancel()
        forfeitJob = scope.launch {
            while (true) {
                delay(1_000)
                val stop = lock.withLock {
                    if (state != State.IN_GAME) return@withLock true
                    if (time.now() - lastPeerActivity >= config.forfeitMillis) {
                        events.trySend(SessionEvent.PeerLeft("opponent silent for ${config.forfeitMillis / 1000}s"))
                        finishLocked(GameEnd.Forfeit(peerSeat))
                        true
                    } else false
                }
                if (stop) break
            }
        }
    }

    private companion object {
        const val MAX_FAILED_SYNCS = 2
    }
}
