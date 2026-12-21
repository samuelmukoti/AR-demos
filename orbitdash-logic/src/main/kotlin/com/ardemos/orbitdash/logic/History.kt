package com.ardemos.orbitdash.logic

/**
 * Ring buffer for storing time-series samples.
 * Maintains exactly the configured capacity, overwriting oldest when full.
 */
class RingBuffer<T>(val capacity: Int) {
    private val buffer = arrayOfNulls<Any>(capacity)
    private var head = 0
    private var size = 0
    
    fun add(item: T) {
        buffer[head] = item
        head = (head + 1) % capacity
        if (size < capacity) size++
    }
    
    fun getAll(): List<T> {
        if (size == 0) return emptyList()
        if (size < capacity) {
            return buffer.take(size).map { it as T }
        }
        // Buffer is full, read from head (oldest) to head-1 (newest)
        val result = mutableListOf<T>()
        var idx = head
        repeat(size) {
            result.add(buffer[idx] as T)
            idx = (idx + 1) % capacity
        }
        return result
    }
    
    fun size(): Int = size
    
    fun isEmpty(): Boolean = size == 0
    
    fun clear() {
        buffer.fill(null)
        head = 0
        size = 0
    }
}

/**
 * History manager that maintains separate ring buffers per metric/zone.
 */
class HistoryManager(private val capacity: Int) {
    private val buffers = mutableMapOf<MetricType, MutableMap<Zone, RingBuffer<Sample>>>()
    
    init {
        for (metric in MetricType.entries) {
            buffers[metric] = mutableMapOf()
            for (zone in Zone.entries) {
                buffers[metric]!![zone] = RingBuffer(capacity)
            }
        }
    }
    
    fun addSample(sample: Sample) {
        buffers[sample.metricType]!![sample.zone]!!.add(sample)
    }
    
    fun addSamples(samples: List<Sample>) {
        for (sample in samples) {
            addSample(sample)
        }
    }
    
    fun getSamples(metric: MetricType, zone: Zone): List<Sample> {
        return buffers[metric]!![zone]!!.getAll()
    }
    
    fun getSamplesInWindow(
        metric: MetricType,
        zone: Zone,
        windowMs: Long,
        currentTimeMs: Long
    ): List<Sample> {
        val cutoff = currentTimeMs - windowMs
        return getSamples(metric, zone).filter { it.timestampMs >= cutoff }
    }
    
    fun clear() {
        for (metric in MetricType.entries) {
            for (zone in Zone.entries) {
                buffers[metric]!![zone]!!.clear()
            }
        }
    }
}