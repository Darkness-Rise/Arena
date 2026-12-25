package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.ArenaCollider
import com.sindako.fararena.MapId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pool fijo de efectos de combate en tiempo real (VBO estático `GL_STATIC_DRAW`, cero
 * asignaciones dentro de `onDrawFrame`):
 * - [ShellCasingPool]: casquillos de latón (`#C9A64D` / `#A8842E`) y cartuchos rojos de escopeta,
 *   con gravedad, giro simple y un rebote contra el suelo/superficie antes de desaparecer.
 * - [TracerPool]: trazadores cortos finos desde `muzzleOffset` hacia el punto de impacto.
 * - [ImpactParticlePool]: chispas y polvo ligero en la normal de colisión del mapa o vehículos.
 */
class CombatEffectsPool {

    private val shellPool = ShellCasingPool()
    private val tracerPool = TracerPool()
    private val impactPool = ImpactParticlePool()

    // VBO único estático GL_STATIC_DRAW con las 4 geometrías base ([px,py,pz, nx,ny,nz, r,g,b])
    private val geometryBuffer: FloatBuffer
    private val vboIds: IntArray = IntArray(1)

    private var brassFirstVertex: Int = 0
    private var brassVertexCount: Int = 0
    private var shotgunFirstVertex: Int = 0
    private var shotgunVertexCount: Int = 0
    private var tracerFirstVertex: Int = 0
    private var tracerVertexCount: Int = 0
    private var particleFirstVertex: Int = 0
    private var particleVertexCount: Int = 0

    // Matrices preasignadas reutilizadas cada frame (cero allocations)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // PRNG determinista rápido sin allocations (LCG de 32 bits)
    private var rngState: Int = 0x5A17E3F1

    init {
        val b = StaticVertexBuilder(2048)

        brassFirstVertex = b.vertexCount
        buildBrassCasingGeometry(b)
        brassVertexCount = b.vertexCount - brassFirstVertex

        shotgunFirstVertex = b.vertexCount
        buildShotgunShellGeometry(b)
        shotgunVertexCount = b.vertexCount - shotgunFirstVertex

        tracerFirstVertex = b.vertexCount
        buildTracerGeometry(b)
        tracerVertexCount = b.vertexCount - tracerFirstVertex

        particleFirstVertex = b.vertexCount
        buildImpactQuadGeometry(b)
        particleVertexCount = b.vertexCount - particleFirstVertex

        geometryBuffer = b.toFloatBuffer()
    }

