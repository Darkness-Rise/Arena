package com.sindako.fararena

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
    val statDamage: Int = 50,
    val statFireRate: Int = 50,
    val statRange: Int = 50,
    val statAccuracy: Int = 50,
    val statControl: Int = 50,
    val statMobility: Int = 50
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
