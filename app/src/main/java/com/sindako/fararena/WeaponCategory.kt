package com.sindako.fararena

/**
 * Categorías cerradas de armas de fuego disponibles para las casillas 1 (PRINCIPAL) y 2 (SECUNDARIA).
 */
enum class WeaponCategory(
    val displayName: String
) {
    ASSAULT_RIFLE("Rifles de asalto"),
    SMG("SMG"),
    SHOTGUN("Escopetas"),
    SNIPER("Francotiradores");

    companion object {
        val ALL: Array<WeaponCategory> = arrayOf(
            ASSAULT_RIFLE,
            SMG,
            SHOTGUN,
            SNIPER
        )
    }
}
