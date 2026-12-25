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

    // Matrices preasignadas reutilizadas cada frame (cero allocations)
    private val vmArmMatrix: FloatArray = FloatArray(16)
    private val vmLeftArmMatrix: FloatArray = FloatArray(16)
    private val vmWeaponPoseMatrix: FloatArray = FloatArray(16)
    private val vmWeaponMatrix: FloatArray = FloatArray(16)
    private val vmMuzzleMatrix: FloatArray = FloatArray(16)
    private val vmScratchMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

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
        shotCycleProgress: Float = 0f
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

        // Ciclo de corte cuerpo a cuerpo y giro en el anillo para Karambit / Cuchillo militar (cero allocations)
        val isKarambit = spec.meshId == WeaponVisualRegistry.MESH_KARAMBIT
        val isMilitaryKnife = spec.meshId == WeaponVisualRegistry.MESH_MILITARY_KNIFE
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

        val wx = lerp(HIP_OFFSET_X, spec.adsOffsetX, adsBlend) -
            leverCycleWave * 0.020f * (1f - adsBlend * 0.5f) -
            boltCycleWave * 0.014f * (1f - adsBlend * 0.6f) -
            karambitSlashWave * 0.145f -
            knifeSlashWave * 0.130f
        val wy = lerp(HIP_OFFSET_Y, spec.adsOffsetY, adsBlend) + bob + swapDip + reloadDip -
            leverCycleWave * 0.018f -
            boltCycleWave * 0.016f * (1f - adsBlend * 0.6f) -
            karambitSlashWave * 0.036f -
            knifeSlashWave * 0.022f
        val wz = lerp(HIP_OFFSET_Z, spec.adsOffsetZ, adsBlend) + recoilZ +
            leverCycleWave * 0.026f +
            boltCycleWave * 0.020f -
            karambitSlashWave * 0.095f -
            knifeSlashWave * 0.155f
        val wyaw = lerp(HIP_YAW_DEG, 0f, adsBlend) +
            meleeGuardYaw +
            leverCycleWave * 5.0f +
            boltCycleWave * 4.5f * (1f - adsBlend * 0.6f) +
            karambitSlashWave * 42.0f +
            knifeSlashWave * 30.0f
        val wroll = lerp(HIP_ROLL_DEG, 0f, adsBlend) +
            meleeGuardRoll -
            leverCycleWave * (15.0f - adsBlend * 7.0f) +
            boltCycleWave * (12.0f - adsBlend * 6.0f) +
            karambitSlashWave * 36.0f +
            knifeSlashWave * 24.0f
        val wpitch = recoilPitch * 0.45f + reloadPitch +
            meleeGuardPitch +
            leverCycleWave * 10.5f +
            boltCycleWave * 6.0f * (1f - adsBlend * 0.6f) -
            karambitSlashWave * 34.0f -
            knifeSlashWave * 26.0f

        // Pose del arma sin escala para anclaje anatómico de brazos 1:1
        Matrix.setIdentityM(vmWeaponPoseMatrix, 0)
        Matrix.translateM(vmWeaponPoseMatrix, 0, wx, wy, wz)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wyaw, 0f, 1f, 0f)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wpitch, 1f, 0f, 0f)
        Matrix.rotateM(vmWeaponPoseMatrix, 0, wroll, 0f, 0f, 1f)

        // Matriz final del arma con escala de especificación (incluye giro sobre el anillo en Karambit)
        Matrix.setIdentityM(vmScratchMatrix, 0)
        if (karambitDrawSpinDeg != 0f) {
            Matrix.translateM(vmScratchMatrix, 0, 0f, 0.014f * spec.scale, 0.114f * spec.scale)
            Matrix.rotateM(vmScratchMatrix, 0, karambitDrawSpinDeg, 1f, 0f, 0f)
            Matrix.translateM(vmScratchMatrix, 0, 0f, -0.014f * spec.scale, -0.114f * spec.scale)
        }
        Matrix.scaleM(vmScratchMatrix, 0, spec.scale, spec.scale, spec.scale)
        Matrix.multiplyMM(vmWeaponMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)

        // 1. Brazos Minecraft (derecho en empuñadura, izquierdo en foregrip vertical)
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

        // Brazo derecho anclado a la empuñadura o al aro de la palanca
        val rightX: Float
        val rightY: Float
        val rightZ: Float
        when (spec.meshId) {
            WeaponVisualRegistry.MESH_M1887 -> {
                rightX = 0.008f
                rightY = -0.072f - leverCycleWave * 0.045f
                rightZ = 0.118f - leverCycleWave * 0.048f
            }
            WeaponVisualRegistry.MESH_BENELLI -> {
                rightX = 0.015f
                rightY = -0.092f
                rightZ = 0.056f
            }
            WeaponVisualRegistry.MESH_M16 -> {
                rightX = 0.015f
                rightY = -0.086f
                rightZ = 0.052f
            }
            WeaponVisualRegistry.MESH_BERETTA -> {
                rightX = 0.014f
                rightY = spec.gripOffsetY
                rightZ = spec.gripOffsetZ
            }
            WeaponVisualRegistry.MESH_AK47 -> {
                rightX = 0.014f
                rightY = -0.088f
                rightZ = 0.048f
            }
            WeaponVisualRegistry.MESH_KARAMBIT -> {
                rightX = 0.012f
                rightY = spec.gripOffsetY
                rightZ = spec.gripOffsetZ
            }
            WeaponVisualRegistry.MESH_M24 -> {
                rightX = 0.014f
                rightY = -0.074f - boltCycleWave * 0.022f
                rightZ = 0.058f + boltCycleWave * 0.032f
            }
            WeaponVisualRegistry.MESH_AWP -> {
                rightX = 0.014f
                rightY = -0.068f - boltCycleWave * 0.022f
                rightZ = 0.064f + boltCycleWave * 0.032f
            }
            WeaponVisualRegistry.MESH_MILITARY_KNIFE -> {
                rightX = 0.012f
                rightY = spec.gripOffsetY
                rightZ = spec.gripOffsetZ
            }
            WeaponVisualRegistry.MESH_UZI -> {
                rightX = 0.014f
                rightY = spec.gripOffsetY
                rightZ = spec.gripOffsetZ
            }
            else -> {
                rightX = RIGHT_GRIP_ANCHOR_X
                rightY = RIGHT_GRIP_ANCHOR_Y
                rightZ = RIGHT_GRIP_ANCHOR_Z
            }
        }
        Matrix.setIdentityM(vmScratchMatrix, 0)
        Matrix.translateM(
            vmScratchMatrix, 0,
            rightX * spec.scale,
            rightY * spec.scale,
            rightZ * spec.scale
        )
        Matrix.rotateM(vmScratchMatrix, 0, 14f - adsBlend * 4f, 0f, 1f, 0f)
        Matrix.rotateM(vmScratchMatrix, 0, 106f + leverCycleWave * 16f, 1f, 0f, 0f)
        Matrix.translateM(vmScratchMatrix, 0, 0f, -PlayerRig.HAND_OFFSET_Y, 0f)
        Matrix.multiplyMM(vmArmMatrix, 0, vmWeaponPoseMatrix, 0, vmScratchMatrix, 0)

        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmArmMatrix, 0)
        GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, vmArmMatrix, 0)
        GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
        playerRig.drawPart(PlayerRig.IDX_ARM_RIGHT, overlayEnabled)

        // Brazo izquierdo anclado al foregrip vertical si el arma lo posee (ej. MP5K)
        if (spec.hasVerticalForegrip) {
            val leftDrop = adsBlend * 0.035f
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(
                vmScratchMatrix, 0,
                (spec.gripOffsetX - 0.012f) * spec.scale,
                (spec.gripOffsetY - leftDrop) * spec.scale,
                spec.gripOffsetZ * spec.scale
            )
            Matrix.rotateM(vmScratchMatrix, 0, -18f + adsBlend * 4f, 0f, 1f, 0f)
            Matrix.rotateM(vmScratchMatrix, 0, 108f, 1f, 0f, 0f)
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
        weaponMeshBank.bindAndDraw(spec.meshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

        // 3. Fogonazo en la punta del cañón / supresor
        if (muzzleFlash) {
            Matrix.setIdentityM(vmScratchMatrix, 0)
            Matrix.translateM(vmScratchMatrix, 0, spec.muzzleOffsetX, spec.muzzleOffsetY, spec.muzzleOffsetZ)
            Matrix.multiplyMM(vmMuzzleMatrix, 0, vmWeaponMatrix, 0, vmScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, vmMuzzleMatrix, 0)

            GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, vmMuzzleMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(
                WeaponMeshBank.MESH_MUZZLE_FLASH,
                weaponPosHandle,
                weaponNormalHandle,
                weaponColorHandle
            )
        }

        GLES20.glDisableVertexAttribArray(weaponColorHandle)
        GLES20.glDisableVertexAttribArray(weaponNormalHandle)
        GLES20.glDisableVertexAttribArray(weaponPosHandle)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private companion object {
        const val HIP_OFFSET_X: Float = 0.24f
        const val HIP_OFFSET_Y: Float = -0.25f
        const val HIP_OFFSET_Z: Float = -0.44f
        const val HIP_YAW_DEG: Float = 5.5f
        const val HIP_ROLL_DEG: Float = -3.5f

        const val RIGHT_GRIP_ANCHOR_X: Float = 0.016f
        const val RIGHT_GRIP_ANCHOR_Y: Float = -0.105f
        const val RIGHT_GRIP_ANCHOR_Z: Float = -0.015f

        const val VM_LIGHT_X: Float = 0.25f
        const val VM_LIGHT_Y: Float = 0.78f
        const val VM_LIGHT_Z: Float = 0.58f
    }
}
