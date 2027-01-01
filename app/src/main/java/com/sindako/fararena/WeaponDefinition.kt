package com.sindako.fararena

/**
 * Curva suave centralizada para proyectar `baseDamage` a la barra de UI `statDamage` (0..100).
 * Se ejecuta únicamente al inicializar definiciones/fichas, nunca dentro de `onDrawFrame`.
 *
 * - `<= 0` -> `0`
 * - `1..40` (SMG/AR): escala lineal legible (`14 -> 37`, `17 -> 42`, `23 -> 52`, `30 -> 64`, `40 -> 80`)
 * - `> 40` (LMG / escopetas / fusiles de precisión / francotiradores `120-140`): compresión raíz hasta `100`
 */
fun damageToStatDamage(baseDamage: Int): Int {
    if (baseDamage <= 0) return 0
    val raw = if (baseDamage <= 40) {
        14.0f + baseDamage * 1.65f
    } else {
        val excess = (baseDamage - 40).toDouble()
        80.0f + 20.0f * Math.sqrt(excess / 100.0).toFloat()
    }
    return Math.round(raw).coerceIn(0, 100)
}

/**
 * Definición inmutable de un arma perteneciente al catálogo cerrado [WeaponCatalog].
 */
data class WeaponDefinition(
    val id: String,
    val displayName: String,
    val kind: WeaponKind,
    val category: WeaponCategory?,
    val summary: String,
    val damage: Int,
    val cooldownSec: Float,
    val magSize: Int,
    val reloadSec: Float,
    val effectiveRange: Float,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float,
    val damageBase: Int = damage,
    val fireRateRpm: Int = 0,
    val statDamage: Int = damageToStatDamage(damageBase),
    val statFireRate: Int = 50,
    val statRange: Int = 50,
    val statAccuracy: Int = 50,
    val statControl: Int = 50,
    val statMobility: Int = 50,
    val adsFovDeg: Float = MovementController.ADS_FOV_DEG,
    val moveSpeedMult: Float = 1.0f,
    val sprintSpeedMult: Float = 1.0f,
    val adsSpeedMult: Float = 1.0f,
    val pelletCount: Int = 1,
    val projectileSpeedMps: Float = 0f,
    val projectileGravity: Float = 0f,
    val isAutomatic: Boolean = true,
    val burnDurationSec: Float = 0f,
    val burnTickIntervalSec: Float = PlayerState.INCENDIARY_TICK_SEC,
    val burnTickDamage: Int = 0
) {
    val isMelee: Boolean
        get() = kind.isMelee

    val isFirearm: Boolean
        get() = category != null

    fun magStatPercent(): Int {
        if (isMelee) return 100
        return ((magSize * 100) / 32).coerceIn(12, 100)
    }

    fun badgeLabel(): String {
        return category?.displayName ?: kind.label
    }

    fun statsLabel(): String {
        return if (isMelee) {
            "${kind.label} · Daño $damage · Alcance ${effectiveRange}m · Sin munición"
        } else if (kind == WeaponKind.PISTOL) {
            "PISTOL · Daño $damage · Cargador $magSize · Alcance ${effectiveRange.toInt()}m"
        } else {
            "${category?.displayName ?: kind.label} · Daño $damage · Cargador $magSize · Alcance ${effectiveRange.toInt()}m"
        }
    }
}
