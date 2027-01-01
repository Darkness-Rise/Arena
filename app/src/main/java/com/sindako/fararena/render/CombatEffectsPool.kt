package com.sindako.fararena.render

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.ArenaCollider
import com.sindako.fararena.DamageType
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
    private val deathCubePool = DeathCubePool()

    // VBO único estático GL_STATIC_DRAW con las geometrías base ([px,py,pz, nx,ny,nz, r,g,b])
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
    private var cubeFirstVertex: Int = 0
    private var cubeVertexCount: Int = 0

    // Matrices preasignadas reutilizadas cada frame (cero allocations)
    private val modelMatrix: FloatArray = FloatArray(16)
    private val mvpMatrix: FloatArray = FloatArray(16)

    // PRNG determinista rápido sin allocations (LCG de 32 bits)
    private var rngState: Int = 0x5A17E3F1

    init {
        val b = StaticVertexBuilder(4096)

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

        cubeFirstVertex = b.vertexCount
        buildDeathCubeGeometry(b)
        cubeVertexCount = b.vertexCount - cubeFirstVertex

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

    fun clear(clearDeathCubes: Boolean = true) {
        shellPool.clear()
        tracerPool.clear()
        impactPool.clear()
        if (clearDeathCubes) {
            deathCubePool.clear()
        }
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

    /**
     * Emite polvo ligero a ras de suelo (y chispas sutiles en modo ALTO) al deslizarse.
     * Reutiliza `impactPool` sin asignaciones por frame.
     */
    fun spawnSlideDust(
        x: Float,
        y: Float,
        z: Float,
        fwdX: Float,
        fwdZ: Float,
        reducedMode: Boolean
    ) {
        val sideX = -fwdZ
        val sideZ = fwdX
        val baseY = y + 0.04f
        val dustCount = if (reducedMode) 1 else 2
        for (i in 0 until dustCount) {
            val sideSpread = (nextRand01() - 0.5f) * 0.42f
            val backOff = 0.14f + nextRand01() * 0.28f
            val px = x - fwdX * backOff + sideX * sideSpread
            val pz = z - fwdZ * backOff + sideZ * sideSpread
            val speedBack = 0.35f + nextRand01() * 0.55f
            val speedSide = (nextRand01() - 0.5f) * 0.45f
            impactPool.spawn(
                isSpark = false,
                x = px,
                y = baseY + nextRand01() * 0.04f,
                z = pz,
                vx = -fwdX * speedBack + sideX * speedSide,
                vy = 0.22f + nextRand01() * 0.26f,
                vz = -fwdZ * speedBack + sideZ * speedSide,
                size = 0.085f + nextRand01() * 0.045f,
                lifeSec = 0.22f + nextRand01() * 0.12f,
                r = 0.78f,
                g = 0.73f,
                b = 0.65f
            )
        }
        if (!reducedMode) {
            val sideSpread = (nextRand01() - 0.5f) * 0.28f
            val px = x - fwdX * 0.12f + sideX * sideSpread
            val pz = z - fwdZ * 0.12f + sideZ * sideSpread
            impactPool.spawn(
                isSpark = true,
                x = px,
                y = baseY,
                z = pz,
                vx = -fwdX * (0.9f + nextRand01() * 0.8f) + sideX * (nextRand01() - 0.5f) * 0.75f,
                vy = 0.35f + nextRand01() * 0.45f,
                vz = -fwdZ * (0.9f + nextRand01() * 0.8f) + sideZ * (nextRand01() - 0.5f) * 0.75f,
                size = 0.024f + nextRand01() * 0.014f,
                lifeSec = 0.09f + nextRand01() * 0.05f,
                r = 1.00f,
                g = 0.80f + nextRand01() * 0.16f,
                b = 0.34f + nextRand01() * 0.14f
            )
        }
    }

    /**
     * Emite partículas locales de impacto en 3P (sangre/chispas, ráfaga cuerpo a cuerpo,
     * explosión o polvo de caída) sin asignaciones por frame.
     */
    fun spawnDamageImpact(
        damageTypeCode: Int,
        hitX: Float,
        hitY: Float,
        hitZ: Float,
        dirX: Float,
        dirY: Float,
        dirZ: Float,
        intensity: Float,
        reducedMode: Boolean
    ) {
        val safeInt = intensity.coerceIn(0.2f, 1.0f)
        when (damageTypeCode) {
            DamageType.BULLET.code, DamageType.MELEE.code -> {
                val isMelee = damageTypeCode == DamageType.MELEE.code
                val bloodCount = if (reducedMode) (if (isMelee) 4 else 2) else (if (isMelee) 7 else 5)
                val speedScale = (if (isMelee) 1.35f else 1.0f) * (0.75f + 0.45f * safeInt)
                for (i in 0 until bloodCount) {
                    val spreadX = (nextRand01() - 0.5f) * 1.9f
                    val spreadY = (nextRand01() - 0.25f) * 1.35f
                    val spreadZ = (nextRand01() - 0.5f) * 1.9f
                    val vx = (dirX * 1.25f + spreadX) * speedScale
                    val vy = (dirY * 0.8f + 0.65f + spreadY) * speedScale
                    val vz = (dirZ * 1.25f + spreadZ) * speedScale
                    impactPool.spawn(
                        isSpark = false,
                        x = hitX + (nextRand01() - 0.5f) * 0.08f,
                        y = hitY + (nextRand01() - 0.5f) * 0.08f,
                        z = hitZ + (nextRand01() - 0.5f) * 0.08f,
                        vx = vx,
                        vy = vy,
                        vz = vz,
                        size = (if (isMelee) 0.044f else 0.036f) + nextRand01() * 0.024f,
                        lifeSec = 0.20f + nextRand01() * 0.14f,
                        r = 0.72f + nextRand01() * 0.18f,
                        g = 0.06f + nextRand01() * 0.05f,
                        b = 0.05f + nextRand01() * 0.04f,
                        gravity = 9.2f,
                        drag = 1.4f,
                        alphaPeak = 0.88f,
                        growRate = 0.24f
                    )
                }
                val sparkCount = if (reducedMode) 1 else (if (isMelee) 4 else 3)
                for (i in 0 until sparkCount) {
                    val vx = dirX * 1.8f + (nextRand01() - 0.5f) * 2.8f
                    val vy = 0.65f + nextRand01() * 1.6f
                    val vz = dirZ * 1.8f + (nextRand01() - 0.5f) * 2.8f
                    impactPool.spawn(
                        isSpark = true,
                        x = hitX,
                        y = hitY,
                        z = hitZ,
                        vx = vx,
                        vy = vy,
                        vz = vz,
                        size = 0.026f + nextRand01() * 0.018f,
                        lifeSec = 0.10f + nextRand01() * 0.07f,
                        r = 1.00f,
                        g = if (isMelee) 0.88f else 0.66f + nextRand01() * 0.22f,
                        b = if (isMelee) 0.52f else 0.28f + nextRand01() * 0.15f,
                        gravity = 8.8f,
                        drag = 0.5f,
                        alphaPeak = 1.0f,
                        growRate = 0f
                    )
                }
            }
            DamageType.EXPLOSIVE.code -> {
                val sparkCount = if (reducedMode) 4 else 9
                for (i in 0 until sparkCount) {
                    val angle = nextRand01() * 6.2831855f
                    val horiz = 1.6f + nextRand01() * 2.6f
                    val vx = cos(angle.toDouble()).toFloat() * horiz
                    val vz = sin(angle.toDouble()).toFloat() * horiz
                    val vy = 1.2f + nextRand01() * 2.8f
                    impactPool.spawn(
                        isSpark = true,
                        x = hitX,
                        y = hitY + 0.10f,
                        z = hitZ,
                        vx = vx,
                        vy = vy,
                        vz = vz,
                        size = 0.042f + nextRand01() * 0.028f,
                        lifeSec = 0.18f + nextRand01() * 0.14f,
                        r = 1.00f,
                        g = 0.64f + nextRand01() * 0.30f,
                        b = 0.18f + nextRand01() * 0.16f,
                        gravity = 8.0f,
                        drag = 1.0f,
                        alphaPeak = 1.0f,
                        growRate = 0f
                    )
                }
                val smokeCount = if (reducedMode) 2 else 5
                for (i in 0 until smokeCount) {
                    val angle = nextRand01() * 6.2831855f
                    val horiz = 0.45f + nextRand01() * 0.95f
                    impactPool.spawn(
                        isSpark = false,
                        x = hitX + (nextRand01() - 0.5f) * 0.25f,
                        y = hitY + nextRand01() * 0.20f,
                        z = hitZ + (nextRand01() - 0.5f) * 0.25f,
                        vx = cos(angle.toDouble()).toFloat() * horiz,
                        vy = 0.75f + nextRand01() * 0.95f,
                        vz = sin(angle.toDouble()).toFloat() * horiz,
                        size = 0.12f + nextRand01() * 0.08f,
                        lifeSec = 0.38f + nextRand01() * 0.22f,
                        r = 0.34f + nextRand01() * 0.10f,
                        g = 0.31f + nextRand01() * 0.08f,
                        b = 0.29f + nextRand01() * 0.07f,
                        gravity = -0.75f,
                        drag = 2.6f,
                        alphaPeak = 0.52f,
                        growRate = 1.35f
                    )
                }
            }
            DamageType.BURN.code -> {
                spawnBurnEmberStep(hitX, hitY - 0.85f, hitZ, 1.55f, reducedMode)
            }
            DamageType.FALL.code, DamageType.GENERIC.code -> {
                val dustCount = if (reducedMode) 3 else 6
                for (i in 0 until dustCount) {
                    val angle = nextRand01() * 6.2831855f
                    val horiz = 0.75f + nextRand01() * 1.15f * safeInt
                    impactPool.spawn(
                        isSpark = false,
                        x = hitX + cos(angle.toDouble()).toFloat() * 0.12f,
                        y = hitY + 0.06f,
                        z = hitZ + sin(angle.toDouble()).toFloat() * 0.12f,
                        vx = cos(angle.toDouble()).toFloat() * horiz,
                        vy = 0.32f + nextRand01() * 0.42f,
                        vz = sin(angle.toDouble()).toFloat() * horiz,
                        size = 0.095f + nextRand01() * 0.055f,
                        lifeSec = 0.28f + nextRand01() * 0.14f,
                        r = 0.76f,
                        g = 0.71f,
                        b = 0.63f,
                        gravity = 0.4f,
                        drag = 3.2f,
                        alphaPeak = 0.48f,
                        growRate = 1.15f
                    )
                }
            }
        }
    }

    /**
     * Emite brasas ascendentes y humo continuo mientras el estado BURN está activo en 3P.
     */
    fun spawnBurnEmberStep(
        x: Float,
        y: Float,
        z: Float,
        bodyHeight: Float,
        reducedMode: Boolean
    ) {
        val h = bodyHeight.coerceIn(0.6f, 1.9f)
        val px = x + (nextRand01() - 0.5f) * 0.42f
        val py = y + 0.22f + nextRand01() * (h * 0.78f)
        val pz = z + (nextRand01() - 0.5f) * 0.42f
        impactPool.spawn(
            isSpark = true,
            x = px,
            y = py,
            z = pz,
            vx = (nextRand01() - 0.5f) * 0.45f,
            vy = 0.85f + nextRand01() * 0.75f,
            vz = (nextRand01() - 0.5f) * 0.45f,
            size = 0.028f + nextRand01() * 0.020f,
            lifeSec = 0.24f + nextRand01() * 0.16f,
            r = 1.00f,
            g = 0.52f + nextRand01() * 0.34f,
            b = 0.12f + nextRand01() * 0.12f,
            gravity = -1.25f,
            drag = 1.1f,
            alphaPeak = 1.0f,
            growRate = 0f
        )
        if (!reducedMode || nextRand01() > 0.45f) {
            impactPool.spawn(
                isSpark = false,
                x = x + (nextRand01() - 0.5f) * 0.36f,
                y = y + 0.40f + nextRand01() * (h * 0.65f),
                z = z + (nextRand01() - 0.5f) * 0.36f,
                vx = (nextRand01() - 0.5f) * 0.26f,
                vy = 0.65f + nextRand01() * 0.48f,
                vz = (nextRand01() - 0.5f) * 0.26f,
                size = 0.075f + nextRand01() * 0.045f,
                lifeSec = 0.32f + nextRand01() * 0.18f,
                r = 0.30f,
                g = 0.27f,
                b = 0.25f,
                gravity = -0.55f,
                drag = 1.8f,
                alphaPeak = 0.38f,
                growRate = 1.25f
            )
        }
    }

    /**
     * Dispara la explosión/desintegración de cubitos tomando los colores reales de la skin
     * del jugador fallecido (cabeza, torso, brazos y piernas). Cero asignaciones por frame.
     */
    fun spawnDeathExplosion(
        x: Float,
        y: Float,
        z: Float,
        posture: Int,
        paletteRgb48: FloatArray?,
        headRgb: Int,
        torsoRgb: Int,
        armRgb: Int,
        legRgb: Int,
        reducedMode: Boolean
    ) {
        val count = if (reducedMode) 22 else 40
        val heightScale = when (posture) {
            com.sindako.fararena.PlayerState.POSTURE_KNOCKED -> 0.45f
            com.sindako.fararena.PlayerState.POSTURE_SLIDE -> 0.56f
            com.sindako.fararena.PlayerState.POSTURE_CROUCH -> 0.78f
            else -> 1.0f
        }
        for (i in 0 until count) {
            // Distribuir por regiones anatómicas: 0=cabeza, 1=torso, 2=brazos, 3=piernas
            val region = when {
                i * 100 < count * 22 -> 0
                i * 100 < count * 56 -> 1
                i * 100 < count * 78 -> 2
                else -> 3
            }

            val colorBaseOffset = region * 12 + ((i and 3) * 3)
            var cr: Float
            var cg: Float
            var cb: Float
            if (paletteRgb48 != null && paletteRgb48.size >= colorBaseOffset + 3) {
                cr = paletteRgb48[colorBaseOffset]
                cg = paletteRgb48[colorBaseOffset + 1]
                cb = paletteRgb48[colorBaseOffset + 2]
            } else {
                val packed = when (region) {
                    0 -> headRgb
                    1 -> torsoRgb
                    2 -> armRgb
                    else -> legRgb
                }
                cr = ((packed ushr 16) and 0xFF) * (1f / 255f)
                cg = ((packed ushr 8) and 0xFF) * (1f / 255f)
                cb = (packed and 0xFF) * (1f / 255f)
            }
            val toneJitter = 0.92f + nextRand01() * 0.16f
            cr = (cr * toneJitter).coerceIn(0.02f, 1.0f)
            cg = (cg * toneJitter).coerceIn(0.02f, 1.0f)
            cb = (cb * toneJitter).coerceIn(0.02f, 1.0f)

            val localYMin: Float
            val localYMax: Float
            val radialMin: Float
            val radialMax: Float
            when (region) {
                0 -> { // Cabeza
                    localYMin = 1.42f * heightScale
                    localYMax = 1.78f * heightScale
                    radialMin = 0.02f
                    radialMax = 0.18f
                }
                1 -> { // Torso
                    localYMin = 0.82f * heightScale
                    localYMax = 1.38f * heightScale
                    radialMin = 0.04f
                    radialMax = 0.22f
                }
                2 -> { // Brazos
                    localYMin = 0.78f * heightScale
                    localYMax = 1.34f * heightScale
                    radialMin = 0.24f
                    radialMax = 0.42f
                }
                else -> { // Piernas
                    localYMin = 0.10f * heightScale
                    localYMax = 0.78f * heightScale
                    radialMin = 0.06f
                    radialMax = 0.22f
                }
            }

            val angle = nextRand01() * 6.2831855f
            val cosA = cos(angle.toDouble()).toFloat()
            val sinA = sin(angle.toDouble()).toFloat()
            val radOffset = radialMin + nextRand01() * (radialMax - radialMin)
            val spawnX = x + cosA * radOffset
            val spawnY = y + localYMin + nextRand01() * (localYMax - localYMin)
            val spawnZ = z + sinA * radOffset

            val horizSpeed = 1.75f + nextRand01() * 3.45f
            val upwardBias = if (region == 0) 2.2f else if (region == 3) 1.0f else 1.55f
            val vx = cosA * horizSpeed + (nextRand01() - 0.5f) * 0.9f
            val vy = upwardBias + nextRand01() * 2.75f
            val vz = sinA * horizSpeed + (nextRand01() - 0.5f) * 0.9f

            val size = if (region == 0 || region == 1) {
                0.095f + nextRand01() * 0.060f
            } else {
                0.080f + nextRand01() * 0.052f
            }
            val lifeSec = 0.95f + nextRand01() * 0.45f
            val spinYaw = (if (nextRand01() > 0.5f) 1f else -1f) * (200f + nextRand01() * 380f)
            val spinPitch = (if (nextRand01() > 0.5f) 1f else -1f) * (220f + nextRand01() * 380f)

            deathCubePool.spawn(
                x = spawnX,
                y = spawnY,
                z = spawnZ,
                vx = vx,
                vy = vy,
                vz = vz,
                yawDeg = nextRand01() * 360f,
                pitchDeg = nextRand01() * 360f,
                spinYaw = spinYaw,
                spinPitch = spinPitch,
                size = size,
                lifeSec = lifeSec,
                r = cr,
                g = cg,
                b = cb
            )
        }
    }

    fun step(dt: Float, mapId: MapId, stepCombatFx: Boolean = true) {
        if (dt <= 0f) return
        if (stepCombatFx) {
            shellPool.step(dt, mapId)
            tracerPool.step(dt)
            impactPool.step(dt)
        }
        deathCubePool.step(dt, mapId)
    }

    fun hasActiveDeathCubes(): Boolean = deathCubePool.hasAnyActive()

    fun drawDeathCubes(
        vpMatrix: FloatArray,
        solidModelHandle: Int,
        solidMvpHandle: Int,
        solidColorHandle: Int,
        solidAlphaHandle: Int,
        solidPosHandle: Int,
        solidNormalHandle: Int
    ) {
        val vboId = vboIds[0]
        if (vboId == 0 || !deathCubePool.hasAnyActive()) return

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glVertexAttribPointer(solidPosHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES20.glVertexAttribPointer(solidNormalHandle, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, NORMAL_OFFSET_BYTES)

        // Pasada 1: cubos sólidos iniciales (primer 55% de vida)
        var anyFading = false
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
        GLES20.glUniform1f(solidAlphaHandle, 1.0f)
        for (i in 0 until MAX_DEATH_CUBES) {
            if (!deathCubePool.active[i]) continue
            val norm = (deathCubePool.age[i] / deathCubePool.life[i]).coerceIn(0f, 1f)
            if (norm >= 0.55f) {
                anyFading = true
                continue
            }
            val s = deathCubePool.size[i]
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, deathCubePool.x[i], deathCubePool.y[i], deathCubePool.z[i])
            Matrix.rotateM(modelMatrix, 0, deathCubePool.yawDeg[i], 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, deathCubePool.pitchDeg[i], 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, s, s, s)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

            GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glUniform3f(solidColorHandle, deathCubePool.r[i], deathCubePool.g[i], deathCubePool.b[i])
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, cubeFirstVertex, cubeVertexCount)
        }

        // Pasada 2: cubos desvaneciéndose progresivamente en alfa + escala
        if (anyFading) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDepthMask(false)
            for (i in 0 until MAX_DEATH_CUBES) {
                if (!deathCubePool.active[i]) continue
                val norm = (deathCubePool.age[i] / deathCubePool.life[i]).coerceIn(0f, 1f)
                if (norm < 0.55f) continue
                val fade = ((1f - norm) / 0.45f).coerceIn(0f, 1f)
                if (fade <= 0.01f) continue
                val s = deathCubePool.size[i] * (0.32f + 0.68f * fade)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, deathCubePool.x[i], deathCubePool.y[i], deathCubePool.z[i])
                Matrix.rotateM(modelMatrix, 0, deathCubePool.yawDeg[i], 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, deathCubePool.pitchDeg[i], 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, s, s, s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

                GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)
                GLES20.glUniform3f(solidColorHandle, deathCubePool.r[i], deathCubePool.g[i], deathCubePool.b[i])
                GLES20.glUniform1f(solidAlphaHandle, fade)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, cubeFirstVertex, cubeVertexCount)
            }
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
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

            // 2. Polvo ligero / sangre / humo de impacto en alfa estándar
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (i in 0 until MAX_IMPACTS) {
                if (!impactPool.active[i] || impactPool.isSpark[i]) continue
                val norm = (impactPool.age[i] / impactPool.life[i]).coerceIn(0f, 1f)
                val alpha = (1f - norm) * impactPool.alphaPeak[i]
                val s = impactPool.size[i] * (0.75f + impactPool.growRate[i] * norm)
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
        val gravity = FloatArray(MAX_IMPACTS)
        val drag = FloatArray(MAX_IMPACTS)
        val alphaPeak = FloatArray(MAX_IMPACTS)
        val growRate = FloatArray(MAX_IMPACTS)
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
            r: Float, g: Float, b: Float,
            gravity: Float = if (isSpark) SPARK_GRAVITY else 0f,
            drag: Float = if (isSpark) 0f else 3.5f,
            alphaPeak: Float = if (isSpark) 1.0f else 0.42f,
            growRate: Float = if (isSpark) 0f else 0.90f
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
            this.gravity[slot] = gravity
            this.drag[slot] = drag
            this.alphaPeak[slot] = alphaPeak
            this.growRate[slot] = growRate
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
                vy[i] -= gravity[i] * dt
                val d = drag[i]
                if (d > 0f) {
                    val damp = (1f - d * dt).coerceAtLeast(0f)
                    vx[i] *= damp
                    vz[i] *= damp
                    if (gravity[i] <= 0f) {
                        vy[i] *= damp
                    }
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

    private fun buildDeathCubeGeometry(b: StaticVertexBuilder) {
        val h = 0.5f
        // +Z (frente)
        b.addRawQuad(-h, h, h, -h, -h, h, h, -h, h, h, h, h, 0f, 0f, 1f, 1f, 1f, 1f)
        // -Z (atrás)
        b.addRawQuad(h, h, -h, h, -h, -h, -h, -h, -h, -h, h, -h, 0f, 0f, -1f, 1f, 1f, 1f)
        // +X (derecha)
        b.addRawQuad(h, h, h, h, -h, h, h, -h, -h, h, h, -h, 1f, 0f, 0f, 1f, 1f, 1f)
        // -X (izquierda)
        b.addRawQuad(-h, h, -h, -h, -h, -h, -h, -h, h, -h, h, h, -1f, 0f, 0f, 1f, 1f, 1f)
        // +Y (arriba)
        b.addRawQuad(-h, h, -h, -h, h, h, h, h, h, h, h, -h, 0f, 1f, 0f, 1f, 1f, 1f)
        // -Y (abajo)
        b.addRawQuad(-h, -h, h, -h, -h, -h, h, -h, -h, h, -h, h, 0f, -1f, 0f, 1f, 1f, 1f)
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

    private class DeathCubePool {
        val active = BooleanArray(MAX_DEATH_CUBES)
        val x = FloatArray(MAX_DEATH_CUBES)
        val y = FloatArray(MAX_DEATH_CUBES)
        val z = FloatArray(MAX_DEATH_CUBES)
        val vx = FloatArray(MAX_DEATH_CUBES)
        val vy = FloatArray(MAX_DEATH_CUBES)
        val vz = FloatArray(MAX_DEATH_CUBES)
        val yawDeg = FloatArray(MAX_DEATH_CUBES)
        val pitchDeg = FloatArray(MAX_DEATH_CUBES)
        val spinYaw = FloatArray(MAX_DEATH_CUBES)
        val spinPitch = FloatArray(MAX_DEATH_CUBES)
        val size = FloatArray(MAX_DEATH_CUBES)
        val age = FloatArray(MAX_DEATH_CUBES)
        val life = FloatArray(MAX_DEATH_CUBES)
        val r = FloatArray(MAX_DEATH_CUBES)
        val g = FloatArray(MAX_DEATH_CUBES)
        val b = FloatArray(MAX_DEATH_CUBES)
        val bounced = BooleanArray(MAX_DEATH_CUBES)
        private var cursor: Int = 0

        fun clear() {
            for (i in 0 until MAX_DEATH_CUBES) active[i] = false
            cursor = 0
        }

        fun hasAnyActive(): Boolean {
            for (i in 0 until MAX_DEATH_CUBES) if (active[i]) return true
            return false
        }

        fun spawn(
            x: Float, y: Float, z: Float,
            vx: Float, vy: Float, vz: Float,
            yawDeg: Float, pitchDeg: Float,
            spinYaw: Float, spinPitch: Float,
            size: Float, lifeSec: Float,
            r: Float, g: Float, b: Float
        ) {
            var slot = -1
            for (offset in 0 until MAX_DEATH_CUBES) {
                val idx = (cursor + offset) % MAX_DEATH_CUBES
                if (!active[idx]) {
                    slot = idx
                    break
                }
            }
            if (slot < 0) {
                slot = cursor
            }
            cursor = (slot + 1) % MAX_DEATH_CUBES
            active[slot] = true
            this.x[slot] = x
            this.y[slot] = y
            this.z[slot] = z
            this.vx[slot] = vx
            this.vy[slot] = vy
            this.vz[slot] = vz
            this.yawDeg[slot] = yawDeg
            this.pitchDeg[slot] = pitchDeg
            this.spinYaw[slot] = spinYaw
            this.spinPitch[slot] = spinPitch
            this.size[slot] = size
            this.age[slot] = 0f
            this.life[slot] = lifeSec
            this.r[slot] = r
            this.g[slot] = g
            this.b[slot] = b
            this.bounced[slot] = false
        }

        fun step(dt: Float, mapId: MapId) {
            val drag = (1f - 1.35f * dt).coerceAtLeast(0f)
            for (i in 0 until MAX_DEATH_CUBES) {
                if (!active[i]) continue
                val nextAge = age[i] + dt
                if (nextAge >= life[i]) {
                    active[i] = false
                    continue
                }
                age[i] = nextAge

                vy[i] -= DEATH_CUBE_GRAVITY * dt
                vx[i] *= drag
                vz[i] *= drag
                val nx = x[i] + vx[i] * dt
                val ny = y[i] + vy[i] * dt
                val nz = z[i] + vz[i] * dt

                val halfSize = size[i] * 0.5f
                val floorY = ArenaCollider.sampleSurfaceFloorY(nx, ny, nz, mapId) + halfSize
                if (ny <= floorY && vy[i] < 0f) {
                    y[i] = floorY
                    if (!bounced[i]) {
                        bounced[i] = true
                        vy[i] = max(0.55f, -vy[i] * 0.30f)
                        vx[i] *= 0.62f
                        vz[i] *= 0.62f
                        spinYaw[i] *= 0.45f
                        spinPitch[i] *= 0.45f
                    } else {
                        vy[i] = 0f
                        vx[i] *= 0.45f
                        vz[i] *= 0.45f
                        spinYaw[i] = 0f
                        spinPitch[i] = 0f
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

    companion object {
        const val MAX_SHELLS: Int = 24
        const val MAX_TRACERS: Int = 12
        const val MAX_IMPACTS: Int = 128
        const val MAX_DEATH_CUBES: Int = 256

        private const val BYTES_PER_FLOAT: Int = 4
        private const val FLOATS_PER_VERTEX: Int = 9
        private const val STRIDE_BYTES: Int = FLOATS_PER_VERTEX * BYTES_PER_FLOAT
        private const val NORMAL_OFFSET_BYTES: Int = 3 * BYTES_PER_FLOAT
        private const val COLOR_OFFSET_BYTES: Int = 6 * BYTES_PER_FLOAT

        private const val SHELL_GRAVITY: Float = 14.5f
        private const val SPARK_GRAVITY: Float = 9.5f
        private const val DEATH_CUBE_GRAVITY: Float = 10.5f
        private const val RAD_TO_DEG: Float = 57.29578f
    }
}
