package com.ardemos.orbitdash.logic

import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    
    @Test
    fun `ring buffer keeps exactly capacity samples in order`() {
        val buffer = RingBuffer<Int>(5)
        
        for (i in 1..10) {
            buffer.add(i)
        }
        
        val all = buffer.getAll()
        assertEquals(5, all.size)
        assertEquals(listOf(6, 7, 8, 9, 10), all)
    }
    
    @Test
    fun `ring buffer returns empty list when empty`() {
        val buffer = RingBuffer<String>(3)
        assertTrue(buffer.isEmpty())
        assertEquals(0, buffer.getAll().size)
    }
    
    @Test
    fun `window query returns only samples inside window`() {
        val history = HistoryManager(capacity = 100)
        
        // Add samples at 1-second intervals
        for (sec in 0..59) {
            val sample = Sample(
                timestampMs = sec * 1000L,
                metricType = MetricType.ENERGY,
                zone = Zone.LOBBY,
                value = sec.toDouble()
            )
            history.addSample(sample)
        }
        
        // Query last 10 seconds
        val windowSamples = history.getSamplesInWindow(
            metric = MetricType.ENERGY,
            zone = Zone.LOBBY,
            windowMs = 10_000L,
            currentTimeMs = 60_000L
        )
        
        // Should have samples from 51s to 60s (10 samples)
        assertTrue("Window should contain samples", windowSamples.isNotEmpty())
        assertTrue("All samples should be within window", windowSamples.all { it.timestampMs >= 50_000L })
    }
    
    @Test
    fun `history manager maintains separate buffers per metric and zone`() {
        val history = HistoryManager(capacity = 10)
        
        // Add samples for different metrics and zones
        history.addSample(Sample(0L, MetricType.ENERGY, Zone.LOBBY, 100.0))
        history.addSample(Sample(1000L, MetricType.CLIMATE, Zone.LOBBY, 22.5))
        history.addSample(Sample(2000L, MetricType.ENERGY, Zone.STUDIO, 150.0))
        
        // Each should have exactly 1 sample
        assertEquals(1, history.getSamples(MetricType.ENERGY, Zone.LOBBY).size)
        assertEquals(1, history.getSamples(MetricType.CLIMATE, Zone.LOBBY).size)
        assertEquals(1, history.getSamples(MetricType.ENERGY, Zone.STUDIO).size)
        assertEquals(0, history.getSamples(MetricType.CLIMATE, Zone.STUDIO).size)
    }
    
    @Test
    fun `clear removes all samples`() {
        val history = HistoryManager(capacity = 10)
        
        history.addSample(Sample(0L, MetricType.ENERGY, Zone.LOBBY, 100.0))
        history.addSample(Sample(1000L, MetricType.CLIMATE, Zone.LOBBY, 22.5))
        
        history.clear()
        
        assertEquals(0, history.getSamples(MetricType.ENERGY, Zone.LOBBY).size)
        assertEquals(0, history.getSamples(MetricType.CLIMATE, Zone.LOBBY).size)
    }
}