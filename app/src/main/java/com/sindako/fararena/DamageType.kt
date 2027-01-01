package com.sindako.fararena

/**
 * Tipos de daño compactos (código de 1 byte en red LAN, cero asignaciones en runtime).
 */
enum class DamageType(val code: Int) {
    BULLET(0),
    MELEE(1),
    BURN(2),
    EXPLOSIVE(3),
    FALL(4),
    GENERIC(5);

    companion object {
        const val MIN_CODE: Int = 0
        const val MAX_CODE: Int = 5

        fun fromCode(code: Int): DamageType? {
            return when (code) {
                0 -> BULLET
                1 -> MELEE
                2 -> BURN
                3 -> EXPLOSIVE
                4 -> FALL
                5 -> GENERIC
                else -> null
            }
        }

        fun resolveForWeapon(weaponIndex: Int, isMeleeFlag: Boolean): DamageType {
            if (isMeleeFlag) return MELEE
            val weapons = WeaponCatalog.ALL_WEAPONS
            if (weaponIndex in weapons.indices && weapons[weaponIndex].isMelee) {
                return MELEE
            }
            return BULLET
        }
    }
}
