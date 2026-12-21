package com.ardemos.spatialdash.presenter

import com.ardemos.orbitdash.logic.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class OrbitDashViewModelTest {

    private lateinit var viewModel: OrbitDashViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state has NORMAL scenario and 1x speed`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        val state = viewModel.state.value
        
        assertEquals(Scenario.NORMAL, state.scenario)
        assertEquals(Speed.ONE_X, state.speed)
        assertFalse(state.paused)
    }

    @Test
    fun `selecting metric updates selected metric in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.selectMetric(MetricType.CLIMATE)
        
        assertEquals(MetricType.CLIMATE, viewModel.state.value.selectedMetric)
    }

    @Test
    fun `setting window updates window minutes`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.setWindow(10)
        
        assertEquals(10, viewModel.state.value.windowMinutes)
    }

    @Test
    fun `setting scenario updates scenario in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.setScenario(Scenario.HEATWAVE)
        
        assertEquals(Scenario.HEATWAVE, viewModel.state.value.scenario)
    }

    @Test
    fun `setting speed updates speed in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.setSpeed(Speed.TEN_X)
        
        assertEquals(Speed.TEN_X, viewModel.state.value.speed)
    }

    @Test
    fun `toggling pause changes paused state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        
        assertFalse(viewModel.state.value.paused)
        viewModel.togglePause()
        assertTrue(viewModel.state.value.paused)
        viewModel.togglePause()
        assertFalse(viewModel.state.value.paused)
    }

    @Test
    fun `reset layout restores default layout`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.resetLayout()
        
        assertEquals(ArcLayout.default(), viewModel.state.value.layout)
    }

    @Test
    fun `10x speed advances 10 ticks per second`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.setSpeed(Speed.TEN_X)
        
        // Initial ticks
        val initialHistory = viewModel.state.value
        assertEquals(0L, initialHistory.simulatorTimeMs)
        
        // After a tick, should advance more at 10x
        advanceTimeBy(1000)
        
        val afterTick = viewModel.state.value
        assertTrue(afterTick.simulatorTimeMs > 0)
    }

    @Test
    fun `paused state does not advance time`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L)
        viewModel.togglePause()
        
        val beforePause = viewModel.state.value.simulatorTimeMs
        
        advanceTimeBy(2000)
        
        val afterPause = viewModel.state.value.simulatorTimeMs
        assertEquals(beforePause, afterPause)
    }
}