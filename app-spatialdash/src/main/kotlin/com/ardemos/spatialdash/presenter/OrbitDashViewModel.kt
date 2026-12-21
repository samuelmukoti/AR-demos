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
    private val seed: Long = 42L,
    private val autoStart: Boolean = true,
    private val tickMs: Long = 1000L
) : ViewModel() {

    private val timeSource = FakeTimeSource(9 * 3600 * 1000L)  // Start at 09:00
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

    private val _kpiStats = MutableStateFlow<Map<MetricType, WindowStats?>>(emptyMap())
    val kpiStats: StateFlow<Map<MetricType, WindowStats?>> = _kpiStats.asStateFlow()

    private val _sparklines = MutableStateFlow<Map<MetricType, List<Sample>>>(emptyMap())
    val sparklines: StateFlow<Map<MetricType, List<Sample>>> = _sparklines.asStateFlow()

    init {
        if (autoStart) startTicker()
    }

    internal fun stopTicker() {
        tickerJob?.cancel()
    }

    internal fun tickForTest() {
        advanceOneTick()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (true) {
                val state = orchestrator.getState()
                if (!state.paused) {
                    advanceOneTick()
                }
                delay(tickMs)
            }
        }
    }

    private fun advanceOneTick() {
        orchestrator.tick()
        tickCount++

        val newState = orchestrator.getState()
        _state.value = newState

        updateKpis()
        updateKpiStats()
        updateSelectedSeries()
        updateAlerts()
        updateZones()
        _unacknowledgedCount.value = orchestrator.getAlertManager().getUnacknowledgedCount()
    }

    private fun updateKpis() {
        // Aggregate KPIs across all zones for building-wide view
        _kpis.value = MetricType.entries.associateWith { metric ->
            val allZoneSamples = Zone.entries.mapNotNull { zone ->
                orchestrator.getHistory().getSamples(metric, zone).lastOrNull()
            }
            when (metric) {
                MetricType.ENERGY, MetricType.NETWORK, MetricType.OCCUPANCY -> 
                    allZoneSamples.sumOf { it.value }
                MetricType.CLIMATE -> 
                    allZoneSamples.map { it.value }.average().takeIf { !it.isNaN() } ?: 0.0
            }
        }
    }

    private fun updateKpiStats() {
        // Calculate windowed stats for each metric (for trend arrows)
        val windowMs = state.value.windowMinutes * 60 * 1000L
        _kpiStats.value = MetricType.entries.associateWith { metric ->
            val samples = Zone.entries.flatMap { zone ->
                orchestrator.getHistory().getSamplesInWindow(metric, zone, windowMs, timeSource.now())
            }.sortedBy { it.timestampMs }
            Stats.calculate(samples)
        }
        
        // Downsample sparkline data (last 60 seconds, 20 points per metric)
        val sparkWindowMs = 60 * 1000L
        _sparklines.value = MetricType.entries.associateWith { metric ->
            val samples = Zone.entries.flatMap { zone ->
                orchestrator.getHistory().getSamplesInWindow(metric, zone, sparkWindowMs, timeSource.now())
            }.sortedBy { it.timestampMs }
            Downsampler.downsample(samples, 20)
        }
    }

    private fun updateSelectedSeries() {
        val state = orchestrator.getState()
        val windowMs = state.windowMinutes * 60 * 1000L
        // Show selected metric aggregated across all zones
        val samples = Zone.entries.flatMap { zone ->
            orchestrator.getHistory().getSamplesInWindow(
                state.selectedMetric,
                zone,
                windowMs,
                timeSource.now()
            )
        }.sortedBy { it.timestampMs }
        _selectedSeries.value = Downsampler.downsample(samples, 200)
    }

    private fun updateAlerts() {
        // Publish newest-first, cap at 100 alerts
        _alerts.value = orchestrator.getAlertManager().getAlerts()
            .sortedByDescending { it.timestampMs }
            .take(100)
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

    fun setLayout(layout: ArcLayout) {
        orchestrator.dispatch(DashboardAction.UpdateLayout(layout))
        _state.value = orchestrator.getState()
    }
}
