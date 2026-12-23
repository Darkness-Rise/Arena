package com.lanarena.fps

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GameRenderer : GLSurfaceView.Renderer {

    private var programHandle: Int = 0
    private var mvpMatrixHandle: Int = 0
    private var modelMatrixHandle: Int = 0
    private var colorHandle: Int = 0
    private var lightDirHandle: Int = 0
    private var positionHandle: Int = 0
    private var normalHandle: Int = 0

    // Pre-allocated VBO handles: [0] floor, [1] arena walls, [2] enemy cube
    private val vboIds: IntArray = IntArray(3)

    // Pre-allocated geometry buffers (initialized once, never in onDrawFrame)
    private val floorBuffer: FloatBuffer
    private val wallsBuffer: FloatBuffer
    private val cubeBuffer: FloatBuffer

    // Pre-allocated matrices reused every frame (zero allocation in onDrawFrame)
    private val projectionMatrix: FloatArray = FloatArray(16)
    private val viewMatrix: FloatArray = FloatArray(16)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val vpMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // Pre-normalized directional light vector
    private val lightDirX: Float
    private val lightDirY: Float
    private val lightDirZ: Float

    // Thread-safe look deltas written from UI thread and consumed in GL thread
    private val inputLock: Any = Any()
    private var pendingYawDelta: Float = 0f
    private var pendingPitchDelta: Float = 0f

    // Reusable camera state primitives
    private var cameraX: Float = 0f
    private var cameraY: Float = 1.65f
    private var cameraZ: Float = 7.2f
    private var cameraYaw: Float = 0f
    private var cameraPitch: Float = -0.06f
    private var lookDirX: Float = 0f
    private var lookDirY: Float = 0f
    private var lookDirZ: Float = -1f

    // Reusable enemy state primitives
    private var lastFrameNanos: Long = 0L
    private var deltaTime: Float = 0f
    private var enemyPhase: Float = 0f
    private var enemyX: Float = 0f
    private var enemyY: Float = 0.85f
    private var enemyZ: Float = -1.5f
    private var enemyYawDeg: Float = 0f

    init {
        val rawLx = 0.45f
        val rawLy = 0.85f
        val rawLz = 0.35f
        val invLen = 1.0f / sqrt(rawLx * rawLx + rawLy * rawLy + rawLz * rawLz)
        lightDirX = rawLx * invLen
        lightDirY = rawLy * invLen
        lightDirZ = rawLz * invLen

        floorBuffer = toFloatBuffer(createFloorVertices(ARENA_HALF_SIZE))
        wallsBuffer = toFloatBuffer(createArenaWallVertices(ARENA_HALF_SIZE, WALL_HEIGHT))
        cubeBuffer = toFloatBuffer(createCubeVertices(ENEMY_HALF_SIZE))
    }

    fun addLookDelta(yawDelta: Float, pitchDelta: Float) {
        synchronized(inputLock) {
            pendingYawDelta += yawDelta
            pendingPitchDelta += pitchDelta
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.12f, 0.16f, 0.22f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glFrontFace(GLES20.GL_CCW)

        programHandle = buildProgram(VERTEX_SHADER_CODE, FRAGMENT_SHADER_CODE)

        mvpMatrixHandle = GLES20.glGetUniformLocation(programHandle, "uMvpMatrix")
        modelMatrixHandle = GLES20.glGetUniformLocation(programHandle, "uModelMatrix")
        colorHandle = GLES20.glGetUniformLocation(programHandle, "uColor")
        lightDirHandle = GLES20.glGetUniformLocation(programHandle, "uLightDir")
        positionHandle = GLES20.glGetAttribLocation(programHandle, "aPosition")
        normalHandle = GLES20.glGetAttribLocation(programHandle, "aNormal")

        GLES20.glGenBuffers(3, vboIds, 0)
        uploadStaticVbo(vboIds[0], floorBuffer)
        uploadStaticVbo(vboIds[1], wallsBuffer)
        uploadStaticVbo(vboIds[2], cubeBuffer)

        lastFrameNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeWidth = if (width > 0) width else 1
        val safeHeight = if (height > 0) height else 1
        GLES20.glViewport(0, 0, safeWidth, safeHeight)

        val ratio = safeWidth.toFloat() / safeHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 68f, ratio, 0.15f, 80f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNanos = System.nanoTime()
        if (lastFrameNanos == 0L) {
            deltaTime = 0f
        } else {
            deltaTime = (nowNanos - lastFrameNanos) * 1.0e-9f
            if (deltaTime > MAX_DELTA_TIME) {
                deltaTime = MAX_DELTA_TIME
            }
        }
        lastFrameNanos = nowNanos

        var dyaw = 0f
        var dpitch = 0f
        synchronized(inputLock) {
            dyaw = pendingYawDelta
            dpitch = pendingPitchDelta
            pendingYawDelta = 0f
            pendingPitchDelta = 0f
        }

        cameraYaw += dyaw
        cameraPitch -= dpitch
        if (cameraPitch > MAX_PITCH_RAD) cameraPitch = MAX_PITCH_RAD
        if (cameraPitch < MIN_PITCH_RAD) cameraPitch = MIN_PITCH_RAD

        enemyPhase += deltaTime * ENEMY_SPEED
        if (enemyPhase > TWO_PI) {
            enemyPhase -= TWO_PI
        }
        val phaseDouble = enemyPhase.toDouble()
        enemyX = 5.2f * sin(phaseDouble).toFloat()
        enemyZ = -1.6f + 2.4f * sin(phaseDouble * 2.0).toFloat()
        enemyY = 0.85f + 0.18f * sin(phaseDouble * 3.0).toFloat()
        enemyYawDeg = enemyPhase * RAD_TO_DEG

        val cosPitch = cos(cameraPitch.toDouble()).toFloat()
        lookDirX = sin(cameraYaw.toDouble()).toFloat() * cosPitch
        lookDirY = sin(cameraPitch.toDouble()).toFloat()
        lookDirZ = -cos(cameraYaw.toDouble()).toFloat() * cosPitch

        Matrix.setLookAtM(
            viewMatrix, 0,
            cameraX, cameraY, cameraZ,
            cameraX + lookDirX, cameraY + lookDirY, cameraZ + lookDirZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(programHandle)
        GLES20.glUniform3f(lightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glEnableVertexAttribArray(normalHandle)

        // Floor and arena walls share identity world matrix
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(modelMatrixHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)

        bindVboAttributes(vboIds[0])
        GLES20.glUniform3f(colorHandle, 0.25f, 0.28f, 0.31f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, FLOOR_VERTEX_COUNT)

        bindVboAttributes(vboIds[1])
        GLES20.glUniform3f(colorHandle, 0.36f, 0.42f, 0.50f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 6, 6)
        GLES20.glUniform3f(colorHandle, 0.45f, 0.48f, 0.54f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 12, 6)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 18, 6)

        // Moving enemy cube
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, enemyX, enemyY, enemyZ)
        Matrix.rotateM(modelMatrix, 0, enemyYawDeg, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(modelMatrixHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)

        bindVboAttributes(vboIds[2])
        GLES20.glUniform3f(colorHandle, 0.86f, 0.22f, 0.20f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, CUBE_VERTEX_COUNT)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glDisableVertexAttribArray(normalHandle)
        GLES20.glDisableVertexAttribArray(positionHandle)
    }

    private fun bindVboAttributes(vboId: Int) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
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
    }

    private fun uploadStaticVbo(vboId: Int, data: FloatBuffer) {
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

    private fun toFloatBuffer(vertices: FloatArray): FloatBuffer {
        val bb = ByteBuffer.allocateDirect(vertices.size * BYTES_PER_FLOAT)
        bb.order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(vertices)
        fb.position(0)
        return fb
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragmentShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)

        val program = GLES20.glCreateProgram()
        if (program == 0) {
            throw RuntimeException("No se pudo crear el programa OpenGL ES 2.0")
        }

        GLES20.glAttachShader(program, vertexShader)
        GLES20.glAttachShader(program, fragmentShader)
        GLES20.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            GLES20.glDeleteShader(vertexShader)
            GLES20.glDeleteShader(fragmentShader)
            throw RuntimeException("Error al enlazar programa GLSL: $log")
        }

        GLES20.glDeleteShader(vertexShader)
        GLES20.glDeleteShader(fragmentShader)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) {
            throw RuntimeException("No se pudo crear el shader tipo $type")
        }
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)

        val compileStatus = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compileStatus, 0)
        if (compileStatus[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Error al compilar shader tipo $type: $log")
        }
        return shader
    }

    private fun createFloorVertices(s: Float): FloatArray {
        return floatArrayOf(
            -s, 0f, -s, 0f, 1f, 0f,
            -s, 0f, s, 0f, 1f, 0f,
            s, 0f, s, 0f, 1f, 0f,
            -s, 0f, -s, 0f, 1f, 0f,
            s, 0f, s, 0f, 1f, 0f,
            s, 0f, -s, 0f, 1f, 0f
        )
    }

    private fun createArenaWallVertices(s: Float, h: Float): FloatArray {
        return floatArrayOf(
            // Pared Norte (z = -s, normal +Z hacia el interior)
            -s, 0f, -s, 0f, 0f, 1f,
            s, 0f, -s, 0f, 0f, 1f,
            s, h, -s, 0f, 0f, 1f,
            -s, 0f, -s, 0f, 0f, 1f,
            s, h, -s, 0f, 0f, 1f,
            -s, h, -s, 0f, 0f, 1f,

            // Pared Sur (z = +s, normal -Z hacia el interior)
            s, 0f, s, 0f, 0f, -1f,
            -s, 0f, s, 0f, 0f, -1f,
            -s, h, s, 0f, 0f, -1f,
            s, 0f, s, 0f, 0f, -1f,
            -s, h, s, 0f, 0f, -1f,
            s, h, s, 0f, 0f, -1f,

            // Pared Oeste (x = -s, normal +X hacia el interior)
            -s, 0f, s, 1f, 0f, 0f,
            -s, 0f, -s, 1f, 0f, 0f,
            -s, h, -s, 1f, 0f, 0f,
            -s, 0f, s, 1f, 0f, 0f,
            -s, h, -s, 1f, 0f, 0f,
            -s, h, s, 1f, 0f, 0f,

            // Pared Este (x = +s, normal -X hacia el interior)
            s, 0f, -s, -1f, 0f, 0f,
            s, 0f, s, -1f, 0f, 0f,
            s, h, s, -1f, 0f, 0f,
            s, 0f, -s, -1f, 0f, 0f,
            s, h, s, -1f, 0f, 0f,
            s, h, -s, -1f, 0f, 0f
        )
    }

    private fun createCubeVertices(c: Float): FloatArray {
        return floatArrayOf(
            // Cara frontal (+Z)
            -c, -c, c, 0f, 0f, 1f,
            c, -c, c, 0f, 0f, 1f,
            c, c, c, 0f, 0f, 1f,
            -c, -c, c, 0f, 0f, 1f,
            c, c, c, 0f, 0f, 1f,
            -c, c, c, 0f, 0f, 1f,

            // Cara trasera (-Z)
            c, -c, -c, 0f, 0f, -1f,
            -c, -c, -c, 0f, 0f, -1f,
            -c, c, -c, 0f, 0f, -1f,
            c, -c, -c, 0f, 0f, -1f,
            -c, c, -c, 0f, 0f, -1f,
            c, c, -c, 0f, 0f, -1f,

            // Cara izquierda (-X)
            -c, -c, -c, -1f, 0f, 0f,
            -c, -c, c, -1f, 0f, 0f,
            -c, c, c, -1f, 0f, 0f,
            -c, -c, -c, -1f, 0f, 0f,
            -c, c, c, -1f, 0f, 0f,
            -c, c, -c, -1f, 0f, 0f,

            // Cara derecha (+X)
            c, -c, c, 1f, 0f, 0f,
            c, -c, -c, 1f, 0f, 0f,
            c, c, -c, 1f, 0f, 0f,
            c, -c, c, 1f, 0f, 0f,
            c, c, -c, 1f, 0f, 0f,
            c, c, c, 1f, 0f, 0f,

            // Cara superior (+Y)
            -c, c, c, 0f, 1f, 0f,
            c, c, c, 0f, 1f, 0f,
            c, c, -c, 0f, 1f, 0f,
            -c, c, c, 0f, 1f, 0f,
            c, c, -c, 0f, 1f, 0f,
            -c, c, -c, 0f, 1f, 0f,

            // Cara inferior (-Y)
            -c, -c, -c, 0f, -1f, 0f,
            c, -c, -c, 0f, -1f, 0f,
            c, -c, c, 0f, -1f, 0f,
            -c, -c, -c, 0f, -1f, 0f,
            c, -c, c, 0f, -1f, 0f,
            -c, -c, c, 0f, -1f, 0f
        )
    }

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 6
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT

        const val ARENA_HALF_SIZE: Float = 10.0f
        const val WALL_HEIGHT: Float = 3.5f
        const val ENEMY_HALF_SIZE: Float = 0.6f

        const val FLOOR_VERTEX_COUNT: Int = 6
        const val CUBE_VERTEX_COUNT: Int = 36

        const val ENEMY_SPEED: Float = 1.05f
        const val MAX_DELTA_TIME: Float = 0.05f
        const val MIN_PITCH_RAD: Float = -0.85f
        const val MAX_PITCH_RAD: Float = 0.85f
        const val TWO_PI: Float = 6.2831855f
        const val RAD_TO_DEG: Float = 57.29578f

        const val VERTEX_SHADER_CODE: String = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying mediump vec3 vNormal;
            void main() {
                vNormal = (uModelMatrix * vec4(aNormal, 0.0)).xyz;
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
            }
        """

        const val FRAGMENT_SHADER_CODE: String = """
            precision mediump float;
            uniform vec3 uColor;
            uniform vec3 uLightDir;
            varying mediump vec3 vNormal;
            void main() {
                vec3 n = normalize(vNormal);
                float diffuse = max(dot(n, uLightDir), 0.0);
                float lighting = 0.42 + 0.58 * diffuse;
                gl_FragColor = vec4(uColor * lighting, 1.0);
            }
        """
    }
}
