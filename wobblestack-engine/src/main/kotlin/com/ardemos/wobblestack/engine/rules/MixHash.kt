package com.ardemos.wobblestack.engine.rules

/**
 * Deterministic 64-bit mixing hash (splitmix64 finaliser plus a string-free variant),
 * used for the collapse roll and for state hashing. Well distributed for consecutive keys.
 */
object MixHash {
    private const val GOLDEN: Long = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15

    fun mix64(seed: Long, i: Int): Long {
        var z = seed + i.toLong() * GOLDEN
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        return z xor (z ushr 31)
    }

    /** Uniform in [0,1). */
    fun unit(seed: Long, i: Int): Double {
        val bits = mix64(seed, i) ushr 11
        return (bits.toDouble() + 0.5) / 9007199254740992.0 // 2^53
    }

    fun unit(seed: Long, i: Int, salt: Long): Double = unit(seed * GOLDEN + salt, i)

    /** Deterministic hash of a string (FNV-1a 64 then mix). */
    fun hashString(s: String): Long {
        var h = 0xCBF29CE484222325UL.toLong()
        for (c in s) {
            h = h xor c.code.toLong()
            h *= 0x100000001B3UL.toLong()
        }
        return mix64(h, 0)
    }

    fun hashParts(vararg parts: Long): Long {
        var h = 0xCBF29CE484222325UL.toLong()
        for (p in parts) {
            h = mix64(h, (p and 0xFFFFFFFF).toInt())
            h = mix64(h, (p ushr 32).toInt())
        }
        return h
    }
}

/** Block identity: level (0 = bottom) and slot within the level (0..2). */
data class BlockId(val level: Int, val slot: Int) {
    val index: Int get() = level * 3 + slot
    override fun toString() = "L${level}S$slot"
}