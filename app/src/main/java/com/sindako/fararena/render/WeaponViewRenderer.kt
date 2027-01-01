package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import kotlin.math.sin

/**
 * Renderizador en primera persona (viewmodel) del arma equipada y brazos Minecraft.
 *
 * - Interpola entre pose de cadera y apuntado (`adsOffset`) alineando la mira con el centro.
 * - Ancla el brazo derecho a la empuñadura de pistola y, si `hasVerticalForegrip`,
 *   ancla el brazo izquierdo a `gripOffset` bajo la línea de mira.
 * - Dibuja fogonazo en `muzzleOffset` (punta del supresor).
 * - Cero asignaciones de memoria durante `onDrawFrame`.
 */
class WeaponViewRenderer(
    private val playerRig: PlayerRig,
    private val weaponMeshBank: WeaponMeshBank
) {

    // Escala dedicada para manos/brazos en 1P (más compactos y delgados sin alterar el rig remoto ni las armas)
    private val fpHandScale: Float = 0.62f
    private val fpHandThicknessScale: Float = 0.38f

    // Matrices y anclajes preasignados reutilizados cada frame (cero allocations en onDrawFrame)
    private val rightHandAnchor: FloatArray = FloatArray(3)
    private val leftHandAnchor: FloatArray = FloatArray(3)
    private val impactWorldAnchor: FloatArray = FloatArray(3)
    private val vmArmMatrix: FloatArray = FloatArray(16)
    private val vmLeftArmMatrix: FloatArray = FloatArray(16)
    private val vmWeaponPoseMatrix: FloatArray = FloatArray(16)
    private val vmWeaponMatrix: FloatArray = FloatArray(16)
    private val vmDrumMatrix: FloatArray = FloatArray(16)
    private val vmMuzzleMatrix: FloatArray = FloatArray(16)
    private val vmPlateMatrix: FloatArray = FloatArray(16)
    private val vmScratchMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // Seguimiento de ventana de impacto sincronizada con hitEventSeq (cero allocations)
    private var prevHitEventSeq: Int = 0
    private var fistsImpactAnchorCycle: Float = 0f

    fun draw(
        spec: WeaponVisualSpec,
        animator: PlayerAnimator,
        armModel: ArmModel,
        skinTexId: Int,
        overlayEnabled: Boolean,
        adsBlend: Float,
        swapAnimTimer: Float,
        isReloading: Boolean,
        muzzleFlash: Boolean,
        shieldActive: Boolean,
        shieldPulse: Float,
        projectionMatrix: FloatArray,
        rigProgramHandle: Int,
        rigMvpHandle: Int,
        rigModelHandle: Int,
        rigLightDirHandle: Int,
        rigTextureHandle: Int,
        rigTintHandle: Int,
        rigPosHandle: Int,
        rigNormalHandle: Int,
        rigTexCoordHandle: Int,
        rigTeamGlowHandle: Int = -1,
        weaponProgramHandle: Int,
        weaponMvpHandle: Int,
        weaponModelHandle: Int,
        weaponLightDirHandle: Int,
        weaponTintHandle: Int,
        weaponPosHandle: Int,
        weaponNormalHandle: Int,
        weaponColorHandle: Int,
        shotCycleProgress: Float = 0f,
        hitEventSeq: Int = 0,
        fxProgramHandle: Int = 0,
        fxMvpHandle: Int = 0,
        fxColorScaleHandle: Int = 0,
        fxPosHandle: Int = 0,
        fxColorHandle: Int = 0,
        muzzleFlashIntensity: Float = 1.0f,
        muzzleFlashRollDeg: Float = 0f,
        extraRecoilZ: Float = 0f,
        extraRecoilPitchDeg: Float = 0f,
        extraRecoilX: Float = 0f,
        slideBlend: Float = 0f,
        slideRollSign: Float = 1f,
        isPlating: Boolean = false,
        platingProgress: Float = 0f,
        isHeavyBlocked: Boolean = false,
        reloadProgress: Float = 0f,
        isReviving: Boolean = false,
        reviveProgress: Float = 0f,
        isBeingRevived: Boolean = false
    ) {
        // Restaurar explícitamente estado GL antes del viewmodel 1P (sin contaminación de cielo/FX/casquillos)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glFrontFace(GLES20.GL_CCW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        // Limpiar profundidad para evitar clipping del viewmodel contra paredes cercanas
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)

        val safeScale = if (spec.scale > 0.01f && !spec.scale.isNaN()) spec.scale else 1.0f

        val isCrossbow = spec.meshId == WeaponVisualRegistry.MESH_CROSSBOW
        val crossbowAdsZeroScale = if (isCrossbow) {
            (1f - adsBlend / 0.70f).coerceIn(0f, 1f)
        } else {
            1f
        }
        val bob = animator.bobY * (0.45f - adsBlend * 0.30f)
        val recoilZ = animator.recoilZ * (0.90f - adsBlend * 0.40f) * crossbowAdsZeroScale
        val recoilPitch = animator.recoilPitchDeg * (0.70f - adsBlend * 0.40f) * crossbowAdsZeroScale
        val swapDip = if (swapAnimTimer > 0f) -(swapAnimTimer / 0.22f) * 0.22f else 0f
        val meshId = spec.meshId
        val rp = if (isReloading) reloadProgress.coerceIn(0f, 1f) else 0f

        // Perfil multi-fase unificado de recarga 1P (cero allocs, incluye Scorpion EVO 3 y Kar98k):
        // 0.00–0.22 cant lateral + descenso | 0.22–0.52 expulsión/extracción con tirón
        // 0.52–0.78 inserción/alimentación ease-out + micro-rebote | 0.78–1.00 acción de cerrojo/palanca y retorno
        var reloadOffX = 0f
        var reloadOffY = 0f
        var reloadOffZ = 0f
        var reloadPitchDeg = 0f
        var reloadYawDeg = 0f
        var reloadRollDeg = 0f
        var reloadMagOut = 0f
        var reloadMagTilt = 0f
        var reloadSlideHold = 0f
        var reloadHandDrop = 0f
        var reloadHandBack = 0f
        var reloadHandIn = 0f
        var reloadEjectTug = 0f

        if (isReloading && meshId != WeaponVisualRegistry.MESH_FISTS) {
            // Amplitudes por categoría (ASSAULT/CARBINE, SMG, PISTOL, SHOTGUN, MARKSMAN/SNIPER, LMG, SPECIAL)
            val cantRollAmp: Float
            val cantYawAmp: Float
            val dropYAmp: Float
            val shiftXAmp: Float
            val dipPitchAmp: Float
            val yankPitchAmp: Float
            val yankZAmp: Float
            val seatBounceAmp: Float
            val rackZAmp: Float
            val rackPitchAmp: Float
            val rackRollAmp: Float
            val rackXShift: Float

            when (meshId) {
                WeaponVisualRegistry.MESH_M16,
                WeaponVisualRegistry.MESH_AK47 -> {
                    // ASSAULT_RIFLE / CARBINE
                    cantRollAmp = 24f; cantYawAmp = 14f; dropYAmp = 0.095f; shiftXAmp = 0.036f
                    dipPitchAmp = 11f; yankPitchAmp = 7.5f; yankZAmp = 0.034f; seatBounceAmp = 0.018f
                    rackZAmp = 0.042f; rackPitchAmp = 5.5f; rackRollAmp = -10f; rackXShift = -0.010f
                }
                WeaponVisualRegistry.MESH_MP5K,
                WeaponVisualRegistry.MESH_UZI,
                WeaponVisualRegistry.MESH_SCORPION_EVO3 -> {
                    // SMG (rápida + slap/cerrojo seco, incluye CZ Scorpion EVO 3)
                    cantRollAmp = if (meshId == WeaponVisualRegistry.MESH_SCORPION_EVO3) 26f else 28f
                    cantYawAmp = if (meshId == WeaponVisualRegistry.MESH_SCORPION_EVO3) 15f else 16f
                    dropYAmp = 0.088f; shiftXAmp = 0.040f
                    dipPitchAmp = 9f; yankPitchAmp = 6.5f; yankZAmp = 0.028f; seatBounceAmp = 0.017f
                    rackZAmp = 0.038f; rackPitchAmp = 7.5f; rackRollAmp = -14f; rackXShift = -0.012f
                }
                WeaponVisualRegistry.MESH_BERETTA,
                WeaponVisualRegistry.MESH_GLOCK19 -> {
                    // PISTOL (cant ágil, cargador rápido y corredera)
                    cantRollAmp = 22f; cantYawAmp = 12f; dropYAmp = 0.072f; shiftXAmp = 0.028f
                    dipPitchAmp = 14f; yankPitchAmp = 8.0f; yankZAmp = 0.026f; seatBounceAmp = 0.015f
                    rackZAmp = 0.038f; rackPitchAmp = 6.5f; rackRollAmp = -8f; rackXShift = -0.006f
                }
                WeaponVisualRegistry.MESH_M1887,
                WeaponVisualRegistry.MESH_BENELLI,
                WeaponVisualRegistry.MESH_AA12 -> {
                    // SHOTGUN (alimentación pesada y palanca/cerrojo/bombeo)
                    cantRollAmp = 26f; cantYawAmp = 15f; dropYAmp = 0.112f; shiftXAmp = 0.034f
                    dipPitchAmp = 13f; yankPitchAmp = 8.5f; yankZAmp = 0.042f; seatBounceAmp = 0.022f
                    rackZAmp = 0.052f; rackPitchAmp = 9.0f; rackRollAmp = 13f; rackXShift = -0.014f
                }
                WeaponVisualRegistry.MESH_M24,
                WeaponVisualRegistry.MESH_AWP,
                WeaponVisualRegistry.MESH_KAR98K -> {
                    // MARKSMAN / SNIPER (tirón de cargador/extracción y cierre de cerrojo largo)
                    cantRollAmp = if (meshId == WeaponVisualRegistry.MESH_KAR98K) 23f else 20f
                    cantYawAmp = 13f
                    dropYAmp = if (meshId == WeaponVisualRegistry.MESH_KAR98K) 0.098f else 0.104f
                    shiftXAmp = 0.030f; dipPitchAmp = 10f; yankPitchAmp = 7.2f; yankZAmp = 0.038f
                    seatBounceAmp = 0.019f; rackZAmp = 0.060f; rackPitchAmp = 7.2f; rackRollAmp = 16f; rackXShift = -0.016f
                }
                WeaponVisualRegistry.MESH_CETME_AMELI -> {
                    // LMG (caja pesada + tirón robusto de palanca de montar)
                    cantRollAmp = 19f; cantYawAmp = 11f; dropYAmp = 0.128f; shiftXAmp = 0.032f
                    dipPitchAmp = 14f; yankPitchAmp = 9.5f; yankZAmp = 0.048f; seatBounceAmp = 0.024f
                    rackZAmp = 0.062f; rackPitchAmp = 8.5f; rackRollAmp = -12f; rackXShift = -0.018f
                }
                else -> {
                    // SPECIAL (Ballesta: tensado controlado y asentamiento)
                    cantRollAmp = 16f; cantYawAmp = 10f; dropYAmp = 0.092f; shiftXAmp = 0.024f
                    dipPitchAmp = 12f; yankPitchAmp = 6.0f; yankZAmp = 0.046f; seatBounceAmp = 0.014f
                    rackZAmp = 0.050f; rackPitchAmp = 6.0f; rackRollAmp = -6f; rackXShift = -0.008f
                }
            }

            // Envolvente de postura cant/descenso: sube en 0..0.22, sostiene en 0.22..0.78, baja en 0.78..1.00
            val poseEnv = when {
                rp < 0.22f -> smoothStep01(rp / 0.22f)
                rp > 0.78f -> 1f - smoothStep01((rp - 0.78f) / 0.22f)
                else -> 1f
            }

            // Fase 2 (0.22..0.52): expulsión/bajada de cargador o extracción de cerrojo con tirón
            if (rp >= 0.22f && rp < 0.52f) {
                val u = (rp - 0.22f) / 0.30f
                reloadEjectTug = if (u < 0.35f) easeOutCubic(u / 0.35f) else 1f - smoothStep01((u - 0.35f) / 0.65f)
                reloadMagOut = easeInOutQuad((u / 0.82f).coerceIn(0f, 1f))
                reloadMagTilt = reloadMagOut
                reloadSlideHold = easeOutCubic((u / 0.55f).coerceIn(0f, 1f))
                reloadHandDrop = reloadMagOut
                reloadHandBack = reloadEjectTug * 0.45f
                reloadHandIn = smoothStep01(u) * 0.35f
            } else if (rp >= 0.52f && rp < 0.78f) {
                // Fase 3 (0.52..0.78): inserción con ease-out y micro-rebote
                val u = (rp - 0.52f) / 0.26f
                val seatNorm = (u / 0.68f).coerceIn(0f, 1f)
                val seat = easeOutCubic(seatNorm)
                val bounce = if (u > 0.58f) {
                    val bu = (u - 0.58f) / 0.42f
                    sin((bu * PI_F).toDouble()).toFloat() * (1f - bu * 0.55f)
                } else {
                    0f
                }
                reloadMagOut = (1f - seat) + bounce * 0.06f
                reloadMagTilt = (1f - seat) * 0.85f
                reloadSlideHold = 1f
                reloadOffY += bounce * seatBounceAmp
                reloadOffZ -= bounce * (seatBounceAmp * 0.45f)
                reloadPitchDeg += bounce * 4.2f
                reloadRollDeg -= bounce * 3.8f
                reloadHandDrop = (1f - seat) * 0.90f
                reloadHandBack = bounce * 0.18f
                reloadHandIn = (1f - u * 0.65f).coerceIn(0f, 1f) * 0.45f
            } else if (rp >= 0.78f) {
                // Fase 4 (0.78..1.00): acción de cerrojo/palanca según categoría y retorno limpio
                val u = (rp - 0.78f) / 0.22f
                val rackU = (u / 0.64f).coerceIn(0f, 1f)
                val rackWave = if (u < 0.64f) sin((rackU * PI_F).toDouble()).toFloat() else 0f
                val settleBack = 1f - smoothStep01(u)
                reloadSlideHold = settleBack + rackWave * (1f - settleBack)
                reloadOffX += rackWave * rackXShift
                reloadOffZ += rackWave * rackZAmp
                reloadPitchDeg += rackWave * rackPitchAmp
                reloadRollDeg += rackWave * rackRollAmp
                reloadHandDrop = settleBack * 0.18f + rackWave * 0.28f
                reloadHandBack = rackWave * 0.82f
                reloadHandIn = rackWave * 0.25f
            }

            reloadOffX -= poseEnv * shiftXAmp
            reloadOffY -= poseEnv * dropYAmp + reloadEjectTug * 0.022f
            reloadOffZ += poseEnv * 0.022f + reloadEjectTug * yankZAmp
            reloadPitchDeg -= poseEnv * dipPitchAmp + reloadEjectTug * yankPitchAmp
            reloadYawDeg += poseEnv * cantYawAmp
            reloadRollDeg += poseEnv * cantRollAmp
        }

        val reloadDip = reloadOffY
        val reloadPitch = reloadPitchDeg

        // Ciclo de palanca de acción para M1887 entre disparos (sin allocations)
        var leverCycleWave = 0f
        if (spec.meshId == WeaponVisualRegistry.MESH_M1887 && !isReloading && shotCycleProgress > 0.08f && shotCycleProgress < 0.84f) {
            val norm = (shotCycleProgress - 0.08f) / 0.76f
            leverCycleWave = sin((norm * Math.PI).toFloat().toDouble()).toFloat()
        }

        // Ciclo de cerrojo para rifles de cerrojo M24 / AWP / Kar98k entre disparos (sin allocations)
        var boltCycleWave = 0f
        if ((spec.meshId == WeaponVisualRegistry.MESH_M24 ||
                spec.meshId == WeaponVisualRegistry.MESH_AWP ||
                spec.meshId == WeaponVisualRegistry.MESH_KAR98K) &&
            !isReloading && shotCycleProgress > 0.14f && shotCycleProgress < 0.78f
        ) {
            val norm = (shotCycleProgress - 0.14f) / 0.64f
            boltCycleWave = sin((norm * Math.PI).toFloat().toDouble()).toFloat()
        }

        val isFists = spec.meshId == WeaponVisualRegistry.MESH_FISTS
        val isKarambit = spec.meshId == WeaponVisualRegistry.MESH_KARAMBIT
        val isMilitaryKnife = spec.meshId == WeaponVisualRegistry.MESH_MILITARY_KNIFE

        // Sincronización táctil con hitEventSeq dentro de la ventana de impacto de "fists"
        val hitTriggeredThisFrame = hitEventSeq != prevHitEventSeq
        prevHitEventSeq = hitEventSeq
        if (isFists && hitTriggeredThisFrame && shotCycleProgress > 0f) {
            fistsImpactAnchorCycle = shotCycleProgress
        } else if (!isFists || shotCycleProgress <= 0f) {
            fistsImpactAnchorCycle = 0f
        }
        val fistImpactPulse = if (isFists && fistsImpactAnchorCycle > 0f && shotCycleProgress > 0f) {
            val sinceHit = (fistsImpactAnchorCycle - shotCycleProgress).coerceIn(0f, 0.25f)
            1f - sinceHit / 0.25f
        } else {
            0f
        }

        // Ciclo de corte cuerpo a cuerpo y giro en el anillo para Karambit / Cuchillo militar (cero allocations)
        var karambitSlashWave = 0f
        var karambitDrawSpinDeg = 0f
        var knifeSlashWave = 0f
        if (isKarambit) {
            if (shotCycleProgress > 0.02f && shotCycleProgress < 0.96f) {
                val slashNorm = (shotCycleProgress - 0.02f) / 0.94f
                karambitSlashWave = sin((slashNorm * Math.PI).toFloat().toDouble()).toFloat()
            }
            if (swapAnimTimer > 0f) {
                karambitDrawSpinDeg = (swapAnimTimer / 0.22f) * 360f
            }
        } else if (isMilitaryKnife) {
            if (shotCycleProgress > 0.02f && shotCycleProgress < 0.96f) {
                val slashNorm = (shotCycleProgress - 0.02f) / 0.94f
                knifeSlashWave = sin((slashNorm * Math.PI).toFloat().toDouble()).toFloat()
            }
        }

        // Curva temporal precalculada para combo jab/cross de puño limpio
        val fistsElapsedNorm = if (isFists && shotCycleProgress > 0f) {
            (1f - shotCycleProgress).coerceIn(0f, 1f)
        } else {
            0f
        }
        val fistsPunchWave = if (isFists && shotCycleProgress > 0f) {
            PlayerAnimator.samplePunchCurve(fistsElapsedNorm)
        } else {
            0f
        }
        val fistsRightActive = animator.isPunchRightHand
        val rightPunchWave = if (isFists && (fistsRightActive || isPlating)) fistsPunchWave else 0f
        val leftPunchWave = if (isFists && !fistsRightActive && !isPlating) fistsPunchWave else 0f
        val pp = if (isPlating) platingProgress.coerceIn(0f, 1f) else 0f
        // Animación realista de plaqueo 1P en 3 fases (cero allocs, curvas suaves sobre temporizador primitivo):
        // 1. Desenfunde (0.00..0.28): la mano libre trae la placa desde abajo hacia el pecho.
        // 2. Inserción (0.28..0.72): empuje firme dentro del portaplacas con ligero rebote/asentamiento.
        // 3. Recuperación (0.72..1.00): la mano libre vuelve al arma y el viewmodel retorna a su postura normal.
        val plateEnv: Float
        val plateDrawWave: Float
        val plateInsertPush: Float
        val plateSettleBounce: Float
        val plateTuck: Float
        val plateVisible: Boolean
        if (isPlating) {
            plateDrawWave = when {
                pp < 0.28f -> smoothStep01(pp / 0.28f)
                pp < 0.72f -> 1f
                else -> 1f - smoothStep01((pp - 0.72f) / 0.28f)
            }
            if (pp in 0.28f..0.72f) {
                val iu = (pp - 0.28f) / 0.44f
                val pushNorm = (iu / 0.68f).coerceIn(0f, 1f)
                plateInsertPush = easeOutCubic(pushNorm)
                plateSettleBounce = if (iu > 0.56f) {
                    val bu = (iu - 0.56f) / 0.44f
                    sin((bu * PI_F).toDouble()).toFloat() * (1f - bu * 0.52f)
                } else {
                    0f
                }
                plateTuck = easeInOutQuad(((iu - 0.34f) / 0.66f).coerceIn(0f, 1f))
            } else if (pp > 0.72f) {
                val ru = (pp - 0.72f) / 0.28f
                plateInsertPush = 1f - smoothStep01(ru)
                plateSettleBounce = 0f
                plateTuck = 1f
            } else {
                plateInsertPush = 0f
                plateSettleBounce = 0f
                plateTuck = 0f
            }
            plateEnv = plateDrawWave
            plateVisible = pp < 0.74f
        } else {
            plateEnv = 0f
            plateDrawWave = 0f
            plateInsertPush = 0f
            plateSettleBounce = 0f
            plateTuck = 0f
            plateVisible = false
        }

        val revProg = if (isReviving || isBeingRevived) reviveProgress.coerceIn(0f, 1f) else 0f
        val revWave = if (isReviving) sin((revProg * 18.849556f).toDouble()).toFloat() else 0f
        val revSmooth = if (isBeingRevived) (revProg * revProg * (3f - 2f * revProg)) else 0f
        val revWeaponAllowed = isFists || isKarambit || isMilitaryKnife || spec.meshId == WeaponVisualRegistry.MESH_BERETTA || spec.meshId == WeaponVisualRegistry.MESH_GLOCK19
        val revSideWeight = if (isReviving && revWeaponAllowed) 1f else 0f
        val revStowWeight = if (isReviving && !revWeaponAllowed) 1f else 0f

        val meleeGuardYaw = when {
            isKarambit -> 14f + adsBlend * 28f
            isMilitaryKnife -> 12f + adsBlend * 24f
            else -> 0f
        }
        val meleeGuardRoll = when {
            isKarambit -> 12f - adsBlend * 26f
            isMilitaryKnife -> 10f - adsBlend * 22f
            else -> 0f
        }
        val meleeGuardPitch = if (isKarambit || isMilitaryKnife) adsBlend * 9f else 0f

        val wx: Float
        val wy: Float
        val wz: Float
        val wyaw: Float
        val wroll: Float
        val wpitch: Float
        val slideAmt = slideBlend.coerceIn(0f, 1f)
        val slideDamp = 1f - adsBlend * 0.72f
        val slideEffect = slideAmt * slideDamp
        // Postura táctica de 1 mano permitida con CUALQUIER arma durante el plaqueo;
        // armas bloqueadas bajan/inclinan un poco más para diferenciar visualmente que no disparan.
        val oneHandWeight = if (isPlating && !isFists) (1f - adsBlend) * (0.45f + 0.55f * plateEnv) else 0f
        val heavyLowerWeight = if (isPlating && isHeavyBlocked && !isFists) (0.50f + 0.50f * plateEnv) else 0f

        if (isFists) {
            wx = oneHandWeight * 0.018f
            wy = lerp(FISTS_HIP_OFFSET_Y, spec.adsOffsetY, adsBlend) + bob * 0.85f + swapDip - fistImpactPulse * 0.010f -
                slideEffect * 0.022f - plateSettleBounce * 0.010f + revSmooth * 0.032f
            wz = lerp(FISTS_HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend) + recoilZ * 0.35f + fistImpactPulse * 0.018f +
                slideEffect * 0.014f
            wyaw = 0f
            wroll = slideEffect * 3.5f * slideRollSign
            wpitch = recoilPitch * 0.20f + reloadPitch - slideEffect * 2.0f - plateInsertPush * 2.2f
        } else {
            val isSniper = WeaponVisualRegistry.isSniperMesh(spec.meshId)
            val lateralKickScale = if (isSniper) (1f - adsBlend * 0.82f) else (1f - adsBlend * 0.45f)
            val zKickScale = 1f - adsBlend * (if (isSniper) 0.55f else 0.35f)
            val pitchKickScale = 1f - adsBlend * (if (isSniper) 0.60f else 0.38f)

            wx = lerp(HIP_OFFSET_X, spec.adsOffsetX, adsBlend) +
                extraRecoilX * lateralKickScale +
                oneHandWeight * 0.048f +
                heavyLowerWeight * 0.032f +
                revSideWeight * 0.028f +
                revStowWeight * 0.048f +
                reloadOffX -
                slideEffect * 0.026f * slideRollSign -
                leverCycleWave * 0.020f * (1f - adsBlend * 0.5f) -
                boltCycleWave * 0.014f * (1f - adsBlend * 0.6f) -
                karambitSlashWave * 0.145f -
                knifeSlashWave * 0.130f
            wy = lerp(HIP_OFFSET_Y, spec.adsOffsetY, adsBlend) + bob + swapDip + reloadDip -
                oneHandWeight * (0.034f + plateInsertPush * 0.016f) -
                heavyLowerWeight * (0.095f + plateInsertPush * 0.022f) -
                revSideWeight * 0.018f -
                revStowWeight * 0.115f +
                revSmooth * 0.032f +
                plateSettleBounce * 0.010f -
                slideEffect * 0.032f -
                leverCycleWave * 0.018f -
                boltCycleWave * 0.016f * (1f - adsBlend * 0.6f) -
                karambitSlashWave * 0.036f -
                knifeSlashWave * 0.022f
            wz = lerp(HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend) + recoilZ +
                extraRecoilZ * zKickScale +
                oneHandWeight * 0.020f +
                heavyLowerWeight * 0.024f +
                revStowWeight * 0.028f +
                reloadOffZ +
                slideEffect * 0.022f +
                leverCycleWave * 0.026f +
                boltCycleWave * 0.020f -
                karambitSlashWave * 0.095f -
                knifeSlashWave * 0.155f
            wyaw = lerp(HIP_YAW_DEG, 0f, adsBlend) +
                meleeGuardYaw +
                reloadYawDeg -
                oneHandWeight * 5.0f -
                revSideWeight * 4.0f +
                leverCycleWave * 5.0f +
                boltCycleWave * 4.5f * (1f - adsBlend * 0.6f) +
                karambitSlashWave * 42.0f +
                knifeSlashWave * 30.0f
            wroll = lerp(HIP_ROLL_DEG, 0f, adsBlend) +
                meleeGuardRoll -
                oneHandWeight * (17.0f + plateInsertPush * 4.0f) -
                heavyLowerWeight * 10.0f -
                revSideWeight * 10.0f -
                revStowWeight * 14.0f +
                plateSettleBounce * 2.4f +
                slideEffect * 11.0f * slideRollSign -
                leverCycleWave * (15.0f - adsBlend * 7.0f) +
                boltCycleWave * (12.0f - adsBlend * 6.0f) +
                karambitSlashWave * 36.0f +
                knifeSlashWave * 24.0f +
                reloadRollDeg
            wpitch = recoilPitch * 0.45f +
                extraRecoilPitchDeg * pitchKickScale +
                reloadPitch +
                meleeGuardPitch -
                oneHandWeight * (4.5f + plateInsertPush * 2.5f) -
                heavyLowerWeight * 16.0f -
                revStowWeight * 20.0f +
                plateSettleBounce * 1.8f -
                slideEffect * 2.2f +
                leverCycleWave * 10.5f +
                boltCycleWave * 6.0f * (1f - adsBlend * 0.6f) -
                karambitSlashWave * 34.0f -
                knifeSlashWave * 26.0f
        }

        // Pose del arma sin escala para anclaje anatómico de brazos 1:1
        Matrix.setIdentityM(vmWeaponPoseMatrix, 0)
        Matrix.translateM(vmWeaponPoseMatrix, 0, wx, wy, wz)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wyaw, 0f, 1f, 0f)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wpitch, 1f, 0f, 0f)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wroll, 0f, 0f, 1f)

        // Matriz final del arma con escala de especificación (incluye giro sobre el anillo en Karambit)
        if (!isFists) {
            Matrix.setIdentityM(vmScratchMatrix, 0)
            if (karambitDrawSpinDeg != 0f) {
                Matrix.translateM(vmScratchMatrix, 0, 0f, 0.014f * safeScale, 0.114f * safeScale)
                Matrix.rotateM(vmScratchMatrix, 0, karambitDrawSpinDeg, 1f, 0f, 0f)
                Matrix.translateM(vmScratchMatrix, 0, 0f, -0.014f * safeScale, -0.114f * safeScale)
            }
            Matrix.scaleM(vmScratchMatrix, 0, safeScale, safeScale, safeScale)
            Matrix.multiplyMM(vmWeaponMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)
        }

        // 1. Brazos Minecraft en vista FPS (escalados y separados para sujetar sin tapar receptores, miras ni cargadores)
        computeHandAnchors(
            spec = spec,
            adsBlend = adsBlend,
            leverCycleWave = leverCycleWave,
            boltCycleWave = boltCycleWave,
            rightPunchWave = rightPunchWave,
            leftPunchWave = leftPunchWave,
            fistImpactPulse = fistImpactPulse
        )
        val armCrossScale = fpHandScale * fpHandThicknessScale

        if (rigProgramHandle != 0) {
            GLES20.glUseProgram(rigProgramHandle)
            GLES20.glUniform3f(rigLightDirHandle, VM_LIGHT_X, VM_LIGHT_Y, VM_LIGHT_Z)
            GLES20.glUniform3f(
                rigTintHandle,
                if (shieldActive) 0.80f + 0.12f * shieldPulse else 1.0f,
                if (shieldActive) 0.95f + 0.14f * shieldPulse else 1.0f,
                if (shieldActive) 1.32f + 0.16f * shieldPulse else 1.0f
            )
            if (rigTeamGlowHandle >= 0) {
                GLES20.glUniform4f(rigTeamGlowHandle, 0f, 0f, 0f, 0f)
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, skinTexId)
            GLES20.glUniform1i(rigTextureHandle, 0)

            GLES20.glEnableVertexAttribArray(rigPosHandle)
            GLES20.glEnableVertexAttribArray(rigNormalHandle)
            GLES20.glEnableVertexAttribArray(rigTexCoordHandle)
            playerRig.bind(armModel, rigPosHandle, rigNormalHandle, rigTexCoordHandle)

            // Brazo derecho anclado a rightHandAnchor con escala compacta en FPS
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(
                vmScratchMatrix, 0,
                rightHandAnchor[0] * safeScale,
                rightHandAnchor[1] * safeScale,
                rightHandAnchor[2] * safeScale
            )
            if (isFists) {
                val rightYaw = (18f + adsBlend * 6f) + rightPunchWave * 14f
                val rightPitch = (106f - adsBlend * 4f) - rightPunchWave * 10f + leftPunchWave * 6f
                val rightKnuckleTwist = (-18f - adsBlend * 10f) - rightPunchWave * 26f
                Matrix.rotateM(vmScratchMatrix, 0, rightYaw, 0f, 1f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, rightPitch, 1f, 0f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, rightKnuckleTwist, 0f, 1f, 0f)
            } else {
                Matrix.rotateM(vmScratchMatrix, 0, 16f - adsBlend * 4f, 0f, 1f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, 114f + leverCycleWave * 14f, 1f, 0f, 0f)
            }
            Matrix.scaleM(vmScratchMatrix, 0, armCrossScale, fpHandScale, armCrossScale)
            Matrix.translateM(vmScratchMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
            Matrix.multiplyMM(vmArmMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)

            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmArmMatrix, 0)
            GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, vmArmMatrix, 0)
            GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
            playerRig.drawPart(PlayerRig.IDX_ARM_RIGHT, overlayEnabled)

            // Brazo izquierdo anclado a leftHandAnchor o ejecutando placa/asistencia de reanimación (cero allocations)
            if (spec.hasVerticalForegrip || isPlating || isReviving) {
                if (isReviving) {
                    val armX = -0.155f + revWave * 0.014f
                    val armY = -0.275f + revWave * 0.018f + bob * 0.25f
                    val armZ = -0.440f - revWave * 0.022f
                    val armYaw = -16f + revWave * 4f
                    val armPitch = 104f + revWave * 6f
                    val armRoll = 12f + revWave * 3f
                    Matrix.setIdentityM(vmLeftArmMatrix, 0)
                    Matrix.translateM(vmLeftArmMatrix, 0, armX, armY, armZ)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armYaw, 0f, 1f, 0f)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armPitch, 1f, 0f, 0f)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armRoll, 0f, 0f, 1f)
                    Matrix.scaleM(vmLeftArmMatrix, 0, armCrossScale, fpHandScale, armCrossScale)
                    Matrix.translateM(vmLeftArmMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
                } else if (isPlating) {
                    val armX = -0.220f + plateDrawWave * 0.155f - plateInsertPush * 0.014f
                    val armY = -0.395f + plateDrawWave * 0.175f - plateTuck * 0.105f + plateSettleBounce * 0.018f + bob * 0.35f
                    val armZ = -0.300f - plateDrawWave * 0.032f + plateInsertPush * 0.052f - plateSettleBounce * 0.010f
                    val armYaw = 20f + plateDrawWave * 30f + plateInsertPush * 10f
                    val armPitch = 68f + plateDrawWave * 22f + plateInsertPush * 14f - plateSettleBounce * 6f
                    val armRoll = 14f + plateDrawWave * 16f - plateTuck * 6f
                    Matrix.setIdentityM(vmLeftArmMatrix, 0)
                    Matrix.translateM(vmLeftArmMatrix, 0, armX, armY, armZ)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armYaw, 0f, 1f, 0f)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armPitch, 1f, 0f, 0f)
                    Matrix.rotateM(vmLeftArmMatrix, 0, armRoll, 0f, 0f, 1f)
                    Matrix.scaleM(vmLeftArmMatrix, 0, armCrossScale, fpHandScale, armCrossScale)
                    Matrix.translateM(vmLeftArmMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
                } else {
                    Matrix.setIdentityM(vmScratchMatrix, 0)
                    Matrix.translateM(
                        vmScratchMatrix, 0,
                        (leftHandAnchor[0] + reloadHandIn * 0.036f) * safeScale,
                        (leftHandAnchor[1] - reloadHandDrop * 0.095f) * safeScale,
                        (leftHandAnchor[2] + reloadHandBack * 0.088f) * safeScale
                    )
                    if (isFists) {
                        val leftYaw = (-18f - adsBlend * 6f) - leftPunchWave * 14f
                        val leftPitch = (104f - adsBlend * 4f) - leftPunchWave * 10f + rightPunchWave * 6f
                        val leftKnuckleTwist = (18f + adsBlend * 10f) + leftPunchWave * 26f
                        Matrix.rotateM(vmScratchMatrix, 0, leftYaw, 0f, 1f, 0f)
                        Matrix.rotateM(vmScratchMatrix, 0, leftPitch, 1f, 0f, 0f)
                        Matrix.rotateM(vmScratchMatrix, 0, leftKnuckleTwist, 0f, 1f, 0f)
                    } else {
                        Matrix.rotateM(vmScratchMatrix, 0, -20f + adsBlend * 4f + reloadHandIn * 14f, 0f, 1f, 0f)
                        Matrix.rotateM(vmScratchMatrix, 0, 118f - reloadHandDrop * 12f, 1f, 0f, 0f)
                    }
                    Matrix.scaleM(vmScratchMatrix, 0, armCrossScale, fpHandScale, armCrossScale)
                    Matrix.translateM(vmScratchMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
                    Matrix.multiplyMM(vmLeftArmMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)
                }

                Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmLeftArmMatrix, 0)
                GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, vmLeftArmMatrix, 0)
                GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
                playerRig.drawPart(PlayerRig.IDX_ARM_LEFT, overlayEnabled)
            }

            GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
            GLES20.glDisableVertexAttribArray(rigNormalHandle)
            GLES20.glDisableVertexAttribArray(rigPosHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        // Placa balística táctica visible durante Desenfunde + Inserción (se dibuja incluso con puños)
        if (plateVisible && weaponProgramHandle != 0) {
            val plateX = -0.140f + plateDrawWave * 0.112f - plateInsertPush * 0.010f
            val plateY = -0.355f + plateDrawWave * 0.195f - plateTuck * 0.145f + plateSettleBounce * 0.022f + bob * 0.35f
            val plateZ = -0.355f - plateDrawWave * 0.032f + plateInsertPush * 0.078f - plateSettleBounce * 0.012f
            val plateYaw = 26f - plateDrawWave * 14f - plateInsertPush * 6f
            val platePitch = -24f + plateDrawWave * 16f + plateInsertPush * 22f - plateSettleBounce * 5f
            val plateRoll = 18f - plateDrawWave * 14f + plateSettleBounce * 3f

            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)
            GLES20.glFrontFace(GLES20.GL_CCW)

            GLES20.glUseProgram(weaponProgramHandle)
            GLES20.glUniform3f(weaponLightDirHandle, VM_LIGHT_X, VM_LIGHT_Y, VM_LIGHT_Z)
            GLES20.glUniform3f(
                weaponTintHandle,
                if (shieldActive) 0.90f + 0.10f * shieldPulse else 1.0f,
                if (shieldActive) 0.98f + 0.10f * shieldPulse else 1.0f,
                if (shieldActive) 1.18f + 0.12f * shieldPulse else 1.0f
            )
            GLES20.glEnableVertexAttribArray(weaponPosHandle)
            GLES20.glEnableVertexAttribArray(weaponNormalHandle)
            GLES20.glEnableVertexAttribArray(weaponColorHandle)

            Matrix.setIdentityM(vmPlateMatrix, 0)
            Matrix.translateM(vmPlateMatrix, 0, plateX, plateY, plateZ)
            Matrix.rotateM(vmPlateMatrix, 0, plateYaw, 0f, 1f, 0f)
            Matrix.rotateM(vmPlateMatrix, 0, platePitch, 1f, 0f, 0f)
            Matrix.rotateM(vmPlateMatrix, 0, plateRoll, 0f, 0f, 1f)
            Matrix.scaleM(vmPlateMatrix, 0, 1.08f, 1.08f, 1.08f)
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmPlateMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, vmPlateMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(WeaponMeshBank.MESH_ARMOR_PLATE, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

            GLES20.glDisableVertexAttribArray(weaponColorHandle)
            GLES20.glDisableVertexAttribArray(weaponNormalHandle)
            GLES20.glDisableVertexAttribArray(weaponPosHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        if (isFists || weaponProgramHandle == 0) {
            return
        }

        // 2. Malla estática del arma (restaurando estado GL explícito y dibujando el VBO del arma)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glFrontFace(GLES20.GL_CCW)

        GLES20.glUseProgram(weaponProgramHandle)
        GLES20.glUniform3f(weaponLightDirHandle, VM_LIGHT_X, VM_LIGHT_Y, VM_LIGHT_Z)
        GLES20.glEnableVertexAttribArray(weaponPosHandle)
        GLES20.glEnableVertexAttribArray(weaponNormalHandle)
        GLES20.glEnableVertexAttribArray(weaponColorHandle)

        if (spec.useVertexColors) {
            GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
        } else {
            GLES20.glUniform3f(weaponTintHandle, spec.fallbackColorR, spec.fallbackColorG, spec.fallbackColorB)
        }

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmWeaponMatrix, 0)
        GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, vmWeaponMatrix, 0)
        GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
        weaponMeshBank.bindAndDraw(spec.meshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

        val reloadMeshId = spec.reloadMeshId
        if (reloadMeshId != null) {
            var partOffsetY = 0f
            var partOffsetZ = 0f
            var partTiltXDeg = 0f
            var partRollZDeg = 0f
            if (reloadMeshId == WeaponVisualRegistry.MESH_KAR98K_BOLT) {
                var openPhase = 0f
                var extraPull = 0f
                if (isReloading) {
                    openPhase = when {
                        rp < 0.22f -> smoothStep01(rp / 0.22f)
                        rp > 0.78f -> reloadSlideHold.coerceIn(0f, 1f)
                        else -> 1.0f
                    }
                    extraPull = reloadEjectTug * 0.022f
                }
                val cycle = if (boltCycleWave > openPhase) boltCycleWave else openPhase
                if (cycle > 0f || extraPull > 0f) {
                    val boltLift = (cycle * 1.45f).coerceIn(0f, 1f)
                    val boltPull = ((cycle - 0.18f) / 0.82f).coerceIn(0f, 1f)
                    partRollZDeg = 58f * boltLift
                    partOffsetZ = 0.090f * boltPull + extraPull
                }
            } else if (isReloading) {
                if (reloadMeshId == WeaponVisualRegistry.MESH_SCORPION_EVO3_MAG) {
                    partOffsetY = -0.165f * reloadMagOut
                    partOffsetZ = 0.024f * reloadMagOut
                    partTiltXDeg = -16f * reloadMagTilt
                    partRollZDeg = 10f * reloadMagTilt
                } else if (reloadMeshId == WeaponVisualRegistry.MESH_CETME_AMELI_BOX) {
                    partOffsetY = -0.175f * reloadMagOut
                    partTiltXDeg = -9f * reloadMagTilt
                    partRollZDeg = -20f * reloadMagTilt
                } else if (reloadMeshId == WeaponVisualRegistry.MESH_GLOCK19_MAG) {
                    partOffsetY = -0.185f * reloadMagOut
                    partOffsetZ = 0.052f * reloadMagOut
                    partTiltXDeg = 7f * reloadMagTilt
                } else {
                    partOffsetY = -0.155f * reloadMagOut
                    partTiltXDeg = -18f * reloadMagTilt
                    partRollZDeg = 28f * reloadMagTilt
                }
            }
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(
                vmScratchMatrix, 0,
                spec.reloadPivotX,
                spec.reloadPivotY + partOffsetY,
                spec.reloadPivotZ + partOffsetZ
            )
            if (partTiltXDeg != 0f) {
                Matrix.rotateM(vmScratchMatrix, 0, partTiltXDeg, 1f, 0f, 0f)
            }
            if (partRollZDeg != 0f) {
                Matrix.rotateM(vmScratchMatrix, 0, partRollZDeg, 0f, 0f, 1f)
            }
            Matrix.multiplyMM(vmDrumMatrix, 0, vmWeaponMatrix, 0, vmScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmDrumMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, vmDrumMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(reloadMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
        }

        val slideMeshId = spec.slideMeshId
        if (slideMeshId != null) {
            var slideOffsetZ = 0f
            var slideVibY = 0f
            var slideRollDeg = 0f
            if (isReloading) {
                slideOffsetZ = 0.038f * reloadSlideHold.coerceIn(0f, 1f)
            } else if (shotCycleProgress > 0f || (muzzleFlash && muzzleFlashIntensity > 0.02f)) {
                val cyc = shotCycleProgress.coerceIn(0f, 1f)
                val snap = sin((cyc * Math.PI).toFloat().toDouble()).toFloat()
                val flashDrive = if (muzzleFlash) muzzleFlashIntensity.coerceIn(0f, 1f) else 0f
                val blowback = if (snap > flashDrive) snap else flashDrive
                val jitter = sin((cyc * 18.849556f).toDouble()).toFloat()
                slideOffsetZ = 0.038f * blowback
                slideVibY = 0.0020f * jitter * blowback
                slideRollDeg = 1.10f * jitter * blowback
            }
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(
                vmScratchMatrix, 0,
                spec.slidePivotX,
                spec.slidePivotY + slideVibY,
                spec.slidePivotZ + slideOffsetZ
            )
            if (slideRollDeg != 0f) {
                Matrix.rotateM(vmScratchMatrix, 0, slideRollDeg, 0f, 0f, 1f)
            }
            Matrix.multiplyMM(vmDrumMatrix, 0, vmWeaponMatrix, 0, vmScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmDrumMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, vmDrumMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(slideMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
        }

        GLES20.glDisableVertexAttribArray(weaponColorHandle)
        GLES20.glDisableVertexAttribArray(weaponNormalHandle)
        GLES20.glDisableVertexAttribArray(weaponPosHandle)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        // 3. Fogonazo pequeño en estrella/cruz anclado estrictamente a muzzleOffset (solo armas de fuego)
        if (muzzleFlash &&
            muzzleFlashIntensity > 0.01f &&
            WeaponVisualRegistry.hasMuzzleFlashMesh(spec.meshId) &&
            fxProgramHandle != 0
        ) {
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(vmScratchMatrix, 0, spec.muzzleOffsetX, spec.muzzleOffsetY, spec.muzzleOffsetZ)
            if (muzzleFlashRollDeg != 0f) {
                Matrix.rotateM(vmScratchMatrix, 0, muzzleFlashRollDeg, 0f, 0f, 1f)
            }
            val flashScale = 0.85f + 0.30f * muzzleFlashIntensity
            Matrix.scaleM(vmScratchMatrix, 0, flashScale, flashScale, flashScale)
            Matrix.multiplyMM(vmMuzzleMatrix, 0, vmWeaponMatrix, 0, vmScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmMuzzleMatrix, 0)

            GLES20.glUseProgram(fxProgramHandle)
            GLES20.glEnableVertexAttribArray(fxPosHandle)
            GLES20.glEnableVertexAttribArray(fxColorHandle)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
            GLES20.glDepthMask(false)
            GLES20.glDisable(GLES20.GL_CULL_FACE)

            GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(
                fxColorScaleHandle,
                muzzleFlashIntensity,
                muzzleFlashIntensity,
                muzzleFlashIntensity,
                1.0f
            )
            weaponMeshBank.bindAndDrawPositionColor(WeaponMeshBank.MESH_MUZZLE_FLASH, fxPosHandle, fxColorHandle)

            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDisableVertexAttribArray(fxColorHandle)
            GLES20.glDisableVertexAttribArray(fxPosHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
    }

    /**
     * Calcula en sitio (sin allocations) las posiciones en espacio de cámara de `muzzleOffset` y
     * `ejectLocalOffset` para alinear trazadores cortos y eyección de casquillos en vista 1P.
     */
    fun writeCameraShotAnchors(
        spec: WeaponVisualSpec,
        adsBlend: Float,
        ejectLocalOffset: FloatArray,
        outMuzzleCam: FloatArray,
        outEjectCam: FloatArray
    ) {
        val wx = lerp(HIP_OFFSET_X, spec.adsOffsetX, adsBlend)
        val wy = lerp(HIP_OFFSET_Y, spec.adsOffsetY, adsBlend)
        val wz = lerp(HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend)
        val s = spec.scale
        outMuzzleCam[0] = wx + spec.muzzleOffsetX * s
        outMuzzleCam[1] = wy + spec.muzzleOffsetY * s
        outMuzzleCam[2] = wz + spec.muzzleOffsetZ * s
        outEjectCam[0] = wx + ejectLocalOffset[0] * s
        outEjectCam[1] = wy + ejectLocalOffset[1] * s
        outEjectCam[2] = wz + ejectLocalOffset[2] * s
    }

    /**
     * Calcula en sitio [rightHandAnchor] y [leftHandAnchor] a partir de `gripOffset` y de la
     * empuñadura/guardamanos de cada arma, aplicando una separación lateral y vertical sutil
     * para sujetar el arma sin invadir receptores, miras ni cargadores.
     */
    private fun computeHandAnchors(
        spec: WeaponVisualSpec,
        adsBlend: Float,
        leverCycleWave: Float,
        boltCycleWave: Float,
        rightPunchWave: Float,
        leftPunchWave: Float,
        fistImpactPulse: Float
    ) {
        val meshId = spec.meshId
        if (meshId == WeaponVisualRegistry.MESH_FISTS) {
            val rightBaseX = lerp(spec.gripOffsetX, 0.122f, adsBlend)
            val rightBaseY = spec.gripOffsetY + adsBlend * 0.008f
            val rightBaseZ = spec.gripOffsetZ - adsBlend * 0.012f
            val leftBaseX = lerp(spec.leftGripOffsetX, -0.118f, adsBlend)
            val leftBaseY = spec.leftGripOffsetY + adsBlend * 0.006f
            val leftBaseZ = spec.leftGripOffsetZ - adsBlend * 0.008f

            rightHandAnchor[0] = rightBaseX - rightPunchWave * 0.086f + leftPunchWave * 0.016f
            rightHandAnchor[1] = rightBaseY + rightPunchWave * 0.088f - leftPunchWave * 0.010f
            rightHandAnchor[2] = rightBaseZ - rightPunchWave * 0.210f + leftPunchWave * 0.030f +
                if (rightPunchWave > 0f) fistImpactPulse * 0.022f else 0f

            leftHandAnchor[0] = leftBaseX + leftPunchWave * 0.082f - rightPunchWave * 0.016f
            leftHandAnchor[1] = leftBaseY + leftPunchWave * 0.084f - rightPunchWave * 0.010f
            leftHandAnchor[2] = leftBaseZ - leftPunchWave * 0.200f + rightPunchWave * 0.030f +
                if (leftPunchWave > 0f) fistImpactPulse * 0.022f else 0f

            val activeAnchor = if (rightPunchWave >= leftPunchWave) rightHandAnchor else leftHandAnchor
            impactWorldAnchor[0] = activeAnchor[0] + spec.impactOffsetX
            impactWorldAnchor[1] = activeAnchor[1] + spec.impactOffsetY
            impactWorldAnchor[2] = activeAnchor[2] + spec.impactOffsetZ
            return
        }

        val rightDrop = adsBlend * 0.008f
        val leftDrop = adsBlend * 0.022f

        val leftVerticalClearance = when (meshId) {
            WeaponVisualRegistry.MESH_MP5K -> 0.018f
            WeaponVisualRegistry.MESH_SCORPION_EVO3 -> 0.020f
            WeaponVisualRegistry.MESH_AK47 -> 0.026f
            else -> 0.023f
        }
        leftHandAnchor[0] = spec.gripOffsetX - 0.029f
        leftHandAnchor[1] = spec.gripOffsetY - leftVerticalClearance - leftDrop
        leftHandAnchor[2] = spec.gripOffsetZ + 0.004f

        when (meshId) {
            WeaponVisualRegistry.MESH_M1887 -> {
                rightHandAnchor[0] = 0.026f + leverCycleWave * 0.006f
                rightHandAnchor[1] = -0.078f - leverCycleWave * 0.045f - rightDrop
                rightHandAnchor[2] = 0.108f - leverCycleWave * 0.048f
            }
            WeaponVisualRegistry.MESH_BENELLI -> {
                rightHandAnchor[0] = 0.028f
                rightHandAnchor[1] = -0.094f - rightDrop
                rightHandAnchor[2] = 0.068f
            }
            WeaponVisualRegistry.MESH_M16 -> {
                rightHandAnchor[0] = 0.027f
                rightHandAnchor[1] = -0.092f - rightDrop
                rightHandAnchor[2] = 0.064f
            }
            WeaponVisualRegistry.MESH_AK47 -> {
                rightHandAnchor[0] = 0.027f
                rightHandAnchor[1] = -0.092f - rightDrop
                rightHandAnchor[2] = 0.062f
            }
            WeaponVisualRegistry.MESH_M24 -> {
                rightHandAnchor[0] = 0.026f + boltCycleWave * 0.012f
                rightHandAnchor[1] = -0.084f - boltCycleWave * 0.022f - rightDrop
                rightHandAnchor[2] = 0.066f + boltCycleWave * 0.032f
            }
            WeaponVisualRegistry.MESH_AWP -> {
                rightHandAnchor[0] = 0.026f + boltCycleWave * 0.012f
                rightHandAnchor[1] = -0.068f - boltCycleWave * 0.022f - rightDrop
                rightHandAnchor[2] = 0.068f + boltCycleWave * 0.032f
            }
            WeaponVisualRegistry.MESH_KAR98K -> {
                rightHandAnchor[0] = 0.026f + boltCycleWave * 0.012f
                rightHandAnchor[1] = -0.080f - boltCycleWave * 0.020f - rightDrop
                rightHandAnchor[2] = 0.066f + boltCycleWave * 0.030f
            }
            WeaponVisualRegistry.MESH_MP5K -> {
                rightHandAnchor[0] = 0.028f
                rightHandAnchor[1] = -0.095f - rightDrop
                rightHandAnchor[2] = 0.068f
            }
            WeaponVisualRegistry.MESH_CROSSBOW -> {
                rightHandAnchor[0] = 0.027f
                rightHandAnchor[1] = -0.090f - rightDrop
                rightHandAnchor[2] = 0.062f
            }
            WeaponVisualRegistry.MESH_AA12 -> {
                rightHandAnchor[0] = 0.027f
                rightHandAnchor[1] = -0.092f - rightDrop
                rightHandAnchor[2] = 0.064f
            }
            WeaponVisualRegistry.MESH_SCORPION_EVO3 -> {
                rightHandAnchor[0] = 0.027f
                rightHandAnchor[1] = -0.092f - rightDrop
                rightHandAnchor[2] = 0.064f
            }
            WeaponVisualRegistry.MESH_CETME_AMELI -> {
                rightHandAnchor[0] = 0.028f
                rightHandAnchor[1] = -0.094f - rightDrop
                rightHandAnchor[2] = 0.066f
            }
            WeaponVisualRegistry.MESH_BERETTA,
            WeaponVisualRegistry.MESH_GLOCK19 -> {
                rightHandAnchor[0] = spec.gripOffsetX + 0.024f
                rightHandAnchor[1] = spec.gripOffsetY - 0.016f - rightDrop
                rightHandAnchor[2] = spec.gripOffsetZ + 0.010f
            }
            WeaponVisualRegistry.MESH_UZI -> {
                rightHandAnchor[0] = spec.gripOffsetX + 0.026f
                rightHandAnchor[1] = spec.gripOffsetY - 0.010f - rightDrop
                rightHandAnchor[2] = spec.gripOffsetZ + 0.010f
            }
            WeaponVisualRegistry.MESH_KARAMBIT -> {
                rightHandAnchor[0] = spec.gripOffsetX + 0.022f
                rightHandAnchor[1] = spec.gripOffsetY - 0.020f - rightDrop
                rightHandAnchor[2] = spec.gripOffsetZ + 0.004f
            }
            WeaponVisualRegistry.MESH_MILITARY_KNIFE -> {
                rightHandAnchor[0] = spec.gripOffsetX + 0.022f
                rightHandAnchor[1] = spec.gripOffsetY - 0.020f - rightDrop
                rightHandAnchor[2] = spec.gripOffsetZ + 0.006f
            }
            else -> {
                rightHandAnchor[0] = spec.gripOffsetX + 0.026f
                rightHandAnchor[1] = spec.gripOffsetY - 0.024f - rightDrop
                rightHandAnchor[2] = spec.gripOffsetZ + 0.012f
            }
        }
        impactWorldAnchor[0] = spec.impactOffsetX
        impactWorldAnchor[1] = spec.impactOffsetY
        impactWorldAnchor[2] = spec.impactOffsetZ
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smoothStep01(t: Float): Float {
        val c = if (t < 0f) 0f else if (t > 1f) 1f else t
        return c * c * (3f - 2f * c)
    }

    private fun easeOutCubic(t: Float): Float {
        val c = if (t < 0f) 0f else if (t > 1f) 1f else t
        val inv = 1f - c
        return 1f - inv * inv * inv
    }

    private fun easeInOutQuad(t: Float): Float {
        val c = if (t < 0f) 0f else if (t > 1f) 1f else t
        return if (c < 0.5f) 2f * c * c else 1f - (-2f * c + 2f) * (-2f * c + 2f) * 0.5f
    }

    companion object {
        private const val PI_F: Float = 3.1415927f
        private const val HIP_OFFSET_X: Float = 0.24f
        private const val HIP_OFFSET_Y: Float = -0.25f
        private const val HIP_OFFSET_Z: Float = -0.44f
        private const val HIP_YAW_DEG: Float = 5.5f
        private const val HIP_ROLL_DEG: Float = -3.5f

        private const val FISTS_HIP_OFFSET_Y: Float = -0.215f
        private const val FISTS_HIP_OFFSET_Z: Float = -0.355f

        private const val VM_LIGHT_X: Float = 0.25f
        private const val VM_LIGHT_Y: Float = 0.78f
        private const val VM_LIGHT_Z: Float = 0.58f

        private fun smoothUnit(t: Float): Float {
            val c = if (t < 0f) 0f else if (t > 1f) 1f else t
            return c * c * (3f - 2f * c)
        }

        /**
         * Dip sutil vertical de cámara 1P durante la inserción de placa (cero allocs).
         */
        fun samplePlatingCameraDipY(progress: Float): Float {
            val p = if (progress < 0f) 0f else if (progress > 1f) 1f else progress
            return when {
                p < 0.28f -> -0.012f * smoothUnit(p / 0.28f)
                p < 0.72f -> {
                    val iu = (p - 0.28f) / 0.44f
                    val settle = if (iu > 0.58f) {
                        val bu = (iu - 0.58f) / 0.42f
                        sin((bu * PI_F).toDouble()).toFloat() * 0.010f
                    } else {
                        0f
                    }
                    -0.012f - 0.026f * sin((iu * PI_F).toDouble()).toFloat() + settle
                }
                else -> -0.012f * (1f - smoothUnit((p - 0.72f) / 0.28f))
            }
        }

        /**
         * Inclinación lateral (roll en grados) sutil de cámara 1P al insertar la placa en el portaplacas.
         */
        fun samplePlatingCameraRollDeg(progress: Float): Float {
            val p = if (progress < 0f) 0f else if (progress > 1f) 1f else progress
            return when {
                p < 0.28f -> 1.1f * smoothUnit(p / 0.28f)
                p < 0.72f -> {
                    val iu = (p - 0.28f) / 0.44f
                    1.1f + 1.5f * sin((iu * PI_F).toDouble()).toFloat()
                }
                else -> 1.1f * (1f - smoothUnit((p - 0.72f) / 0.28f))
            }
        }

        /**
         * Cabeceo (pitch en grados) sutil de cámara 1P hacia el pecho durante la fase de inserción.
         */
        fun samplePlatingCameraPitchDeg(progress: Float): Float {
            val p = if (progress < 0f) 0f else if (progress > 1f) 1f else progress
            return when {
                p < 0.28f -> -0.9f * smoothUnit(p / 0.28f)
                p < 0.72f -> {
                    val iu = (p - 0.28f) / 0.44f
                    val settle = if (iu > 0.60f) {
                        val bu = (iu - 0.60f) / 0.40f
                        sin((bu * PI_F).toDouble()).toFloat() * 0.75f
                    } else {
                        0f
                    }
                    -0.9f - 1.9f * sin((iu * PI_F).toDouble()).toFloat() + settle
                }
                else -> -0.9f * (1f - smoothUnit((p - 0.72f) / 0.28f))
            }
        }
    }
}
