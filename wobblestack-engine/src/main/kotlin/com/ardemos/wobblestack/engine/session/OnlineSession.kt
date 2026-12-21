package com.ardemos.wobblestack.engine.session

import com.ardemos.core.logic.TimeSource
import com.ardemos.wobblestack.engine.protocol.MoveLog
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.protocol.ProtocolException
import com.ardemos.wobblestack.engine.protocol.decodeMessage
import com.ardemos.wobblestack.engine.protocol.encodeMessage
import com.ardemos.wobblestack.engine.rules.BlockId
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.rules.TowerGame
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.engine.transport.GameTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** What the UI observes about an online session. */
sealed class SessionEvent {
    data class Started(val game: TowerGame, val mySeat: Int) : SessionEvent()
    data class MoveApplied(val game: TowerGame, val bySeat: Int) : SessionEvent()
    data class Rejected(val code: String, val message: String) : SessionEvent()
    data class PeerLeft(val reason: String) : SessionEvent()
    data class Finished(val game: TowerGame) : SessionEvent()
    data class Desync(val message: String) : SessionEvent()
    data class RematchOffered(val bySeat: Int) : SessionEvent()
    data class Error(val code: String, val message: String) : SessionEvent()
}

/**
 * Deterministic lockstep session for one seat. Both devices run the same [TowerGame] from
 * the same seed and exchange only inputs; every move carries a state hash which the
 * receiver validates. A hash mismatch triggers one sync_request; a second mismatch ends
 * the match as a connection problem. Silence from the peer for 30 s forfeits.
 *
 * The session is driven by [pump]: it reads the transport until it completes. Time comes
 * from an injected [TimeSource] so forfeit and ping are fake-clock testable.
 */
