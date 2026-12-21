package com.ardemos.orbitdash.logic

import kotlin.math.abs
import kotlin.math.max

/**
 * Windowed statistics for time-series samples.
 */
object Stats {
    
    /**
     * Calculate windowed statistics for a list of samples.
     * Returns null for empty windows.
     */
    fun calculate(samples: List<Sample>): WindowStats? {
        if (samples.isEmpty()) return null
        
        val values = samples.map { it.value }
        val min = values.min()
        val max = values.max()
        val avg = values.average()
        val latest = samples.last().value
        
        // Determine trend by comparing first half average to second half average
        val trend = if (samples.size < 2) {
            Trend.FLAT
        } else {
            val mid = samples.size / 2
            val firstHalfAvg = samples.take(mid).map { it.value }.average()
            val secondHalfAvg = samples.drop(mid).map { it.value }.average()
            
            // Use dead band to avoid noise
            val diff = secondHalfAvg - firstHalfAvg
            val threshold = max(abs(firstHalfAvg) * 0.05, 0.01) // 5% dead band, min 0.01
            
            when {
                diff > threshold -> Trend.UP
                diff < -threshold -> Trend.DOWN
                else -> Trend.FLAT
            }
        }
        
        return WindowStats(
            min = min,
            max = max,
            avg = avg,
            latest = latest,
            trend = trend,
            sampleCount = samples.size
        )
    }
}

/**
 * Windowed statistics result.
 */
data class WindowStats(
    val min: Double,
    val max: Double,
    val avg: Double,
    val latest: Double,
    val trend: Trend,
    val sampleCount: Int
)