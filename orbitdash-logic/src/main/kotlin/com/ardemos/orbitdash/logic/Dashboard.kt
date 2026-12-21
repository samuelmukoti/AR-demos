package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.FakeTimeSource

/**
 * Dashboard state and reducer for Orbit Dash.
 */
data class DashboardState(
    val selectedMetric: MetricType = MetricType.ENERGY,
    val windowMinutes: Int = 5,
    val scenario: Scenario = Scenario.NORMAL,
    val speed: Speed = Speed.ONE_X,
    val paused: Boolean = false,
    val layout: ArcLayout = ArcLayout.default(),
    val simulatorTimeMs: Long = 0L
)

/**
 * Reducer for dashboard state changes.
 */
object DashboardReducer {
    
    fun reduce(state: DashboardState, action: DashboardAction): DashboardState {
        return when (action) {
            is DashboardAction.SelectMetric -> state.copy(selectedMetric = action.metric)
            is DashboardAction.SetWindow -> state.copy(windowMinutes = action.minutes)
            is DashboardAction.SetScenario -> state.copy(scenario = action.scenario)
            is DashboardAction.SetSpeed -> state.copy(speed = action.speed)
            is DashboardAction.TogglePause -> state.copy(paused = !state.paused)
            is DashboardAction.UpdateLayout -> state.copy(layout = action.layout)
            is DashboardAction.AdvanceTime -> state.copy(simulatorTimeMs = action.timeMs)
        }
    }
}

/**
 * Actions that can modify dashboard state.
 */
sealed class DashboardAction {
    data class SelectMetric(val metric: MetricType) : DashboardAction()
    data class SetWindow(val minutes: Int) : DashboardAction()
    data class SetScenario(val scenario: Scenario) : DashboardAction()
    data class SetSpeed(val speed: Speed) : DashboardAction()
    data object TogglePause : DashboardAction()
    data class UpdateLayout(val layout: ArcLayout) : DashboardAction()
    data class AdvanceTime(val timeMs: Long) : DashboardAction()
}

/**
 * Main orchestrator that ties simulator, history, alerts, and state together.
 */
class DashboardOrchestrator(
    seed: Long,
    private val timeSource: com.ardemos.core.logic.TimeSource
) {
    private val simulator = Simulator(seed, timeSource)
    private val history = HistoryManager(capacity = 900) // 15 minutes at 1 Hz
    private val alertManager = AlertManager()
    private var state = DashboardState()
    
    /**
     * Advance simulation by one tick (1 second of simulated time).
     * Respects pause and speed settings.
     */
    fun tick(): DashboardState {
        if (state.paused) return state
        
        val ticksToAdvance = when (state.speed) {
            Speed.ONE_X -> 1
            Speed.TEN_X -> 10
        }
        
        repeat(ticksToAdvance) {
            // Advance clock by 1 second per sub-tick
            (timeSource as? FakeTimeSource)?.advance(1000L)
            val samples = simulator.tick()
            history.addSamples(samples)
            checkAlerts(samples)
        }
        
        // Update simulator time
        val newTime = timeSource.now()
        state = DashboardReducer.reduce(state, DashboardAction.AdvanceTime(newTime))
        
        // Update scenario in simulator
        simulator.setScenario(state.scenario)
        
        return state
    }
    
    private fun checkAlerts(samples: List<Sample>) {
        for (sample in samples) {
            val (warningThreshold, criticalThreshold, lowIsBad) = when (sample.metricType) {
                MetricType.ENERGY -> Triple(200.0, 250.0, false)  // Warning at 200, Critical at 250
                MetricType.CLIMATE -> Triple(28.0, 35.0, false)   // Warning at 28°C, Critical at 35°C
                MetricType.NETWORK -> Triple(100.0, 10.0, true)   // Low-is-bad: Warning below 100, Critical below 10
                MetricType.OCCUPANCY -> Triple(60.0, 80.0, false) // Warning at 60, Critical at 80
            }
            
            alertManager.checkThreshold(
                sample = sample,
                warningThreshold = warningThreshold,
                criticalThreshold = criticalThreshold,
                lowIsBad = lowIsBad
            )
        }
    }
    
    fun getState(): DashboardState = state
    
    fun setState(newState: DashboardState) {
        state = newState
        simulator.setScenario(state.scenario)
    }
    
    fun getHistory(): HistoryManager = history
    
    fun getAlertManager(): AlertManager = alertManager
    
    fun dispatch(action: DashboardAction) {
        state = DashboardReducer.reduce(state, action)
        simulator.setScenario(state.scenario)
    }
}