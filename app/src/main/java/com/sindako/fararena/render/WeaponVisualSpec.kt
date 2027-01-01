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
    val fallbackColorB: Float = 1f,
    val leftGripOffsetX: Float = gripOffsetX,
    val leftGripOffsetY: Float = gripOffsetY,
    val leftGripOffsetZ: Float = gripOffsetZ,
    val impactOffsetX: Float = muzzleOffsetX,
    val impactOffsetY: Float = muzzleOffsetY,
    val impactOffsetZ: Float = muzzleOffsetZ,
    val thirdPersonOffsetX: Float = 0f,
    val thirdPersonOffsetY: Float = 0f,
    val thirdPersonOffsetZ: Float = 0f,
    val thirdPersonRotXDeg: Float = 0f,
    val thirdPersonRotYDeg: Float = 0f,
    val thirdPersonRotZDeg: Float = 0f,
    val thirdPersonGrip: Int = TP_GRIP_RIFLE,
    val thirdPersonForegripY: Float = 0f,
    val thirdPersonForegripZ: Float = -0.19f,
    val reloadPivotX: Float = 0f,
    val reloadPivotY: Float = 0f,
    val reloadPivotZ: Float = 0f,
    val reloadMeshId: String? = null,
    val slidePivotX: Float = 0f,
    val slidePivotY: Float = 0f,
    val slidePivotZ: Float = 0f,
    val slideMeshId: String? = null
) {
    val gripOffset: FloatArray = floatArrayOf(gripOffsetX, gripOffsetY, gripOffsetZ)
    val leftGripOffset: FloatArray = floatArrayOf(leftGripOffsetX, leftGripOffsetY, leftGripOffsetZ)
    val muzzleOffset: FloatArray = floatArrayOf(muzzleOffsetX, muzzleOffsetY, muzzleOffsetZ)
    val impactOffset: FloatArray = floatArrayOf(impactOffsetX, impactOffsetY, impactOffsetZ)
    val adsOffset: FloatArray = floatArrayOf(adsOffsetX, adsOffsetY, adsOffsetZ)
    val reloadPivotOffset: FloatArray = floatArrayOf(reloadPivotX, reloadPivotY, reloadPivotZ)
    val slidePivotOffset: FloatArray = floatArrayOf(slidePivotX, slidePivotY, slidePivotZ)

    companion object {
        const val TP_GRIP_RIFLE: Int = 0
        const val TP_GRIP_PISTOL: Int = 1
        const val TP_GRIP_MELEE: Int = 2
        const val TP_GRIP_FISTS: Int = 3
    }
}
