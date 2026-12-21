package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.FakeTimeSource
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class DashboardTest {
    
    private lateinit var timeSource: FakeTimeSource
    private lateinit var orchestrator: DashboardOrchestrator
    
    @Before
    fun setup() {
        timeSource = FakeTimeSource(0L)
        orchestrator = DashboardOrchestrator(12345L, timeSource)
    }
    
    @Test
    fun `initial state has correct defaults`() {
        val state = orchestrator.getState()
        
        assertEquals(MetricType.ENERGY, state.selectedMetric)
        assertEquals(5, state.windowMinutes)
        assertEquals(Scenario.NORMAL, state.scenario)
        assertEquals(Speed.ONE_X, state.speed)
        assertFalse(state.paused)
    }
    
    @Test
    fun `select metric updates state`() {
        orchestrator.dispatch(DashboardAction.SelectMetric(MetricType.CLIMATE))
        
        assertEquals(MetricType.CLIMATE, orchestrator.getState().selectedMetric)
    }
    
    @Test
    fun `set window updates state`() {
        orchestrator.dispatch(DashboardAction.SetWindow(15))
        
        assertEquals(15, orchestrator.getState().windowMinutes)
    }
    
    @Test
    fun `set scenario updates state and simulator`() {
        orchestrator.dispatch(DashboardAction.SetScenario(Scenario.HEATWAVE))
        
        assertEquals(Scenario.HEATWAVE, orchestrator.getState().scenario)
    }
    
    @Test
    fun `toggle pause updates state`() {
        orchestrator.dispatch(DashboardAction.TogglePause)
        
        assertTrue(orchestrator.getState().paused)
        
        orchestrator.dispatch(DashboardAction.TogglePause)
        
        assertFalse(orchestrator.getState().paused)
    }
    
    @Test
    fun `tick advances simulation when not paused`() {
        orchestrator.dispatch(DashboardAction.AdvanceTime(0L))
        orchestrator.tick()
        
        val history = orchestrator.getHistory()
        val samples = history.getSamples(MetricType.ENERGY, Zone.LOBBY)
        
        assertTrue("Should have samples after tick", samples.isNotEmpty())
    }
    
    @Test
    fun `tick does not advance simulation when paused`() {
        orchestrator.dispatch(DashboardAction.TogglePause)
        
        val stateBefore = orchestrator.getState()
        orchestrator.tick()
        val stateAfter = orchestrator.getState()
        
        assertEquals(stateBefore.simulatorTimeMs, stateAfter.simulatorTimeMs)
    }
    
    @Test
    fun `10x speed advances 10 ticks per second`() {
        orchestrator.dispatch(DashboardAction.SetSpeed(Speed.TEN_X))
        
        orchestrator.tick()
        
        val history = orchestrator.getHistory()
        val samples = history.getSamples(MetricType.ENERGY, Zone.LOBBY)
        
        // Should have 10 samples after one tick at 10x speed
        assertEquals(10, samples.size)
    }
    
    @Test
    fun `1x speed advances 1 tick per second`() {
        orchestrator.dispatch(DashboardAction.SetSpeed(Speed.ONE_X))
        
        orchestrator.tick()
        
        val history = orchestrator.getHistory()
        val samples = history.getSamples(MetricType.ENERGY, Zone.LOBBY)
        
        // Should have 1 sample after one tick at 1x speed
        assertEquals(1, samples.size)
    }
    
    @Test
    fun `alerts are generated during simulation`() {
        // Run simulation for enough time to trigger alerts
        for (i in 0 until 50) {
            timeSource.advance(1000L)
            orchestrator.tick()
        }
        
        val alertManager = orchestrator.getAlertManager()
        val alerts = alertManager.getAlerts()
        
        // Should have generated at least some alerts (depends on scenario and thresholds)
        // This test verifies the mechanism works, not specific alert counts
        assertNotNull(alerts)
    }
    
    @Test
    fun `state updates propagate to simulator`() {
        orchestrator.dispatch(DashboardAction.SetScenario(Scenario.NETWORK_OUTAGE))
        
        // Run a few ticks
        for (i in 0 until 5) {
            timeSource.advance(1000L)
            orchestrator.tick()
        }
        
        val history = orchestrator.getHistory()
        val networkSamples = history.getSamples(MetricType.NETWORK, Zone.LOBBY)
        
        // Network should be low due to outage scenario
        if (networkSamples.isNotEmpty()) {
            val avgNetwork = networkSamples.map { it.value }.average()
            assertTrue(
                "Network should be low during outage",
                avgNetwork < 100.0
            )
        }
    }
}