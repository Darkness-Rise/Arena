package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel

/**
 * Renderizador en tercera persona para personajes tipo Minecraft y el arma modular
 * que portan los jugadores remotos, el bot offline o el jugador local en vista 3P.
 *
 * Cero asignaciones de memoria durante `onDrawFrame`.
 */
class PlayerRigRenderer(
    private val playerRig: PlayerRig,
    private val weaponMeshBank: WeaponMeshBank
) {

    // Matrices preasignadas reutilizadas cada frame (cero allocations)
    private val weaponWorldMatrix: FloatArray = FloatArray(16)
    private val muzzleWorldMatrix: FloatArray = FloatArray(16)
    private val scaleScratchMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    fun drawCharacter(
        animator: PlayerAnimator,
        armModel: ArmModel,
        textureId: Int,
        drawOverlay: Boolean,
        tintR: Float,
        tintG: Float,
        tintB: Float,
        vpMatrix: FloatArray,
        rigModelHandle: Int,
        rigMvpHandle: Int,
        rigTintHandle: Int,
        rigPosHandle: Int,
        rigNormalHandle: Int,
        rigTexCoordHandle: Int
    ) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform3f(rigTintHandle, tintR, tintG, tintB)
        playerRig.bind(armModel, rigPosHandle, rigNormalHandle, rigTexCoordHandle)

        drawRigPart(animator.headMatrix, PlayerRig.IDX_HEAD, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.torsoMatrix, PlayerRig.IDX_TORSO, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.armLeftMatrix, PlayerRig.IDX_ARM_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.armRightMatrix, PlayerRig.IDX_ARM_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.legLeftMatrix, PlayerRig.IDX_LEG_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.legRightMatrix, PlayerRig.IDX_LEG_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
    }

    private fun drawRigPart(
        partMatrix: FloatArray,
        partIndex: Int,
        drawOverlay: Boolean,
        vpMatrix: FloatArray,
        rigModelHandle: Int,
        rigMvpHandle: Int
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, partMatrix, 0)
        GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, partMatrix, 0)
        GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
        playerRig.drawPart(partIndex, drawOverlay)
    }

    fun drawThirdPersonWeapon(
        handWeaponMatrix: FloatArray,
        spec: WeaponVisualSpec,
        muzzleFlash: Boolean,
        vpMatrix: FloatArray,
        weaponModelHandle: Int,
        weaponMvpHandle: Int,
        weaponTintHandle: Int,
        weaponPosHandle: Int,
        weaponNormalHandle: Int,
        weaponColorHandle: Int,
        weaponProgramHandle: Int = 0,
        fxProgramHandle: Int = 0,
        fxMvpHandle: Int = 0,
        fxColorScaleHandle: Int = 0,
        fxPosHandle: Int = 0,
        fxColorHandle: Int = 0,
        muzzleFlashIntensity: Float = 1.0f
    ) {
        if (spec.meshId == WeaponVisualRegistry.MESH_FISTS) return
        Matrix.setIdentityM(scaleScratchMatrix, 0)
        Matrix.scaleM(
            scaleScratchMatrix, 0,
            spec.thirdPersonScale,
            spec.thirdPersonScale,
            spec.thirdPersonScale
        )
        Matrix.multiplyMM(weaponWorldMatrix, 0, handWeaponMatrix, 0, scaleScratchMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, weaponWorldMatrix, 0)

        if (spec.useVertexColors) {
            GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
        } else {
            GLES20.glUniform3f(weaponTintHandle, spec.fallbackColorR, spec.fallbackColorG, spec.fallbackColorB)
        }
        GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, weaponWorldMatrix, 0)
        GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
        weaponMeshBank.bindAndDraw(spec.meshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

        if (muzzleFlash &&
            muzzleFlashIntensity > 0.01f &&
            WeaponVisualRegistry.isFirearmMesh(spec.meshId) &&
            fxProgramHandle != 0
        ) {
            Matrix.setIdentityM(scaleScratchMatrix, 0)
            Matrix.translateM(scaleScratchMatrix, 0, spec.muzzleOffsetX, spec.muzzleOffsetY, spec.muzzleOffsetZ)
            Matrix.multiplyMM(muzzleWorldMatrix, 0, weaponWorldMatrix, 0, scaleScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, muzzleWorldMatrix, 0)

            GLES20.glDisableVertexAttribArray(weaponColorHandle)
            GLES20.glDisableVertexAttribArray(weaponNormalHandle)
            GLES20.glDisableVertexAttribArray(weaponPosHandle)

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

            if (weaponProgramHandle != 0) {
                GLES20.glUseProgram(weaponProgramHandle)
            }
            GLES20.glEnableVertexAttribArray(weaponPosHandle)
            GLES20.glEnableVertexAttribArray(weaponNormalHandle)
            GLES20.glEnableVertexAttribArray(weaponColorHandle)
        }
    }
}
