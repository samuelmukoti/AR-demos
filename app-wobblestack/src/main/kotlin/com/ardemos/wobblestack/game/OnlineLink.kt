package com.ardemos.wobblestack.game

import com.ardemos.core.logic.TimeSource
import com.ardemos.wobblestack.engine.net.KtorWebSocketTransport
import com.ardemos.wobblestack.engine.protocol.NetMessage
import com.ardemos.wobblestack.engine.rules.RulesConfig
import com.ardemos.wobblestack.engine.session.OnlineSession
import com.ardemos.wobblestack.engine.session.SessionEvent
import com.ardemos.wobblestack.engine.stability.Move
import com.ardemos.wobblestack.engine.stability.MoveResult
import com.ardemos.wobblestack.engine.transport.GameTransport
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Lobby / connection status for the online screens. */
sealed class OnlineStatus {
    data object Idle : OnlineStatus()
    data object Connecting : OnlineStatus()
    data class WaitingForGuest(val code: String) : OnlineStatus()
    data class Joining(val code: String) : OnlineStatus()
    data class Playing(val opponent: String) : OnlineStatus()
    data class Failed(val message: String) : OnlineStatus()
}

/**
 * Forwards every frame read by the lobby to the session, so the socket is collected exactly
 * once (two collectors on one channel would split the frames between them).
 */
private class ForwardingTransport(private val inner: GameTransport) : GameTransport {
    val sink = Channel<NetMessage>(Channel.UNLIMITED)
    override val incoming: Flow<NetMessage> = sink.receiveAsFlow()
    override suspend fun send(message: NetMessage) = inner.send(message)
    override suspend fun close() { inner.close(); sink.close() }
}

/**
 * One online match over the relay: lobby (hello / create_room / join_room), then an
 * [OnlineSession] in lockstep, bridged to the [MatchController] for animation and results.
 */
