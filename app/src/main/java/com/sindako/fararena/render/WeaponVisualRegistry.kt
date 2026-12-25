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
    const val MESH_AK47: String = "ak47"
    const val MESH_KARAMBIT: String = "karambit"
    const val MESH_M24: String = "m24"
    const val MESH_AWP: String = "awp"
    const val MESH_MILITARY_KNIFE: String = "military_knife"
    const val MESH_UZI: String = "uzi"
    const val MESH_FISTS: String = "fists"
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

    private const val AK47_FP_SCALE: Float = 0.90f
    private const val AK47_TP_SCALE: Float = 0.88f
    private const val AK47_SIGHT_Y: Float = 0.114f

    private const val KARAMBIT_FP_SCALE: Float = 0.78f
    private const val KARAMBIT_TP_SCALE: Float = 0.76f

    private const val M24_FP_SCALE: Float = 0.94f
    private const val M24_TP_SCALE: Float = 0.90f
    private const val M24_SIGHT_Y: Float = 0.114f

    private const val AWP_FP_SCALE: Float = 0.96f
    private const val AWP_TP_SCALE: Float = 0.92f
    private const val AWP_SIGHT_Y: Float = 0.122f

    private const val MILITARY_KNIFE_FP_SCALE: Float = 0.80f
    private const val MILITARY_KNIFE_TP_SCALE: Float = 0.78f

    private const val UZI_FP_SCALE: Float = 0.84f
    private const val UZI_TP_SCALE: Float = 0.82f
    private const val UZI_SIGHT_Y: Float = 0.108f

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

    val AK47_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "ak47",
        meshId = MESH_AK47,
        scale = AK47_FP_SCALE,
        thirdPersonScale = AK47_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.008f,
        gripOffsetZ = -0.210f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.050f,
        muzzleOffsetZ = -0.608f,
        adsOffsetX = 0f,
        adsOffsetY = -AK47_SIGHT_Y * AK47_FP_SCALE,
        adsOffsetZ = -0.45f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val KARAMBIT_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "karambit",
        meshId = MESH_KARAMBIT,
        scale = KARAMBIT_FP_SCALE,
        thirdPersonScale = KARAMBIT_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.022f,
        gripOffsetZ = 0.056f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = -0.025f,
        muzzleOffsetZ = -0.224f,
        adsOffsetX = -0.095f,
        adsOffsetY = -0.026f,
        adsOffsetZ = -0.34f,
        useVertexColors = true,
        hasVerticalForegrip = false,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val M24_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "m24",
        meshId = MESH_M24,
        scale = M24_FP_SCALE,
        thirdPersonScale = M24_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.002f,
        gripOffsetZ = -0.220f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.058f,
        muzzleOffsetZ = -0.666f,
        adsOffsetX = 0f,
        adsOffsetY = -M24_SIGHT_Y * M24_FP_SCALE,
        adsOffsetZ = -0.42f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val AWP_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "awp",
        meshId = MESH_AWP,
        scale = AWP_FP_SCALE,
        thirdPersonScale = AWP_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.002f,
        gripOffsetZ = -0.230f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.060f,
        muzzleOffsetZ = -0.724f,
        adsOffsetX = 0f,
        adsOffsetY = -AWP_SIGHT_Y * AWP_FP_SCALE,
        adsOffsetZ = -0.42f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val MILITARY_KNIFE_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "military_knife",
        meshId = MESH_MILITARY_KNIFE,
        scale = MILITARY_KNIFE_FP_SCALE,
        thirdPersonScale = MILITARY_KNIFE_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.022f,
        gripOffsetZ = 0.045f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.026f,
        muzzleOffsetZ = -0.272f,
        adsOffsetX = -0.088f,
        adsOffsetY = -0.024f,
        adsOffsetZ = -0.35f,
        useVertexColors = true,
        hasVerticalForegrip = false,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val UZI_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "uzi",
        meshId = MESH_UZI,
        scale = UZI_FP_SCALE,
        thirdPersonScale = UZI_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.068f,
        gripOffsetZ = -0.026f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.052f,
        muzzleOffsetZ = -0.294f,
        adsOffsetX = 0f,
        adsOffsetY = -UZI_SIGHT_Y * UZI_FP_SCALE,
        adsOffsetZ = -0.41f,
        useVertexColors = true,
        hasVerticalForegrip = false,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f
    )

    val FISTS_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "fists",
        meshId = MESH_FISTS,
        scale = 1.0f,
        thirdPersonScale = 1.0f,
        gripOffsetX = 0.185f,
        gripOffsetY = -0.008f,
        gripOffsetZ = 0.012f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.014f,
        muzzleOffsetZ = -0.056f,
        adsOffsetX = 0f,
        adsOffsetY = -0.145f,
        adsOffsetZ = -0.330f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        leftGripOffsetX = -0.172f,
        leftGripOffsetY = 0.006f,
        leftGripOffsetZ = -0.028f,
        impactOffsetX = 0f,
        impactOffsetY = 0.014f,
        impactOffsetZ = -0.056f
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
                MESH_AK47 -> AK47_SPEC
                MESH_KARAMBIT -> KARAMBIT_SPEC
                MESH_M24 -> M24_SPEC
                MESH_AWP -> AWP_SPEC
                MESH_MILITARY_KNIFE -> MILITARY_KNIFE_SPEC
                MESH_UZI -> UZI_SPEC
                MESH_FISTS -> FISTS_SPEC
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
        if (weaponId == MESH_AK47) return AK47_SPEC
        if (weaponId == MESH_KARAMBIT) return KARAMBIT_SPEC
        if (weaponId == MESH_M24) return M24_SPEC
        if (weaponId == MESH_AWP) return AWP_SPEC
        if (weaponId == MESH_MILITARY_KNIFE) return MILITARY_KNIFE_SPEC
        if (weaponId == MESH_UZI) return UZI_SPEC
        if (weaponId == MESH_FISTS) return FISTS_SPEC
        val idx = WeaponCatalog.indexOfId(weaponId)
        return resolveForIndex(idx)
    }

    fun isFirearmMesh(meshId: String): Boolean {
        return meshId != MESH_FISTS &&
            meshId != MESH_KARAMBIT &&
            meshId != MESH_MILITARY_KNIFE
    }

    fun isShotgunMesh(meshId: String): Boolean {
        return meshId == MESH_M1887 || meshId == MESH_BENELLI
    }

    fun isHighPresenceTracerMesh(meshId: String): Boolean {
        return meshId == MESH_M24 ||
            meshId == MESH_AWP ||
            meshId == MESH_M16 ||
            meshId == MESH_AK47
    }

    /**
     * Escribe el puerto de eyección lateral `(x, y, z)` en coordenadas locales del arma (cero allocs).
     */
    fun writeEjectOffset(meshId: String, outOffset: FloatArray) {
        when (meshId) {
            MESH_MP5K -> {
                outOffset[0] = 0.032f; outOffset[1] = 0.056f; outOffset[2] = -0.055f
            }
            MESH_M1887 -> {
                outOffset[0] = 0.026f; outOffset[1] = 0.056f; outOffset[2] = -0.025f
            }
            MESH_BENELLI -> {
                outOffset[0] = 0.030f; outOffset[1] = 0.058f; outOffset[2] = -0.040f
            }
            MESH_M16 -> {
                outOffset[0] = 0.032f; outOffset[1] = 0.058f; outOffset[2] = -0.045f
            }
            MESH_BERETTA -> {
                outOffset[0] = 0.024f; outOffset[1] = 0.058f; outOffset[2] = -0.020f
            }
            MESH_AK47 -> {
                outOffset[0] = 0.032f; outOffset[1] = 0.058f; outOffset[2] = -0.035f
            }
            MESH_M24 -> {
                outOffset[0] = 0.028f; outOffset[1] = 0.058f; outOffset[2] = -0.040f
            }
            MESH_AWP -> {
                outOffset[0] = 0.030f; outOffset[1] = 0.060f; outOffset[2] = -0.045f
            }
            MESH_UZI -> {
                outOffset[0] = 0.028f; outOffset[1] = 0.054f; outOffset[2] = -0.035f
            }
            else -> {
                outOffset[0] = 0.028f; outOffset[1] = 0.052f; outOffset[2] = -0.035f
            }
        }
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
