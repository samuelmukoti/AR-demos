package com.ardemos.wobblestack.engine.rules

import com.ardemos.core.logic.Vec3

/**
 * Every tuning constant for the tower rules and the stability model.
 * Tests assert properties, never these numbers, so they can be tuned freely.
 */
data class RulesConfig(
    val levels: Int = 18,
    val slotsPerLevel: Int = 3,
    /**
     * Block width in metres at 1x tabletop scale. A block is twice as wide as it is tall:
     * 0.075 x 0.015 x 0.025 m, i.e. a classic 1.5 x 0.75 x 2.5 cm block laid flat on its side.
     */
    val blockWidth: Float = 0.075f,
    val blockHeight: Float = 0.015f,
    val blockDepth: Float = 0.025f,
    /** Chance-collapse coefficients of the wobble formula. */
    val baseRisk: Double = 0.003,
    val marginRisk: Double = 0.15,
    /**
     * Weakened-levels term: `weakenedRisk * weakenedLevels ^ weakenedExponent`. Convex (2.0) so
     * the early game is calm, risk ramps hard after ~10 weakened levels, and games end before the
     * "every pull is certain" wall where turn parity would pick the loser (review C, M10).
     */
    val weakenedRisk: Double = 0.0005,
    val weakenedExponent: Double = 2.0,
    val abovePulledRisk: Double = 0.002,
    /** Place moves are gentler than pulls. */
    val placeScale: Double = 0.25,
    val maxRisk: Double = 0.95,
    /** A level below this many blocks counts as weakened (non-top levels only). */
    val weakenedThreshold: Int = 3,
    /** Margin normaliser: a fresh tower has margin 1.0. */
    val marginDivisor: Double = 1.5,
    /** Steadiness multiplier band: (1.5 - steadiness) with steadiness clamped to [0,1]. */
    val steadinessNeutral: Double = 0.5,
    val forfeitMillis: Long = 30_000L,
    val pingMillis: Long = 10_000L,
    val protocolVersion: Int = 1,
    val towerLevels: Int = 18,
) {
    val blockCount: Int get() = levels * slotsPerLevel

    /**
     * Fingerprint of every rule that affects outcomes. Sent as `rulesVersion` in game_start and
     * mixed into the state hash, so two app versions with different tuning refuse to play
     * instead of silently desyncing.
     */
    fun fingerprint(): Int {
        val parts = longArrayOf(
            levels.toLong(), slotsPerLevel.toLong(), weakenedThreshold.toLong(),
            java.lang.Double.doubleToLongBits(baseRisk), java.lang.Double.doubleToLongBits(marginRisk),
            java.lang.Double.doubleToLongBits(weakenedRisk), java.lang.Double.doubleToLongBits(weakenedExponent),
            java.lang.Double.doubleToLongBits(abovePulledRisk), java.lang.Double.doubleToLongBits(placeScale),
            java.lang.Double.doubleToLongBits(maxRisk), java.lang.Double.doubleToLongBits(marginDivisor),
            java.lang.Double.doubleToLongBits(steadinessNeutral), protocolVersion.toLong(),
        )
        return (MixHash.hashParts(*parts) and 0x7FFFFFFF).toInt()
    }

    /** Block size in metres, ready for PartSpec construction. */
    val blockSize: Vec3 get() = Vec3(blockWidth, blockHeight, blockDepth)

    companion object {
        val DEFAULT = RulesConfig()
    }
}