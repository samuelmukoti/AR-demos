package com.ardemos.orbitdash.logic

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
        
        // Always keep first and last
        val result = mutableListOf(samples.first(), samples.last())
        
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
        
        // Add min and max if they're not already included
        if (minIdx != 0 && minIdx != samples.size - 1 && minIdx !in result.indices) {
            result.add(samples[minIdx])
        }
        if (maxIdx != 0 && maxIdx != samples.size - 1 && maxIdx !in result.indices) {
            result.add(samples[maxIdx])
        }
        
        // If we already have enough points, return sorted by index
        if (result.size >= maxPoints) {
            return result.sortedBy { it.timestampMs }.take(maxPoints)
        }
        
        // Use min-max buckets for the rest
        val remaining = maxPoints - result.size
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
            
            // Add the max (or min if they're the same)
            val point = samples[bucketMax]
            if (point !in result && result.size < maxPoints) {
                result.add(point)
            }
        }
        
        // Sort by timestamp and ensure we don't exceed maxPoints
        return result.sortedBy { it.timestampMs }.distinctBy { it.timestampMs }.take(maxPoints)
    }
}