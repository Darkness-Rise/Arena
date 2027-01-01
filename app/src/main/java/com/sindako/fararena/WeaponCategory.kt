package com.sindako.fararena

/**
 * Categorías cerradas de armas de fuego disponibles para las casillas 1 (PRINCIPAL) y 2 (SECUNDARIA).
 */
enum class WeaponCategory(
    val displayName: String,
    val defaultMoveSpeedMult: Float = 1.0f,
    val defaultSprintSpeedMult: Float = 1.0f,
    val defaultAdsSpeedMult: Float = 1.0f
) {
    ASSAULT_RIFLE("Rifles de asalto", 0.95f, 0.95f, 0.91f),
    CARBINE("Carabinas", 0.98f, 0.98f, 0.94f),
    SMG("SMG", 1.02f, 1.02f, 0.98f),
    LMG("Ametralladoras ligeras", 0.84f, 0.82f, 0.72f),
    SHOTGUN("Escopetas", 0.96f, 0.96f, 0.92f),
    MARKSMAN("Tirador designado", 0.94f, 0.94f, 0.86f),
    SNIPER("Francotiradores", 0.85f, 0.84f, 0.76f),
    SPECIAL("Especiales", 1.00f, 1.00f, 1.00f);

    companion object {
        val ALL: Array<WeaponCategory> = arrayOf(
            ASSAULT_RIFLE,
            CARBINE,
            SMG,
            LMG,
            SHOTGUN,
            MARKSMAN,
            SNIPER,
            SPECIAL
        )
    }
}
