package com.sindako.fararena.render

import com.sindako.fararena.WeaponCatalog
import com.sindako.fararena.WeaponDefinition

/**
 * Registro estático sin asignaciones que vincula cada arma de [WeaponCatalog]
 * con su mesh en [WeaponMeshBank] y sus puntos de anclaje (`gripOffset`, `muzzleOffset`, `adsOffset`, `scale`).
 */
object WeaponVisualRegistry {

    const val MESH_MP5K: String = "mp5k"
    const val MESH_DEFAULT_BOX: String = "default_box"

    private const val MP5K_FP_SCALE: Float = 0.88f
    private const val MP5K_TP_SCALE: Float = 0.86f
    private const val MP5K_SIGHT_Y: Float = 0.124f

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

    private val DEFAULT_FALLBACK_SPEC: WeaponVisualSpec = buildFallbackSpec(
        WeaponCatalog.defaultForSlot(com.sindako.fararena.WeaponSlot.PRIMARY)
    )

    private val SPECS_BY_CATALOG_INDEX: Array<WeaponVisualSpec> =
        Array(WeaponCatalog.ALL_WEAPONS.size) { index ->
            val def = WeaponCatalog.ALL_WEAPONS[index]
            if (def.id == MESH_MP5K) MP5K_SPEC else buildFallbackSpec(def)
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
