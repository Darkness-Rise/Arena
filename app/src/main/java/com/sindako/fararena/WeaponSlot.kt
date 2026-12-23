package com.sindako.fararena

/**
 * Casillas fijas del loadout completo de 3 espacios en FAR: Arena FPS.
 */
enum class WeaponSlot(
    val slotIndex: Int,
    val title: String,
    val shortTag: String
) {
    PRIMARY(0, "1. Arma principal", "1·P"),
    SECONDARY(1, "2. Arma secundaria", "2·S"),
    MELEE_OR_PISTOL(2, "3. Cuerpo a cuerpo / Pistola", "3·C");

    companion object {
        fun fromIndex(index: Int): WeaponSlot {
            return when (index) {
                1 -> SECONDARY
                2 -> MELEE_OR_PISTOL
                else -> PRIMARY
            }
        }
    }
}
