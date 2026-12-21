package com.ardemos.wobblestack

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ardemos.core.logic.TimeSource
import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.game.MatchController
import com.ardemos.wobblestack.game.MatchMode
import com.ardemos.wobblestack.game.OnlineLink
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

enum class Screen { HOME, SOLO_SETUP, PASS_SETUP, ONLINE_SETUP, HOW_TO, GAME }

/** Monotonic clock for network timeouts (wall-clock changes must not cause forfeits). */
private object MonotonicTime : TimeSource {
    override fun now(): Long = SystemClock.elapsedRealtime()
}

class WobblestackViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("wobblestack", Context.MODE_PRIVATE)

    private val _screen = MutableStateFlow(Screen.HOME)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /** Tower size multiplier: 1x real tabletop size, 2x default for easy tapping, 3x. */
    private val _scale = MutableStateFlow(prefs.getFloat("scale", 2f))
    val scale: StateFlow<Float> = _scale.asStateFlow()

    var relayUrl: String
        get() = prefs.getString("relay", DEFAULT_RELAY) ?: DEFAULT_RELAY
        set(v) = prefs.edit().putString("relay", v.trim()).apply()
    var playerName: String
        get() = prefs.getString("name", "") ?: ""
        set(v) = prefs.edit().putString("name", v.trim()).apply()
    var passNames: List<String>
        get() = (prefs.getString("pass_names", "Ana,Ben,Cleo,Dev") ?: "Ana,Ben,Cleo,Dev").split(',')
        set(v) = prefs.edit().putString("pass_names", v.joinToString(",") { it.replace(",", " ").trim() }).apply()

    private var lastMode: MatchMode? = null
    private var hapticSink: (MatchController.Haptic) -> Unit = {}
    fun setHaptics(sink: (MatchController.Haptic) -> Unit) { hapticSink = sink }

    private val http by lazy { HttpClient(OkHttp) { install(WebSockets) { maxFrameSize = 64 * 1024 } } }

    val online: OnlineLink = OnlineLink(viewModelScope, http, MonotonicTime, controller = { match })

    val match: MatchController = MatchController(
        scope = viewModelScope,
        now = { SystemClock.uptimeMillis() },
        pause = { delay(it) },
        onLocalMove = { move -> if (lastMode is MatchMode.Online) online.localMove(move) else true },
        haptic = { hapticSink(it) },
    )

    fun go(screen: Screen) { _screen.value = screen }

    fun setScale(s: Float) { _scale.value = s; prefs.edit().putFloat("scale", s).apply() }

    fun startSolo(d: Difficulty) = start(MatchMode.Solo(d, playerName.ifBlank { "You" }))

    fun startPass(names: List<String>) {
        passNames = names
        start(MatchMode.PassAndPlay(names.map { it.ifBlank { "Player" } }))
    }

    private fun start(mode: MatchMode) {
        online.close()
        lastMode = mode
        match.start(mode, Random.nextLong(), firstSeat = 0)
        _screen.value = Screen.GAME
    }

    /** Online games start from the session's game_start; the lobby screen waits for it. */
    fun hostOnline() { lastMode = MatchMode.Online(0, emptyList()); online.host(relayUrl, playerName) }
    fun joinOnline(code: String) { lastMode = MatchMode.Online(1, emptyList()); online.join(relayUrl, playerName, code) }

    fun rematch() {
        when (val m = lastMode) {
            is MatchMode.Online -> online.rematch(true)
            null -> go(Screen.HOME)
            // Alternate who starts so the first-move edge cancels over a series.
            else -> match.start(m, Random.nextLong(), firstSeat = ((match.ui.value?.game?.firstSeat ?: 0) + 1) % m.seatCount())
        }
    }

    fun resign() { if (lastMode is MatchMode.Online) online.resign() else match.resign() }

    fun quitToMenu() {
        online.close()
        lastMode = null
        _screen.value = Screen.HOME
    }

    override fun onCleared() {
        online.close()
        runCatching { http.close() }
    }

    companion object {
        /** The Android emulator's alias for the host machine; on devices use your computer's LAN IP. */
        const val DEFAULT_RELAY = "ws://10.0.2.2:8080/v1"
    }
}

private fun MatchMode.seatCount() = when (this) {
    is MatchMode.Solo -> 2
    is MatchMode.PassAndPlay -> names.size
    is MatchMode.Online -> 2
}
