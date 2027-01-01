package com.sindako.fararena

import kotlin.math.roundToInt

/**
 * Multiplicadores configurables de daño individual por cada una de las 10 hitboxes.
 *
 * - `HEAD`: `1.58f`
 * - `TORSO`: `1.00f`
 * - `UPPER_ARM_L` / `UPPER_ARM_R`: `0.86f`
 * - `FOREARM_L` / `FOREARM_R`: `0.76f`
 * - `THIGH_L` / `THIGH_R`: `0.74f`
 * - `SHIN_L` / `SHIN_R`: `0.35f`
 */
object DamageConfig {

    const val DEFAULT_HEAD_MULT: Float = 1.58f
    const val DEFAULT_TORSO_MULT: Float = 1.00f
    const val DEFAULT_UPPER_ARM_MULT: Float = 0.86f
    const val DEFAULT_FOREARM_MULT: Float = 0.76f
    const val DEFAULT_THIGH_MULT: Float = 0.74f
    const val DEFAULT_SHIN_MULT: Float = 0.35f

    @Volatile
    var headMultiplier: Float = DEFAULT_HEAD_MULT

    @Volatile
    var torsoMultiplier: Float = DEFAULT_TORSO_MULT

    @Volatile
    var upperArmMultiplier: Float = DEFAULT_UPPER_ARM_MULT

    @Volatile
    var forearmMultiplier: Float = DEFAULT_FOREARM_MULT

    @Volatile
    var thighMultiplier: Float = DEFAULT_THIGH_MULT

    @Volatile
    var shinMultiplier: Float = DEFAULT_SHIN_MULT

    fun resetDefaults() {
        headMultiplier = DEFAULT_HEAD_MULT
        torsoMultiplier = DEFAULT_TORSO_MULT
        upperArmMultiplier = DEFAULT_UPPER_ARM_MULT
        forearmMultiplier = DEFAULT_FOREARM_MULT
        thighMultiplier = DEFAULT_THIGH_MULT
        shinMultiplier = DEFAULT_SHIN_MULT
    }

    fun multiplierFor(zone: HitboxZone): Float {
        return when (zone) {
            HitboxZone.HEAD -> headMultiplier
            HitboxZone.TORSO -> torsoMultiplier
            HitboxZone.UPPER_ARM_L,
            HitboxZone.UPPER_ARM_R -> upperArmMultiplier
            HitboxZone.FOREARM_L,
            HitboxZone.FOREARM_R -> forearmMultiplier
            HitboxZone.THIGH_L,
            HitboxZone.THIGH_R -> thighMultiplier
            HitboxZone.SHIN_L,
            HitboxZone.SHIN_R -> shinMultiplier
            HitboxZone.NONE -> 0f
        }
    }

    fun computeDamage(baseDamage: Int, zone: HitboxZone): Int {
        if (!zone.isValidHit || baseDamage <= 0) return 0
        val mult = multiplierFor(zone)
        if (mult.isNaN() || mult.isInfinite() || mult <= 0f) return 0
        val scaled = (baseDamage.toFloat() * mult).roundToInt()
        return scaled.coerceAtLeast(1)
    }

    fun isHeadshot(zone: HitboxZone): Boolean = zone == HitboxZone.HEAD
}
