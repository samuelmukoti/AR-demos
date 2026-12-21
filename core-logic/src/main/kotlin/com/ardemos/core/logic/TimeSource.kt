package com.ardemos.core.logic

interface TimeSource {
    fun now(): Long
}

class SystemTimeSource : TimeSource {
    override fun now() = System.currentTimeMillis()
}

class FakeTimeSource(initial: Long = 0L) : TimeSource {
    var current: Long = initial
        private set
    
    override fun now() = current
    
    fun advance(millis: Long) {
        current += millis
    }
    
    fun set(time: Long) {
        current = time
    }
}