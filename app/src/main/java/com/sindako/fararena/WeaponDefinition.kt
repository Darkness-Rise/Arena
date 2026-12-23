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
    val colorB: Float
) {
    val isMelee: Boolean
        get() = kind.isMelee

    val isFirearm: Boolean
        get() = category != null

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
