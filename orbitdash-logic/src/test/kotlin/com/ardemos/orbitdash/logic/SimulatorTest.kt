package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.FakeTimeSource
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SimulatorTest {
    
    private lateinit var timeSource: FakeTimeSource
    
    @Before
    fun setup() {
        timeSource = FakeTimeSource(0L)
    }
    
    @Test
    fun `same seed and clock give same series`() {
        val sim1 = Simulator(12345L, timeSource)
        val sim2 = Simulator(12345L, timeSource)
        
        val samples1 = sim1.tick()
        val samples2 = sim2.tick()
        
        assertEquals(samples1.size, samples2.size)
        for (i in samples1.indices) {
            assertEquals(samples1[i].metricType, samples2[i].metricType)
            assertEquals(samples1[i].zone, samples2[i].zone)
            assertEquals(samples1[i].value, samples2[i].value, 0.001)
        }
    }
    
    @Test
    fun `different seeds give different series`() {
        val sim1 = Simulator(111L, timeSource)
        val sim2 = Simulator(222L, timeSource)
        
        val samples1 = sim1.tick()
        val samples2 = sim2.tick()
        
        // At least one sample should differ
        var hasDifference = false
        for (i in samples1.indices) {
            if (kotlin.math.abs(samples1[i].value - samples2[i].value) > 0.1) {
                hasDifference = true
                break
            }
        }
        assertTrue("Different seeds should produce different values", hasDifference)
    }
    
    @Test
    fun `values stay inside physical ranges`() {
        val sim = Simulator(999L, timeSource)
        
        // Generate multiple ticks
        for (tick in 0 until 100) {
            timeSource.advance(1000L) // 1 second per tick
            val samples = sim.tick()
            
            for (sample in samples) {
                assertTrue(
                    "${sample.metricType} value ${sample.value} outside range [${sample.metricType.minRange}, ${sample.metricType.maxRange}]",
                    sample.value >= sample.metricType.minRange && sample.value <= sample.metricType.maxRange
                )
            }
        }
    }
    
    @Test
    fun `heatwave scenario increases climate values`() {
        val sim1 = Simulator(42L, timeSource)
        val sim2 = Simulator(42L, timeSource)
        
        // Both at mid-day
        timeSource.advance(12 * 3600 * 1000L)
        
        // Normal scenario
        sim1.setScenario(Scenario.NORMAL)
        val normalSamples = sim1.tick()
        val normalClimate = normalSamples.filter { it.metricType == MetricType.CLIMATE }.map { it.value }.average()
        
        // Reset time for heatwave
        timeSource.set(12 * 3600 * 1000L)
        
        // Heatwave scenario
        sim2.setScenario(Scenario.HEATWAVE)
        val heatwaveSamples = sim2.tick()
        val heatwaveClimate = heatwaveSamples.filter { it.metricType == MetricType.CLIMATE }.map { it.value }.average()
        
        assertTrue(
            "Heatwave should increase climate values (normal: $normalClimate, heatwave: $heatwaveClimate)",
            heatwaveClimate > normalClimate
        )
    }
    
    @Test
    fun `network outage scenario drops network below critical threshold`() {
        val sim = Simulator(777L, timeSource)
        sim.setScenario(Scenario.NETWORK_OUTAGE)
        
        // Simulate 20 seconds at 1x speed
        for (i in 0 until 20) {
            timeSource.advance(1000L)
        }
        
        val samples = sim.tick()
        val networkSamples = samples.filter { it.metricType == MetricType.NETWORK }
        
        // Check if network is below critical threshold (10 Mbps)
        val belowCritical = networkSamples.any { it.value < 10.0 }
        assertTrue(
            "Network outage should drive values below critical threshold within 20 seconds",
            belowCritical
        )
    }
    
    @Test
    fun `simulator generates all metric zone combinations`() {
        val sim = Simulator(100L, timeSource)
        val samples = sim.tick()
        
        // Should have 4 metrics * 4 zones = 16 samples
        assertEquals(16, samples.size)
        
        // Check all combinations are present
        val combinations = samples.map { it.metricType to it.zone }.toSet()
        assertEquals(16, combinations.size)
    }
}