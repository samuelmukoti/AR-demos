package com.ardemos.orbitdash.logic

import java.util.UUID
import kotlin.math.abs

/**
 * Threshold-based alerting system with hysteresis.
 */
class AlertManager {
    private val alerts = mutableListOf<Alert>()
    private val activeAlerts = mutableMapOf<String, Alert>()
    private val maxAlerts = 100
    
    /**
     * Check a sample against threshold and potentially create/resolve alerts.
     * Returns true if an alert was created or cleared.
     */
    fun checkThreshold(
        sample: Sample,
        warningThreshold: Double,
        criticalThreshold: Double,
        lowIsBad: Boolean = false,
        hysteresis: Double = 0.1
    ): Boolean {
        val key = "${sample.metricType}-${sample.zone}"
        val rawValue = sample.value
        
        // Apply direction: negate for lowIsBad, then use standard high-is-bad logic
        val value = if (lowIsBad) -rawValue else rawValue
        val w = if (lowIsBad) -warningThreshold else warningThreshold
        val c = if (lowIsBad) -criticalThreshold else criticalThreshold
        
        // Apply hysteresis on the "good" side
        val hyst = abs(w) * hysteresis
        val (newSeverity, shouldAlert) = when {
            value >= c -> Severity.CRITICAL to true
            value >= w -> Severity.WARNING to true
            value >= w - hyst && activeAlerts.containsKey(key) -> {
                // Still in hysteresis zone, keep existing alert
                return false
            }
            else -> null to false
        }
        
        if (shouldAlert && newSeverity != null) {
            val existingAlert = activeAlerts[key]
            
            // Only create new alert if severity increased or no alert exists
            if (existingAlert == null || existingAlert.severity.level < newSeverity.level) {
                val alert = createAlert(sample, newSeverity)
                activeAlerts[key] = alert
                
                // Insert at beginning (newest first)
                alerts.add(0, alert)
                
                // Cap at maxAlerts, dropping oldest acknowledged first
                if (alerts.size > maxAlerts) {
                    val oldestAck = alerts.findLast { it.acknowledged }
                    if (oldestAck != null) {
                        alerts.remove(oldestAck)
                    } else {
                        // If no acknowledged, drop the oldest unacknowledged
                        alerts.removeAt(alerts.size - 1)
                    }
                }
                
                return true
            }
        } else if (!shouldAlert && activeAlerts.containsKey(key)) {
            // Value dropped below threshold minus hysteresis, clear alert
            activeAlerts.remove(key)
            return true
        }
        
        return false
    }
    
    private fun createAlert(sample: Sample, severity: Severity): Alert {
        return Alert(
            id = UUID.randomUUID().toString(),
            metricType = sample.metricType,
            zone = sample.zone,
            severity = severity,
            message = formatAlertMessage(sample, severity),
            timestampMs = sample.timestampMs,
            acknowledged = false
        )
    }
    
    private fun formatAlertMessage(sample: Sample, severity: Severity): String {
        val thresholdText = when (severity) {
            Severity.CRITICAL -> "critical"
            Severity.WARNING -> "warning"
            Severity.INFO -> "info"
        }
        return "${severity.label}: ${sample.metricType.label} in ${sample.zone.label} reached $thresholdText level (${String.format("%.1f", sample.value)} ${sample.metricType.unit})"
    }
    
    fun acknowledgeAlert(alertId: String) {
        alerts.replaceAll { if (it.id == alertId) it.copy(acknowledged = true) else it }
        activeAlerts.replaceAll { _, alert -> if (alert.id == alertId) alert.copy(acknowledged = true) else alert }
    }
    
    fun getAlerts(): List<Alert> = alerts.toList()
    
    fun getUnacknowledgedCount(): Int = alerts.count { !it.acknowledged }
    
    fun clear() {
        alerts.clear()
        activeAlerts.clear()
    }
}