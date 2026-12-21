package com.ardemos.orbitdash.logic

import kotlin.math.absoluteValue

/**
 * Downsampling for chart rendering using min-max buckets.
 * Keeps first, last, global min, and global max while reducing to at most N points.
 */
object Downsampler {
    
    /**
     * Downsample samples to at most maxPoints while preserving:
     * - First and last samples
     * - Global minimum and maximum
     * - Shape using min-max buckets
     */
    fun downsample(samples: List<Sample>, maxPoints: Int): List<Sample> {
        if (samples.size <= maxPoints) return samples
        if (maxPoints <= 2) return listOf(samples.first(), samples.last())
        
        // Find indices of global min and max
        var minIdx = 0
        var maxIdx = 0
        var minVal = samples[0].value
        var maxVal = samples[0].value
        
        for (i in samples.indices) {
            if (samples[i].value < minVal) {
                minVal = samples[i].value
                minIdx = i
            }
            if (samples[i].value > maxVal) {
                maxVal = samples[i].value
                maxIdx = i
            }
        }
        
        // Handle maxPoints == 3: keep first, last, and whichever extreme has larger deviation
        if (maxPoints == 3) {
            val minDeviation = (samples.last().value - minVal).absoluteValue
            val maxDeviation = (maxVal - samples.first().value).absoluteValue
            val extremeIdx = if (maxDeviation >= minDeviation) maxIdx else minIdx
            return listOf(samples.first(), samples[extremeIdx], samples.last())
                .distinctBy { it.timestampMs }
                .sortedBy { it.timestampMs }
        }
        
        // Always keep first and last, plus min and max
        val keep = sortedSetOf(0, samples.lastIndex, minIdx, maxIdx)
        
        // Use min-max buckets for remaining points
        val remaining = maxPoints - keep.size
        if (remaining > 0) {
            val bucketSize = (samples.size - 2).toDouble() / remaining
            
            for (i in 0 until remaining) {
                val startIdx = (1 + i * bucketSize).toInt().coerceAtLeast(1)
                val endIdx = (1 + (i + 1) * bucketSize).toInt().coerceAtMost(samples.size - 1)
                
                if (startIdx >= endIdx) continue
                
                // Find min and max in this bucket
                var bucketMin = startIdx
                var bucketMax = startIdx
                
                for (j in startIdx until endIdx) {
                    if (samples[j].value < samples[bucketMin].value) bucketMin = j
                    if (samples[j].value > samples[bucketMax].value) bucketMax = j
                }
                
                // Add bucket extremes until we hit maxPoints
                if (keep.size < maxPoints) keep.add(bucketMax)
                if (keep.size < maxPoints) keep.add(bucketMin)
            }
        }
        
        // Return indices sorted by position, limited to maxPoints
        return keep.take(maxPoints).map { samples[it] }
    }
}