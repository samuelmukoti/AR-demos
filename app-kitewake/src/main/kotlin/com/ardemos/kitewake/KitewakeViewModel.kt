package com.ardemos.kitewake

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ardemos.kitewake.engine.Daily
import com.ardemos.kitewake.engine.GhostLog
import com.ardemos.kitewake.engine.MissionKind
import com.ardemos.kitewake.engine.Playlist
import com.ardemos.kitewake.engine.RunConfig
import com.ardemos.kitewake.engine.RunResult
import com.ardemos.kitewake.engine.ScoreEntry
import com.ardemos.kitewake.feedback.RunFeedback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class Screen { HOME, SETTINGS, PLAY }

/** Summary shown on Home. */
data class HomeInfo(val freeBest: Long, val dailyBest: Long, val mission: MissionKind, val epochDay: Long)

class KitewakeViewModel(app: Application) : AndroidViewModel(app) {
    private val store = RunStore(app)

    private val _screen = MutableStateFlow(Screen.HOME)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<KiteSettings> = _settings.asStateFlow()

    private val _home = MutableStateFlow(homeInfo())
    val home: StateFlow<HomeInfo> = _home.asStateFlow()

    val feedback = RunFeedback(app)

    val controller = RunController(
        sink = object : RunSink {
            override fun finished(result: RunResult, ghost: GhostLog?): Long {
                val day = if (result.playlist == Playlist.DAILY) result.seed xor Daily.SALT else today()
                val prev = store.record(result.playlist, day, ScoreEntry(result.score, result.metres, day))
                if (ghost != null && result.score > prev) viewModelScope.launch { store.saveGhost(ghost) }
                _home.value = homeInfo()
                return prev
            }
        },
        onEvents = { run, events -> feedback.consume(run, events) },
    )

    init { applySettings(_settings.value) }

    private fun today() = Daily.epochDay(System.currentTimeMillis())

    private fun homeInfo(): HomeInfo {
        val d = today()
        return HomeInfo(store.freeScores().firstOrNull()?.score ?: 0L, store.dailyScores(d).firstOrNull()?.score ?: 0L, MissionKind.forDay(d), d)
    }

    fun go(s: Screen) { _screen.value = s }

    fun refreshHome() { _home.value = homeInfo() }

    fun updateSettings(f: (KiteSettings) -> KiteSettings) {
        val s = f(_settings.value)
        _settings.value = s
        store.saveSettings(s)
        applySettings(s)
    }

    private fun applySettings(s: KiteSettings) {
        controller.settings.reducedMotion = s.reducedMotion
        controller.settings.largerCues = s.largerCues
        controller.settings.showGhost = s.showGhost
        feedback.muted = s.mute
        feedback.haptics = s.haptics
    }

    /** Free Flight: the very first one is the training flight. */
    fun startFree(newSeed: Boolean = true) {
        val training = !_settings.value.trainingDone
        if (training) {
            updateSettings { it.copy(trainingDone = true) }
            startTraining()
            return
        }
        val seed = if (newSeed) Random.nextLong() else (controller.run?.config?.seed ?: Random.nextLong())
        launchRun(RunConfig(seed, Playlist.FREE, epochDay = today()))
    }

    fun startTraining() = launchRun(RunConfig(Random.nextLong(), Playlist.TRAINING, epochDay = today(), training = true))

    /** Daily locks the UTC epoch day at start. */
    fun startDaily() {
        val d = today()
        launchRun(RunConfig(Daily.seed(d), Playlist.DAILY, epochDay = d))
    }

    private fun launchRun(c: RunConfig) {
        viewModelScope.launch {
            val ghost = if (c.training) null else store.loadGhost(c.playlist)
            controller.start(c, ghost)
            _screen.value = Screen.PLAY
        }
    }

    fun retry() {
        val c = controller.run?.config ?: return
        if (c.training) { startFree(newSeed = true); return }
        launchRun(c) // same seed; Daily keeps its locked day
    }

    fun newWind() = launchRun(RunConfig(Random.nextLong(), Playlist.FREE, epochDay = today()))

    /** Skip training: start a standard Free Flight. */
    fun skipTraining() { controller.quit(); newWind() }

    fun quitToHome() {
        controller.quit()
        refreshHome()
        _screen.value = Screen.HOME
    }

    override fun onCleared() { feedback.release() }
}
