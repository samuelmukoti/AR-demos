package com.ardemos.orbitdash.logic

import java.util.UUID

/**
 * Threshold-based alerting system with hysteresis.
 */
class AlertManager {
    private val alerts = mutableListOf<Alert>()
    private val activeAlerts = mutableMapOf<String, Alert>()
    
    /**
     * Check a sample against threshold and potentially create/resolve alerts.
     * Returns true if an alert was created or cleared.
     */
    fun checkThreshold(
        sample: Sample,
        warningThreshold: Double,
        criticalThreshold: Double,
        hysteresis: Double = warningThreshold * 0.1
    ): Boolean {
        val key = "${sample.metricType}-${sample.zone}"
        val value = sample.value
        
        val (newSeverity, shouldAlert) = when {
            value >= criticalThreshold -> Severity.CRITICAL to true
            value >= warningThreshold -> Severity.WARNING to true
            value >= warningThreshold - hysteresis && activeAlerts.containsKey(key) -> {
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
                alerts.add(alert)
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
        alerts.find { it.id == alertId }?.let { it.acknowledged = true }
        activeAlerts.values.find { it.id == alertId }?.let { it.acknowledged = true }
    }
    
    fun getAlerts(): List<Alert> = alerts.toList()
    
    fun getUnacknowledgedCount(): Int = alerts.count { !it.acknowledged }
    
    fun clear() {
        alerts.clear()
        activeAlerts.clear()
    }
}