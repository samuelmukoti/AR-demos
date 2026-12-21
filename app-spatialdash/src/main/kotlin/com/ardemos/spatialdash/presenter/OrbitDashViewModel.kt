package com.ardemos.spatialdash.presenter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ardemos.core.logic.FakeTimeSource
import com.ardemos.orbitdash.logic.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class OrbitDashViewModel(
    private val seed: Long = 42L
) : ViewModel() {

    private val timeSource = FakeTimeSource(0L)
    private val orchestrator = DashboardOrchestrator(seed, timeSource)
    private var tickerJob: Job? = null
    private var tickCount = 0

    private val _state = MutableStateFlow(orchestrator.getState())
    val state: StateFlow<DashboardState> = _state.asStateFlow()

    private val _kpis = MutableStateFlow<Map<MetricType, Double>>(emptyMap())
    val kpis: StateFlow<Map<MetricType, Double>> = _kpis.asStateFlow()

    private val _selectedSeries = MutableStateFlow<List<Sample>>(emptyList())
    val selectedSeries: StateFlow<List<Sample>> = _selectedSeries.asStateFlow()

    private val _alerts = MutableStateFlow<List<Alert>>(emptyList())
    val alerts: StateFlow<List<Alert>> = _alerts.asStateFlow()

    private val _zones = MutableStateFlow<Map<Zone, Double>>(emptyMap())
    val zones: StateFlow<Map<Zone, Double>> = _zones.asStateFlow()

    private val _unacknowledgedCount = MutableStateFlow(0)
    val unacknowledgedCount: StateFlow<Int> = _unacknowledgedCount.asStateFlow()

    init {
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (true) {
                val state = orchestrator.getState()
                if (!state.paused) {
                    advanceOneTick()
                }
                delay(1000L)
            }
        }
    }

    private fun advanceOneTick() {
        val state = orchestrator.getState()
        val ticksToAdvance = when (state.speed) {
            Speed.ONE_X -> 1
            Speed.TEN_X -> 10
        }

        repeat(ticksToAdvance) {
            orchestrator.tick()
            timeSource.advance(1000L)
            tickCount++
        }

        val newState = orchestrator.getState()
        _state.value = newState

        updateKpis()
        updateSelectedSeries()
        updateAlerts()
        updateZones()
        _unacknowledgedCount.value = orchestrator.getAlertManager().getUnacknowledgedCount()
    }

    private fun updateKpis() {
        val samples = orchestrator.getHistory().getSamples(
            state.value.selectedMetric,
            Zone.LOBBY
        )
        if (samples.isNotEmpty()) {
            val latest = samples.last()
            _kpis.value = MetricType.entries.associateWith { metric ->
                val metricSamples = orchestrator.getHistory().getSamples(metric, Zone.LOBBY)
                metricSamples.lastOrNull()?.value ?: 0.0
            }
        }
    }

    private fun updateSelectedSeries() {
        val state = orchestrator.getState()
        val windowMs = state.windowMinutes * 60 * 1000L
        val samples = orchestrator.getHistory().getSamplesInWindow(
            state.selectedMetric,
            Zone.LOBBY,
            windowMs,
            timeSource.now()
        )
        _selectedSeries.value = Downsampler.downsample(samples, 200)
    }

    private fun updateAlerts() {
        _alerts.value = orchestrator.getAlertManager().getAlerts().sortedByDescending { it.timestampMs }
    }

    private fun updateZones() {
        val samples = orchestrator.getHistory().getSamples(state.value.selectedMetric, Zone.LOBBY)
        _zones.value = Zone.entries.associateWith { zone ->
            val zoneSamples = orchestrator.getHistory().getSamples(state.value.selectedMetric, zone)
            zoneSamples.lastOrNull()?.value ?: 0.0
        }
    }

    fun selectMetric(metric: MetricType) {
        orchestrator.dispatch(DashboardAction.SelectMetric(metric))
        _state.value = orchestrator.getState()
        updateSelectedSeries()
    }

    fun setWindow(minutes: Int) {
        orchestrator.dispatch(DashboardAction.SetWindow(minutes))
        _state.value = orchestrator.getState()
        updateSelectedSeries()
    }

    fun setScenario(scenario: Scenario) {
        orchestrator.dispatch(DashboardAction.SetScenario(scenario))
        _state.value = orchestrator.getState()
    }

    fun setSpeed(speed: Speed) {
        orchestrator.dispatch(DashboardAction.SetSpeed(speed))
        _state.value = orchestrator.getState()
    }

    fun togglePause() {
        orchestrator.dispatch(DashboardAction.TogglePause)
        _state.value = orchestrator.getState()
    }

    fun acknowledgeAlert(alertId: String) {
        orchestrator.getAlertManager().acknowledgeAlert(alertId)
        updateAlerts()
        _unacknowledgedCount.value = orchestrator.getAlertManager().getUnacknowledgedCount()
    }

    fun resetLayout() {
        orchestrator.dispatch(DashboardAction.UpdateLayout(ArcLayout.default()))
        _state.value = orchestrator.getState()
    }
}