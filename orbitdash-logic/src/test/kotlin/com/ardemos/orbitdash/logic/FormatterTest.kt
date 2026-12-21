package com.ardemos.orbitdash.logic

import org.junit.Assert.*
import org.junit.Test

class FormatterTest {
    
    @Test
    fun `format energy with one decimal for small values`() {
        val formatted = Formatter.format(42.5, MetricType.ENERGY)
        assertEquals("42.5 kW", formatted)
    }
    
    @Test
    fun `format energy without decimals for large values`() {
        val formatted = Formatter.format(250.0, MetricType.ENERGY)
        assertEquals("250 kW", formatted)
    }
    
    @Test
    fun `format climate with one decimal`() {
        val formatted = Formatter.format(21.5, MetricType.CLIMATE)
        assertEquals("21.5 °C", formatted)
    }
    
    @Test
    fun `format network as integer for small values`() {
        val formatted = Formatter.format(870.0, MetricType.NETWORK)
        assertEquals("870 Mbps", formatted)
    }
    
    @Test
    fun `format network with k abbreviation for large values`() {
        val formatted = Formatter.format(1200.0, MetricType.NETWORK)
        assertEquals("1.2k Mbps", formatted)
    }
    
    @Test
    fun `format network with k abbreviation for very large values`() {
        val formatted = Formatter.format(8500.0, MetricType.NETWORK)
        assertEquals("8.5k Mbps", formatted)
    }
    
    @Test
    fun `format occupancy as integer`() {
        val formatted = Formatter.format(42.0, MetricType.OCCUPANCY)
        assertEquals("42 people", formatted)
    }
    
    @Test
    fun `format occupancy rounds to nearest integer`() {
        val formatted = Formatter.format(41.7, MetricType.OCCUPANCY)
        assertEquals("42 people", formatted)
    }
}