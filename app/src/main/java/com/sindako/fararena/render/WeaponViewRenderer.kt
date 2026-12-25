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
    private val vmMuzzleMatrix: FloatArray = FloatArray(16)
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
        muzzleFlashRollDeg: Float = 0f
    ) {
        // Limpiar profundidad para evitar clipping del viewmodel contra paredes cercanas
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)

        val bob = animator.bobY * (0.45f - adsBlend * 0.30f)
        val recoilZ = animator.recoilZ * (0.90f - adsBlend * 0.40f)
        val recoilPitch = animator.recoilPitchDeg * (0.70f - adsBlend * 0.40f)
        val swapDip = if (swapAnimTimer > 0f) -(swapAnimTimer / 0.22f) * 0.22f else 0f
        val reloadDip = if (isReloading) -0.15f else 0f
        val reloadPitch = if (isReloading) -16f else 0f

        // Ciclo de palanca de acción para M1887 entre disparos (sin allocations)
        var leverCycleWave = 0f
        if (spec.meshId == WeaponVisualRegistry.MESH_M1887 && !isReloading && shotCycleProgress > 0.08f && shotCycleProgress < 0.84f) {
            val norm = (shotCycleProgress - 0.08f) / 0.76f
            leverCycleWave = sin((norm * Math.PI).toFloat().toDouble()).toFloat()
        }

        // Ciclo de cerrojo para francotiradores M24 / AWP entre disparos (sin allocations)
        var boltCycleWave = 0f
        if ((spec.meshId == WeaponVisualRegistry.MESH_M24 || spec.meshId == WeaponVisualRegistry.MESH_AWP) &&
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
        val rightPunchWave = if (isFists && fistsRightActive) fistsPunchWave else 0f
        val leftPunchWave = if (isFists && !fistsRightActive) fistsPunchWave else 0f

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
        if (isFists) {
            wx = 0f
            wy = lerp(FISTS_HIP_OFFSET_Y, spec.adsOffsetY, adsBlend) + bob * 0.85f + swapDip - fistImpactPulse * 0.010f
            wz = lerp(FISTS_HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend) + recoilZ * 0.35f + fistImpactPulse * 0.018f
            wyaw = 0f
            wroll = 0f
            wpitch = recoilPitch * 0.20f + reloadPitch
        } else {
            wx = lerp(HIP_OFFSET_X, spec.adsOffsetX, adsBlend) -
                leverCycleWave * 0.020f * (1f - adsBlend * 0.5f) -
                boltCycleWave * 0.014f * (1f - adsBlend * 0.6f) -
                karambitSlashWave * 0.145f -
                knifeSlashWave * 0.130f
            wy = lerp(HIP_OFFSET_Y, spec.adsOffsetY, adsBlend) + bob + swapDip + reloadDip -
                leverCycleWave * 0.018f -
                boltCycleWave * 0.016f * (1f - adsBlend * 0.6f) -
                karambitSlashWave * 0.036f -
                knifeSlashWave * 0.022f
            wz = lerp(HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend) + recoilZ +
                leverCycleWave * 0.026f +
                boltCycleWave * 0.020f -
                karambitSlashWave * 0.095f -
                knifeSlashWave * 0.155f
            wyaw = lerp(HIP_YAW_DEG, 0f, adsBlend) +
                meleeGuardYaw +
                leverCycleWave * 5.0f +
                boltCycleWave * 4.5f * (1f - adsBlend * 0.6f) +
                karambitSlashWave * 42.0f +
                knifeSlashWave * 30.0f
            wroll = lerp(HIP_ROLL_DEG, 0f, adsBlend) +
                meleeGuardRoll -
                leverCycleWave * (15.0f - adsBlend * 7.0f) +
                boltCycleWave * (12.0f - adsBlend * 6.0f) +
                karambitSlashWave * 36.0f +
                knifeSlashWave * 24.0f
            wpitch = recoilPitch * 0.45f + reloadPitch +
                meleeGuardPitch +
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
                Matrix.translateM(vmScratchMatrix, 0, 0f, 0.014f * spec.scale, 0.114f * spec.scale)
                Matrix.rotateM(vmScratchMatrix, 0, karambitDrawSpinDeg, 1f, 0f, 0f)
                Matrix.translateM(vmScratchMatrix, 0, 0f, -0.014f * spec.scale, -0.114f * spec.scale)
            }
            Matrix.scaleM(vmScratchMatrix, 0, spec.scale, spec.scale, spec.scale)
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

        GLES20.glUseProgram(rigProgramHandle)
        GLES20.glUniform3f(rigLightDirHandle, VM_LIGHT_X, VM_LIGHT_Y, VM_LIGHT_Z)
        GLES20.glUniform3f(
            rigTintHandle,
            if (shieldActive) 0.80f + 0.12f * shieldPulse else 1.0f,
            if (shieldActive) 0.95f + 0.14f * shieldPulse else 1.0f,
            if (shieldActive) 1.32f + 0.16f * shieldPulse else 1.0f
        )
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
            rightHandAnchor[0] * spec.scale,
            rightHandAnchor[1] * spec.scale,
            rightHandAnchor[2] * spec.scale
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

        // Brazo izquierdo anclado a leftHandAnchor cuando el arma lleva empuñadura/guardamanos delantero o en guardia de puños
        if (spec.hasVerticalForegrip) {
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(
                vmScratchMatrix, 0,
                leftHandAnchor[0] * spec.scale,
                leftHandAnchor[1] * spec.scale,
                leftHandAnchor[2] * spec.scale
            )
            if (isFists) {
                val leftYaw = (-18f - adsBlend * 6f) - leftPunchWave * 14f
                val leftPitch = (104f - adsBlend * 4f) - leftPunchWave * 10f + rightPunchWave * 6f
                val leftKnuckleTwist = (18f + adsBlend * 10f) + leftPunchWave * 26f
                Matrix.rotateM(vmScratchMatrix, 0, leftYaw, 0f, 1f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, leftPitch, 1f, 0f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, leftKnuckleTwist, 0f, 1f, 0f)
            } else {
                Matrix.rotateM(vmScratchMatrix, 0, -20f + adsBlend * 4f, 0f, 1f, 0f)
                Matrix.rotateM(vmScratchMatrix, 0, 118f, 1f, 0f, 0f)
            }
            Matrix.scaleM(vmScratchMatrix, 0, armCrossScale, fpHandScale, armCrossScale)
            Matrix.translateM(vmScratchMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
            Matrix.multiplyMM(vmLeftArmMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)

            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmLeftArmMatrix, 0)
            GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, vmLeftArmMatrix, 0)
            GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
            playerRig.drawPart(PlayerRig.IDX_ARM_LEFT, overlayEnabled)
        }

        GLES20.glDisableVertexAttribArray(rigTexCoordHandle)
        GLES20.glDisableVertexAttribArray(rigNormalHandle)
        GLES20.glDisableVertexAttribArray(rigPosHandle)

        if (isFists) {
            return
        }

        // 2. Malla estática del arma (MP5K modular o fallback)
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
        GLES20.glDisableVertexAttribArray(weaponColorHandle)
        GLES20.glDisableVertexAttribArray(weaponNormalHandle)
        GLES20.glDisableVertexAttribArray(weaponPosHandle)

        // 3. Fogonazo pequeño en estrella/cruz anclado estrictamente a muzzleOffset (solo armas de fuego)
        if (muzzleFlash &&
            muzzleFlashIntensity > 0.01f &&
            WeaponVisualRegistry.isFirearmMesh(spec.meshId) &&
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
            WeaponVisualRegistry.MESH_MP5K -> {
                rightHandAnchor[0] = 0.028f
                rightHandAnchor[1] = -0.095f - rightDrop
                rightHandAnchor[2] = 0.068f
            }
            WeaponVisualRegistry.MESH_BERETTA -> {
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

    private companion object {
        const val HIP_OFFSET_X: Float = 0.24f
        const val HIP_OFFSET_Y: Float = -0.25f
        const val HIP_OFFSET_Z: Float = -0.44f
        const val HIP_YAW_DEG: Float = 5.5f
        const val HIP_ROLL_DEG: Float = -3.5f

        const val FISTS_HIP_OFFSET_Y: Float = -0.215f
        const val FISTS_HIP_OFFSET_Z: Float = -0.355f

        const val VM_LIGHT_X: Float = 0.25f
        const val VM_LIGHT_Y: Float = 0.78f
        const val VM_LIGHT_Z: Float = 0.58f
    }
}