    fun uploadToGpu() {
        release()
        GLES20.glGenBuffers(1, vboIds, 0)
        geometryBuffer.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboIds[0])
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            geometryBuffer.capacity() * BYTES_PER_FLOAT,
            geometryBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        if (vboIds[0] != 0) {
            GLES20.glDeleteBuffers(1, vboIds, 0)
            vboIds[0] = 0
        }
    }

    fun clear() {
        shellPool.clear()
        tracerPool.clear()
        impactPool.clear()
    }

    fun spawnShell(
        x: Float, y: Float, z: Float,
        rightX: Float, rightY: Float, rightZ: Float,
        upX: Float, upY: Float, upZ: Float,
        fwdX: Float, fwdY: Float, fwdZ: Float,
        isShotgun: Boolean,
        yawRad: Float
    ) {
        val sideSpeed = 1.65f + nextRand01() * 0.85f
        val upSpeed = 1.45f + nextRand01() * 0.70f
        val backSpeed = -0.30f + (nextRand01() - 0.5f) * 0.55f
        val vx = rightX * sideSpeed + upX * upSpeed + fwdX * backSpeed
        val vy = rightY * sideSpeed + upY * upSpeed + fwdY * backSpeed
        val vz = rightZ * sideSpeed + upZ * upSpeed + fwdZ * backSpeed
        val yawDeg = yawRad * RAD_TO_DEG + (nextRand01() - 0.5f) * 24f
        val spinYaw = (if (nextRand01() > 0.5f) 1f else -1f) * (320f + nextRand01() * 340f)
        val spinPitch = 520f + nextRand01() * 480f
        shellPool.spawn(
            x = x, y = y, z = z,
            vx = vx, vy = vy, vz = vz,
            isShotgun = isShotgun,
            yawDeg = yawDeg,
            spinYaw = spinYaw,
            spinPitch = spinPitch,
            lifeSec = if (isShotgun) 1.05f else 0.85f
        )
    }

    fun spawnTracer(
        startX: Float, startY: Float, startZ: Float,
        endX: Float, endY: Float, endZ: Float,
        highPresence: Boolean
    ) {
        val dx = endX - startX
        val dy = endY - startY
        val dz = endZ - startZ
        val totalDist = sqrt(dx * dx + dy * dy + dz * dz)
        if (totalDist < 0.35f) return

        val invDist = 1f / totalDist
        val dirX = dx * invDist
        val dirY = dy * invDist
        val dirZ = dz * invDist

        val maxSegment = if (highPresence) 9.5f else 4.2f
        val segLen = if (totalDist < maxSegment) totalDist else maxSegment
        val width = if (highPresence) 0.015f else 0.0085f
        val life = if (highPresence) 0.085f else 0.055f
        val r = if (highPresence) 1.00f else 1.00f
        val g = if (highPresence) 0.88f else 0.80f
        val b = if (highPresence) 0.56f else 0.44f

        tracerPool.spawn(
            x = startX, y = startY, z = startZ,
            dirX = dirX, dirY = dirY, dirZ = dirZ,
            length = segLen,
            width = width,
            lifeSec = life,
            r = r, g = g, b = b
        )
    }

    fun spawnImpact(
        hitX: Float, hitY: Float, hitZ: Float,
        nx: Float, ny: Float, nz: Float,
        reducedMode: Boolean
    ) {
        val ox = hitX + nx * 0.025f
        val oy = hitY + ny * 0.025f
        val oz = hitZ + nz * 0.025f

        // Base tangente ortogonal a la normal para abanico de chispas/polvo
        val ax: Float
        val ay: Float
        val az: Float
        if (kotlin.math.abs(ny) < 0.9f) {
            ax = 0f; ay = 1f; az = 0f
        } else {
            ax = 1f; ay = 0f; az = 0f
        }
        var t1x = ay * nz - az * ny
        var t1y = az * nx - ax * nz
        var t1z = ax * ny - ay * nx
        val t1Len = sqrt(t1x * t1x + t1y * t1y + t1z * t1z)
        if (t1Len > 1e-5f) {
            val inv = 1f / t1Len
            t1x *= inv; t1y *= inv; t1z *= inv
        } else {
            t1x = 1f; t1y = 0f; t1z = 0f
        }
        val t2x = ny * t1z - nz * t1y
        val t2y = nz * t1x - nx * t1z
        val t2z = nx * t1y - ny * t1x

        val sparkCount = if (reducedMode) 2 else 5
        for (i in 0 until sparkCount) {
            val u = (nextRand01() - 0.5f) * 2.1f
            val v = (nextRand01() - 0.5f) * 2.1f
            val normalPush = 1.4f + nextRand01() * 2.2f
            val vx = nx * normalPush + t1x * u + t2x * v
            val vy = ny * normalPush + t1y * u + t2y * v + 0.55f
            val vz = nz * normalPush + t1z * u + t2z * v
            impactPool.spawn(
                isSpark = true,
                x = ox, y = oy, z = oz,
                vx = vx, vy = vy, vz = vz,
                size = 0.032f + nextRand01() * 0.022f,
                lifeSec = 0.14f + nextRand01() * 0.10f,
                r = 1.00f,
                g = 0.78f + nextRand01() * 0.18f,
                b = 0.30f + nextRand01() * 0.16f
            )
        }

        val dustCount = if (reducedMode) 1 else 3
        for (i in 0 until dustCount) {
            val u = (nextRand01() - 0.5f) * 0.85f
            val v = (nextRand01() - 0.5f) * 0.85f
            val normalPush = 0.45f + nextRand01() * 0.65f
            val vx = nx * normalPush + t1x * u + t2x * v
            val vy = ny * normalPush + t1y * u + t2y * v + 0.35f
            val vz = nz * normalPush + t1z * u + t2z * v
            impactPool.spawn(
                isSpark = false,
                x = ox, y = oy, z = oz,
                vx = vx, vy = vy, vz = vz,
                size = 0.075f + nextRand01() * 0.045f,
                lifeSec = 0.24f + nextRand01() * 0.12f,
                r = 0.76f,
                g = 0.72f,
                b = 0.66f
            )
        }
    }

    fun step(dt: Float, mapId: MapId) {
        if (dt <= 0f) return
        shellPool.step(dt, mapId)
        tracerPool.step(dt)
        impactPool.step(dt)
    }

    /**
     * Dibuja los casquillos activos usando el shader iluminado de armas (`weaponProgramHandle`),
     * con los atributos `aPosition`, `aNormal`, `aColor` ya habilitados.
     */
    fun drawCasings(
        vpMatrix: FloatArray,
        weaponModelHandle: Int,
        weaponMvpHandle: Int,
        weaponTintHandle: Int,
        weaponPosHandle: Int,
        weaponNormalHandle: Int,
        weaponColorHandle: Int
    ) {
        val vboId = vboIds[0]
        if (vboId == 0 || !shellPool.hasAnyActive()) return

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glVertexAttribPointer(weaponPosHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(weaponNormalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)
        GLES20.glVertexAttribPointer(weaponColorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)
        GLES20.glUniform3f(weaponTintHandle, 1.0f, 1.0f, 1.0f)

        for (i in 0 until MAX_SHELLS) {
            if (!shellPool.active[i]) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, shellPool.x[i], shellPool.y[i], shellPool.z[i])
            Matrix.rotateM(modelMatrix, 0, shellPool.yawDeg[i], 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, shellPool.pitchDeg[i], 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, shellPool.rollDeg[i], 0f, 0f, 1f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponModelHandle, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(weaponMvpHandle, 1, false, mvpMatrix, 0)
            if (shellPool.isShotgun[i]) {
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, shotgunFirstVertex, shotgunVertexCount)
            } else {
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, brassFirstVertex, brassVertexCount)
            }
        }
    }

    /**
     * Dibuja trazadores cortos, chispas de impacto (mezcla aditiva `GL_ONE`) y polvo (alfa suave)
     * con el shader `fxProgramHandle` sin iluminar ni niebla.
     */
    fun drawEffects(
        vpMatrix: FloatArray,
        fxProgramHandle: Int,
        fxMvpHandle: Int,
        fxColorScaleHandle: Int,
        fxPosHandle: Int,
        fxColorHandle: Int
    ) {
        val vboId = vboIds[0]
        if (vboId == 0 || fxProgramHandle == 0) return
        val anyTracer = tracerPool.hasAnyActive()
        val anyImpact = impactPool.hasAnyActive()
        if (!anyTracer && !anyImpact) return

        GLES20.glUseProgram(fxProgramHandle)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(fxPosHandle)
        GLES20.glEnableVertexAttribArray(fxColorHandle)
        GLES20.glVertexAttribPointer(fxPosHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(fxColorHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, COLOR_OFFSET_BYTES)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        // 1. Trazadores y chispas en mezcla aditiva (GL_ONE, GL_ONE)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
        if (anyTracer) {
            for (i in 0 until MAX_TRACERS) {
                if (!tracerPool.active[i]) continue
                val fade = (1f - tracerPool.age[i] / tracerPool.life[i]).coerceIn(0f, 1f)
                val dx = tracerPool.dirX[i]
                val dy = tracerPool.dirY[i]
                val dz = tracerPool.dirZ[i]
                val horiz = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-4f)
                val yawDeg = atan2(-dx.toDouble(), (-dz).toDouble()).toFloat() * RAD_TO_DEG
                val pitchDeg = atan2(dy.toDouble(), horiz.toDouble()).toFloat() * RAD_TO_DEG

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, tracerPool.x[i], tracerPool.y[i], tracerPool.z[i])
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
                val w = tracerPool.width[i]
                Matrix.scaleM(modelMatrix, 0, w, w, tracerPool.length[i])
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

                GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(
                    fxColorScaleHandle,
                    tracerPool.r[i] * fade,
                    tracerPool.g[i] * fade,
                    tracerPool.b[i] * fade,
                    1.0f
                )
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, tracerFirstVertex, tracerVertexCount)
            }
        }

        if (anyImpact) {
            for (i in 0 until MAX_IMPACTS) {
                if (!impactPool.active[i] || !impactPool.isSpark[i]) continue
                val fade = (1f - impactPool.age[i] / impactPool.life[i]).coerceIn(0f, 1f)
                val s = impactPool.size[i] * (0.45f + 0.55f * fade)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, impactPool.x[i], impactPool.y[i], impactPool.z[i])
                Matrix.scaleM(modelMatrix, 0, s, s, s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

                GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(
                    fxColorScaleHandle,
                    impactPool.r[i] * fade,
                    impactPool.g[i] * fade,
                    impactPool.b[i] * fade,
                    1.0f
                )
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, particleFirstVertex, particleVertexCount)
            }

            // 2. Polvo ligero de impacto en alfa estándar
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (i in 0 until MAX_IMPACTS) {
                if (!impactPool.active[i] || impactPool.isSpark[i]) continue
                val norm = (impactPool.age[i] / impactPool.life[i]).coerceIn(0f, 1f)
                val alpha = (1f - norm) * 0.42f
                val s = impactPool.size[i] * (0.75f + 0.90f * norm)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, impactPool.x[i], impactPool.y[i], impactPool.z[i])
                Matrix.scaleM(modelMatrix, 0, s, s, s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

                GLES20.glUniformMatrix4fv(fxMvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(
                    fxColorScaleHandle,
                    impactPool.r[i],
                    impactPool.g[i],
                    impactPool.b[i],
                    alpha
                )
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, particleFirstVertex, particleVertexCount)
            }
        }

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDisableVertexAttribArray(fxColorHandle)
        GLES20.glDisableVertexAttribArray(fxPosHandle)
    }

    private fun nextRand01(): Float {
        rngState = rngState * 1664525 + 1013904223
        val bits = (rngState ushr 8) and 0xFFFFFF
        return bits * (1f / 16777216f)
    }

    private class ShellCasingPool {
        val active = BooleanArray(MAX_SHELLS)
        val isShotgun = BooleanArray(MAX_SHELLS)
        val x = FloatArray(MAX_SHELLS)
        val y = FloatArray(MAX_SHELLS)
        val z = FloatArray(MAX_SHELLS)
        val vx = FloatArray(MAX_SHELLS)
        val vy = FloatArray(MAX_SHELLS)
        val vz = FloatArray(MAX_SHELLS)
        val yawDeg = FloatArray(MAX_SHELLS)
        val pitchDeg = FloatArray(MAX_SHELLS)
        val rollDeg = FloatArray(MAX_SHELLS)
        val spinYaw = FloatArray(MAX_SHELLS)
        val spinPitch = FloatArray(MAX_SHELLS)
        val age = FloatArray(MAX_SHELLS)
        val life = FloatArray(MAX_SHELLS)
        val bounced = BooleanArray(MAX_SHELLS)
        private var cursor: Int = 0

        fun clear() {
            for (i in 0 until MAX_SHELLS) active[i] = false
            cursor = 0
        }

        fun hasAnyActive(): Boolean {
            for (i in 0 until MAX_SHELLS) if (active[i]) return true
            return false
        }

        fun spawn(
            x: Float, y: Float, z: Float,
            vx: Float, vy: Float, vz: Float,
            isShotgun: Boolean,
            yawDeg: Float,
            spinYaw: Float,
            spinPitch: Float,
            lifeSec: Float
        ) {
            var slot = -1
            for (i in 0 until MAX_SHELLS) {
                if (!active[i]) {
                    slot = i
                    break
                }
            }
            if (slot < 0) {
                slot = cursor
                cursor = (cursor + 1) % MAX_SHELLS
            }
            active[slot] = true
            this.isShotgun[slot] = isShotgun
            this.x[slot] = x
            this.y[slot] = y
            this.z[slot] = z
            this.vx[slot] = vx
            this.vy[slot] = vy
            this.vz[slot] = vz
            this.yawDeg[slot] = yawDeg
            this.pitchDeg[slot] = 0f
            this.rollDeg[slot] = 0f
            this.spinYaw[slot] = spinYaw
            this.spinPitch[slot] = spinPitch
            this.age[slot] = 0f
            this.life[slot] = lifeSec
            this.bounced[slot] = false
        }

        fun step(dt: Float, mapId: MapId) {
            for (i in 0 until MAX_SHELLS) {
                if (!active[i]) continue
                val nextAge = age[i] + dt
                if (nextAge >= life[i]) {
                    active[i] = false
                    continue
                }
                age[i] = nextAge

                vy[i] -= SHELL_GRAVITY * dt
                val nx = x[i] + vx[i] * dt
                val ny = y[i] + vy[i] * dt
                val nz = z[i] + vz[i] * dt

                val floorY = ArenaCollider.sampleSurfaceFloorY(nx, ny, nz, mapId) + 0.012f
                if (ny <= floorY && vy[i] < 0f) {
                    y[i] = floorY
                    if (!bounced[i]) {
                        bounced[i] = true
                        vy[i] = max(0.65f, -vy[i] * 0.42f)
                        vx[i] *= 0.55f
                        vz[i] *= 0.55f
                        spinYaw[i] *= 0.5f
                        spinPitch[i] *= 0.45f
                    } else {
                        vy[i] = 0f
                        vx[i] *= 0.25f
                        vz[i] *= 0.25f
                        spinYaw[i] = 0f
                        spinPitch[i] = 0f
                        pitchDeg[i] = 0f
                    }
                } else {
                    y[i] = ny
                }
                x[i] = nx
                z[i] = nz
                yawDeg[i] += spinYaw[i] * dt
                pitchDeg[i] += spinPitch[i] * dt
            }
        }
    }

    private class TracerPool {
        val active = BooleanArray(MAX_TRACERS)
        val x = FloatArray(MAX_TRACERS)
        val y = FloatArray(MAX_TRACERS)
        val z = FloatArray(MAX_TRACERS)
        val dirX = FloatArray(MAX_TRACERS)
        val dirY = FloatArray(MAX_TRACERS)
        val dirZ = FloatArray(MAX_TRACERS)
        val length = FloatArray(MAX_TRACERS)
        val width = FloatArray(MAX_TRACERS)
        val age = FloatArray(MAX_TRACERS)
        val life = FloatArray(MAX_TRACERS)
        val r = FloatArray(MAX_TRACERS)
        val g = FloatArray(MAX_TRACERS)
        val b = FloatArray(MAX_TRACERS)
        private var cursor: Int = 0

        fun clear() {
            for (i in 0 until MAX_TRACERS) active[i] = false
            cursor = 0
        }

        fun hasAnyActive(): Boolean {
            for (i in 0 until MAX_TRACERS) if (active[i]) return true
            return false
        }

        fun spawn(
            x: Float, y: Float, z: Float,
            dirX: Float, dirY: Float, dirZ: Float,
            length: Float,
            width: Float,
            lifeSec: Float,
            r: Float, g: Float, b: Float
        ) {
            var slot = -1
            for (i in 0 until MAX_TRACERS) {
                if (!active[i]) {
                    slot = i
                    break
                }
            }
            if (slot < 0) {
                slot = cursor
                cursor = (cursor + 1) % MAX_TRACERS
            }
            active[slot] = true
            this.x[slot] = x
            this.y[slot] = y
            this.z[slot] = z
            this.dirX[slot] = dirX
            this.dirY[slot] = dirY
            this.dirZ[slot] = dirZ
            this.length[slot] = length
            this.width[slot] = width
            this.age[slot] = 0f
            this.life[slot] = lifeSec
            this.r[slot] = r
            this.g[slot] = g
            this.b[slot] = b
        }

        fun step(dt: Float) {
            for (i in 0 until MAX_TRACERS) {
                if (!active[i]) continue
                val nextAge = age[i] + dt
                if (nextAge >= life[i]) {
                    active[i] = false
                } else {
                    age[i] = nextAge
                }
            }
        }
    }

    private class ImpactParticlePool {
        val active = BooleanArray(MAX_IMPACTS)
        val isSpark = BooleanArray(MAX_IMPACTS)
        val x = FloatArray(MAX_IMPACTS)
        val y = FloatArray(MAX_IMPACTS)
        val z = FloatArray(MAX_IMPACTS)
        val vx = FloatArray(MAX_IMPACTS)
        val vy = FloatArray(MAX_IMPACTS)
        val vz = FloatArray(MAX_IMPACTS)
        val size = FloatArray(MAX_IMPACTS)
        val age = FloatArray(MAX_IMPACTS)
        val life = FloatArray(MAX_IMPACTS)
        val r = FloatArray(MAX_IMPACTS)
        val g = FloatArray(MAX_IMPACTS)
        val b = FloatArray(MAX_IMPACTS)
        private var cursor: Int = 0

        fun clear() {
            for (i in 0 until MAX_IMPACTS) active[i] = false
            cursor = 0
        }

        fun hasAnyActive(): Boolean {
            for (i in 0 until MAX_IMPACTS) if (active[i]) return true
            return false
        }

        fun spawn(
            isSpark: Boolean,
            x: Float, y: Float, z: Float,
            vx: Float, vy: Float, vz: Float,
            size: Float,
            lifeSec: Float,
            r: Float, g: Float, b: Float
        ) {
            var slot = -1
            for (i in 0 until MAX_IMPACTS) {
                if (!active[i]) {
                    slot = i
                    break
                }
            }
            if (slot < 0) {
                slot = cursor
                cursor = (cursor + 1) % MAX_IMPACTS
            }
            active[slot] = true
            this.isSpark[slot] = isSpark
            this.x[slot] = x
            this.y[slot] = y
            this.z[slot] = z
            this.vx[slot] = vx
            this.vy[slot] = vy
            this.vz[slot] = vz
            this.size[slot] = size
            this.age[slot] = 0f
            this.life[slot] = lifeSec
            this.r[slot] = r
            this.g[slot] = g
            this.b[slot] = b
        }

        fun step(dt: Float) {
            for (i in 0 until MAX_IMPACTS) {
                if (!active[i]) continue
                val nextAge = age[i] + dt
                if (nextAge >= life[i]) {
                    active[i] = false
                    continue
                }
                age[i] = nextAge
                if (isSpark[i]) {
                    vy[i] -= SPARK_GRAVITY * dt
                } else {
                    vx[i] *= (1f - 3.5f * dt).coerceAtLeast(0f)
                    vz[i] *= (1f - 3.5f * dt).coerceAtLeast(0f)
                }
                x[i] += vx[i] * dt
                y[i] += vy[i] * dt
                z[i] += vz[i] * dt
            }
        }
    }

    private fun buildBrassCasingGeometry(b: StaticVertexBuilder) {
        // Casquillo cilíndrico/bloque en latón (#C9A64D cuerpo, #A8842E culote)
        val brassR = 0.788f
        val brassG = 0.651f
        val brassB = 0.302f
        val rimR = 0.659f
        val rimG = 0.518f
        val rimB = 0.180f

        b.addCylinderZ(0f, 0f, 0.0046f, -0.014f, 0.010f, 6, brassR, brassG, brassB)
        b.addCylinderZ(0f, 0f, 0.0054f, 0.010f, 0.014f, 6, rimR, rimG, rimB)
    }

    private fun buildShotgunShellGeometry(b: StaticVertexBuilder) {
        // Cartucho rojo de escopeta (#B82620) con culote metálico de latón (#C9A64D)
        val redR = 0.722f
        val redG = 0.149f
        val redB = 0.125f
        val brassR = 0.788f
        val brassG = 0.651f
        val brassB = 0.302f
        val rimR = 0.659f
        val rimG = 0.518f
        val rimB = 0.180f

        b.addCylinderZ(0f, 0f, 0.0085f, -0.024f, 0.010f, 8, redR, redG, redB)
        b.addCylinderZ(0f, 0f, 0.0088f, 0.010f, 0.021f, 8, brassR, brassG, brassB)
        b.addCylinderZ(0f, 0f, 0.0096f, 0.021f, 0.025f, 8, rimR, rimG, rimB)
    }

    private fun buildTracerGeometry(b: StaticVertexBuilder) {
        // Prisma fino afilado a lo largo de -Z (de 0.0 a -1.0)
        b.addTaperedQuadZ(
            z0 = 0.0f, hw0 = 0.65f, r0 = 1.0f, g0 = 0.96f, b0 = 0.80f,
            z1 = -1.0f, hw1 = 0.18f, r1 = 1.0f, g1 = 0.55f, b1 = 0.14f
        )
    }

    private fun buildImpactQuadGeometry(b: StaticVertexBuilder) {
        // Cruz ortogonal compacta de 3 planos para chispas y polvo (visible desde cualquier ángulo)
        val s = 1.0f
        // Plano XY
        b.addRawQuad(
            -s, s, 0f, -s, -s, 0f, s, -s, 0f, s, s, 0f,
            0f, 0f, 1f, 1f, 1f, 1f
        )
        // Plano XZ
        b.addRawQuad(
            -s, 0f, s, -s, 0f, -s, s, 0f, -s, s, 0f, s,
            0f, 1f, 0f, 1f, 1f, 1f
        )
        // Plano YZ
        b.addRawQuad(
            0f, s, -s, 0f, -s, -s, 0f, -s, s, 0f, s, s,
            1f, 0f, 0f, 1f, 1f, 1f
        )
    }

    private class StaticVertexBuilder(initialCapacityFloats: Int) {
        private var data: FloatArray = FloatArray(initialCapacityFloats)
        private var size: Int = 0

        val vertexCount: Int
            get() = size / FLOATS_PER_VERTEX

        fun toFloatBuffer(): FloatBuffer {
            val bb = ByteBuffer.allocateDirect(size * BYTES_PER_FLOAT)
            bb.order(ByteOrder.nativeOrder())
            val fb = bb.asFloatBuffer()
            fb.put(data, 0, size)
            fb.position(0)
            return fb
        }

        private fun ensureCapacity(extraFloats: Int) {
            val needed = size + extraFloats
            if (needed <= data.size) return
            var nextCap = data.size * 2
            while (nextCap < needed) nextCap *= 2
            val copy = FloatArray(nextCap)
            System.arraycopy(data, 0, copy, 0, size)
            data = copy
        }

        private fun emitVertex(
            px: Float, py: Float, pz: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float
        ) {
            ensureCapacity(FLOATS_PER_VERTEX)
            data[size++] = px
            data[size++] = py
            data[size++] = pz
            data[size++] = nx
            data[size++] = ny
            data[size++] = nz
            data[size++] = r
            data[size++] = g
            data[size++] = b
        }

        fun addRawQuad(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float
        ) {
            emitVertex(ax, ay, az, nx, ny, nz, r, g, b)
            emitVertex(bx, by, bz, nx, ny, nz, r, g, b)
            emitVertex(cx, cy, cz, nx, ny, nz, r, g, b)
            emitVertex(ax, ay, az, nx, ny, nz, r, g, b)
            emitVertex(cx, cy, cz, nx, ny, nz, r, g, b)
            emitVertex(dx, dy, dz, nx, ny, nz, r, g, b)
        }

        fun addTaperedQuadZ(
            z0: Float, hw0: Float, r0: Float, g0: Float, b0: Float,
            z1: Float, hw1: Float, r1: Float, g1: Float, b1: Float
        ) {
            // Cinta horizontal (XZ)
            emitVertex(-hw0, 0f, z0, 0f, 1f, 0f, r0, g0, b0)
            emitVertex(-hw1, 0f, z1, 0f, 1f, 0f, r1, g1, b1)
            emitVertex(hw1, 0f, z1, 0f, 1f, 0f, r1, g1, b1)
            emitVertex(-hw0, 0f, z0, 0f, 1f, 0f, r0, g0, b0)
            emitVertex(hw1, 0f, z1, 0f, 1f, 0f, r1, g1, b1)
            emitVertex(hw0, 0f, z0, 0f, 1f, 0f, r0, g0, b0)

            // Cinta vertical (YZ)
            emitVertex(0f, -hw0, z0, 1f, 0f, 0f, r0, g0, b0)
            emitVertex(0f, -hw1, z1, 1f, 0f, 0f, r1, g1, b1)
            emitVertex(0f, hw1, z1, 1f, 0f, 0f, r1, g1, b1)
            emitVertex(0f, -hw0, z0, 1f, 0f, 0f, r0, g0, b0)
            emitVertex(0f, hw1, z1, 1f, 0f, 0f, r1, g1, b1)
            emitVertex(0f, hw0, z0, 1f, 0f, 0f, r0, g0, b0)
        }

        private fun emitTriWithComputedNormal(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            r: Float, g: Float, b: Float
        ) {
            val ux = bx - ax
            val uy = by - ay
            val uz = bz - az
            val vx = cx - ax
            val vy = cy - ay
            val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                val inv = 1f / len
                nx *= inv; ny *= inv; nz *= inv
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }
            emitVertex(ax, ay, az, nx, ny, nz, r, g, b)
            emitVertex(bx, by, bz, nx, ny, nz, r, g, b)
            emitVertex(cx, cy, cz, nx, ny, nz, r, g, b)
        }

        fun addCylinderZ(
            cx: Float, cy: Float, radius: Float,
            minZ: Float, maxZ: Float, segments: Int,
            r: Float, g: Float, b: Float
        ) {
            val twoPi = 6.28318530718
            for (s in 0 until segments) {
                val a0 = (s.toDouble() / segments.toDouble()) * twoPi
                val a1 = ((s + 1).toDouble() / segments.toDouble()) * twoPi
                val x0 = cx + cos(a0).toFloat() * radius
                val y0 = cy + sin(a0).toFloat() * radius
                val x1 = cx + cos(a1).toFloat() * radius
                val y1 = cy + sin(a1).toFloat() * radius
                emitTriWithComputedNormal(x0, y0, maxZ, x0, y0, minZ, x1, y1, minZ, r, g, b)
                emitTriWithComputedNormal(x0, y0, maxZ, x1, y1, minZ, x1, y1, maxZ, r, g, b)
                emitTriWithComputedNormal(cx, cy, minZ, x1, y1, minZ, x0, y0, minZ, r, g, b)
                emitTriWithComputedNormal(cx, cy, maxZ, x0, y0, maxZ, x1, y1, maxZ, r, g, b)
            }
        }
    }

    companion object {
        const val MAX_SHELLS: Int = 24
        const val MAX_TRACERS: Int = 12
        const val MAX_IMPACTS: Int = 48

        private const val BYTES_PER_FLOAT: Int = 4
        private const val FLOATS_PER_VERTEX: Int = 9
        private const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        private const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        private const val COLOR_OFFSET_BYTES: Int = 6 * BYTES_PER_FLOAT

        private const val SHELL_GRAVITY: Float = 14.5f
        private const val SPARK_GRAVITY: Float = 9.5f
        private const val RAD_TO_DEG: Float = 57.29578f
    }
}
