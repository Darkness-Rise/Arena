package com.sindako.fararena

/**
 * Clasificación funcional del arma dentro del loadout.
 * En la casilla 3 ([WeaponSlot.MELEE_OR_PISTOL]) distingue explícitamente `PISTOL` y `MELEE`.
 */
enum class WeaponKind(
    val label: String,
    val isMelee: Boolean
) {
    FIREARM("Arma de fuego", false),
    PISTOL("PISTOL", false),
    MELEE("MELEE", true)
}
