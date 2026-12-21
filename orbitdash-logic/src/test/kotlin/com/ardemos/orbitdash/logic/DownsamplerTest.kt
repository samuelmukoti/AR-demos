package com.ardemos.orbitdash.logic

import org.junit.Assert.*
import org.junit.Test

class DownsamplerTest {
    
    @Test
    fun `downsampler returns all samples when under limit`() {
        val samples = (0 until 5).map { i ->
            Sample(i * 1000L, MetricType.ENERGY, Zone.LOBBY, i.toDouble())
        }
        
        val downsampled = Downsampler.downsample(samples, 10)
        
        assertEquals(5, downsampled.size)
        assertEquals(samples, downsampled)
    }
    
    @Test
    fun `downsampler keeps first and last samples`() {
        val samples = (0 until 100).map { i ->
            Sample(i * 1000L, MetricType.CLIMATE, Zone.LAB, 20.0 + i * 0.1)
        }
        
        val downsampled = Downsampler.downsample(samples, 20)
        
        assertEquals(samples.first(), downsampled.first())
        assertEquals(samples.last(), downsampled.last())
    }
    
    @Test
    fun `downsampler preserves global minimum`() {
        val samples = (0 until 100).map { i ->
            val value = if (i == 50) 0.0 else 20.0 + i * 0.1
            Sample(i * 1000L, MetricType.ENERGY, Zone.LOBBY, value)
        }
        
        val downsampled = Downsampler.downsample(samples, 20)
        
        val hasMin = downsampled.any { it.value == 0.0 }
        assertTrue("Downsampled data should preserve global minimum", hasMin)
    }
    
    @Test
    fun `downsampler preserves global maximum`() {
        val samples = (0 until 100).map { i ->
            val value = if (i == 75) 100.0 else 20.0 + i * 0.1
            Sample(i * 1000L, MetricType.OCCUPANCY, Zone.STUDIO, value)
        }
        
        val downsampled = Downsampler.downsample(samples, 20)
        
        val hasMax = downsampled.any { it.value == 100.0 }
        assertTrue("Downsampled data should preserve global maximum", hasMax)
    }
    
    @Test
    fun `downsampler never exceeds max points`() {
        val samples = (0 until 1000).map { i ->
            Sample(i * 100L, MetricType.NETWORK, Zone.LOBBY, (i % 100).toDouble())
        }
        
        val downsampled = Downsampler.downsample(samples, 50)
        
        assertTrue("Downsampled size should not exceed max points", downsampled.size <= 50)
    }
    
    @Test
    fun `downsampler handles max points of 2`() {
        val samples = (0 until 100).map { i ->
            Sample(i * 1000L, MetricType.ENERGY, Zone.LOBBY, i.toDouble())
        }
        
        val downsampled = Downsampler.downsample(samples, 2)
        
        assertEquals(2, downsampled.size)
        assertEquals(samples.first(), downsampled.first())
        assertEquals(samples.last(), downsampled.last())
    }
}