package com.ardemos.orbitdash.logic

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Formatting utilities for displaying metric values.
 */
object Formatter {
    
    /**
     * Format a value with its unit and appropriate rounding.
     * Examples: "1.2 kW", "21.5 °C", "870 Mbps", "42 people"
     */
    fun format(value: Double, metric: MetricType): String {
        val formatted = when (metric) {
            MetricType.ENERGY -> formatEnergy(value)
            MetricType.CLIMATE -> formatClimate(value)
            MetricType.NETWORK -> formatNetwork(value)
            MetricType.OCCUPANCY -> formatOccupancy(value)
        }
        return "$formatted ${metric.unit}"
    }
    
    /**
     * Format energy: one decimal for kW values under 100, no decimals otherwise.
     */
    private fun formatEnergy(value: Double): String {
        return if (abs(value) < 100.0) {
            String.format(Locale.US, "%.1f", value)
        } else {
            value.roundToInt().toString()
        }
    }
    
    /**
     * Format climate: always one decimal place.
     */
    private fun formatClimate(value: Double): String {
        return String.format(Locale.US, "%.1f", value)
    }
    
    /**
     * Format network: abbreviate large values (1.2k Mbps for 1200).
     */
    private fun formatNetwork(value: Double): String {
        return if (value >= 1000.0) {
            val kValue = value / 1000.0
            String.format(Locale.US, "%.1fk", kValue)
        } else {
            value.roundToInt().toString()
        }
    }
    
    /**
     * Format occupancy: whole numbers.
     */
    private fun formatOccupancy(value: Double): String {
        return value.roundToInt().toString()
    }
}