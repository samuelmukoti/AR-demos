package com.ardemos.orbitdash.logic

import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    
    @Test
    fun `stats calculate correctly on fixed data`() {
        val samples = listOf(
            Sample(0L, MetricType.ENERGY, Zone.LOBBY, 10.0),
            Sample(1000L, MetricType.ENERGY, Zone.LOBBY, 20.0),
            Sample(2000L, MetricType.ENERGY, Zone.LOBBY, 30.0),
            Sample(3000L, MetricType.ENERGY, Zone.LOBBY, 20.0),
            Sample(4000L, MetricType.ENERGY, Zone.LOBBY, 10.0)
        )
        
        val stats = Stats.calculate(samples)
        
        assertNotNull(stats)
        assertEquals(10.0, stats!!.min, 0.01)
        assertEquals(30.0, stats.max, 0.01)
        assertEquals(18.0, stats.avg, 0.01) // (10+20+30+20+10)/5
        assertEquals(10.0, stats.latest, 0.01)
    }
    
    @Test
    fun `stats return null for empty window`() {
        val stats = Stats.calculate(emptyList())
        assertNull(stats)
    }
    
    @Test
    fun `stats work with single sample`() {
        val samples = listOf(
            Sample(0L, MetricType.CLIMATE, Zone.LAB, 22.5)
        )
        
        val stats = Stats.calculate(samples)
        
        assertNotNull(stats)
        assertEquals(22.5, stats!!.min, 0.01)
        assertEquals(22.5, stats.max, 0.01)
        assertEquals(22.5, stats.avg, 0.01)
        assertEquals(22.5, stats.latest, 0.01)
        assertEquals(Trend.FLAT, stats.trend)
    }
    
    @Test
    fun `trend detects upward movement`() {
        val samples = listOf(
            Sample(0L, MetricType.NETWORK, Zone.LOBBY, 10.0),
            Sample(1000L, MetricType.NETWORK, Zone.LOBBY, 20.0),
            Sample(2000L, MetricType.NETWORK, Zone.LOBBY, 30.0),
            Sample(3000L, MetricType.NETWORK, Zone.LOBBY, 40.0)
        )
        
        val stats = Stats.calculate(samples)
        
        assertNotNull(stats)
        assertEquals(Trend.UP, stats!!.trend)
    }
    
    @Test
    fun `trend detects downward movement`() {
        val samples = listOf(
            Sample(0L, MetricType.OCCUPANCY, Zone.STUDIO, 40.0),
            Sample(1000L, MetricType.OCCUPANCY, Zone.STUDIO, 30.0),
            Sample(2000L, MetricType.OCCUPANCY, Zone.STUDIO, 20.0),
            Sample(3000L, MetricType.OCCUPANCY, Zone.STUDIO, 10.0)
        )
        
        val stats = Stats.calculate(samples)
        
        assertNotNull(stats)
        assertEquals(Trend.DOWN, stats!!.trend)
    }
    
    @Test
    fun `trend is flat within dead band`() {
        val samples = listOf(
            Sample(0L, MetricType.ENERGY, Zone.LOBBY, 100.0),
            Sample(1000L, MetricType.ENERGY, Zone.LOBBY, 101.0),
            Sample(2000L, MetricType.ENERGY, Zone.LOBBY, 99.0),
            Sample(3000L, MetricType.ENERGY, Zone.LOBBY, 100.5)
        )
        
        val stats = Stats.calculate(samples)
        
        assertNotNull(stats)
        assertEquals(Trend.FLAT, stats!!.trend)
    }
}