class OnlineLink(
    private val scope: CoroutineScope,
    private val http: HttpClient,
    private val time: TimeSource,
    private val controller: () -> MatchController,
    private val config: RulesConfig = RulesConfig.DEFAULT,
) {
    private val _status = MutableStateFlow<OnlineStatus>(OnlineStatus.Idle)
    val status: StateFlow<OnlineStatus> = _status.asStateFlow()

    private var transport: KtorWebSocketTransport? = null
    private var forwarding: ForwardingTransport? = null
    var session: OnlineSession? = null
        private set
    private var hosting = false
    private var myName = "Player"
    private var peerName = "Opponent"
    private val jobs = mutableListOf<Job>()

    fun host(relayUrl: String, name: String) = open(relayUrl, name) { send(NetMessage.CreateRoom()) }

    fun join(relayUrl: String, name: String, code: String) {
        val c = code.trim().uppercase()
        open(relayUrl, name, OnlineStatus.Joining(c)) { send(NetMessage.JoinRoom(code = c)) }
    }

    fun rematch(accept: Boolean) { scope.launch { session?.rematch(accept) } }

    fun resign() { scope.launch { session?.resign() } }

    fun close() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        val t = transport
        scope.launch { runCatching { t?.close() } }
        transport = null; forwarding = null; session = null
        _status.value = OnlineStatus.Idle
    }

    /** Local move hook for the [MatchController]: send through the session first. */
    suspend fun localMove(move: Move): Boolean {
        val s = session ?: return false
        val r = when (move) {
            is Move.Pull -> s.pull(move.blockId, move.steadiness)
            is Move.Place -> s.place(move.slot)
        }
        return r !is MoveResult.Rejected
    }

    private suspend fun send(m: NetMessage) {
        try { transport?.send(m) } catch (e: Exception) { _status.value = OnlineStatus.Failed("Connection lost: ${e.message}") }
    }

    private fun open(relayUrl: String, name: String, initial: OnlineStatus = OnlineStatus.Connecting, then: suspend () -> Unit) {
        close()
        hosting = false
        myName = name.ifBlank { "Player" }.take(24)
        _status.value = initial
        jobs += scope.launch {
            val t = KtorWebSocketTransport(http, relayUrl, scope)
            try {
                t.connect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = OnlineStatus.Failed("Could not reach the relay at $relayUrl (${e.message ?: "error"}). Is it running and on the same network?")
                return@launch
            }
            transport = t
            val fwd = ForwardingTransport(t)
            forwarding = fwd
            val s = OnlineSession(fwd, time, config, scope)
            session = s
            jobs += scope.launch { s.pump() }
            jobs += scope.launch {
                s.sessionEvents.collect { ev ->
                    try { onEvent(ev) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        _status.value = OnlineStatus.Failed("Something went wrong: ${e.message ?: "error"}")
                    }
                }
            }
            jobs += scope.launch {
                t.incoming.collect { msg ->
                    try { onLobby(msg) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        _status.value = OnlineStatus.Failed("Could not start the game (${e.message ?: "error"})")
                    }
                    fwd.sink.send(msg)
                }
                fwd.sink.close()
                if (_status.value !is OnlineStatus.Failed) _status.value = OnlineStatus.Failed("Disconnected from the relay")
            }
            send(NetMessage.Hello(clientId = Random.nextLong().toString(16), name = myName))
            then()
        }
    }

    private suspend fun onLobby(msg: NetMessage) {
        when (msg) {
            is NetMessage.RoomCreated -> { hosting = true; _status.value = OnlineStatus.WaitingForGuest(msg.code) }
            is NetMessage.RoomJoined -> {
                peerName = msg.peerName.ifBlank { "Opponent" }
                val s = session ?: return
                _status.value = OnlineStatus.Playing(peerName)
                if (msg.seat == 0) {
                    s.playerNames = listOf(myName, peerName)
                    s.startAsHost(seed = Random.nextLong(), firstSeat = 0)
                } else {
                    s.playerNames = listOf(peerName, myName)
                    s.join()
                }
            }
            is NetMessage.Error -> when (msg.code) {
                "NO_ROOM" -> if (_status.value !is OnlineStatus.Playing) _status.value = OnlineStatus.Failed("No room with that code. Check the five letters with your friend.")
                "ROOM_FULL" -> _status.value = OnlineStatus.Failed("That room already has two players.")
                "SERVER_FULL" -> _status.value = OnlineStatus.Failed("The relay is full right now. Try again in a minute.")
                "BAD_VERSION" -> _status.value = OnlineStatus.Failed(msg.message)
                else -> {}
            }
            else -> {}
        }
    }

    private suspend fun onEvent(e: SessionEvent) {
        val s = session ?: return
        val c = controller()
        when (e) {
            is SessionEvent.Started -> {
                val names = s.playerNames
                c.startWith(MatchMode.Online(e.mySeat, names), e.game, e.game.state.seed)
            }
            is SessionEvent.MoveApplied -> {
                if (e.bySeat == s.mySeat) return // our own move: the controller is already animating it
                val shown = c.ui.value?.game ?: return
                val newMoves = e.game.history.drop(shown.moveIndex)
                if (e.game.history.size < shown.moveIndex || e.game.history.take(shown.moveIndex) != shown.history) {
                    c.adopt(e.game); return
                }
                for (m in newMoves) c.applyRemote(m)
            }
            is SessionEvent.Finished -> {
                // Show any final moves (e.g. the toppling pull) before the result card.
                val shown = c.ui.value?.game
                if (shown != null && e.game.history.size > shown.moveIndex) {
                    for (m in e.game.history.drop(shown.moveIndex)) if (m.seat != s.mySeat) c.applyRemote(m)
                }
                when (val end = e.end) {
                    is OnlineSession.GameEnd.Collapsed -> {} // the topple animation produced the result
                    is OnlineSession.GameEnd.Resigned -> c.endRemotely(end.loserSeat, "resigned")
                    is OnlineSession.GameEnd.Forfeit -> c.endRemotely(end.loserSeat, "left the game")
                    OnlineSession.GameEnd.ConnectionProblem, null -> c.endRemotely(null, "Connection problem: the game could not continue")
                }
            }
            is SessionEvent.Desync -> c.endRemotely(null, "Connection problem: the two devices disagreed")
            is SessionEvent.PeerLeft -> {}
            is SessionEvent.RematchOffered -> {}
            is SessionEvent.Rejected, is SessionEvent.Error -> {}
        }
    }
}
