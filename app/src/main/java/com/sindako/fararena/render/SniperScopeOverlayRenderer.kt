package com.sindako.fararena.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Máscara y retícula óptica de francotirador (AWP / M24) en OpenGL ES 2.0 (`API 19`).
 *
 * - Usa 1 VBO estático (`GL_STATIC_DRAW`) y 1 textura `512x512` pre-generada una sola vez
 *   en [uploadToGpu] (el bitmap se recicla de inmediato).
 * - Mantiene el círculo óptico perfectamente redondo en cualquier relación de aspecto
 *   (4:3, 16:9, 18:9, 20:9) usando `GL_CLAMP_TO_EDGE` sobre bordes negros opacos.
 * - Cero asignaciones de memoria durante [draw].
 */
class SniperScopeOverlayRenderer {

    private var programHandle: Int = 0
    private var uvScaleHandle: Int = 0
    private var alphaHandle: Int = 0
    private var texHandle: Int = 0
    private var posHandle: Int = 0
    private var texCoordHandle: Int = 0

    private var vboId: Int = 0
    private var scopeTexId: Int = 0

    private val genBuf: IntArray = IntArray(1)
    private val quadBuffer: FloatBuffer

    init {
        val vertices = floatArrayOf(
            // x, y, uCentered, vCentered (dos triángulos en pantalla completa NDC)
            -1f, -1f, -1f, 1f,
            1f, -1f, 1f, 1f,
            1f, 1f, 1f, -1f,

            -1f, -1f, -1f, 1f,
            1f, 1f, 1f, -1f,
            -1f, 1f, -1f, -1f
        )
        quadBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        quadBuffer.put(vertices)
        quadBuffer.position(0)
    }

    fun uploadToGpu() {
        programHandle = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        if (programHandle != 0) {
            uvScaleHandle = GLES20.glGetUniformLocation(programHandle, "uUvScale")
            alphaHandle = GLES20.glGetUniformLocation(programHandle, "uAlpha")
            texHandle = GLES20.glGetUniformLocation(programHandle, "uTexture")
            posHandle = GLES20.glGetAttribLocation(programHandle, "aPosition")
            texCoordHandle = GLES20.glGetAttribLocation(programHandle, "aTexCoord")
        }

        GLES20.glGenBuffers(1, genBuf, 0)
        vboId = genBuf[0]
        if (vboId != 0) {
            quadBuffer.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                quadBuffer.capacity() * 4,
                quadBuffer,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        scopeTexId = createScopeTexture()
    }

    fun draw(aspectRatio: Float, alpha: Float) {
        if (programHandle == 0 || vboId == 0 || scopeTexId == 0 || alpha <= 0.005f) return

        val safeAspect = if (aspectRatio > 0.1f && !aspectRatio.isNaN()) aspectRatio else (16f / 9f)
        val scaleX: Float
        val scaleY: Float
        if (safeAspect >= 1f) {
            scaleX = 0.5f * safeAspect
            scaleY = 0.5f
        } else {
            scaleX = 0.5f
            scaleY = 0.5f / safeAspect
        }

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(programHandle)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, scopeTexId)
        GLES20.glUniform1i(texHandle, 0)
        GLES20.glUniform2f(uvScaleHandle, scaleX, scaleY)
        GLES20.glUniform1f(alphaHandle, alpha.coerceIn(0f, 1f))

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glEnableVertexAttribArray(texCoordHandle)
        GLES20.glVertexAttribPointer(posHandle, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(texCoordHandle, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, UV_OFFSET_BYTES)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)

        GLES20.glDisableVertexAttribArray(texCoordHandle)
        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)

        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun createScopeTexture(): Int {
        val size = TEX_SIZE
        val cx = size * 0.5f
        val cy = size * 0.5f
        val lensRadius = size * 0.445f

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        val canvas = Canvas(bitmap)

        // Recortar apertura circular transparente limpia (bordes externos quedan negro opaco)
        val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawCircle(cx, cy, lensRadius, clearPaint)

        // Viñeta óptica radial suave hacia el borde del lente
        val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, lensRadius,
                intArrayOf(
                    Color.argb(0, 0, 0, 0),
                    Color.argb(0, 0, 0, 0),
                    Color.argb(72, 0, 0, 0),
                    Color.argb(215, 0, 0, 0),
                    Color.argb(255, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.72f, 0.87f, 0.97f, 1.0f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, lensRadius + 1f, vignettePaint)

        // Aro metálico fino alrededor del lente
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(255, 36, 40, 48)
            strokeWidth = 3.5f
        }
        canvas.drawCircle(cx, cy, lensRadius, rimPaint)

        // Cruz fina principal oscura
        val thinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(242, 10, 12, 16)
            strokeWidth = 1.6f
        }
        canvas.drawLine(cx - lensRadius, cy, cx + lensRadius, cy, thinPaint)
        canvas.drawLine(cx, cy - lensRadius, cx, cy + lensRadius, thinPaint)

        // Postes exteriores tácticos más gruesos (izquierda, derecha y abajo)
        val postPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 8, 10, 14)
            strokeWidth = 5.4f
        }
        val postStart = lensRadius * 0.56f
        canvas.drawLine(cx - lensRadius, cy, cx - postStart, cy, postPaint)
        canvas.drawLine(cx + postStart, cy, cx + lensRadius, cy, postPaint)
        canvas.drawLine(cx, cy + postStart * 0.92f, cx, cy + lensRadius, postPaint)

        // Marcas mil-dot discretas sobre los ejes
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(228, 12, 14, 18)
            strokeWidth = 1.5f
        }
        val step = lensRadius * 0.11f
        for (i in 1..4) {
            val d = i * step
            val tick = if (i % 2 == 0) 6.5f else 4.2f
            canvas.drawLine(cx - d, cy - tick, cx - d, cy + tick, tickPaint)
            canvas.drawLine(cx + d, cy - tick, cx + d, cy + tick, tickPaint)
            canvas.drawLine(cx - tick, cy + d, cx + tick, cy + d, tickPaint)
            canvas.drawLine(cx - tick, cy - d, cx + tick, cy - d, tickPaint)
        }

        // Punto central sutil de contraste para precisión
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(235, 240, 62, 48)
        }
        canvas.drawCircle(cx, cy, 2.0f, dotPaint)

        GLES20.glGenTextures(1, genBuf, 0)
        val texId = genBuf[0]
        if (texId != 0) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        }
        bitmap.recycle()
        return texId
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val program = GLES20.glCreateProgram()
        if (program == 0) {
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return 0
        }
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, genBuf, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (genBuf[0] == 0) {
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, genBuf, 0)
        if (genBuf[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val TEX_SIZE: Int = 512
        private const val STRIDE_BYTES: Int = 16
        private const val UV_OFFSET_BYTES: Int = 8

        private const val VERTEX_SHADER: String = """
            uniform vec2 uUvScale;
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying mediump vec2 vUv;
            void main() {
                vUv = aTexCoord * uUvScale + vec2(0.5, 0.5);
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_SHADER: String = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            varying mediump vec2 vUv;
            void main() {
                vec4 c = texture2D(uTexture, vUv);
                gl_FragColor = vec4(c.rgb * uAlpha, c.a * uAlpha);
            }
        """
    }
}