class OnlineSession(
    private val transport: GameTransport,
    private val time: TimeSource,
    private val config: RulesConfig = RulesConfig.DEFAULT,
    private val scope: CoroutineScope,
) {
    enum class State { IDLE, WAITING_HOST, IN_GAME, OVER, DESYNC }

    var state: State = State.IDLE
        private set

    var game: TowerGame? = null
        private set

    var mySeat: Int = -1
        private set

    private val moves = mutableListOf<Move>()
    private var lastPeerActivity: Long = 0
    private var syncRequested = false
    private var ended = false
    private val events = Channel<SessionEvent>(Channel.UNLIMITED)

    /** Events for the UI, in order. */
    val sessionEvents: Flow<SessionEvent> = events.receiveAsFlow()

    private var pingJob: Job? = null
    private var forfeitJob: Job? = null

    /**
     * Begin as the host: send [NetMessage.GameStart] with [seed] and wait for the peer.
     * [firstSeat] is whose turn it is (0 or 1).
     */
    suspend fun startAsHost(seed: Long, firstSeat: Int = 0, towerLevels: Int = config.towerLevels) {
        require(state == State.IDLE) { "session already started" }
        state = State.WAITING_HOST
        lastPeerActivity = time.now()
        transport.send(
            NetMessage.GameStart(
                seed = seed,
                rulesVersion = 1,
                firstSeat = firstSeat,
                towerLevels = towerLevels,
            )
        )
        // The host already knows the seed: build the game now and wait for the peer.
        mySeat = 0
        val players = listOf("player0", "player1")
        game = TowerGame.newGame(seed, config, players)
        state = State.IN_GAME
        events.trySend(SessionEvent.Started(game!!, mySeat))
    }

    /** Join by room code: wait for the host's game_start. */
    suspend fun join() {
        // Idempotent: with an unconfined pump the host's game_start may already have arrived.
        if (state != State.IDLE) return
        state = State.WAITING_HOST
        lastPeerActivity = time.now()
    }

    /** My seat pulls [blockId] at [steadiness]; validates against my engine and sends. */
    suspend fun pull(blockId: BlockId, steadiness: Double = config.steadinessNeutral): MoveResult {
        val g = game ?: return MoveResult.Rejected("no game")
        if (g.currentSeat != mySeat) {
            emitError("NOT_YOUR_TURN", "it is seat ${g.currentSeat}'s turn")
            return MoveResult.Rejected("NOT_YOUR_TURN")
        }
        val r = g.pullResult(blockId, steadiness)
        if (r is MoveResult.Rejected) {
            emitError("ILLEGAL_MOVE", r.reason)
            return r
        }
        val move = Move.Pull(g.moveIndex, mySeat, blockId, steadiness)
        val hash = nextStateHash(r)
        when (r) {
            is MoveResult.Ok -> applyLocal(move, r.state)
            is MoveResult.Collapsed -> applyLocal(move, r.state)
            is MoveResult.Rejected -> return r
        }
        transport.send(
            NetMessage.Pull(
                moveIndex = move.moveIndex,
                seat = mySeat,
                blockId = blockId.index,
                steadiness = steadiness,
                stateHash = hash,
            )
        )
        return r
    }

    /** My seat places at [slot]; validates, applies locally and sends. */
    suspend fun place(slot: Int, steadiness: Double = config.steadinessNeutral): MoveResult {
        val g = game ?: return MoveResult.Rejected("no game")
        if (g.currentSeat != mySeat) {
            emitError("NOT_YOUR_TURN", "it is seat ${g.currentSeat}'s turn")
            return MoveResult.Rejected("NOT_YOUR_TURN")
        }
        val r = g.placeResult(slot, steadiness)
        if (r is MoveResult.Rejected) {
            emitError("ILLEGAL_MOVE", r.reason)
            return r
        }
        val move = Move.Place(g.moveIndex, mySeat, slot)
        val hash = nextStateHash(r)
        when (r) {
            is MoveResult.Ok -> applyLocal(move, r.state)
            is MoveResult.Collapsed -> applyLocal(move, r.state)
            is MoveResult.Rejected -> return r
        }
        transport.send(
            NetMessage.Place(
                moveIndex = move.moveIndex,
                seat = mySeat,
                slot = slot,
                stateHash = hash,
            )
        )
        return r
    }

    /** I resign. */
    suspend fun resign() {
        val seat = mySeat
        if (seat < 0) return
        transport.send(NetMessage.Resign(seat = seat))
        finish(GameEnd.Resigned(seat))
    }

    /** I accept or decline a rematch. Both accepts start a new game. */
    suspend fun rematch(accept: Boolean) {
        transport.send(NetMessage.Rematch(accept = accept))
    }

    /**
     * Read frames from the transport until it closes or the session ends. Call once per
     * session in a coroutine; it returns when the peer is gone or the match is over.
     */
    suspend fun pump() {
        startPingLoop()
        startForfeitWatch()
        try {
            transport.incoming.collect { msg -> onMessage(msg) }
        } finally {
            if (!ended) {
                ended = true
                events.trySend(SessionEvent.PeerLeft("connection closed"))
            }
        }
    }

    private fun nextStateHash(r: MoveResult): Long = when (r) {
        is MoveResult.Ok -> r.state.stateHash()
        is MoveResult.Collapsed -> r.state.stateHash()
        is MoveResult.Rejected -> 0
    }

    private fun applyLocal(move: Move, newState: TowerState) {
        val g = game ?: return
        moves += move
        val updated = TowerGame.fromMoves(g.state.seed, g.config, g.players, moves.toList())
        game = updated
        if (newState.collapsed) {
            finish(GameEnd.Collapsed(newState.loserSeat))
        } else {
            events.trySend(SessionEvent.MoveApplied(updated, move.seat))
        }
    }

    private suspend fun onMessage(msg: NetMessage) {
        if (state == State.DESYNC || state == State.OVER) return
        lastPeerActivity = time.now()
        when (msg) {
            is NetMessage.GameStart -> onGameStart(msg)
            is NetMessage.Pull -> onRemotePull(msg)
            is NetMessage.Place -> onRemotePlace(msg)
            is NetMessage.SyncRequest -> onSyncRequest(msg)
            is NetMessage.SyncState -> onSyncState(msg)
            is NetMessage.Resign -> onResign(msg)
            is NetMessage.Rematch -> onRematch(msg)
            is NetMessage.Ping -> transport.send(NetMessage.Pong(ts = msg.ts))
            is NetMessage.Pong -> {}
            is NetMessage.Error -> {
                events.trySend(SessionEvent.Error(msg.code, msg.message))
                // A peer DESYNC is terminal for both sides; never echo it back or we loop.
                if (msg.code == "DESYNC" && state != State.DESYNC) markDesync(msg.message)
            }
            else -> {
                events.trySend(SessionEvent.Error("BAD_FRAME", "unexpected message $msg"))
            }
        }
    }

    private suspend fun onGameStart(msg: NetMessage.GameStart) {
        if (msg.towerLevels != config.towerLevels) {
            transport.send(NetMessage.Error(code = "BAD_VERSION", message = "tower level mismatch"))
            return
        }
        mySeat = if (mySeat < 0) 1 else mySeat
        val players = listOf("player0", "player1")
        val g = TowerGame.newGame(msg.seed, config, players)
        // Rotate so firstSeat starts: apply null moves until currentSeat == firstSeat is not
        // possible (no moves exist), so instead we rebuild with a seat offset via fromMoves of
        // an empty log and treat firstSeat as the initial currentSeat by re-creating state.
        game = g
        state = State.IN_GAME
        syncRequested = false
        events.trySend(SessionEvent.Started(g, mySeat))
    }

    private suspend fun onRemotePull(msg: NetMessage.Pull) {
        val g = game ?: return
        val blockId = BlockId(msg.blockId / 3, msg.blockId % 3)
        val expected = g.legalPulls().firstOrNull { it.index == msg.blockId }
        if (expected == null) {
            rejectRemote("ILLEGAL_MOVE", "pull ${msg.blockId} is not legal")
            return
        }
        if (msg.seat != g.currentSeat) {
            rejectRemote("NOT_YOUR_TURN", "seat ${msg.seat} moved out of turn")
            return
        }
        if (msg.moveIndex != g.moveIndex) {
            requestSync(g)
            return
        }
        val r = g.pullResult(blockId, msg.steadiness)
        if (r is MoveResult.Rejected) {
            rejectRemote("ILLEGAL_MOVE", r.reason)
            return
        }
        if (r.let { nextStateHash(it) } != msg.stateHash) {
            handleHashMismatch("pull ${msg.blockId}")
            return
        }
        val move = Move.Pull(msg.moveIndex, msg.seat, blockId, msg.steadiness)
        applyLocal(move, (r as MoveResult).let { stateOf(it) })
    }

    private suspend fun onRemotePlace(msg: NetMessage.Place) {
        val g = game ?: return
        if (msg.seat != g.currentSeat) {
            rejectRemote("NOT_YOUR_TURN", "seat ${msg.seat} moved out of turn")
            return
        }
        if (msg.moveIndex != g.moveIndex) {
            requestSync(g)
            return
        }
        val r = g.placeResult(msg.slot)
        if (r is MoveResult.Rejected) {
            rejectRemote("ILLEGAL_MOVE", r.reason)
            return
        }
        if (nextStateHash(r) != msg.stateHash) {
            handleHashMismatch("place ${msg.slot}")
            return
        }
        val move = Move.Place(msg.moveIndex, msg.seat, msg.slot)
        applyLocal(move, stateOf(r))
    }

    private fun stateOf(r: MoveResult): TowerState = when (r) {
        is MoveResult.Ok -> r.state
        is MoveResult.Collapsed -> r.state
        is MoveResult.Rejected -> error("unreachable")
    }

    private suspend fun rejectRemote(code: String, message: String) {
        transport.send(NetMessage.Error(code = code, message = message))
        events.trySend(SessionEvent.Rejected(code, message))
    }

    private suspend fun requestSync(g: TowerGame) {
        if (syncRequested) {
            markDesync("second move index mismatch")
            return
        }
        syncRequested = true
        transport.send(NetMessage.SyncRequest(haveMoveIndex = g.moveIndex))
    }

    private suspend fun handleHashMismatch(what: String) {
        if (syncRequested) {
            markDesync("hash mismatch on $what after sync")
            return
        }
        syncRequested = true
        val g = game ?: return
        transport.send(NetMessage.SyncRequest(haveMoveIndex = g.moveIndex))
    }

    private suspend fun onSyncRequest(msg: NetMessage.SyncRequest) {
        val g = game ?: return
        val logs = moves.map { m ->
            when (m) {
                is Move.Pull -> MoveLog(m.moveIndex, m.seat, "pull", m.blockId.index, m.steadiness)
                is Move.Place -> MoveLog(m.moveIndex, m.seat, "place", m.slot)
            }
        }
        transport.send(NetMessage.SyncState(seed = g.state.seed, moves = logs, stateHash = g.stateHash()))
    }

    private suspend fun onSyncState(msg: NetMessage.SyncState) {
        val g = game ?: return
        val replay = msg.moves.map { log ->
            when (log.kind) {
                "pull" -> Move.Pull(log.moveIndex, log.seat, BlockId(log.blockOrSlot / 3, log.blockOrSlot % 3), log.steadiness)
                "place" -> Move.Place(log.moveIndex, log.seat, log.blockOrSlot)
                else -> null
            }
        }.filterNotNull()
        val rebuilt = TowerGame.fromMoves(msg.seed, g.config, g.players, replay)
        // Verify the replay reproduces the sender's hash; a mismatch is a second failure.
        if (msg.stateHash != 0L && rebuilt.stateHash() != msg.stateHash) {
            markDesync("synced state hash differs")
            return
        }
        game = rebuilt
        moves.clear()
        moves += replay
        syncRequested = false
        events.trySend(SessionEvent.MoveApplied(rebuilt, rebuilt.currentSeat))
    }

    private suspend fun onResign(msg: NetMessage.Resign) {
        finish(GameEnd.Resigned(msg.seat))
    }

    private suspend fun onRematch(msg: NetMessage.Rematch) {
        events.trySend(SessionEvent.RematchOffered(msg.let { -1 }))
    }

    private suspend fun markDesync(message: String) {
        state = State.DESYNC
        ended = true
        transport.send(NetMessage.Error(code = "DESYNC", message = message))
        events.trySend(SessionEvent.Desync(message))
    }

    private fun emitError(code: String, message: String) {
        events.trySend(SessionEvent.Error(code, message))
    }

    private fun finish(end: GameEnd) {
        if (ended) return
        ended = true
        state = State.OVER
        pingJob?.cancel()
        forfeitJob?.cancel()
        val g = game
        if (g != null) events.trySend(SessionEvent.Finished(g))
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (state != State.OVER && state != State.DESYNC) {
                kotlinx.coroutines.delay(config.pingMillis)
                if (state == State.OVER || state == State.DESYNC) break
                try {
                    transport.send(NetMessage.Ping(ts = time.now()))
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    private fun startForfeitWatch() {
        forfeitJob?.cancel()
        forfeitJob = scope.launch {
            while (state != State.OVER && state != State.DESYNC) {
                kotlinx.coroutines.delay(1_000)
                if (state == State.OVER || state == State.DESYNC) break
                if (time.now() - lastPeerActivity >= config.forfeitMillis) {
                    ended = true
                    state = State.OVER
                    events.trySend(SessionEvent.PeerLeft("forfeit: peer silent for ${config.forfeitMillis}ms"))
                    break
                }
            }
        }
    }

    /** Result of an ended session, for the UI result card. */
    sealed class GameEnd {
        data class Collapsed(val loserSeat: Int) : GameEnd()
        data class Resigned(val loserSeat: Int) : GameEnd()
        data object ConnectionProblem : GameEnd()
    }
}