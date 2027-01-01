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
    const val MESH_CROSSBOW: String = "crossbow"
    const val MESH_ARROW_BOLT: String = "arrow_bolt"
    const val MESH_AA12: String = "aa12_incendiary"
    const val MESH_AA12_DRUM: String = "aa12_incendiary_drum"
    const val MESH_SCORPION_EVO3: String = "scorpion_evo3"
    const val MESH_SCORPION_EVO3_MAG: String = "scorpion_evo3_mag"
    const val MESH_KAR98K: String = "kar98k"
    const val MESH_KAR98K_BOLT: String = "kar98k_bolt"
    const val MESH_CETME_AMELI: String = "cetme_ameli"
    const val MESH_CETME_AMELI_BOX: String = "cetme_ameli_box"
    const val MESH_GLOCK19: String = "glock19"
    const val MESH_GLOCK19_SLIDE: String = "glock19_slide"
    const val MESH_GLOCK19_MAG: String = "glock19_mag"
    const val MESH_FISTS: String = "fists"
    const val MESH_DEFAULT_BOX: String = "default_box"

    // Mapeo UV 64x64 estático (u0, v0, u1, v1 normalizados sobre textura 64x64, cero allocs)
    const val AA12_UV_TEX_SIZE: Float = 64.0f
    val AA12_UV_64_BODY: FloatArray = floatArrayOf(0f / 64f, 0f / 64f, 28f / 64f, 16f / 64f)
    val AA12_UV_64_BUTTPAD: FloatArray = floatArrayOf(28f / 64f, 0f / 64f, 36f / 64f, 14f / 64f)
    val AA12_UV_64_MARK_AA12: FloatArray = floatArrayOf(36f / 64f, 0f / 64f, 54f / 64f, 8f / 64f)
    val AA12_UV_64_HANDGUARD: FloatArray = floatArrayOf(0f / 64f, 16f / 64f, 22f / 64f, 30f / 64f)
    val AA12_UV_64_BARREL_SILVER: FloatArray = floatArrayOf(22f / 64f, 16f / 64f, 40f / 64f, 24f / 64f)
    val AA12_UV_64_BOLT_SILVER: FloatArray = floatArrayOf(40f / 64f, 16f / 64f, 52f / 64f, 24f / 64f)
    val AA12_UV_64_TRIGGER_GUARD: FloatArray = floatArrayOf(52f / 64f, 16f / 64f, 64f / 64f, 26f / 64f)
    val AA12_UV_64_SIGHTS: FloatArray = floatArrayOf(22f / 64f, 24f / 64f, 38f / 64f, 32f / 64f)
    val AA12_UV_64_DRUM_SHELL: FloatArray = floatArrayOf(0f / 64f, 32f / 64f, 28f / 64f, 60f / 64f)
    val AA12_UV_64_DRUM_CARTRIDGES: FloatArray = floatArrayOf(28f / 64f, 32f / 64f, 52f / 64f, 48f / 64f)

    // Mapeo UV 64x64 estático para CZ Scorpion EVO 3 (u0, v0, u1, v1 normalizados sobre textura 64x64, cero allocs)
    const val SCORPION_UV_TEX_SIZE: Float = 64.0f
    val SCORPION_UV_64_BODY: FloatArray = floatArrayOf(0f / 64f, 0f / 64f, 28f / 64f, 14f / 64f)
    val SCORPION_UV_64_RAIL_TOP: FloatArray = floatArrayOf(28f / 64f, 0f / 64f, 52f / 64f, 6f / 64f)
    val SCORPION_UV_64_EJECTION_PORT: FloatArray = floatArrayOf(52f / 64f, 0f / 64f, 64f / 64f, 8f / 64f)
    val SCORPION_UV_64_HANDGUARD: FloatArray = floatArrayOf(0f / 64f, 14f / 64f, 24f / 64f, 28f / 64f)
    val SCORPION_UV_64_MUZZLE: FloatArray = floatArrayOf(24f / 64f, 14f / 64f, 40f / 64f, 22f / 64f)
    val SCORPION_UV_64_STOCK: FloatArray = floatArrayOf(0f / 64f, 28f / 64f, 28f / 64f, 42f / 64f)
    val SCORPION_UV_64_BUTTPAD: FloatArray = floatArrayOf(28f / 64f, 28f / 64f, 38f / 64f, 42f / 64f)
    val SCORPION_UV_64_GRIP: FloatArray = floatArrayOf(40f / 64f, 14f / 64f, 54f / 64f, 30f / 64f)
    val SCORPION_UV_64_MAG_TRANSLUCENT: FloatArray = floatArrayOf(0f / 64f, 42f / 64f, 18f / 64f, 64f / 64f)
    val SCORPION_UV_64_MAG_ROUNDS_AMBER: FloatArray = floatArrayOf(18f / 64f, 42f / 64f, 34f / 64f, 60f / 64f)
    val SCORPION_UV_64_SIGHTS: FloatArray = floatArrayOf(38f / 64f, 30f / 64f, 56f / 64f, 40f / 64f)

    // Mapeo UV 64x64 estático para Kar98k (u0, v0, u1, v1 normalizados sobre textura 64x64, cero allocs)
    const val KAR98K_UV_TEX_SIZE: Float = 64.0f
    val KAR98K_UV_64_WOOD_STOCK: FloatArray = floatArrayOf(0f / 64f, 0f / 64f, 32f / 64f, 16f / 64f)
    val KAR98K_UV_64_WOOD_HANDGUARD: FloatArray = floatArrayOf(32f / 64f, 0f / 64f, 56f / 64f, 10f / 64f)
    val KAR98K_UV_64_EJECTION_PORT: FloatArray = floatArrayOf(56f / 64f, 0f / 64f, 64f / 64f, 10f / 64f)
    val KAR98K_UV_64_STEEL_RECEIVER: FloatArray = floatArrayOf(0f / 64f, 16f / 64f, 22f / 64f, 26f / 64f)
    val KAR98K_UV_64_BOLT_STEEL: FloatArray = floatArrayOf(22f / 64f, 16f / 64f, 38f / 64f, 24f / 64f)
    val KAR98K_UV_64_BARREL: FloatArray = floatArrayOf(38f / 64f, 16f / 64f, 64f / 64f, 24f / 64f)
    val KAR98K_UV_64_BANDS_HARDWARE: FloatArray = floatArrayOf(0f / 64f, 26f / 64f, 20f / 64f, 34f / 64f)
    val KAR98K_UV_64_FLOORPLATE: FloatArray = floatArrayOf(20f / 64f, 26f / 64f, 38f / 64f, 34f / 64f)
    val KAR98K_UV_64_BUTTPAD: FloatArray = floatArrayOf(38f / 64f, 26f / 64f, 50f / 64f, 40f / 64f)
    val KAR98K_UV_64_SLING_RINGS: FloatArray = floatArrayOf(50f / 64f, 26f / 64f, 62f / 64f, 36f / 64f)
    val KAR98K_UV_64_SIGHTS: FloatArray = floatArrayOf(0f / 64f, 34f / 64f, 22f / 64f, 44f / 64f)
    val KAR98K_UV_64_CLEANING_ROD: FloatArray = floatArrayOf(22f / 64f, 34f / 64f, 38f / 64f, 40f / 64f)

    // Mapeo UV 64x64 estático para CETME Ameli (u0, v0, u1, v1 normalizados sobre textura 64x64, cero allocs)
    const val CETME_AMELI_UV_TEX_SIZE: Float = 64.0f
    val CETME_AMELI_UV_64_RECEIVER: FloatArray = floatArrayOf(0f / 64f, 0f / 64f, 26f / 64f, 16f / 64f)
    val CETME_AMELI_UV_64_SHROUD: FloatArray = floatArrayOf(26f / 64f, 0f / 64f, 56f / 64f, 12f / 64f)
    val CETME_AMELI_UV_64_MUZZLE: FloatArray = floatArrayOf(56f / 64f, 0f / 64f, 64f / 64f, 10f / 64f)
    val CETME_AMELI_UV_64_STOCK: FloatArray = floatArrayOf(0f / 64f, 16f / 64f, 26f / 64f, 30f / 64f)
    val CETME_AMELI_UV_64_BUTTPAD: FloatArray = floatArrayOf(26f / 64f, 12f / 64f, 36f / 64f, 26f / 64f)
    val CETME_AMELI_UV_64_CARRY_HANDLE: FloatArray = floatArrayOf(36f / 64f, 12f / 64f, 64f / 64f, 22f / 64f)
    val CETME_AMELI_UV_64_GRIP: FloatArray = floatArrayOf(0f / 64f, 30f / 64f, 14f / 64f, 46f / 64f)
    val CETME_AMELI_UV_64_AMMO_BOX: FloatArray = floatArrayOf(14f / 64f, 30f / 64f, 36f / 64f, 54f / 64f)
    val CETME_AMELI_UV_64_BELT_LINKS: FloatArray = floatArrayOf(36f / 64f, 22f / 64f, 52f / 64f, 34f / 64f)
    val CETME_AMELI_UV_64_ROUNDS_BRASS: FloatArray = floatArrayOf(52f / 64f, 22f / 64f, 64f / 64f, 36f / 64f)
    val CETME_AMELI_UV_64_SIGHTS: FloatArray = floatArrayOf(36f / 64f, 34f / 64f, 52f / 64f, 44f / 64f)

    // Mapeo UV 64x64 estático para Glock 19 Gen 5 (u0, v0, u1, v1 normalizados sobre textura 64x64, cero allocs)
    const val GLOCK19_UV_TEX_SIZE: Float = 64.0f
    val GLOCK19_UV_64_SLIDE: FloatArray = floatArrayOf(0f / 64f, 0f / 64f, 32f / 64f, 14f / 64f)
    val GLOCK19_UV_64_SERRATIONS: FloatArray = floatArrayOf(32f / 64f, 0f / 64f, 48f / 64f, 12f / 64f)
    val GLOCK19_UV_64_EJECTION_PORT: FloatArray = floatArrayOf(48f / 64f, 0f / 64f, 64f / 64f, 10f / 64f)
    val GLOCK19_UV_64_FRAME: FloatArray = floatArrayOf(0f / 64f, 14f / 64f, 30f / 64f, 26f / 64f)
    val GLOCK19_UV_64_GRIP_TEXTURE: FloatArray = floatArrayOf(30f / 64f, 14f / 64f, 48f / 64f, 30f / 64f)
    val GLOCK19_UV_64_TRIGGER_GUARD: FloatArray = floatArrayOf(48f / 64f, 14f / 64f, 62f / 64f, 24f / 64f)
    val GLOCK19_UV_64_CONTROLS_METAL: FloatArray = floatArrayOf(0f / 64f, 26f / 64f, 18f / 64f, 36f / 64f)
    val GLOCK19_UV_64_BARREL: FloatArray = floatArrayOf(18f / 64f, 26f / 64f, 30f / 64f, 36f / 64f)
    val GLOCK19_UV_64_MAG_EXTENDED: FloatArray = floatArrayOf(0f / 64f, 36f / 64f, 18f / 64f, 64f / 64f)
    val GLOCK19_UV_64_MAG_BASEPAD: FloatArray = floatArrayOf(18f / 64f, 36f / 64f, 34f / 64f, 48f / 64f)
    val GLOCK19_UV_64_SIGHTS: FloatArray = floatArrayOf(34f / 64f, 36f / 64f, 52f / 64f, 46f / 64f)

    private const val MP5K_FP_SCALE: Float = 0.88f
    private const val MP5K_TP_SCALE: Float = 0.84f
    private const val MP5K_SIGHT_Y: Float = 0.124f

    private const val M1887_FP_SCALE: Float = 0.94f
    private const val M1887_TP_SCALE: Float = 0.84f
    private const val M1887_SIGHT_Y: Float = 0.090f

    private const val BENELLI_FP_SCALE: Float = 0.90f
    private const val BENELLI_TP_SCALE: Float = 0.84f
    private const val BENELLI_SIGHT_Y: Float = 0.114f

    private const val M16_FP_SCALE: Float = 0.90f
    private const val M16_TP_SCALE: Float = 0.84f
    private const val M16_SIGHT_Y: Float = 0.132f

    private const val BERETTA_FP_SCALE: Float = 0.78f
    private const val BERETTA_TP_SCALE: Float = 0.88f
    private const val BERETTA_SIGHT_Y: Float = 0.087f

    private const val AK47_FP_SCALE: Float = 0.90f
    private const val AK47_TP_SCALE: Float = 0.84f
    private const val AK47_SIGHT_Y: Float = 0.114f

    private const val KARAMBIT_FP_SCALE: Float = 0.78f
    private const val KARAMBIT_TP_SCALE: Float = 0.96f

    private const val M24_FP_SCALE: Float = 0.94f
    private const val M24_TP_SCALE: Float = 0.84f
    private const val M24_SIGHT_Y: Float = 0.114f

    private const val AWP_FP_SCALE: Float = 0.96f
    private const val AWP_TP_SCALE: Float = 0.82f
    private const val AWP_SIGHT_Y: Float = 0.122f

    private const val MILITARY_KNIFE_FP_SCALE: Float = 0.80f
    private const val MILITARY_KNIFE_TP_SCALE: Float = 0.96f

    private const val UZI_FP_SCALE: Float = 0.84f
    private const val UZI_TP_SCALE: Float = 0.82f
    private const val UZI_SIGHT_Y: Float = 0.108f

    private const val CROSSBOW_FP_SCALE: Float = 0.90f
    private const val CROSSBOW_TP_SCALE: Float = 0.84f
    private const val CROSSBOW_SIGHT_Y: Float = 0.112f

    private const val AA12_FP_SCALE: Float = 0.90f
    private const val AA12_TP_SCALE: Float = 0.84f
    private const val AA12_SIGHT_Y: Float = 0.122f

    private const val SCORPION_EVO3_FP_SCALE: Float = 0.88f
    private const val SCORPION_EVO3_TP_SCALE: Float = 0.84f
    private const val SCORPION_EVO3_SIGHT_Y: Float = 0.132f

    private const val KAR98K_FP_SCALE: Float = 0.92f
    private const val KAR98K_TP_SCALE: Float = 0.84f
    private const val KAR98K_SIGHT_Y: Float = 0.106f

    private const val CETME_AMELI_FP_SCALE: Float = 0.90f
    private const val CETME_AMELI_TP_SCALE: Float = 0.84f
    private const val CETME_AMELI_SIGHT_Y: Float = 0.132f

    private const val GLOCK19_FP_SCALE: Float = 0.78f
    private const val GLOCK19_TP_SCALE: Float = 0.88f
    private const val GLOCK19_SIGHT_Y: Float = 0.086f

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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.035f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.027f,
        thirdPersonForegripZ = -0.193f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.008f,
        thirdPersonOffsetZ = -0.038f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.013f,
        thirdPersonForegripZ = -0.202f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.025f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.025f,
        thirdPersonForegripZ = -0.210f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.034f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.040f,
        thirdPersonForegripZ = -0.202f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.040f,
        thirdPersonOffsetZ = -0.049f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_PISTOL,
        thirdPersonForegripY = -0.020f,
        thirdPersonForegripZ = -0.015f
    )

    val GLOCK19_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "glock19",
        meshId = MESH_GLOCK19,
        scale = GLOCK19_FP_SCALE,
        thirdPersonScale = GLOCK19_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.070f,
        gripOffsetZ = 0.056f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.056f,
        muzzleOffsetZ = -0.172f,
        adsOffsetX = 0f,
        adsOffsetY = -GLOCK19_SIGHT_Y * GLOCK19_FP_SCALE,
        adsOffsetZ = -0.40f,
        useVertexColors = true,
        hasVerticalForegrip = false,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.040f,
        thirdPersonOffsetZ = -0.049f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_PISTOL,
        thirdPersonForegripY = -0.020f,
        thirdPersonForegripZ = -0.015f,
        reloadPivotX = 0f,
        reloadPivotY = -0.105f,
        reloadPivotZ = 0.073f,
        reloadMeshId = MESH_GLOCK19_MAG,
        slidePivotX = 0f,
        slidePivotY = 0.056f,
        slidePivotZ = -0.028f,
        slideMeshId = MESH_GLOCK19_SLIDE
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.034f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.040f,
        thirdPersonForegripZ = -0.193f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = -0.012f,
        thirdPersonOffsetZ = -0.019f,
        thirdPersonRotZDeg = -8f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_MELEE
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.034f,
        thirdPersonForegripZ = -0.197f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.031f,
        thirdPersonOffsetZ = -0.045f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.033f,
        thirdPersonForegripZ = -0.197f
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = -0.021f,
        thirdPersonOffsetZ = -0.043f,
        thirdPersonRotZDeg = -6f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_MELEE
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
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.033f,
        thirdPersonOffsetZ = 0.021f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.025f,
        thirdPersonForegripZ = -0.075f
    )

    val CROSSBOW_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "crossbow",
        meshId = MESH_CROSSBOW,
        scale = CROSSBOW_FP_SCALE,
        thirdPersonScale = CROSSBOW_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.004f,
        gripOffsetZ = -0.228f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.056f,
        muzzleOffsetZ = -0.490f,
        adsOffsetX = 0f,
        adsOffsetY = -CROSSBOW_SIGHT_Y * CROSSBOW_FP_SCALE,
        adsOffsetZ = -0.39f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.035f,
        thirdPersonForegripZ = -0.200f
    )

    val AA12_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "aa12_incendiary",
        meshId = MESH_AA12,
        scale = AA12_FP_SCALE,
        thirdPersonScale = AA12_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.002f,
        gripOffsetZ = -0.228f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.058f,
        muzzleOffsetZ = -0.585f,
        adsOffsetX = 0f,
        adsOffsetY = -AA12_SIGHT_Y * AA12_FP_SCALE,
        adsOffsetZ = -0.44f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.030f,
        thirdPersonForegripZ = -0.200f,
        reloadPivotX = 0f,
        reloadPivotY = -0.008f,
        reloadPivotZ = -0.086f,
        reloadMeshId = MESH_AA12_DRUM
    )

    val SCORPION_EVO3_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "scorpion_evo3",
        meshId = MESH_SCORPION_EVO3,
        scale = SCORPION_EVO3_FP_SCALE,
        thirdPersonScale = SCORPION_EVO3_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = -0.022f,
        gripOffsetZ = -0.244f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.052f,
        muzzleOffsetZ = -0.506f,
        adsOffsetX = 0f,
        adsOffsetY = -SCORPION_EVO3_SIGHT_Y * SCORPION_EVO3_FP_SCALE,
        adsOffsetZ = -0.44f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.028f,
        thirdPersonForegripZ = -0.195f,
        reloadPivotX = 0f,
        reloadPivotY = -0.016f,
        reloadPivotZ = -0.068f,
        reloadMeshId = MESH_SCORPION_EVO3_MAG
    )

    val KAR98K_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "kar98k",
        meshId = MESH_KAR98K,
        scale = KAR98K_FP_SCALE,
        thirdPersonScale = KAR98K_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.004f,
        gripOffsetZ = -0.228f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.056f,
        muzzleOffsetZ = -0.682f,
        adsOffsetX = 0f,
        adsOffsetY = -KAR98K_SIGHT_Y * KAR98K_FP_SCALE,
        adsOffsetZ = -0.40f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.046f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.034f,
        thirdPersonForegripZ = -0.200f,
        reloadPivotX = 0f,
        reloadPivotY = 0.056f,
        reloadPivotZ = 0.016f,
        reloadMeshId = MESH_KAR98K_BOLT
    )

    val CETME_AMELI_SPEC: WeaponVisualSpec = WeaponVisualSpec(
        weaponId = "cetme_ameli",
        meshId = MESH_CETME_AMELI,
        scale = CETME_AMELI_FP_SCALE,
        thirdPersonScale = CETME_AMELI_TP_SCALE,
        gripOffsetX = 0f,
        gripOffsetY = 0.002f,
        gripOffsetZ = -0.236f,
        muzzleOffsetX = 0f,
        muzzleOffsetY = 0.056f,
        muzzleOffsetZ = -0.628f,
        adsOffsetX = 0f,
        adsOffsetY = -CETME_AMELI_SIGHT_Y * CETME_AMELI_FP_SCALE,
        adsOffsetZ = -0.44f,
        useVertexColors = true,
        hasVerticalForegrip = true,
        fallbackColorR = 1f,
        fallbackColorG = 1f,
        fallbackColorB = 1f,
        thirdPersonOffsetX = 0f,
        thirdPersonOffsetY = 0.032f,
        thirdPersonOffsetZ = -0.048f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_RIFLE,
        thirdPersonForegripY = 0.032f,
        thirdPersonForegripZ = -0.202f,
        reloadPivotX = -0.034f,
        reloadPivotY = -0.024f,
        reloadPivotZ = -0.072f,
        reloadMeshId = MESH_CETME_AMELI_BOX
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
        impactOffsetZ = -0.056f,
        thirdPersonGrip = WeaponVisualSpec.TP_GRIP_FISTS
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
                MESH_GLOCK19 -> GLOCK19_SPEC
                MESH_AK47 -> AK47_SPEC
                MESH_KARAMBIT -> KARAMBIT_SPEC
                MESH_M24 -> M24_SPEC
                MESH_AWP -> AWP_SPEC
                MESH_MILITARY_KNIFE -> MILITARY_KNIFE_SPEC
                MESH_UZI -> UZI_SPEC
                MESH_CROSSBOW -> CROSSBOW_SPEC
                MESH_AA12 -> AA12_SPEC
                MESH_SCORPION_EVO3 -> SCORPION_EVO3_SPEC
                MESH_KAR98K -> KAR98K_SPEC
                MESH_CETME_AMELI -> CETME_AMELI_SPEC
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
        if (weaponId == MESH_GLOCK19) return GLOCK19_SPEC
        if (weaponId == MESH_AK47) return AK47_SPEC
        if (weaponId == MESH_KARAMBIT) return KARAMBIT_SPEC
        if (weaponId == MESH_M24) return M24_SPEC
        if (weaponId == MESH_AWP) return AWP_SPEC
        if (weaponId == MESH_MILITARY_KNIFE) return MILITARY_KNIFE_SPEC
        if (weaponId == MESH_UZI) return UZI_SPEC
        if (weaponId == MESH_CROSSBOW) return CROSSBOW_SPEC
        if (weaponId == MESH_AA12) return AA12_SPEC
        if (weaponId == MESH_SCORPION_EVO3) return SCORPION_EVO3_SPEC
        if (weaponId == MESH_KAR98K) return KAR98K_SPEC
        if (weaponId == MESH_CETME_AMELI) return CETME_AMELI_SPEC
        if (weaponId == MESH_FISTS) return FISTS_SPEC
        val idx = WeaponCatalog.indexOfId(weaponId)
        return resolveForIndex(idx)
    }

    fun isFirearmMesh(meshId: String): Boolean {
        return meshId != MESH_FISTS &&
            meshId != MESH_KARAMBIT &&
            meshId != MESH_MILITARY_KNIFE
    }

    fun isProjectileMesh(meshId: String): Boolean {
        return meshId == MESH_CROSSBOW
    }

    fun hasMuzzleFlashMesh(meshId: String): Boolean {
        return isFirearmMesh(meshId) && meshId != MESH_CROSSBOW
    }

    fun ejectsCasingsMesh(meshId: String): Boolean {
        return isFirearmMesh(meshId) && meshId != MESH_CROSSBOW
    }

    fun isShotgunMesh(meshId: String): Boolean {
        return meshId == MESH_M1887 || meshId == MESH_BENELLI || meshId == MESH_AA12
    }

    fun isSniperMesh(meshId: String): Boolean {
        return meshId == MESH_M24 || meshId == MESH_AWP
    }

    fun isHeavyPlatingBlockedMesh(meshId: String): Boolean {
        val def = WeaponCatalog.findById(meshId) ?: return true
        return !WeaponCatalog.canFireWhilePlating(def)
    }

    fun isHighPresenceTracerMesh(meshId: String): Boolean {
        return meshId == MESH_M24 ||
            meshId == MESH_AWP ||
            meshId == MESH_KAR98K ||
            meshId == MESH_CETME_AMELI ||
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
            MESH_GLOCK19 -> {
                outOffset[0] = 0.022f; outOffset[1] = 0.060f; outOffset[2] = -0.018f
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
            MESH_AA12 -> {
                outOffset[0] = 0.032f; outOffset[1] = 0.058f; outOffset[2] = -0.028f
            }
            MESH_SCORPION_EVO3 -> {
                outOffset[0] = 0.032f; outOffset[1] = 0.056f; outOffset[2] = -0.052f
            }
            MESH_KAR98K -> {
                outOffset[0] = 0.028f; outOffset[1] = 0.058f; outOffset[2] = -0.038f
            }
            MESH_CETME_AMELI -> {
                outOffset[0] = 0.034f; outOffset[1] = 0.058f; outOffset[2] = -0.068f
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
        val tpScale = fpScale * 1.24f
        val tpGrip = when {
            def.isMelee -> WeaponVisualSpec.TP_GRIP_MELEE
            def.kind == com.sindako.fararena.WeaponKind.PISTOL -> WeaponVisualSpec.TP_GRIP_PISTOL
            else -> WeaponVisualSpec.TP_GRIP_RIFLE
        }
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
            fallbackColorB = def.colorB,
            thirdPersonOffsetX = if (tpGrip == WeaponVisualSpec.TP_GRIP_RIFLE) -0.05f else -0.02f,
            thirdPersonOffsetZ = if (tpGrip == WeaponVisualSpec.TP_GRIP_RIFLE) 0.12f else 0.03f,
            thirdPersonGrip = tpGrip
        )
    }
}
