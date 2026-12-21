package com.ardemos.core.logic

object SeededHash {
    fun unit(seed: Long, i: Int): Float {
        val hash = seed * 0x9E3779B97F4A7C15uL.toLong() + i * 0xBF58476D1CE4E5B9uL.toLong()
        val mixed = (hash * (hash shr 16 or 1))
        return (mixed and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE
    }
}