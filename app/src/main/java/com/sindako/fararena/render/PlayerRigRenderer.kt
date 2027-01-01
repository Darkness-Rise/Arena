package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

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
    private val drumWorldMatrix: FloatArray = FloatArray(16)
    private val muzzleWorldMatrix: FloatArray = FloatArray(16)
    private val scaleScratchMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)
    private val vboIdsScratch: IntArray = IntArray(1)
    private val teamAnchorBuffer: FloatBuffer = buildTeamAnchorBuffer()
    private var teamAnchorVboId: Int = 0
    private var lastBoundTextureId: Int = -1

    fun resetTextureCache() {
        lastBoundTextureId = -1
    }

    fun uploadToGpu() {
        release()
        lastBoundTextureId = -1
        GLES20.glGenBuffers(1, vboIdsScratch, 0)
        teamAnchorVboId = vboIdsScratch[0]
        if (teamAnchorVboId == 0) return
        teamAnchorBuffer.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, teamAnchorVboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            teamAnchorBuffer.capacity() * PlayerRig.BYTES_PER_FLOAT,
            teamAnchorBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        lastBoundTextureId = -1
        if (teamAnchorVboId != 0) {
            vboIdsScratch[0] = teamAnchorVboId
            GLES20.glDeleteBuffers(1, vboIdsScratch, 0)
            teamAnchorVboId = 0
        }
    }

    fun isTeamIndicatorReady(): Boolean = teamAnchorVboId != 0

    fun bindTeamIndicatorBuffer(posHandle: Int) {
        if (teamAnchorVboId == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, teamAnchorVboId)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, 0)
    }

    /**
     * Dibuja luces de hombro (shoulder_L, shoulder_R) y franja pectoral (pecho) desde el VBO estático
     * compartido. Agnóstico a la skin, no modifica UV ni hitboxes, cero allocations por frame.
     */
    fun drawTeamIndicators(
        animator: PlayerAnimator,
        armModel: ArmModel,
        colorR: Float,
        colorG: Float,
        colorB: Float,
        vpMatrix: FloatArray,
        mvpHandle: Int,
        colorHandle: Int,
        showOverheadMarker: Boolean = false,
        markerWorldX: Float = 0f,
        markerWorldY: Float = 0f,
        markerWorldZ: Float = 0f
    ) {
        if (teamAnchorVboId == 0 || hasInvalidMatrix(vpMatrix)) return
        GLES20.glUniform3f(colorHandle, colorR, colorG, colorB)

        // Pecho (frontal y dorsal) en torsoMatrix
        if (!hasInvalidMatrix(animator.torsoMatrix)) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, animator.torsoMatrix, 0)
            if (!hasInvalidMatrix(mvpMatrix)) {
                GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, CHEST_STRIP_OFFSET, CHEST_STRIP_VERTS)
            }
        }

        val isSlim = armModel == ArmModel.SLIM
        val leftOffset = if (isSlim) SLIM_LEFT_OFFSET else CLASSIC_LEFT_OFFSET
        val rightOffset = if (isSlim) SLIM_RIGHT_OFFSET else CLASSIC_RIGHT_OFFSET

        // Hombro izquierdo (shoulder_L) en armLeftMatrix
        if (!hasInvalidMatrix(animator.armLeftMatrix)) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, animator.armLeftMatrix, 0)
            if (!hasInvalidMatrix(mvpMatrix)) {
                GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, leftOffset, SHOULDER_STRIP_VERTS)
            }
        }

        // Hombro derecho (shoulder_R) en armRightMatrix
        if (!hasInvalidMatrix(animator.armRightMatrix)) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, animator.armRightMatrix, 0)
            if (!hasInvalidMatrix(mvpMatrix)) {
                GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, rightOffset, SHOULDER_STRIP_VERTS)
            }
        }

        // Marcador flotante ligero sobre aliados (diamante 3D sin allocs)
        if (showOverheadMarker &&
            !markerWorldX.isNaN() && !markerWorldY.isNaN() && !markerWorldZ.isNaN()
        ) {
            Matrix.setIdentityM(scaleScratchMatrix, 0)
            Matrix.translateM(scaleScratchMatrix, 0, markerWorldX, markerWorldY, markerWorldZ)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, scaleScratchMatrix, 0)
            if (!hasInvalidMatrix(mvpMatrix)) {
                GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, ALLY_MARKER_OFFSET, ALLY_MARKER_VERTS)
            }
        }
    }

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
        rigTexCoordHandle: Int,
        rigTeamGlowHandle: Int = -1,
        teamGlowR: Float = 0f,
        teamGlowG: Float = 0f,
        teamGlowB: Float = 0f,
        teamGlowA: Float = 0f
    ) {
        if (!playerRig.isReady(armModel) || hasInvalidMatrix(vpMatrix)) return
        if (textureId != lastBoundTextureId) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            lastBoundTextureId = textureId
        }
        GLES20.glUniform3f(rigTintHandle, tintR, tintG, tintB)
        if (rigTeamGlowHandle >= 0) {
            GLES20.glUniform4f(rigTeamGlowHandle, teamGlowR, teamGlowG, teamGlowB, teamGlowA)
        }
        playerRig.bind(armModel, rigPosHandle, rigNormalHandle, rigTexCoordHandle)

        drawRigPart(animator.headMatrix, PlayerRig.IDX_HEAD, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        drawRigPart(animator.torsoMatrix, PlayerRig.IDX_TORSO, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        if (animator.elbowBendLeftDeg < -0.5f || animator.elbowBendLeftDeg > 0.5f) {
            drawRigPart(animator.armLeftMatrix, PlayerRig.IDX_UPPER_ARM_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
            drawRigPart(animator.forearmLeftMatrix, PlayerRig.IDX_FOREARM_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        } else {
            drawRigPart(animator.armLeftMatrix, PlayerRig.IDX_ARM_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        }
        if (animator.elbowBendRightDeg < -0.5f || animator.elbowBendRightDeg > 0.5f) {
            drawRigPart(animator.armRightMatrix, PlayerRig.IDX_UPPER_ARM_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
            drawRigPart(animator.forearmRightMatrix, PlayerRig.IDX_FOREARM_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        } else {
            drawRigPart(animator.armRightMatrix, PlayerRig.IDX_ARM_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        }
        if (animator.kneeBendLeftDeg < -0.5f || animator.kneeBendLeftDeg > 0.5f) {
            drawRigPart(animator.thighLeftMatrix, PlayerRig.IDX_THIGH_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
            drawRigPart(animator.shinLeftMatrix, PlayerRig.IDX_SHIN_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        } else {
            drawRigPart(animator.legLeftMatrix, PlayerRig.IDX_LEG_LEFT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        }
        if (animator.kneeBendRightDeg < -0.5f || animator.kneeBendRightDeg > 0.5f) {
            drawRigPart(animator.thighRightMatrix, PlayerRig.IDX_THIGH_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
            drawRigPart(animator.shinRightMatrix, PlayerRig.IDX_SHIN_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        } else {
            drawRigPart(animator.legRightMatrix, PlayerRig.IDX_LEG_RIGHT, drawOverlay, vpMatrix, rigModelHandle, rigMvpHandle)
        }
    }

    private fun drawRigPart(
        partMatrix: FloatArray,
        partIndex: Int,
        drawOverlay: Boolean,
        vpMatrix: FloatArray,
        rigModelHandle: Int,
        rigMvpHandle: Int
    ) {
        if (hasInvalidMatrix(partMatrix)) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, partMatrix, 0)
        if (hasInvalidMatrix(mvpMatrix)) return
        GLES20.glUniformMatrix4fv(rigModelHandle, 1, false, partMatrix, 0)
        GLES20.glUniformMatrix4fv(rigMvpHandle, 1, false, mvpMatrix, 0)
        playerRig.drawPart(partIndex, drawOverlay)
    }

    private fun hasInvalidMatrix(m: FloatArray): Boolean {
        for (i in 0 until 16) {
            val v = m[i]
            if (v.isNaN() || v.isInfinite()) return true
        }
        return false
    }

    /**
     * Calcula la matriz mundial final del arma en 3P (anclaje + rotación + escala dedicados a 3P)
     * en `outMatrix`, reutilizando `scaleScratchMatrix` (cero allocations).
     */
    fun computeThirdPersonWeaponWorldMatrix(
        handWeaponMatrix: FloatArray,
        spec: WeaponVisualSpec,
        outMatrix: FloatArray
    ) {
        Matrix.setIdentityM(scaleScratchMatrix, 0)
        if (spec.thirdPersonOffsetX != 0f || spec.thirdPersonOffsetY != 0f || spec.thirdPersonOffsetZ != 0f) {
            Matrix.translateM(
                scaleScratchMatrix, 0,
                spec.thirdPersonOffsetX,
                spec.thirdPersonOffsetY,
                spec.thirdPersonOffsetZ
            )
        }
        if (spec.thirdPersonRotYDeg != 0f) {
            Matrix.rotateM(scaleScratchMatrix, 0, spec.thirdPersonRotYDeg, 0f, 1f, 0f)
        }
        if (spec.thirdPersonRotXDeg != 0f) {
            Matrix.rotateM(scaleScratchMatrix, 0, spec.thirdPersonRotXDeg, 1f, 0f, 0f)
        }
        if (spec.thirdPersonRotZDeg != 0f) {
            Matrix.rotateM(scaleScratchMatrix, 0, spec.thirdPersonRotZDeg, 0f, 0f, 1f)
        }
        val scale = spec.thirdPersonScale * THIRD_PERSON_WEAPON_SCALE
        Matrix.scaleM(scaleScratchMatrix, 0, scale, scale, scale)
        Matrix.multiplyMM(outMatrix, 0, handWeaponMatrix, 0, scaleScratchMatrix, 0)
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
        if (hasInvalidMatrix(handWeaponMatrix) || hasInvalidMatrix(vpMatrix)) return
        computeThirdPersonWeaponWorldMatrix(handWeaponMatrix, spec, weaponWorldMatrix)
        if (hasInvalidMatrix(weaponWorldMatrix)) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, weaponWorldMatrix, 0)

        if (spec.useVertexColors) {
            GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)
        } else {
            GLES20.glUniform3f(weaponTintHandle, spec.fallbackColorR, spec.fallbackColorG, spec.fallbackColorB)
        }
        GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, weaponWorldMatrix, 0)
        GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
        weaponMeshBank.bindAndDraw(spec.meshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)

        val reloadMeshId = spec.reloadMeshId
        if (reloadMeshId != null) {
            Matrix.setIdentityM(scaleScratchMatrix, 0)
            Matrix.translateM(scaleScratchMatrix, 0, spec.reloadPivotX, spec.reloadPivotY, spec.reloadPivotZ)
            Matrix.multiplyMM(drumWorldMatrix, 0, weaponWorldMatrix, 0, scaleScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, drumWorldMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, drumWorldMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(reloadMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
        }

        val slideMeshId = spec.slideMeshId
        if (slideMeshId != null) {
            val tpSlideBackZ = if (muzzleFlash && muzzleFlashIntensity > 0.05f) {
                0.026f * muzzleFlashIntensity
            } else {
                0f
            }
            Matrix.setIdentityM(scaleScratchMatrix, 0)
            Matrix.translateM(
                scaleScratchMatrix, 0,
                spec.slidePivotX,
                spec.slidePivotY,
                spec.slidePivotZ + tpSlideBackZ
            )
            Matrix.multiplyMM(drumWorldMatrix, 0, weaponWorldMatrix, 0, scaleScratchMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, drumWorldMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, drumWorldMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            weaponMeshBank.bindAndDraw(slideMeshId, weaponPosHandle, weaponNormalHandle, weaponColorHandle)
        }

        if (muzzleFlash &&
            muzzleFlashIntensity > 0.01f &&
            WeaponVisualRegistry.hasMuzzleFlashMesh(spec.meshId) &&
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

    companion object {
        const val THIRD_PERSON_WEAPON_SCALE: Float = 1.50f

        private const val SHOULDER_STRIP_VERTS: Int = 12
        private const val CHEST_STRIP_VERTS: Int = 12
        private const val ALLY_MARKER_VERTS: Int = 24
        private const val CLASSIC_LEFT_OFFSET: Int = 0
        private const val CLASSIC_RIGHT_OFFSET: Int = 12
        private const val SLIM_LEFT_OFFSET: Int = 24
        private const val SLIM_RIGHT_OFFSET: Int = 36
        private const val CHEST_STRIP_OFFSET: Int = 48
        private const val ALLY_MARKER_OFFSET: Int = 60
        private const val TOTAL_TEAM_ANCHOR_VERTS: Int = 84

        private fun appendQuad(
            out: FloatArray,
            idx: Int,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float
        ): Int {
            var p = idx
            out[p++] = x0; out[p++] = y0; out[p++] = z0
            out[p++] = x1; out[p++] = y1; out[p++] = z1
            out[p++] = x2; out[p++] = y2; out[p++] = z2
            out[p++] = x0; out[p++] = y0; out[p++] = z0
            out[p++] = x2; out[p++] = y2; out[p++] = z2
            out[p++] = x3; out[p++] = y3; out[p++] = z3
            return p
        }

        private fun appendShoulderBeacons(
            out: FloatArray,
            startIdx: Int,
            armHalfW: Float,
            sideSign: Float
        ): Int {
            val u = PlayerRig.UNIT
            val outerX = sideSign * (armHalfW + 0.42f * u)
            val innerTopX = sideSign * (0.45f * u)
            val topY = 2.40f * u
            val sideBotY = 0.50f * u
            val zHalf = 1.65f * u
            val xMin = if (outerX < innerTopX) outerX else innerTopX
            val xMax = if (outerX > innerTopX) outerX else innerTopX
            var p = startIdx
            // Franja superior (charretera / hombro)
            p = appendQuad(
                out, p,
                xMin, topY, -zHalf,
                xMax, topY, -zHalf,
                xMax, topY, zHalf,
                xMin, topY, zHalf
            )
            // Franja lateral exterior (alta visibilidad de perfil y frente)
            p = appendQuad(
                out, p,
                outerX, sideBotY, -zHalf,
                outerX, sideBotY, zHalf,
                outerX, topY, zHalf,
                outerX, topY, -zHalf
            )
            return p
        }

        private fun buildTeamAnchorBuffer(): FloatBuffer {
            val u = PlayerRig.UNIT
            val verts = FloatArray(TOTAL_TEAM_ANCHOR_VERTS * 3)
            var p = 0
            // CLASSIC shoulder_L (-X) y shoulder_R (+X)
            p = appendShoulderBeacons(verts, p, 2.0f * u, -1.0f)
            p = appendShoulderBeacons(verts, p, 2.0f * u, 1.0f)
            // SLIM shoulder_L (-X) y shoulder_R (+X)
            p = appendShoulderBeacons(verts, p, 1.5f * u, -1.0f)
            p = appendShoulderBeacons(verts, p, 1.5f * u, 1.0f)
            // Pecho (frontal -Z y dorsal +Z sobre ambos modelos, fuera del overlay 2.25u)
            val chestHalfW = 2.25f * u
            val chestBotY = 8.95f * u
            val chestTopY = 9.75f * u
            val chestZ = 2.42f * u
            p = appendQuad(
                verts, p,
                -chestHalfW, chestBotY, -chestZ,
                chestHalfW, chestBotY, -chestZ,
                chestHalfW, chestTopY, -chestZ,
                -chestHalfW, chestTopY, -chestZ
            )
            p = appendQuad(
                verts, p,
                chestHalfW, chestBotY, chestZ,
                -chestHalfW, chestBotY, chestZ,
                -chestHalfW, chestTopY, chestZ,
                chestHalfW, chestTopY, chestZ
            )
            // Diamante ligero sobre cabeza para identificar aliados
            p = appendOverheadDiamond(verts, p, halfW = 0.14f, halfH = 0.19f)
            val buf = ByteBuffer.allocateDirect(verts.size * PlayerRig.BYTES_PER_FLOAT)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            buf.put(verts)
            buf.position(0)
            return buf
        }

        private fun appendTri(
            out: FloatArray,
            idx: Int,
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float
        ): Int {
            var p = idx
            out[p++] = x0; out[p++] = y0; out[p++] = z0
            out[p++] = x1; out[p++] = y1; out[p++] = z1
            out[p++] = x2; out[p++] = y2; out[p++] = z2
            return p
        }

        private fun appendOverheadDiamond(
            out: FloatArray,
            startIdx: Int,
            halfW: Float,
            halfH: Float
        ): Int {
            var p = startIdx
            // 4 caras superiores
            p = appendTri(out, p, 0f, halfH, 0f, halfW, 0f, 0f, 0f, 0f, halfW)
            p = appendTri(out, p, 0f, halfH, 0f, 0f, 0f, halfW, -halfW, 0f, 0f)
            p = appendTri(out, p, 0f, halfH, 0f, -halfW, 0f, 0f, 0f, 0f, -halfW)
            p = appendTri(out, p, 0f, halfH, 0f, 0f, 0f, -halfW, halfW, 0f, 0f)
            // 4 caras inferiores
            p = appendTri(out, p, 0f, -halfH, 0f, 0f, 0f, halfW, halfW, 0f, 0f)
            p = appendTri(out, p, 0f, -halfH, 0f, -halfW, 0f, 0f, 0f, 0f, halfW)
            p = appendTri(out, p, 0f, -halfH, 0f, 0f, 0f, -halfW, -halfW, 0f, 0f)
            p = appendTri(out, p, 0f, -halfH, 0f, halfW, 0f, 0f, 0f, 0f, -halfW)
            return p
        }
    }
}
