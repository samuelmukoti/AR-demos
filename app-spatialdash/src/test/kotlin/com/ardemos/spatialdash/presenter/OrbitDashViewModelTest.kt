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
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        val state = viewModel.state.value
        
        assertEquals(Scenario.NORMAL, state.scenario)
        assertEquals(Speed.ONE_X, state.speed)
        assertFalse(state.paused)
    }

    @Test
    fun `selecting metric updates selected metric in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.selectMetric(MetricType.CLIMATE)
        
        assertEquals(MetricType.CLIMATE, viewModel.state.value.selectedMetric)
    }

    @Test
    fun `setting window updates window minutes`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.setWindow(10)
        
        assertEquals(10, viewModel.state.value.windowMinutes)
    }

    @Test
    fun `setting scenario updates scenario in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.setScenario(Scenario.HEATWAVE)
        
        assertEquals(Scenario.HEATWAVE, viewModel.state.value.scenario)
    }

    @Test
    fun `setting speed updates speed in state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.setSpeed(Speed.TEN_X)
        
        assertEquals(Speed.TEN_X, viewModel.state.value.speed)
    }

    @Test
    fun `toggling pause changes paused state`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        
        assertFalse(viewModel.state.value.paused)
        viewModel.togglePause()
        assertTrue(viewModel.state.value.paused)
        viewModel.togglePause()
        assertFalse(viewModel.state.value.paused)
    }

    @Test
    fun `reset layout restores default layout`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.resetLayout()
        
        assertEquals(ArcLayout.default(), viewModel.state.value.layout)
    }

    @Test
    fun `10x speed advances 10 ticks per second`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.setSpeed(Speed.TEN_X)
        
        // Run one tick to initialize
        viewModel.tickForTest()
        val initialTime = viewModel.state.value.simulatorTimeMs
        
        // After another tick at 10x, should advance by 10 seconds
        viewModel.tickForTest()
        val afterTick = viewModel.state.value.simulatorTimeMs
        
        assertEquals(initialTime + 10000, afterTick)  // 10 seconds at 10x
    }

    @Test
    fun `paused state does not advance time`() = runTest {
        viewModel = OrbitDashViewModel(seed = 42L, autoStart = false)
        viewModel.togglePause()
        
        val beforePause = viewModel.state.value.simulatorTimeMs
        
        viewModel.tickForTest()
        
        val afterPause = viewModel.state.value.simulatorTimeMs
        assertEquals(beforePause, afterPause)
    }
}