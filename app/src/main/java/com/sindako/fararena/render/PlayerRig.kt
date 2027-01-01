package com.sindako.fararena.render

import android.opengl.GLES20
import com.sindako.fararena.PlayerState
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.MinecraftSkinMapper.BodyPart
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Geometría articulada tipo Minecraft (6 partes + capas overlay opcionales)
 * precompilada en VBOs estáticos de OpenGL ES 2.0.
 *
 * Cero asignaciones de memoria durante `onDrawFrame`.
 */
class PlayerRig {

    private var classicVboId: Int = 0
    private var slimVboId: Int = 0

    // Preasignados: 14 partes base + 14 partes overlay = 28 cajas * 36 vértices * 8 floats
    private val classicBuffer: FloatBuffer = buildRigBuffer(ArmModel.CLASSIC)
    private val slimBuffer: FloatBuffer = buildRigBuffer(ArmModel.SLIM)

    fun uploadToGpu() {
        release()
        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        classicVboId = ids[0]
        slimVboId = ids[1]

        uploadStaticVbo(classicVboId, classicBuffer)
        uploadStaticVbo(slimVboId, slimBuffer)
    }

    fun release() {
        if (classicVboId != 0 || slimVboId != 0) {
            val ids = intArrayOf(classicVboId, slimVboId)
            GLES20.glDeleteBuffers(2, ids, 0)
            classicVboId = 0
            slimVboId = 0
        }
    }

    fun isReady(armModel: ArmModel): Boolean {
        val vbo = if (armModel == ArmModel.SLIM) slimVboId else classicVboId
        return vbo != 0
    }

    fun bind(armModel: ArmModel, positionHandle: Int, normalHandle: Int, texCoordHandle: Int) {
        val vbo = if (armModel == ArmModel.SLIM) slimVboId else classicVboId
        if (vbo == 0) return
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glVertexAttribPointer(
            positionHandle,
            3,
            GLES20.GL_FLOAT,
            false,
            STRIDE_BYTES,
            0
        )
        GLES20.glVertexAttribPointer(
            normalHandle,
            3,
            GLES20.GL_FLOAT,
            false,
            STRIDE_BYTES,
            NORMAL_OFFSET_BYTES
        )
        GLES20.glVertexAttribPointer(
            texCoordHandle,
            2,
            GLES20.GL_FLOAT,
            false,
            STRIDE_BYTES,
            TEXCOORD_OFFSET_BYTES
        )
    }

