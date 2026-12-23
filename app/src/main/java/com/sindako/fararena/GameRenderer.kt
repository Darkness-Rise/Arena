package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GameRenderer(
    private val networkManager: NetworkManager,
    private val inputController: InputController
) : GLSurfaceView.Renderer {

    private var programHandle: Int = 0
    private var mvpMatrixHandle: Int = 0
    private var modelMatrixHandle: Int = 0
    private var colorHandle: Int = 0
    private var lightDirHandle: Int = 0
    private var positionHandle: Int = 0
    private var normalHandle: Int = 0

    // Pre-allocated VBO handles: [0] floor, [1] arena walls, [2] player body cube
    private val vboIds: IntArray = IntArray(3)

    // Pre-allocated geometry buffers (initialized once, never inside onDrawFrame)
    private val floorBuffer: FloatBuffer
    private val wallsBuffer: FloatBuffer
    private val playerCubeBuffer: FloatBuffer

    // Pre-allocated matrices reused every frame (zero allocation in onDrawFrame)
    private val projectionMatrix: FloatArray = FloatArray(16)
    private val viewMatrix: FloatArray = FloatArray(16)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val vpMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // Reusable scratch arrays for input and respawn handoff
    private val inputScratch: FloatArray = FloatArray(4)
    private val respawnScratch: FloatArray = FloatArray(3)

    // Pre-allocated player snapshot roster (zero allocation per frame)
    private val renderPlayers: Array<PlayerState> = Array(PlayerState.MAX_PLAYERS) { PlayerState() }
    private val offlineTarget: PlayerState = PlayerState().apply {
        set(1, true, 0f, 0f, -2.5f, 0f, 0f, PlayerState.MAX_HP, false)
    }

    // Pre-normalized directional light vector
    private val lightDirX: Float
    private val lightDirY: Float
    private val lightDirZ: Float

    // Local FPS player & camera primitives
    private var playerX: Float = 0f
    private var playerZ: Float = 6.5f
    private var cameraYaw: Float = 0f
    private var cameraPitch: Float = -0.04f
    private var lookDirX: Float = 0f
    private var lookDirY: Float = 0f
    private var lookDirZ: Float = -1f

    // Shooting & offline target state
    private var lastFrameNanos: Long = 0L
    private var deltaTime: Float = 0f
    private var fireCooldown: Float = 0f
    private var localMuzzleFlash: Float = 0f
    private var hitMarkerTimer: Float = 0f
    private var offlineTargetPhase: Float = 0f

    // Loadout & graphics configuration (set once before GL loop; zero allocations per frame)
    private var weaponCooldownSec: Float = GamePrefs.WEAPON_COOLDOWNS[0]
    private var weaponDamage: Int = GamePrefs.WEAPON_DAMAGES[0]
    private var localSkinId: Int = 0
    private var qualityLevel: Int = GamePrefs.QUALITY_MEDIUM
    private var minFrameTimeNanos: Long = 0L

    fun configure(weaponId: Int, skinId: Int, quality: Int, targetFps: Int) {
        val wIdx = weaponId.coerceIn(0, GamePrefs.WEAPON_DAMAGES.size - 1)
        weaponCooldownSec = GamePrefs.WEAPON_COOLDOWNS[wIdx]
        weaponDamage = GamePrefs.WEAPON_DAMAGES[wIdx]
        localSkinId = skinId.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        qualityLevel = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        minFrameTimeNanos = if (targetFps == 30) 33_333_333L else 0L
    }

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
        playerCubeBuffer = toFloatBuffer(
            createPlayerBoxVertices(PlayerState.HALF_WIDTH, PlayerState.HEIGHT)
        )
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
        uploadStaticVbo(vboIds[2], playerCubeBuffer)

        lastFrameNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeWidth = if (width > 0) width else 1
        val safeHeight = if (height > 0) height else 1
        GLES20.glViewport(0, 0, safeWidth, safeHeight)

        val ratio = safeWidth.toFloat() / safeHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 70f, ratio, 0.15f, 80f)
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

        if (fireCooldown > 0f) fireCooldown -= deltaTime
        if (localMuzzleFlash > 0f) localMuzzleFlash -= deltaTime
        if (hitMarkerTimer > 0f) hitMarkerTimer -= deltaTime

        // Apply respawn coordinates from NetworkManager if any
        if (networkManager.consumePendingRespawn(respawnScratch)) {
            playerX = respawnScratch[0]
            playerZ = respawnScratch[1]
            cameraYaw = respawnScratch[2]
            cameraPitch = -0.04f
        }

        // Pull joystick, look deltas, and fire event (zero allocations)
        val wantFire = inputController.consumeInputs(inputScratch)
        val moveX = inputScratch[0]
        val moveY = inputScratch[1]
        cameraYaw += inputScratch[2]
        cameraPitch -= inputScratch[3]
        if (cameraPitch > MAX_PITCH_RAD) cameraPitch = MAX_PITCH_RAD
        if (cameraPitch < MIN_PITCH_RAD) cameraPitch = MIN_PITCH_RAD

        val sinYaw = sin(cameraYaw.toDouble()).toFloat()
        val cosYaw = cos(cameraYaw.toDouble()).toFloat()
        val cosPitch = cos(cameraPitch.toDouble()).toFloat()
        lookDirX = sinYaw * cosPitch
        lookDirY = sin(cameraPitch.toDouble()).toFloat()
        lookDirZ = -cosYaw * cosPitch

        // Move local player horizontally (WASD joystick) while alive
        if (networkManager.localHp > 0) {
            val fwdX = sinYaw
            val fwdZ = -cosYaw
            val rightX = cosYaw
            val rightZ = sinYaw

            var wishX = fwdX * moveY + rightX * moveX
            var wishZ = fwdZ * moveY + rightZ * moveX
            val wishLenSq = wishX * wishX + wishZ * wishZ
            if (wishLenSq > 1.0f) {
                val inv = 1.0f / sqrt(wishLenSq)
                wishX *= inv
                wishZ *= inv
            }

            playerX += wishX * PLAYER_MOVE_SPEED * deltaTime
            playerZ += wishZ * PLAYER_MOVE_SPEED * deltaTime

            val limit = ARENA_HALF_SIZE - PLAYER_WALL_MARGIN
            if (playerX > limit) playerX = limit
            if (playerX < -limit) playerX = -limit
            if (playerZ > limit) playerZ = limit
            if (playerZ < -limit) playerZ = -limit
        }

        // Copy remote player states from NetworkManager
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        val localId = networkManager.localPlayerId
        if (isOffline) {
            updateOfflineTarget(deltaTime)
        } else {
            networkManager.snapshotPlayers(renderPlayers)
        }

        // Raycast shooting against player AABBs
        val eyeY = PlayerState.EYE_HEIGHT
        if (wantFire && fireCooldown <= 0f && networkManager.localHp > 0) {
            fireCooldown = weaponCooldownSec
            localMuzzleFlash = 0.08f
            val hitId = performShotRaycast(
                playerX, eyeY, playerZ,
                lookDirX, lookDirY, lookDirZ,
                isOffline, localId
            )
            if (hitId != NetworkManager.NO_TARGET) {
                hitMarkerTimer = 0.14f
            }
            if (isOffline) {
                if (hitId == offlineTarget.id) {
                    val nextHp = offlineTarget.hp - weaponDamage
                    if (nextHp <= 0) {
                        offlineTarget.hp = 0
                        offlineTarget.respawnTimer = PlayerState.RESPAWN_SECONDS
                    } else {
                        offlineTarget.hp = nextHp
                    }
                }
            } else {
                networkManager.recordLocalShot(hitId, weaponDamage)
            }
        }

        // Sync local player state to NetworkManager (read at 20 Hz by UDP threads)
        networkManager.updateLocalState(playerX, 0f, playerZ, cameraYaw, cameraPitch)

        // Update camera matrices
        Matrix.setLookAtM(
            viewMatrix, 0,
            playerX, eyeY, playerZ,
            playerX + lookDirX, eyeY + lookDirY, playerZ + lookDirZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        // Subtle sky flash on shot / death; dark #0B0B0A palette for Low quality
        if (localMuzzleFlash > 0f) {
            GLES20.glClearColor(0.20f, 0.21f, 0.24f, 1.0f)
        } else if (networkManager.localHp <= 0) {
            GLES20.glClearColor(0.28f, 0.10f, 0.10f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_LOW) {
            GLES20.glClearColor(0.043f, 0.043f, 0.039f, 1.0f)
        } else if (qualityLevel == GamePrefs.QUALITY_HIGH) {
            GLES20.glClearColor(0.11f, 0.13f, 0.24f, 1.0f)
        } else {
            GLES20.glClearColor(0.08f, 0.09f, 0.13f, 1.0f)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(programHandle)
        GLES20.glUniform3f(lightDirHandle, lightDirX, lightDirY, lightDirZ)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glEnableVertexAttribArray(normalHandle)

        // Floor and 4 arena walls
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

        // Render players / targets using shared player box VBO
        bindVboAttributes(vboIds[2])
        if (isOffline) {
            drawPlayerCube(offlineTarget, hitMarkerTimer > 0f)
        } else {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val p = renderPlayers[i]
                if (!p.active || p.id == localId) continue
                drawPlayerCube(p, false)
            }
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glDisableVertexAttribArray(normalHandle)
        GLES20.glDisableVertexAttribArray(positionHandle)

        // Optional 30 FPS limiter for cooler thermals on Android 4.4.2 devices
        if (minFrameTimeNanos > 0L) {
            val frameElapsedNanos = System.nanoTime() - nowNanos
            val remainNanos = minFrameTimeNanos - frameElapsedNanos
            if (remainNanos > 1_000_000L) {
                try {
                    Thread.sleep(remainNanos / 1_000_000L)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun updateOfflineTarget(dt: Float) {
        if (offlineTarget.hp <= 0) {
            offlineTarget.respawnTimer -= dt
            if (offlineTarget.respawnTimer <= 0f) {
                offlineTarget.hp = PlayerState.MAX_HP
                offlineTarget.respawnTimer = 0f
            }
            return
        }
        offlineTargetPhase += dt * 1.0f
        if (offlineTargetPhase > TWO_PI) {
            offlineTargetPhase -= TWO_PI
        }
        val pd = offlineTargetPhase.toDouble()
        offlineTarget.x = 4.8f * sin(pd).toFloat()
        offlineTarget.z = -2.2f + 2.0f * sin(pd * 2.0).toFloat()
        offlineTarget.y = 0f
        offlineTarget.yaw = offlineTargetPhase
    }

    private fun performShotRaycast(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        isOffline: Boolean,
        localId: Int
    ): Int {
        var bestId = NetworkManager.NO_TARGET
        var bestDist = MAX_RAY_DIST

        if (isOffline) {
            if (offlineTarget.hp > 0) {
                val d = rayIntersectsAabb(
                    ox, oy, oz, dx, dy, dz,
                    offlineTarget.x - PlayerState.HALF_WIDTH,
                    offlineTarget.x + PlayerState.HALF_WIDTH,
                    offlineTarget.y,
                    offlineTarget.y + PlayerState.HEIGHT,
                    offlineTarget.z - PlayerState.HALF_WIDTH,
                    offlineTarget.z + PlayerState.HALF_WIDTH
                )
                if (d >= 0f && d < bestDist) {
                    bestId = offlineTarget.id
                }
            }
            return bestId
        }

        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val p = renderPlayers[i]
            if (!p.active || p.id == localId || p.hp <= 0) continue
            val d = rayIntersectsAabb(
                ox, oy, oz, dx, dy, dz,
                p.x - PlayerState.HALF_WIDTH,
                p.x + PlayerState.HALF_WIDTH,
                p.y,
                p.y + PlayerState.HEIGHT,
                p.z - PlayerState.HALF_WIDTH,
                p.z + PlayerState.HALF_WIDTH
            )
            if (d >= 0f && d < bestDist) {
                bestDist = d
                bestId = p.id
            }
        }
        return bestId
    }

    private fun rayIntersectsAabb(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, maxX: Float,
        minY: Float, maxY: Float,
        minZ: Float, maxZ: Float
    ): Float {
        var tMin = 0.0f
        var tMax = MAX_RAY_DIST

        if (abs(dx) < 1e-6f) {
            if (ox < minX || ox > maxX) return -1f
        } else {
            val invD = 1.0f / dx
            var t1 = (minX - ox) * invD
            var t2 = (maxX - ox) * invD
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        if (abs(dy) < 1e-6f) {
            if (oy < minY || oy > maxY) return -1f
        } else {
            val invD = 1.0f / dy
            var t1 = (minY - oy) * invD
            var t2 = (maxY - oy) * invD
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        if (abs(dz) < 1e-6f) {
            if (oz < minZ || oz > maxZ) return -1f
        } else {
            val invD = 1.0f / dz
            var t1 = (minZ - oz) * invD
            var t2 = (maxZ - oz) * invD
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        return if (tMin >= 0f) tMin else -1f
    }

    private fun drawPlayerCube(p: PlayerState, highlightHit: Boolean) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
        Matrix.rotateM(modelMatrix, 0, -p.yaw * RAD_TO_DEG, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(modelMatrixHandle, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)

        if (p.hp <= 0) {
            GLES20.glUniform3f(colorHandle, 0.34f, 0.36f, 0.40f)
        } else if (highlightHit) {
            GLES20.glUniform3f(colorHandle, 1.0f, 0.96f, 0.72f)
        } else if (p.fired) {
            GLES20.glUniform3f(colorHandle, 1.0f, 0.72f, 0.16f)
        } else {
            val sIdx = p.skinId.coerceIn(0, GamePrefs.SKIN_R.size - 1)
            val hpScale = 0.52f + 0.48f * (p.hp * 0.01f)
            GLES20.glUniform3f(
                colorHandle,
                GamePrefs.SKIN_R[sIdx] * hpScale + 0.18f * hpScale,
                GamePrefs.SKIN_G[sIdx] * hpScale,
                GamePrefs.SKIN_B[sIdx] * hpScale
            )
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, CUBE_VERTEX_COUNT)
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

    private fun createPlayerBoxVertices(hw: Float, h: Float): FloatArray {
        return floatArrayOf(
            // Cara frontal (+Z)
            -hw, 0f, hw, 0f, 0f, 1f,
            hw, 0f, hw, 0f, 0f, 1f,
            hw, h, hw, 0f, 0f, 1f,
            -hw, 0f, hw, 0f, 0f, 1f,
            hw, h, hw, 0f, 0f, 1f,
            -hw, h, hw, 0f, 0f, 1f,

            // Cara trasera (-Z)
            hw, 0f, -hw, 0f, 0f, -1f,
            -hw, 0f, -hw, 0f, 0f, -1f,
            -hw, h, -hw, 0f, 0f, -1f,
            hw, 0f, -hw, 0f, 0f, -1f,
            -hw, h, -hw, 0f, 0f, -1f,
            hw, h, -hw, 0f, 0f, -1f,

            // Cara izquierda (-X)
            -hw, 0f, -hw, -1f, 0f, 0f,
            -hw, 0f, hw, -1f, 0f, 0f,
            -hw, h, hw, -1f, 0f, 0f,
            -hw, 0f, -hw, -1f, 0f, 0f,
            -hw, h, hw, -1f, 0f, 0f,
            -hw, h, -hw, -1f, 0f, 0f,

            // Cara derecha (+X)
            hw, 0f, hw, 1f, 0f, 0f,
            hw, 0f, -hw, 1f, 0f, 0f,
            hw, h, -hw, 1f, 0f, 0f,
            hw, 0f, hw, 1f, 0f, 0f,
            hw, h, -hw, 1f, 0f, 0f,
            hw, h, hw, 1f, 0f, 0f,

            // Cara superior (+Y)
            -hw, h, hw, 0f, 1f, 0f,
            hw, h, hw, 0f, 1f, 0f,
            hw, h, -hw, 0f, 1f, 0f,
            -hw, h, hw, 0f, 1f, 0f,
            hw, h, -hw, 0f, 1f, 0f,
            -hw, h, -hw, 0f, 1f, 0f,

            // Cara inferior (-Y)
            -hw, 0f, -hw, 0f, -1f, 0f,
            hw, 0f, -hw, 0f, -1f, 0f,
            hw, 0f, hw, 0f, -1f, 0f,
            -hw, 0f, -hw, 0f, -1f, 0f,
            hw, 0f, hw, 0f, -1f, 0f,
            -hw, 0f, hw, 0f, -1f, 0f
        )
    }

    private companion object {
        const val BYTES_PER_FLOAT: Int = 4
        const val FLOATS_PER_VERTEX: Int = 6
        const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT

        const val ARENA_HALF_SIZE: Float = 10.0f
        const val WALL_HEIGHT: Float = 3.5f
        const val PLAYER_WALL_MARGIN: Float = 0.7f
        const val PLAYER_MOVE_SPEED: Float = 5.5f

        const val FLOOR_VERTEX_COUNT: Int = 6
        const val CUBE_VERTEX_COUNT: Int = 36

        const val MAX_DELTA_TIME: Float = 0.05f
        const val FIRE_COOLDOWN_SEC: Float = 0.22f
        const val MAX_RAY_DIST: Float = 40.0f
        const val MIN_PITCH_RAD: Float = -1.15f
        const val MAX_PITCH_RAD: Float = 1.15f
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
