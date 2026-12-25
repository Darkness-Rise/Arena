package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Skybox estilizado tipo Fortnite en OpenGL ES 2.0 (`minSdkVersion 19`):
 * - Degradado de azul cielo brillante (`#3B8CE2`) a horizonte cálido/durazno (`#F5C28B`).
 * - Nubes estilizadas estáticas en bloques suaves + disco solar cálido.
 * - VBO estático (`GL_STATIC_DRAW`) preconstruido una sola vez y cero asignaciones en `onDrawFrame`.
 */
class SkyDomeRenderer {

    private var programHandle: Int = 0
    private var mvpHandle: Int = 0
    private var posHandle: Int = 0
    private var colorHandle: Int = 0

    private val vboIds: IntArray = IntArray(1)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    private val skyBuffer: FloatBuffer
    private val vertexCount: Int

    init {
        val builder = SkyVertexBuilder(16384)
        buildSkyDome(builder)
        buildSunAndHalo(builder)
        buildStylizedClouds(builder)
        vertexCount = builder.vertexCount()
        skyBuffer = builder.toFloatBuffer()
    }

    fun uploadToGpu() {
        release()
        programHandle = buildProgram(SKY_VERTEX_SHADER, SKY_FRAGMENT_SHADER)
        mvpHandle = GLES20.glGetUniformLocation(programHandle, "uMvpMatrix")
        posHandle = GLES20.glGetAttribLocation(programHandle, "aPosition")
        colorHandle = GLES20.glGetAttribLocation(programHandle, "aColor")

        GLES20.glGenBuffers(1, vboIds, 0)
        skyBuffer.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[0])
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            skyBuffer.capacity() * BYTES_PER_FLOAT,
            skyBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        if (vboIds[0] != 0) {
            GLES20.glDeleteBuffers(1, vboIds, 0)
            vboIds[0] = 0
        }
        if (programHandle != 0) {
            GLES20.glDeleteProgram(programHandle)
            programHandle = 0
        }
    }

    /**
     * Dibuja el domo del cielo centrado en la cámara sin escribir al depth buffer (`0 allocs`).
     */
    fun draw(vpMatrix: FloatArray, camX: Float, camY: Float, camZ: Float) {
        if (vboIds[0] == 0 || programHandle == 0 || vertexCount <= 0) return

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, camY * 0.25f, camZ)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        GLES20.glUseProgram(programHandle)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[0])
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glEnableVertexAttribArray(colorHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(colorHandle)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
    }

    private fun buildSkyDome(b: SkyVertexBuilder) {
        val azSegs = 28
        val elRings = 14
        val twoPi = 6.28318530718
        val minEl = -0.34 // ~ -19.5 deg por debajo del horizonte
        val maxEl = 1.57079632679 // +90 deg cenit

        // Dirección solar normalizada (sincronizada con luz cálida de GameRenderer)
        val slx = 0.45f
        val sly = 0.68f
        val slz = 0.35f
        val slInv = 1f / sqrt(slx * slx + sly * sly + slz * slz)
        val sunDirX = slx * slInv
        val sunDirY = sly * slInv
        val sunDirZ = slz * slInv

        for (r in 0 until elRings) {
            val t0 = r.toDouble() / elRings.toDouble()
            val t1 = (r + 1).toDouble() / elRings.toDouble()
            val el0 = minEl + (maxEl - minEl) * t0
            val el1 = minEl + (maxEl - minEl) * t1

            val y0 = sin(el0).toFloat() * DOME_RADIUS
            val rad0 = cos(el0).toFloat() * DOME_RADIUS
            val y1 = sin(el1).toFloat() * DOME_RADIUS
            val rad1 = cos(el1).toFloat() * DOME_RADIUS

            for (s in 0 until azSegs) {
                val a0 = (s.toDouble() / azSegs.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / azSegs.toDouble()) * twoPi

                val cx0 = cos(a0).toFloat()
                val sz0 = sin(a0).toFloat()
                val cx1 = cos(a1).toFloat()
                val sz1 = sin(a1).toFloat()

                val p00x = cx0 * rad0; val p00z = sz0 * rad0
                val p10x = cx1 * rad0; val p10z = sz1 * rad0
                val p01x = cx0 * rad1; val p01z = sz0 * rad1
                val p11x = cx1 * rad1; val p11z = sz1 * rad1

                val c00 = sampleSkyColor(el0.toFloat(), p00x, y0, p00z, sunDirX, sunDirY, sunDirZ)
                val c10 = sampleSkyColor(el0.toFloat(), p10x, y0, p10z, sunDirX, sunDirY, sunDirZ)
                val c01 = sampleSkyColor(el1.toFloat(), p01x, y1, p01z, sunDirX, sunDirY, sunDirZ)
                val c11 = sampleSkyColor(el1.toFloat(), p11x, y1, p11z, sunDirX, sunDirY, sunDirZ)

                b.emitTri(
                    p00x, y0, p00z, c00[0], c00[1], c00[2],
                    p01x, y1, p01z, c01[0], c01[1], c01[2],
                    p11x, y1, p11z, c11[0], c11[1], c11[2]
                )
                b.emitTri(
                    p00x, y0, p00z, c00[0], c00[1], c00[2],
                    p11x, y1, p11z, c11[0], c11[1], c11[2],
                    p10x, y0, p10z, c10[0], c10[1], c10[2]
                )
            }
        }
    }

    private fun sampleSkyColor(
        elevRad: Float,
        px: Float,
        py: Float,
        pz: Float,
        sunDirX: Float,
        sunDirY: Float,
        sunDirZ: Float
    ): FloatArray {
        val normElev = (elevRad / 1.5707964f).coerceIn(0f, 1f)
        var r: Float
        var g: Float
        var bl: Float
        when {
            normElev < 0.16f -> {
                // Horizonte cálido/durazno (#F5C28B) hacia banda turquesa-celeste suave
                val k = normElev / 0.16f
                r = lerp(HORIZON_R, MID_LOW_R, k)
                g = lerp(HORIZON_G, MID_LOW_G, k)
                bl = lerp(HORIZON_B, MID_LOW_B, k)
            }
            normElev < 0.48f -> {
                // Transición hacia azul cielo brillante (#3B8CE2)
                val k = (normElev - 0.16f) / 0.32f
                r = lerp(MID_LOW_R, SKY_R, k)
                g = lerp(MID_LOW_G, SKY_G, k)
                bl = lerp(MID_LOW_B, SKY_B, k)
            }
            else -> {
                // Cielo azul brillante (#3B8CE2) a azul cenit vibrante (#2773D4)
                val k = (normElev - 0.48f) / 0.52f
                r = lerp(SKY_R, ZENITH_R, k)
                g = lerp(SKY_G, ZENITH_G, k)
                bl = lerp(SKY_B, ZENITH_B, k)
            }
        }

        // Resplandor cálido solar en el cielo alrededor del sol
        val invLen = 1f / sqrt(px * px + py * py + pz * pz).coerceAtLeast(1e-4f)
        val dot = max(0f, (px * invLen) * sunDirX + (py * invLen) * sunDirY + (pz * invLen) * sunDirZ)
        val glow = dot * dot * dot * dot * 0.28f
        r = (r + glow * 0.95f).coerceAtMost(1.0f)
        g = (g + glow * 0.72f).coerceAtMost(1.0f)
        bl = (bl + glow * 0.40f).coerceAtMost(1.0f)
        return floatArrayOf(r, g, bl)
    }

    private fun buildSunAndHalo(b: SkyVertexBuilder) {
        val slx = 0.45f
        val sly = 0.68f
        val slz = 0.35f
        val slInv = 1f / sqrt(slx * slx + sly * sly + slz * slz)
        val sx = slx * slInv
        val sy = sly * slInv
        val sz = slz * slInv

        // Base ortonormal orientada hacia el origen
        var rx = -sz
        var rz = sx
        val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-4f)
        rx /= rLen
        rz /= rLen
        val ux = sy * rz
        val uy = sz * rx - sx * rz
        val uz = -sy * rx

        val dist = DOME_RADIUS - 2.2f
        val cx = sx * dist
        val cy = sy * dist
        val cz = sz * dist

        // Halo dorado exterior
        emitDiscFacingCenter(b, cx, cy, cz, rx, 0f, rz, ux, uy, uz, 5.2f, 16, 0.99f, 0.87f, 0.66f)
        // Disco solar brillante
        emitDiscFacingCenter(
            b,
            sx * (dist - 0.3f), sy * (dist - 0.3f), sz * (dist - 0.3f),
            rx, 0f, rz, ux, uy, uz, 2.5f, 16, 1.0f, 0.97f, 0.86f
        )
    }

    private fun emitDiscFacingCenter(
        b: SkyVertexBuilder,
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        ux: Float, uy: Float, uz: Float,
        radius: Float,
        segments: Int,
        r: Float, g: Float, bl: Float
    ) {
        val twoPi = 6.28318530718
        for (s in 0 until segments) {
            val a0 = (s.toDouble() / segments.toDouble()) * twoPi
            val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
            val c0 = cos(a0).toFloat() * radius
            val s0 = sin(a0).toFloat() * radius
            val c1 = cos(a1).toFloat() * radius
            val s1 = sin(a1).toFloat() * radius

            val x0 = cx + rx * c0 + ux * s0
            val y0 = cy + ry * c0 + uy * s0
            val z0 = cz + rz * c0 + uz * s0
            val x1 = cx + rx * c1 + ux * s1
            val y1 = cy + ry * c1 + uy * s1
            val z1 = cz + rz * c1 + uz * s1

            b.emitTri(
                cx, cy, cz, r, g, bl,
                x1, y1, z1, r, g, bl,
                x0, y0, z0, r, g, bl
            )
        }
    }

    private fun buildStylizedClouds(b: SkyVertexBuilder) {
        // Nubes estilizadas estáticas distribuidas en anillo alto alrededor de la arena
        addCloudCluster(b, -30f, 14.5f, -34f, 1.25f)
        addCloudCluster(b, 8f, 18.0f, -40f, 1.40f)
        addCloudCluster(b, 35f, 13.5f, -24f, 1.15f)
        addCloudCluster(b, 42f, 16.5f, 6f, 1.35f)
        addCloudCluster(b, 28f, 14.0f, 34f, 1.20f)
        addCloudCluster(b, -4f, 19.0f, 41f, 1.45f)
        addCloudCluster(b, -34f, 15.0f, 28f, 1.25f)
        addCloudCluster(b, -42f, 13.0f, -4f, 1.18f)
        addCloudCluster(b, -18f, 23.0f, 12f, 1.10f)
        addCloudCluster(b, 20f, 22.0f, -10f, 1.12f)
    }

    private fun addCloudCluster(
        b: SkyVertexBuilder,
        cx: Float,
        cy: Float,
        cz: Float,
        scale: Float
    ) {
        // Blanco crema iluminado arriba y tono durazno suave abajo
        val topR = 0.996f; val topG = 0.988f; val topB = 0.968f
        val baseR = 0.968f; val baseG = 0.878f; val baseB = 0.796f

        // Bloque principal
        b.addShadedBox(
            cx - 4.2f * scale, cx + 4.2f * scale,
            cy - 0.9f * scale, cy + 1.5f * scale,
            cz - 2.3f * scale, cz + 2.3f * scale,
            topR, topG, topB,
            baseR, baseG, baseB
        )
        // Cúpula central alta
        b.addShadedBox(
            cx - 2.4f * scale, cx + 2.1f * scale,
            cy + 0.8f * scale, cy + 2.8f * scale,
            cz - 1.7f * scale, cz + 1.8f * scale,
            topR, topG, topB,
            baseR, baseG, baseB
        )
        // Lóbulo lateral izquierdo
        b.addShadedBox(
            cx - 5.9f * scale, cx - 2.8f * scale,
            cy - 0.6f * scale, cy + 0.9f * scale,
            cz - 1.6f * scale, cz + 1.7f * scale,
            topR, topG, topB,
            baseR, baseG, baseB
        )
        // Lóbulo lateral derecho
        b.addShadedBox(
            cx + 2.8f * scale, cx + 5.7f * scale,
            cy - 0.7f * scale, cy + 1.1f * scale,
            cz - 1.8f * scale, cz + 1.5f * scale,
            topR, topG, topB,
            baseR, baseG, baseB
        )
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        if (program == 0) throw RuntimeException("No se pudo crear el programa GLSL del skybox")
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            throw RuntimeException("Error enlazando skybox GLSL: $log")
        }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) throw RuntimeException("No se pudo crear shader del skybox")
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Error compilando skybox GLSL: $log")
        }
        return shader
    }

    private class SkyVertexBuilder(initialFloats: Int) {
        private var data: FloatArray = FloatArray(initialFloats)
        private var size: Int = 0

        fun vertexCount(): Int = size / FLOATS_PER_VERTEX

        fun toFloatBuffer(): FloatBuffer {
            val bb = ByteBuffer.allocateDirect(size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(data, 0, size)
            fb.position(0)
            return fb
        }

        private fun ensure(extra: Int) {
            val need = size + extra
            if (need <= data.size) return
            var cap = data.size * 2
            while (cap < need) cap *= 2
            val copy = FloatArray(cap)
            System.arraycopy(data, 0, copy, 0, size)
            data = copy
        }

        private fun emitVertex(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
            ensure(FLOATS_PER_VERTEX)
            data[size++] = x
            data[size++] = y
            data[size++] = z
            data[size++] = r
            data[size++] = g
            data[size++] = b
        }

        fun emitTri(
            ax: Float, ay: Float, az: Float, ar: Float, ag: Float, ab: Float,
            bx: Float, by: Float, bz: Float, br: Float, bg: Float, bb: Float,
            cx: Float, cy: Float, cz: Float, cr: Float, cg: Float, cb: Float
        ) {
            emitVertex(ax, ay, az, ar, ag, ab)
            emitVertex(bx, by, bz, br, bg, bb)
            emitVertex(cx, cy, cz, cr, cg, cb)
        }

        fun addShadedBox(
            minX: Float, maxX: Float,
            minY: Float, maxY: Float,
            minZ: Float, maxZ: Float,
            topR: Float, topG: Float, topB: Float,
            botR: Float, botG: Float, botB: Float
        ) {
            val midR = (topR + botR) * 0.5f
            val midG = (topG + botG) * 0.5f
            val midB = (topB + botB) * 0.5f
            // -Z
            emitTri(maxX, maxY, minZ, topR, topG, topB, maxX, minY, minZ, botR, botG, botB, minX, minY, minZ, botR, botG, botB)
            emitTri(maxX, maxY, minZ, topR, topG, topB, minX, minY, minZ, botR, botG, botB, minX, maxY, minZ, topR, topG, topB)
            // +Z
            emitTri(minX, maxY, maxZ, topR, topG, topB, minX, minY, maxZ, botR, botG, botB, maxX, minY, maxZ, botR, botG, botB)
            emitTri(minX, maxY, maxZ, topR, topG, topB, maxX, minY, maxZ, botR, botG, botB, maxX, maxY, maxZ, topR, topG, topB)
            // +X
            emitTri(maxX, maxY, maxZ, midR, midG, midB, maxX, minY, maxZ, botR, botG, botB, maxX, minY, minZ, botR, botG, botB)
            emitTri(maxX, maxY, maxZ, midR, midG, midB, maxX, minY, minZ, botR, botG, botB, maxX, maxY, minZ, midR, midG, midB)
            // -X
            emitTri(minX, maxY, minZ, midR, midG, midB, minX, minY, minZ, botR, botG, botB, minX, minY, maxZ, botR, botG, botB)
            emitTri(minX, maxY, minZ, midR, midG, midB, minX, minY, maxZ, botR, botG, botB, minX, maxY, maxZ, midR, midG, midB)
            // +Y
            emitTri(maxX, maxY, maxZ, topR, topG, topB, maxX, maxY, minZ, topR, topG, topB, minX, maxY, minZ, topR, topG, topB)
            emitTri(maxX, maxY, maxZ, topR, topG, topB, minX, maxY, minZ, topR, topG, topB, minX, maxY, maxZ, topR, topG, topB)
            // -Y
            emitTri(maxX, minY, minZ, botR, botG, botB, maxX, minY, maxZ, botR, botG, botB, minX, minY, maxZ, botR, botG, botB)
            emitTri(maxX, minY, minZ, botR, botG, botB, minX, minY, maxZ, botR, botG, botB, minX, minY, minZ, botR, botG, botB)
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 6
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val COLOR_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT

        const val DOME_RADIUS: Float = 56f

        // #F5C28B horizonte cálido/durazno
        const val HORIZON_R: Float = 0.961f
        const val HORIZON_G: Float = 0.761f
        const val HORIZON_B: Float = 0.545f

        // Transición suave entre horizonte cálido y azul cielo
        const val MID_LOW_R: Float = 0.525f
        const val MID_LOW_G: Float = 0.765f
        const val MID_LOW_B: Float = 0.910f

        // #3B8CE2 azul cielo brillante
        const val SKY_R: Float = 0.231f
        const val SKY_G: Float = 0.549f
        const val SKY_B: Float = 0.886f

        // Azul cenit vibrante
        const val ZENITH_R: Float = 0.145f
        const val ZENITH_G: Float = 0.435f
        const val ZENITH_B: Float = 0.824f

        const val SKY_VERTEX_SHADER: String = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec3 aColor;
            varying mediump vec3 vColor;
            void main() {
                vColor = aColor;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val SKY_FRAGMENT_SHADER: String = """
            precision mediump float;
            varying mediump vec3 vColor;
            void main() {
                gl_FragColor = vec4(vColor, 1.0);
            }
        """
    }
}