    fun drawPart(partIndex: Int, drawOverlay: Boolean) {
        if (partIndex !in 0 until PART_COUNT) return
        val baseOffset = partIndex * BOX_VERTEX_COUNT
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, baseOffset, BOX_VERTEX_COUNT)
        if (drawOverlay) {
            val overlayOffset = (PART_COUNT + partIndex) * BOX_VERTEX_COUNT
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, overlayOffset, BOX_VERTEX_COUNT)
        }
    }

    private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
        if (vboId == 0 || data.capacity() <= 0) return
        data.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            data.capacity() * BYTES_PER_FLOAT,
            data,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun buildRigBuffer(armModel: ArmModel): FloatBuffer {
        val totalVertices = PART_COUNT * 2 * BOX_VERTEX_COUNT
        val arr = FloatArray(totalVertices * FLOATS_PER_VERTEX)
        var idx = 0

        val armHalfW = armModel.widthPx * 0.5f * UNIT

        // Capa base (índices 0..13)
        idx = appendHead(arr, idx, armModel, false, 0f)
        idx = appendTorso(arr, idx, armModel, false, 0f)
        idx = appendArm(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, false, 0f)
        idx = appendArm(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, false, 0f)
        idx = appendLeg(arr, idx, BodyPart.LEG_LEFT, armModel, false, 0f)
        idx = appendLeg(arr, idx, BodyPart.LEG_RIGHT, armModel, false, 0f)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_LEFT, armModel, false, 0f, isLowerShin = false)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_LEFT, armModel, false, 0f, isLowerShin = true)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_RIGHT, armModel, false, 0f, isLowerShin = false)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_RIGHT, armModel, false, 0f, isLowerShin = true)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, false, 0f, isLowerForearm = false)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, false, 0f, isLowerForearm = true)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, false, 0f, isLowerForearm = false)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, false, 0f, isLowerForearm = true)

        // Capa exterior / overlay (índices 14..27)
        idx = appendHead(arr, idx, armModel, true, HEAD_OVERLAY_INFLATE)
        idx = appendTorso(arr, idx, armModel, true, BODY_OVERLAY_INFLATE)
        idx = appendArm(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE)
        idx = appendArm(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE)
        idx = appendLeg(arr, idx, BodyPart.LEG_LEFT, armModel, true, BODY_OVERLAY_INFLATE)
        idx = appendLeg(arr, idx, BodyPart.LEG_RIGHT, armModel, true, BODY_OVERLAY_INFLATE)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_LEFT, armModel, true, BODY_OVERLAY_INFLATE, isLowerShin = false)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_LEFT, armModel, true, BODY_OVERLAY_INFLATE, isLowerShin = true)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_RIGHT, armModel, true, BODY_OVERLAY_INFLATE, isLowerShin = false)
        idx = appendLegHalf(arr, idx, BodyPart.LEG_RIGHT, armModel, true, BODY_OVERLAY_INFLATE, isLowerShin = true)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE, isLowerForearm = false)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_LEFT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE, isLowerForearm = true)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE, isLowerForearm = false)
        idx = appendArmHalf(arr, idx, BodyPart.ARM_RIGHT, armModel, armHalfW, true, BODY_OVERLAY_INFLATE, isLowerForearm = true)

        for (i in 0 until idx) {
            val f = arr[i]
            if (f.isNaN() || f.isInfinite()) {
                arr[i] = 0f
            }
        }
        val bb = ByteBuffer.allocateDirect(idx * BYTES_PER_FLOAT)
        bb.order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(arr, 0, idx)
        fb.position(0)
        return fb
    }

    private fun appendHead(
        out: FloatArray,
        start: Int,
        armModel: ArmModel,
        overlay: Boolean,
        inflate: Float
    ): Int {
        // Pivote en la base del cuello (0, 0, 0)
        val hw = 4f * UNIT + inflate
        val h = 8f * UNIT
        return MinecraftSkinMapper.appendBoxVertices(
            out, start,
            -hw, hw,
            -inflate, h + inflate,
            -hw, hw,
            MinecraftSkinMapper.getBoxUv(BodyPart.HEAD, armModel, overlay),
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            UV_INSET_TEXELS
        )
    }

    private fun appendTorso(
        out: FloatArray,
        start: Int,
        armModel: ArmModel,
        overlay: Boolean,
        inflate: Float
    ): Int {
        // Pivote en la cintura (0, 0, 0); crece hacia arriba +12 px
        val hw = 4f * UNIT + inflate
        val hd = 2f * UNIT + inflate
        val h = 12f * UNIT
        return MinecraftSkinMapper.appendBoxVertices(
            out, start,
            -hw, hw,
            -inflate, h + inflate,
            -hd, hd,
            MinecraftSkinMapper.getBoxUv(BodyPart.TORSO, armModel, overlay),
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            UV_INSET_TEXELS
        )
    }

    private fun appendArm(
        out: FloatArray,
        start: Int,
        part: BodyPart,
        armModel: ArmModel,
        armHalfW: Float,
        overlay: Boolean,
        inflate: Float
    ): Int {
        // Pivote en la articulación del hombro (2px debajo del borde superior del brazo)
        val hw = armHalfW + inflate
        val hd = 2f * UNIT + inflate
        return MinecraftSkinMapper.appendBoxVertices(
            out, start,
            -hw, hw,
            -10f * UNIT - inflate, 2f * UNIT + inflate,
            -hd, hd,
            MinecraftSkinMapper.getBoxUv(part, armModel, overlay),
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            UV_INSET_TEXELS
        )
    }

    private fun appendLeg(
        out: FloatArray,
        start: Int,
        part: BodyPart,
        armModel: ArmModel,
        overlay: Boolean,
        inflate: Float
    ): Int {
        // Pivote en la cadera (0, 0, 0); cuelga hasta -12 px (el suelo está en y = 0)
        val hw = 2f * UNIT + inflate
        val hd = 2f * UNIT + inflate
        return MinecraftSkinMapper.appendBoxVertices(
            out, start,
            -hw, hw,
            -12f * UNIT - inflate, inflate,
            -hd, hd,
            MinecraftSkinMapper.getBoxUv(part, armModel, overlay),
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            MinecraftSkinMapper.BASE_SKIN_SIZE,
            UV_INSET_TEXELS
        )
    }

    private fun appendLegHalf(
        out: FloatArray,
        start: Int,
        part: BodyPart,
        armModel: ArmModel,
        overlay: Boolean,
        inflate: Float,
        isLowerShin: Boolean
    ): Int {
        val jointInset = if (isLowerShin) JOINT_ANTI_ZFIGHT_INSET else 0f
        val hw = 2f * UNIT + inflate - jointInset
        val hd = 2f * UNIT + inflate - jointInset
        val fullUv = MinecraftSkinMapper.getBoxUv(part, armModel, overlay)
        val halfUv = MinecraftSkinMapper.BoxUv(fullUv.u, fullUv.v, fullUv.w, 6, fullUv.d)
        val minY = if (isLowerShin) -6f * UNIT - inflate else -6f * UNIT
        val maxY = if (isLowerShin) 0.22f * UNIT else inflate
        return MinecraftSkinMapper.appendBoxVertices(
            out = out,
            startIndex = start,
            minX = -hw, maxX = hw,
            minY = minY, maxY = maxY,
            minZ = -hd, maxZ = hd,
            box = halfUv,
            texWidth = MinecraftSkinMapper.BASE_SKIN_SIZE,
            texHeight = MinecraftSkinMapper.BASE_SKIN_SIZE,
            uvInsetTexels = UV_INSET_TEXELS,
            sideVOffset = if (isLowerShin) 6 else 0,
            capBottomVOverride = if (isLowerShin) fullUv.v else fullUv.v + fullUv.d + 5,
            capTopUOverride = if (isLowerShin) fullUv.u + fullUv.d else -1,
            capTopVOverride = if (isLowerShin) fullUv.v + fullUv.d + 6 else -1,
            capTopWOverride = if (isLowerShin) fullUv.w else -1,
            capTopDOverride = if (isLowerShin) 1 else -1,
            capBottomUOverride = if (isLowerShin) -1 else fullUv.u + fullUv.d,
            capBottomWOverride = if (isLowerShin) -1 else fullUv.w,
            capBottomDOverride = if (isLowerShin) -1 else 1
        )
    }

    private fun appendArmHalf(
        out: FloatArray,
        start: Int,
        part: BodyPart,
        armModel: ArmModel,
        armHalfW: Float,
        overlay: Boolean,
        inflate: Float,
        isLowerForearm: Boolean
    ): Int {
        val jointInset = if (isLowerForearm) JOINT_ANTI_ZFIGHT_INSET else 0f
        val hw = armHalfW + inflate - jointInset
        val hd = 2f * UNIT + inflate - jointInset
        val fullUv = MinecraftSkinMapper.getBoxUv(part, armModel, overlay)
        val halfUv = MinecraftSkinMapper.BoxUv(fullUv.u, fullUv.v, fullUv.w, 6, fullUv.d)
        val minY = if (isLowerForearm) -6f * UNIT - inflate else -4f * UNIT
        val maxY = if (isLowerForearm) 0.22f * UNIT else 2f * UNIT + inflate
        return MinecraftSkinMapper.appendBoxVertices(
            out = out,
            startIndex = start,
            minX = -hw, maxX = hw,
            minY = minY, maxY = maxY,
            minZ = -hd, maxZ = hd,
            box = halfUv,
            texWidth = MinecraftSkinMapper.BASE_SKIN_SIZE,
            texHeight = MinecraftSkinMapper.BASE_SKIN_SIZE,
            uvInsetTexels = UV_INSET_TEXELS,
            sideVOffset = if (isLowerForearm) 6 else 0,
            capBottomVOverride = if (isLowerForearm) fullUv.v else fullUv.v + fullUv.d + 5,
            capTopUOverride = if (isLowerForearm) fullUv.u + fullUv.d else -1,
            capTopVOverride = if (isLowerForearm) fullUv.v + fullUv.d + 6 else -1,
            capTopWOverride = if (isLowerForearm) fullUv.w else -1,
            capTopDOverride = if (isLowerForearm) 1 else -1,
            capBottomUOverride = if (isLowerForearm) -1 else fullUv.u + fullUv.d,
            capBottomWOverride = if (isLowerForearm) -1 else fullUv.w,
            capBottomDOverride = if (isLowerForearm) -1 else 1
        )
    }

    companion object {
        // 32 píxeles de Minecraft equivalen a PlayerState.HEIGHT (1.85 m)
        const val UNIT: Float = PlayerState.HEIGHT / 32.0f

        const val HEAD_OVERLAY_INFLATE: Float = 0.5f * UNIT
        const val BODY_OVERLAY_INFLATE: Float = 0.25f * UNIT

        const val WAIST_Y: Float = 12f * UNIT
        const val TORSO_HEIGHT: Float = 12f * UNIT
        const val SHOULDER_Y: Float = 10f * UNIT
        const val HIP_X: Float = 2f * UNIT
        const val KNEE_Y_OFFSET: Float = -6f * UNIT
        const val ELBOW_Y_OFFSET: Float = -4f * UNIT
        const val HAND_OFFSET_Y: Float = -8.5f * UNIT
        const val HAND_FROM_ELBOW_Y: Float = -4.5f * UNIT
        const val HAND_FORWARD_Z: Float = 2.0f * UNIT

        const val ARM_CLASSIC_OFFSET_X: Float = 6.0f * UNIT
        const val ARM_SLIM_OFFSET_X: Float = 5.5f * UNIT

        const val IDX_HEAD: Int = 0
        const val IDX_TORSO: Int = 1
        const val IDX_ARM_LEFT: Int = 2
        const val IDX_ARM_RIGHT: Int = 3
        const val IDX_LEG_LEFT: Int = 4
        const val IDX_LEG_RIGHT: Int = 5
        const val IDX_THIGH_LEFT: Int = 6
        const val IDX_SHIN_LEFT: Int = 7
        const val IDX_THIGH_RIGHT: Int = 8
        const val IDX_SHIN_RIGHT: Int = 9
        const val IDX_UPPER_ARM_LEFT: Int = 10
        const val IDX_FOREARM_LEFT: Int = 11
        const val IDX_UPPER_ARM_RIGHT: Int = 12
        const val IDX_FOREARM_RIGHT: Int = 13
        const val PART_COUNT: Int = 14

        const val BOX_VERTEX_COUNT: Int = 36
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 8
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        const val TEXCOORD_OFFSET_BYTES: Int = 6 * BYTES_PER_FLOAT

        private const val UV_INSET_TEXELS: Float = 0.08f
        private const val JOINT_ANTI_ZFIGHT_INSET: Float = 0.02f * UNIT

        fun armOffsetX(armModel: ArmModel): Float {
            return if (armModel == ArmModel.SLIM) ARM_SLIM_OFFSET_X else ARM_CLASSIC_OFFSET_X
        }
    }
}
