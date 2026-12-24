package com.sindako.fararena.render

/**
 * Especificación visual inmutable para renderizar un arma en 1P ([WeaponViewRenderer])
 * y en tercera persona / rigs remotos ([PlayerRigRenderer]).
 *
 * Cero asignaciones durante `onDrawFrame`.
 */
class WeaponVisualSpec(
    val weaponId: String,
    val meshId: String,
    val scale: Float,
    val thirdPersonScale: Float,
    val gripOffsetX: Float,
    val gripOffsetY: Float,
    val gripOffsetZ: Float,
    val muzzleOffsetX: Float,
    val muzzleOffsetY: Float,
    val muzzleOffsetZ: Float,
    val adsOffsetX: Float,
    val adsOffsetY: Float,
    val adsOffsetZ: Float,
    val useVertexColors: Boolean,
    val hasVerticalForegrip: Boolean,
    val fallbackColorR: Float = 1f,
    val fallbackColorG: Float = 1f,
    val fallbackColorB: Float = 1f
) {
    val gripOffset: FloatArray = floatArrayOf(gripOffsetX, gripOffsetY, gripOffsetZ)
    val muzzleOffset: FloatArray = floatArrayOf(muzzleOffsetX, muzzleOffsetY, muzzleOffsetZ)
    val adsOffset: FloatArray = floatArrayOf(adsOffsetX, adsOffsetY, adsOffsetZ)
}
