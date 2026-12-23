package com.sindako.fararena

import kotlin.math.roundToInt

/**
 * Multiplicadores configurables de daño por zona anatómica y arma.
 *
 * - `HEAD`: daño crítico alto (estilo Blood Strike)
 * - `TORSO`: daño base (1.0x)
 * - `ARM_L` / `ARM_R`: daño reducido
 * - `LEG_L` / `LEG_R`: daño reducido
 */
object DamageConfig {

    @Volatile
    var headMultiplier: Float = DEFAULT_HEAD_MULT

    @Volatile
    var torsoMultiplier: Float = DEFAULT_TORSO_MULT

    @Volatile
    var armMultiplier: Float = DEFAULT_ARM_MULT

    @Volatile
    var legMultiplier: Float = DEFAULT_LEG_MULT

    const val DEFAULT_HEAD_MULT: Float = 2.00f
    const val DEFAULT_TORSO_MULT: Float = 1.00f
    const val DEFAULT_ARM_MULT: Float = 0.78f
    const val DEFAULT_LEG_MULT: Float = 0.72f

    // Límite superior para evitar daños alterados desde clientes no confiables
    const val MAX_SINGLE_HIT_DAMAGE: Int = 100
    const val MAX_ALLOWED_BASE_DAMAGE: Int = 45

    fun resetDefaults() {
        headMultiplier = DEFAULT_HEAD_MULT
        torsoMultiplier = DEFAULT_TORSO_MULT
        armMultiplier = DEFAULT_ARM_MULT
        legMultiplier = DEFAULT_LEG_MULT
    }

    fun multiplierFor(zone: HitboxZone): Float {
        return when (zone) {
            HitboxZone.HEAD -> headMultiplier
            HitboxZone.TORSO -> torsoMultiplier
            HitboxZone.ARM_L, HitboxZone.ARM_R -> armMultiplier
            HitboxZone.LEG_L, HitboxZone.LEG_R -> legMultiplier
            HitboxZone.NONE -> 0f
        }
    }

    fun computeDamage(baseDamage: Int, zone: HitboxZone): Int {
        if (!zone.isValidHit || baseDamage <= 0) return 0
        val clampedBase = baseDamage.coerceIn(1, MAX_ALLOWED_BASE_DAMAGE)
        val scaled = (clampedBase.toFloat() * multiplierFor(zone)).roundToInt()
        return scaled.coerceIn(1, MAX_SINGLE_HIT_DAMAGE)
    }

    fun isHeadshot(zone: HitboxZone): Boolean = zone == HitboxZone.HEAD
}
