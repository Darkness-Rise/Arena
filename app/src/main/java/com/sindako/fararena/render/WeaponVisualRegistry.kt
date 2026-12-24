package com.sindako.fararena.render

import com.sindako.fararena.WeaponCatalog
import com.sindako.fararena.WeaponDefinition

/**
 * Registro estático sin asignaciones que vincula cada arma de [WeaponCatalog]
 * con su mesh en [WeaponMeshBank] y sus puntos de anclaje (`gripOffset`, `muzzleOffset`, `adsOffset`, `scale`).
 */
object WeaponVisualRegistry {

    const val MESH_MP5K: String = "mp5k"
    const val MESH_M1887: String = "m1887"
    const val MESH_BENELLI: String = "benelli"
    const val MESH_M16: String = "m16"
    const val MESH_BERETTA: String = "beretta"
    const val MESH_DEFAULT_BOX: String = "default_box"

    private const val MP5K_FP_SCALE: Float = 0.88f
    private const val MP5K_TP_SCALE: Float = 0.86f
    private const val MP5K_SIGHT_Y: Float = 0.124f

    private const val M1887_FP_SCALE: Float = 0.94f
    private const val M1887_TP_SCALE: Float = 0.92f
    private const val M1887_SIGHT_Y: Float = 0.090f

    private const val BENELLI_FP_SCALE: Float = 0.90f
    private const val BENELLI_TP_SCALE: Float = 0.88f
    private const val BENELLI_SIGHT_Y: Float = 0.114f

    private const val M16_FP_SCALE: Float = 0.90f
    private const val M16_TP_SCALE: Float = 0.88f
    private const val M16_SIGHT_Y: Float = 0.132f

    private const val BERETTA_FP_SCALE: Float = 0.78f
    private const val BERETTA_TP_SCALE: Float = 0.76f
    private const val BERETTA_SIGHT_Y: Float = 0.087f

    val MP5K_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "mp5k",
        meshId = MESH_MP5K,
        scale = MP5K_FP_SCALE,
        thirdPersonScale = MP5K_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.072f,
        gripOffsetZ = -0.246f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.044f,
        muzzleOffsetZ = -0.522f,
        adsOffsetX = 0f,
        adsOffsetY = -MP5K_SIGHT_Y * MP5K_FP_SCALE,
        adsOffsetZ = -0.44f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val M1887_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "m1887",
        meshId = MESH_M1887,
        scale = M1887_FP_SCALE,
        thirdPersonScale = M1887_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.014f,
        gripOffsetZ = -0.240f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.064f,
        muzzleOffsetZ = -0.568f,
        adsOffsetX = 0f,
        adsOffsetY = -M1887_SIGHT_Y * M1887_FP_SCALE,
        adsOffsetZ = -0.45f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val BENELLI_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "benelli",
        meshId = MESH_BENELLI,
        scale = BENELLI_FP_SCALE,
        thirdPersonScale = BENELLI_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.014f,
        gripOffsetZ = -0.260f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.062f,
        muzzleOffsetZ = -0.596f,
        adsOffsetX = 0f,
        adsOffsetY = -BENELLI_SIGHT_Y * BENELLI_FP_SCALE,
        adsOffsetZ = -0.44f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val M16_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "m16",
        meshId = MESH_M16,
        scale = M16_FP_SCALE,
        thirdPersonScale = M16_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.008f,
        gripOffsetZ = -0.228f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.062f,
        muzzleOffsetZ = -0.618f,
        adsOffsetX = 0f,
        adsOffsetY = -M16_SIGHT_Y * M16_FP_SCALE,
        adsOffsetZ = -0.45f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val BERETTA_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "beretta",
        meshId = MESH_BERETTA,
        scale = BERETTA_FP_SCALE,
        thirdPersonScale = BERETTA_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.072f,
        gripOffsetZ = 0.056f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.056f,
        muzzleOffsetZ = -0.196f,
        adsOffsetX = 0f,
        adsOffsetY = -BERETTA_SIGHT_Y * BERETTA_FP_SCALE,
        adsOffsetZ = -0.40f,
        useVertexColors = true,
        hasVerticalForegrip = false,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    private val DEFAULT_FALLBACK_SPEC: WeaponVisualSpec = buildFallbackSpec(
        WeaponCatalog.defaultForSlot(com.sindako.fararena.WeaponSlot.PRIMARY)
    )

    private val SPECS_BY_CATALOG_INDEX: Array<WeaponVisualSpec> =
        Array(WeaponCatalog.ALL_WEAPONS.size) { index ->
            val def = WeaponCatalog.ALL_WEAPONS[index]
            when (def.id) {
                MESH_MP5K -> MP5K_SPEC
                MESH_M1887 -> M1887_SPEC
                MESH_BENELLI -> BENELLI_SPEC
                MESH_M16 -> M16_SPEC
                MESH_BERETTA -> BERETTA_SPEC
                else -> buildFallbackSpec(def)
            }
        }

    fun resolveForIndex(catalogIndex: Int): WeaponVisualSpec {
        return if (catalogIndex in SPECS_BY_CATALOG_INDEX.indices) {
            SPECS_BY_CATALOG_INDEX[catalogIndex]
        } else {
            DEFAULT_FALLBACK_SPEC
        }
    }

    fun resolveForId(weaponId: String?): WeaponVisualSpec {
        if (weaponId == MESH_MP5K) return MP5K_SPEC
        if (weaponId == MESH_M1887) return M1887_SPEC
        if (weaponId == MESH_BENELLI) return BENELLI_SPEC
        if (weaponId == MESH_M16) return M16_SPEC
        if (weaponId == MESH_BERETTA) return BERETTA_SPEC
        val idx = WeaponCatalog.indexOfId(weaponId)
        return resolveForIndex(idx)
    }

    private fun buildFallbackSpec(def: WeaponDefinition): WeaponVisualSpec {
        val fpScale = when {
            def.isMelee -> 0.78f
            def.kind == com.sindako.fararena.WeaponKind.PISTOL -> 0.74f
            else -> 1.0f
        }
        val tpScale = fpScale
        return WeaponVisualSpec(
            weaponId = def.id,
            meshId = MESH_DEFAULT_BOX,
            scale = fpScale,
            thirdPersonScale = tpScale,
            gripOffsetX = 0f,
            gripOffsetY = -0.04f,
            gripOffsetZ = -0.18f,
            muzzleOffsetX = 0f,
            muzzleOffsetY = 0.025f,
            muzzleOffsetZ = -0.46f,
            adsOffsetX = 0f,
            adsOffsetY = -0.082f,
            adsOffsetZ = -0.42f,
            useVertexColors = false,
            hasVerticalForegrip = false,
            fallbackColorR = def.colorR,
            fallbackColorG = def.colorG,
            fallbackColorB = def.colorB
        )
    }
}
