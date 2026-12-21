package com.ardemos.orbitdash.logic

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AlertsTest {
    
    private lateinit var alertManager: AlertManager
    
    @Before
    fun setup() {
        alertManager = AlertManager()
    }
    
    @Test
    fun `alert fires when threshold crossed`() {
        val sample = Sample(0L, MetricType.ENERGY, Zone.LOBBY, 350.0)
        
        val changed = alertManager.checkThreshold(sample, warningThreshold = 300.0, criticalThreshold = 400.0)
        
        assertTrue("Alert should fire when threshold crossed", changed)
        assertEquals(1, alertManager.getAlerts().size)
    }
    
    @Test
    fun `alert does not re-fire while above threshold`() {
        val sample1 = Sample(0L, MetricType.ENERGY, Zone.LOBBY, 350.0)
        val sample2 = Sample(1000L, MetricType.ENERGY, Zone.LOBBY, 360.0)
        val sample3 = Sample(2000L, MetricType.ENERGY, Zone.LOBBY, 370.0)
        
        alertManager.checkThreshold(sample1, 300.0, 400.0)
        val changed1 = alertManager.checkThreshold(sample2, 300.0, 400.0)
        val changed2 = alertManager.checkThreshold(sample3, 300.0, 400.0)
        
        assertFalse("Alert should not re-fire while above threshold", changed1)
        assertFalse("Alert should not re-fire while above threshold", changed2)
        assertEquals(1, alertManager.getAlerts().size)
    }
    
    @Test
    fun `alert clears when below threshold minus hysteresis`() {
        val sampleHigh = Sample(0L, MetricType.CLIMATE, Zone.LAB, 28.0)
        val sampleLow = Sample(1000L, MetricType.CLIMATE, Zone.LAB, 22.0)  // Below 25 - (25*0.1) = 22.5
        
        alertManager.checkThreshold(sampleHigh, warningThreshold = 25.0, criticalThreshold = 30.0)
        assertEquals(1, alertManager.getUnacknowledgedCount())
        
        // Use hysteresis multiplier of 0.1 (10% of warning threshold)
        val cleared = alertManager.checkThreshold(sampleLow, 25.0, 30.0, hysteresis = 0.1)
        
        assertTrue("Alert should clear when below threshold minus hysteresis", cleared)
    }
    
    @Test
    fun `alert re-fires after clearing`() {
        val sampleHigh = Sample(0L, MetricType.NETWORK, Zone.STUDIO, 150.0)
        val sampleLow = Sample(1000L, MetricType.NETWORK, Zone.STUDIO, 50.0)
        val sampleHighAgain = Sample(2000L, MetricType.NETWORK, Zone.STUDIO, 160.0)
        
        alertManager.checkThreshold(sampleHigh, 100.0, 200.0)
        val initialCount = alertManager.getAlerts().size
        
        // Use hysteresis multiplier of 0.1 (10% of warning threshold)
        alertManager.checkThreshold(sampleLow, 100.0, 200.0, hysteresis = 0.1)
        
        alertManager.checkThreshold(sampleHighAgain, 100.0, 200.0)
        
        assertTrue("Alert should re-fire after clearing", alertManager.getAlerts().size > initialCount)
    }
    
    @Test
    fun `severity escalates from warning to critical`() {
        val warningSample = Sample(0L, MetricType.ENERGY, Zone.LOBBY, 350.0)
        val criticalSample = Sample(1000L, MetricType.ENERGY, Zone.LOBBY, 450.0)
        
        alertManager.checkThreshold(warningSample, 300.0, 400.0)
        val warningAlert = alertManager.getAlerts().first()  // Newest first
        assertEquals(Severity.WARNING, warningAlert.severity)
        
        alertManager.checkThreshold(criticalSample, 300.0, 400.0)
        val criticalAlert = alertManager.getAlerts().first()  // Newest is now critical
        assertEquals(Severity.CRITICAL, criticalAlert.severity)
    }
    
    @Test
    fun `acknowledging alert changes unacknowledged count`() {
        val sample = Sample(0L, MetricType.OCCUPANCY, Zone.ROOFTOP, 250.0)
        
        alertManager.checkThreshold(sample, 200.0, 300.0)
        assertEquals(1, alertManager.getUnacknowledgedCount())
        
        val alert = alertManager.getAlerts().first()
        alertManager.acknowledgeAlert(alert.id)
        
        assertEquals(0, alertManager.getUnacknowledgedCount())
        assertTrue(alertManager.getAlerts().first().acknowledged)
    }
    
    @Test
    fun `acknowledgement survives new samples`() {
        val sample1 = Sample(0L, MetricType.ENERGY, Zone.LOBBY, 350.0)
        val sample2 = Sample(1000L, MetricType.ENERGY, Zone.LOBBY, 360.0)
        
        alertManager.checkThreshold(sample1, 300.0, 400.0)
        val alert = alertManager.getAlerts().first()
        alertManager.acknowledgeAlert(alert.id)
        
        alertManager.checkThreshold(sample2, 300.0, 400.0)
        
        assertTrue("Acknowledgement should survive new samples", alertManager.getAlerts().first().acknowledged)
    }
    
    @Test
    fun `clear removes all alerts`() {
        val sample = Sample(0L, MetricType.CLIMATE, Zone.LAB, 35.0)
        
        alertManager.checkThreshold(sample, 30.0, 40.0)
        assertEquals(1, alertManager.getAlerts().size)
        
        alertManager.clear()
        
        assertEquals(0, alertManager.getAlerts().size)
    }
}