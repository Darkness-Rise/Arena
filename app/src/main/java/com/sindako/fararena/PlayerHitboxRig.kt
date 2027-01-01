package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

import kotlin.math.abs

/**
 * Sistema de 10 hitboxes OBB (Oriented Bounding Box) alineadas 1:1 con el rig Minecraft en 3P,
 * con broad-phase AABB por entidad y prioridad anatómica de impacto.
 *
 * - 10 zonas: `HEAD`, `TORSO`, `UPPER_ARM_L`, `FOREARM_L`, `UPPER_ARM_R`, `FOREARM_R`,
 *   `THIGH_L`, `SHIN_L`, `THIGH_R`, `SHIN_R`.
 * - Preasigna las 10 cajas en [EntityHitboxes] al crear la entidad (jugador o bot) y las
 *   actualiza *in-place* sin asignaciones por frame en `onDrawFrame`.
 * - Respeta ancho `CLASSIC` (4 px) vs `SLIM` (3 px) y todas las posturas (`IDLE`, `WALK`, `RUN`,
 *   `JUMP`, `FALL`, `CROUCH`, `SLIDE`, `SHOOT`, `KNOCKED`).
 * - Broad-phase AABB contenedor: descarta el personaje sin probar las 10 sub-cajas si el rayo no
 *   intersecta su caja envolvente.
 * - Prioridad de zona: si un mismo disparo atraviesa un brazo/antebrazo y también el torso o la
 *   cabeza del mismo personaje, prevalece `HEAD > TORSO > extremidades`.
 */
object PlayerHitboxRig {

    /**
     * Sub-caja OBB individual preasignada para una zona anatómica concreta.
     */
    class ObbHitbox(val zone: HitboxZone) {
        var cx: Float = 0f
        var cy: Float = 0f
        var cz: Float = 0f

        var xx: Float = 1f; var xy: Float = 0f; var xz: Float = 0f
        var yx: Float = 0f; var yy: Float = 1f; var yz: Float = 0f
        var zx: Float = 0f; var zy: Float = 0f; var zz: Float = 1f

        var hx: Float = 0f
        var hy: Float = 0f
        var hz: Float = 0f
    }

    /**
     * Contenedor preasignado por entidad (10 OBBs + AABB broad-phase en espacio mundo).
     * Cero asignaciones tras la inicialización de la entidad.
     */
    class EntityHitboxes {
        val boxes: Array<ObbHitbox> = Array(HitboxZone.ZONE_COUNT) { idx ->
            ObbHitbox(HitboxZone.fromCode(idx))
        }

        var aabbMinX: Float = 0f
        var aabbMinY: Float = 0f
        var aabbMinZ: Float = 0f
        var aabbMaxX: Float = 0f
        var aabbMaxY: Float = 0f
        var aabbMaxZ: Float = 0f
        var effectiveHeight: Float = PlayerState.HEIGHT
        var valid: Boolean = false

        fun reset() {
            valid = false
            aabbMinX = 0f
            aabbMinY = 0f
            aabbMinZ = 0f
            aabbMaxX = 0f
            aabbMaxY = 0f
            aabbMaxZ = 0f
            effectiveHeight = PlayerState.HEIGHT
        }
    }

    /**
     * Resultado mutable preasignado de raycast (cero allocations por disparo).
     */
    class RaycastHit {
        var hit: Boolean = false
        var targetId: Int = NetworkManager.NO_TARGET
        var zone: HitboxZone = HitboxZone.NONE
        var distance: Float = Float.MAX_VALUE
        var pointX: Float = 0f
        var pointY: Float = 0f
        var pointZ: Float = 0f
        var damage: Int = 0

        fun reset(maxDistance: Float) {
            hit = false
            targetId = NetworkManager.NO_TARGET
            zone = HitboxZone.NONE
            distance = maxDistance
            pointX = 0f
            pointY = 0f
            pointZ = 0f
            damage = 0
        }
    }

    private const val U: Float = PlayerRig.UNIT
    private const val BROADPHASE_EPS: Float = 0.01f

    // Centros locales Y en el espacio del pivote de cada parte del PlayerRig.
    // Orden 0..9 idéntico a HitboxZone.code:
    // HEAD(0), TORSO(1), UPPER_ARM_L(2), FOREARM_L(3), UPPER_ARM_R(4), FOREARM_R(5),
    // THIGH_L(6), SHIN_L(7), THIGH_R(8), SHIN_R(9)
    private val CENTER_Y: FloatArray = floatArrayOf(
        4f * U,  // HEAD: [0, 8u]
        6f * U,  // TORSO: [0, 12u]
        -1f * U, // UPPER_ARM_L: [-4u, 2u]
        -3f * U, // FOREARM_L: [-6u, 0] relativo a forearmLeftMatrix (pivote en codo)
        -1f * U, // UPPER_ARM_R: [-4u, 2u]
        -3f * U, // FOREARM_R: [-6u, 0] relativo a forearmRightMatrix (pivote en codo)
        -3f * U, // THIGH_L: [-6u, 0]
        -3f * U, // SHIN_L: [-6u, 0] relativo a shinLeftMatrix
        -3f * U, // THIGH_R: [-6u, 0]
        -3f * U  // SHIN_R: [-6u, 0] relativo a shinRightMatrix
    )

    private val HALF_X_CLASSIC: FloatArray = floatArrayOf(
        4f * U, // HEAD
        4f * U, // TORSO
        2f * U, // UPPER_ARM_L (4px)
        2f * U, // FOREARM_L (4px)
        2f * U, // UPPER_ARM_R (4px)
        2f * U, // FOREARM_R (4px)
        2f * U, // THIGH_L
        2f * U, // SHIN_L
        2f * U, // THIGH_R
        2f * U  // SHIN_R
    )

    private val HALF_X_SLIM: FloatArray = floatArrayOf(
        4f * U,   // HEAD
        4f * U,   // TORSO
        1.5f * U, // UPPER_ARM_L (3px)
        1.5f * U, // FOREARM_L (3px)
        1.5f * U, // UPPER_ARM_R (3px)
        1.5f * U, // FOREARM_R (3px)
        2f * U,   // THIGH_L
        2f * U,   // SHIN_L
        2f * U,   // THIGH_R
        2f * U    // SHIN_R
    )

    private val HALF_Y: FloatArray = floatArrayOf(
        4f * U, // HEAD (8u)
        6f * U, // TORSO (12u)
        3f * U, // UPPER_ARM_L (6u)
        3f * U, // FOREARM_L (6u)
        3f * U, // UPPER_ARM_R (6u)
        3f * U, // FOREARM_R (6u)
        3f * U, // THIGH_L (6u)
        3f * U, // SHIN_L (6u)
        3f * U, // THIGH_R (6u)
        3f * U  // SHIN_R (6u)
    )

    private val HALF_Z: FloatArray = floatArrayOf(
        4f * U, // HEAD
        2f * U, // TORSO
        2f * U, // UPPER_ARM_L
        2f * U, // FOREARM_L
        2f * U, // UPPER_ARM_R
        2f * U, // FOREARM_R
        2f * U, // THIGH_L
        2f * U, // SHIN_L
        2f * U, // THIGH_R
        2f * U  // SHIN_R
    )

    // Wireframe unitario ([-1..1]^3) en 12 aristas = 24 vértices * 3 floats (cero allocations)
    private const val WIRE_VERTEX_COUNT: Int = 24
    private const val WIRE_STRIDE_BYTES: Int = 3 * 4
    private val wireModelMatrix: FloatArray = FloatArray(16)
    private val wireMvpMatrix: FloatArray = FloatArray(16)
    private val unitCubeWireBuffer: FloatBuffer = buildUnitCubeWireBuffer()

    private fun buildUnitCubeWireBuffer(): FloatBuffer {
        val v = floatArrayOf(
            // Cara inferior (y = -1)
            -1f, -1f, -1f,  1f, -1f, -1f,
             1f, -1f, -1f,  1f, -1f,  1f,
             1f, -1f,  1f, -1f, -1f,  1f,
            -1f, -1f,  1f, -1f, -1f, -1f,
            // Cara superior (y = +1)
            -1f,  1f, -1f,  1f,  1f, -1f,
             1f,  1f, -1f,  1f,  1f,  1f,
             1f,  1f,  1f, -1f,  1f,  1f,
            -1f,  1f,  1f, -1f,  1f, -1f,
            // Pilares verticales
            -1f, -1f, -1f, -1f,  1f, -1f,
             1f, -1f, -1f,  1f,  1f, -1f,
             1f, -1f,  1f,  1f,  1f,  1f,
            -1f, -1f,  1f, -1f,  1f,  1f
        )
        val bb = ByteBuffer.allocateDirect(v.size * 4)
        bb.order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(v)
        fb.position(0)
        return fb
    }

    /**
     * Actualiza *in-place* las 10 hitboxes OBB preasignadas de [out] y recalcula su AABB contenedor
     * (broad-phase) usando las matrices vivas del rig 3P en [animator]. Cero allocations.
     */
    fun updateEntityHitboxes(
        out: EntityHitboxes,
        animator: PlayerAnimator,
        armModel: ArmModel
    ) {
        val halfXs = if (armModel == ArmModel.SLIM) HALF_X_SLIM else HALF_X_CLASSIC
        out.aabbMinX = Float.MAX_VALUE
        out.aabbMinY = Float.MAX_VALUE
        out.aabbMinZ = Float.MAX_VALUE
        out.aabbMaxX = -Float.MAX_VALUE
        out.aabbMaxY = -Float.MAX_VALUE
        out.aabbMaxZ = -Float.MAX_VALUE

        if (!updateSingleBox(out, 0, animator.headMatrix, halfXs) ||
            !updateSingleBox(out, 1, animator.torsoMatrix, halfXs) ||
            !updateSingleBox(out, 2, animator.armLeftMatrix, halfXs) ||
            !updateSingleBox(out, 3, animator.forearmLeftMatrix, halfXs) ||
            !updateSingleBox(out, 4, animator.armRightMatrix, halfXs) ||
            !updateSingleBox(out, 5, animator.forearmRightMatrix, halfXs) ||
            !updateSingleBox(out, 6, animator.thighLeftMatrix, halfXs) ||
            !updateSingleBox(out, 7, animator.shinLeftMatrix, halfXs) ||
            !updateSingleBox(out, 8, animator.thighRightMatrix, halfXs) ||
            !updateSingleBox(out, 9, animator.shinRightMatrix, halfXs)
        ) {
            out.reset()
            return
        }

        val rawHeight = (out.aabbMaxY - out.aabbMinY).coerceIn(0.45f, PlayerState.HEIGHT + 0.15f)
        out.effectiveHeight = rawHeight
        out.aabbMinX -= BROADPHASE_EPS
        out.aabbMinY -= BROADPHASE_EPS
        out.aabbMinZ -= BROADPHASE_EPS
        out.aabbMaxX += BROADPHASE_EPS
        out.aabbMaxY += BROADPHASE_EPS
        out.aabbMaxZ += BROADPHASE_EPS
        out.valid = true
    }

    private fun updateSingleBox(
        out: EntityHitboxes,
        idx: Int,
        m: FloatArray,
        halfXs: FloatArray
    ): Boolean {
        val xx = m[0]; val xy = m[1]; val xz = m[2]
        val yx = m[4]; val yy = m[5]; val yz = m[6]
        val zx = m[8]; val zy = m[9]; val zz = m[10]
        val tx = m[12]; val ty = m[13]; val tz = m[14]
        if (xx.isNaN() || xy.isNaN() || xz.isNaN() || xx.isInfinite() || xy.isInfinite() || xz.isInfinite() ||
            yx.isNaN() || yy.isNaN() || yz.isNaN() || yx.isInfinite() || yy.isInfinite() || yz.isInfinite() ||
            zx.isNaN() || zy.isNaN() || zz.isNaN() || zx.isInfinite() || zy.isInfinite() || zz.isInfinite() ||
            tx.isNaN() || ty.isNaN() || tz.isNaN() || tx.isInfinite() || ty.isInfinite() || tz.isInfinite()
        ) {
            return false
        }

        val box = out.boxes[idx]
        val cyLocal = CENTER_Y[idx]
        val cx = tx + yx * cyLocal
        val cy = ty + yy * cyLocal
        val cz = tz + yz * cyLocal

        val hx = halfXs[idx]
        val hy = HALF_Y[idx]
        val hz = HALF_Z[idx]

        box.cx = cx; box.cy = cy; box.cz = cz
        box.xx = xx; box.xy = xy; box.xz = xz
        box.yx = yx; box.yy = yy; box.yz = yz
        box.zx = zx; box.zy = zy; box.zz = zz
        box.hx = hx; box.hy = hy; box.hz = hz

        // Proyección exacta del OBB rotado sobre los ejes globales X/Y/Z
        val ex = abs(xx) * hx + abs(yx) * hy + abs(zx) * hz
        val ey = abs(xy) * hx + abs(yy) * hy + abs(zy) * hz
        val ez = abs(xz) * hx + abs(yz) * hy + abs(zz) * hz

        val minX = cx - ex
        val maxX = cx + ex
        val minY = cy - ey
        val maxY = cy + ey
        val minZ = cz - ez
        val maxZ = cz + ez

        if (minX < out.aabbMinX) out.aabbMinX = minX
        if (maxX > out.aabbMaxX) out.aabbMaxX = maxX
        if (minY < out.aabbMinY) out.aabbMinY = minY
        if (maxY > out.aabbMaxY) out.aabbMaxY = maxY
        if (minZ < out.aabbMinZ) out.aabbMinZ = minZ
        if (maxZ > out.aabbMaxZ) out.aabbMaxZ = maxZ
        return true
    }

    /**
     * Evalúa intersección Ray-vs-OBB contra la entidad representada por [animator]:
     * 1. Broad-phase AABB contenedor: si el rayo no lo intersecta antes de [outHit.distance], retorna `false`.
     * 2. Narrow-phase sobre las 10 cajas preasignadas con **prioridad de zona** (`HEAD > TORSO > extremidades`)
     *    para evitar que brazos o antebrazos absorban *headshots* o tiros al pecho.
     * 3. Entre entidades distintas prevalece la entidad más cercana (`t < outHit.distance`).
     */
    fun raycastAgainstAnimator(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        targetId: Int,
        animator: PlayerAnimator,
        armModel: ArmModel,
        outHit: RaycastHit
    ): Boolean {
        val hitboxes = animator.hitboxes
        if (!hitboxes.valid) {
            updateEntityHitboxes(hitboxes, animator, armModel)
        }

        val maxAllowedDist = outHit.distance
        if (!intersectsBroadPhaseAabb(ox, oy, oz, dx, dy, dz, hitboxes, maxAllowedDist)) {
            return false
        }

        var entityBestRank = 0
        var entityBestT = maxAllowedDist
        var entityBestZone = HitboxZone.NONE

        val boxes = hitboxes.boxes
        for (i in 0 until HitboxZone.ZONE_COUNT) {
            val box = boxes[i]
            val t = intersectObb(ox, oy, oz, dx, dy, dz, box, maxAllowedDist)
            if (t > 0f && t < maxAllowedDist) {
                val zone = box.zone
                val rank = zone.priorityRank
                if (rank > entityBestRank || (rank == entityBestRank && t < entityBestT)) {
                    entityBestRank = rank
                    entityBestT = t
                    entityBestZone = zone
                }
            }
        }

        if (entityBestZone.isValidHit && entityBestT < outHit.distance) {
            outHit.hit = true
            outHit.targetId = targetId
            outHit.zone = entityBestZone
            outHit.distance = entityBestT
            outHit.pointX = ox + dx * entityBestT
            outHit.pointY = oy + dy * entityBestT
            outHit.pointZ = oz + dz * entityBestT
            return true
        }
        return false
    }

    private fun intersectsBroadPhaseAabb(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        hb: EntityHitboxes,
        maxDist: Float
    ): Boolean {
        var tMin = 0f
        var tMax = maxDist

        if (dx > -1e-6f && dx < 1e-6f) {
            if (ox < hb.aabbMinX || ox > hb.aabbMaxX) return false
        } else {
            val inv = 1f / dx
            var t1 = (hb.aabbMinX - ox) * inv
            var t2 = (hb.aabbMaxX - ox) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        if (dy > -1e-6f && dy < 1e-6f) {
            if (oy < hb.aabbMinY || oy > hb.aabbMaxY) return false
        } else {
            val inv = 1f / dy
            var t1 = (hb.aabbMinY - oy) * inv
            var t2 = (hb.aabbMaxY - oy) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        if (dz > -1e-6f && dz < 1e-6f) {
            if (oz < hb.aabbMinZ || oz > hb.aabbMaxZ) return false
        } else {
            val inv = 1f / dz
            var t1 = (hb.aabbMinZ - oz) * inv
            var t2 = (hb.aabbMaxZ - oz) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        return tMax > 0f && tMin < maxDist
    }

    /**
     * Intersección Ray-vs-OBB mediante método *slab* usando la [ObbHitbox] precalculada.
     */
    private fun intersectObb(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        box: ObbHitbox,
        maxDist: Float
    ): Float {
        val px = ox - box.cx
        val py = oy - box.cy
        val pz = oz - box.cz

        val lOx = px * box.xx + py * box.xy + pz * box.xz
        val lOy = px * box.yx + py * box.yy + pz * box.yz
        val lOz = px * box.zx + py * box.zy + pz * box.zz

        val lDx = dx * box.xx + dy * box.xy + dz * box.xz
        val lDy = dx * box.yx + dy * box.yy + dz * box.yz
        val lDz = dx * box.zx + dy * box.zy + dz * box.zz

        val hx = box.hx
        val hy = box.hy
        val hz = box.hz

        var tMin = 0f
        var tMax = maxDist

        if (lDx > -1e-6f && lDx < 1e-6f) {
            if (lOx < -hx || lOx > hx) return -1f
        } else {
            val inv = 1f / lDx
            var t1 = (-hx - lOx) * inv
            var t2 = (hx - lOx) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        if (lDy > -1e-6f && lDy < 1e-6f) {
            if (lOy < -hy || lOy > hy) return -1f
        } else {
            val inv = 1f / lDy
            var t1 = (-hy - lOy) * inv
            var t2 = (hy - lOy) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        if (lDz > -1e-6f && lDz < 1e-6f) {
            if (lOz < -hz || lOz > hz) return -1f
        } else {
            val inv = 1f / lDz
            var t1 = (-hz - lOz) * inv
            var t2 = (hz - lOz) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return -1f
        }

        return if (tMin > 0f) {
            tMin
        } else if (tMax > 0f) {
            if (tMax < 0.002f) tMax * 0.5f else 0.001f
        } else {
            -1f
        }
    }

    /**
     * Dibuja el wireframe de las 10 hitboxes OBB y su AABB broad-phase contenedor (cero allocations).
     * Debe llamarse con un programa sólido sin iluminación y `GL_ARRAY_BUFFER = 0`.
     */
    fun drawDebugWireframe(
        animator: PlayerAnimator,
        armModel: ArmModel,
        vpMatrix: FloatArray,
        posHandle: Int,
        mvpHandle: Int,
        colorHandle: Int
    ) {
        val hitboxes = animator.hitboxes
        if (!hitboxes.valid) {
            updateEntityHitboxes(hitboxes, animator, armModel)
        }
        unitCubeWireBuffer.position(0)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, WIRE_STRIDE_BYTES, unitCubeWireBuffer)

        // AABB broad-phase exterior: verde translúcido/suave
        drawBroadPhaseWire(hitboxes, vpMatrix, mvpHandle, colorHandle, 0.25f, 0.92f, 0.45f)

        val boxes = hitboxes.boxes
        // 0 HEAD: magenta/carmesí
        drawObbWire(boxes[0], vpMatrix, mvpHandle, colorHandle, 1.0f, 0.25f, 0.55f)
        // 1 TORSO: cian brillante
        drawObbWire(boxes[1], vpMatrix, mvpHandle, colorHandle, 0.25f, 0.90f, 1.0f)
        // 2..5 Brazos (oro) y antebrazos (ámbar)
        drawObbWire(boxes[2], vpMatrix, mvpHandle, colorHandle, 1.0f, 0.84f, 0.22f)
        drawObbWire(boxes[3], vpMatrix, mvpHandle, colorHandle, 1.0f, 0.54f, 0.16f)
        drawObbWire(boxes[4], vpMatrix, mvpHandle, colorHandle, 1.0f, 0.84f, 0.22f)
        drawObbWire(boxes[5], vpMatrix, mvpHandle, colorHandle, 1.0f, 0.54f, 0.16f)
        // 6..9 Muslos (índigo) y pantorrillas (violeta)
        drawObbWire(boxes[6], vpMatrix, mvpHandle, colorHandle, 0.45f, 0.44f, 0.96f)
        drawObbWire(boxes[7], vpMatrix, mvpHandle, colorHandle, 0.68f, 0.36f, 0.95f)
        drawObbWire(boxes[8], vpMatrix, mvpHandle, colorHandle, 0.45f, 0.44f, 0.96f)
        drawObbWire(boxes[9], vpMatrix, mvpHandle, colorHandle, 0.68f, 0.36f, 0.95f)
    }

    private fun drawObbWire(
        box: ObbHitbox,
        vpMatrix: FloatArray,
        mvpHandle: Int,
        colorHandle: Int,
        r: Float,
        g: Float,
        b: Float
    ) {
        val m = wireModelMatrix
        m[0] = box.xx * box.hx; m[1] = box.xy * box.hx; m[2] = box.xz * box.hx; m[3] = 0f
        m[4] = box.yx * box.hy; m[5] = box.yy * box.hy; m[6] = box.yz * box.hy; m[7] = 0f
        m[8] = box.zx * box.hz; m[9] = box.zy * box.hz; m[10] = box.zz * box.hz; m[11] = 0f
        m[12] = box.cx; m[13] = box.cy; m[14] = box.cz; m[15] = 1f

        Matrix.multiplyMM(wireMvpMatrix, 0, vpMatrix, 0, m, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, wireMvpMatrix, 0)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, WIRE_VERTEX_COUNT)
    }

    private fun drawBroadPhaseWire(
        hb: EntityHitboxes,
        vpMatrix: FloatArray,
        mvpHandle: Int,
        colorHandle: Int,
        r: Float,
        g: Float,
        b: Float
    ) {
        val m = wireModelMatrix
        val hx = (hb.aabbMaxX - hb.aabbMinX) * 0.5f
        val hy = (hb.aabbMaxY - hb.aabbMinY) * 0.5f
        val hz = (hb.aabbMaxZ - hb.aabbMinZ) * 0.5f
        m[0] = hx; m[1] = 0f; m[2] = 0f; m[3] = 0f
        m[4] = 0f; m[5] = hy; m[6] = 0f; m[7] = 0f
        m[8] = 0f; m[9] = 0f; m[10] = hz; m[11] = 0f
        m[12] = (hb.aabbMinX + hb.aabbMaxX) * 0.5f
        m[13] = (hb.aabbMinY + hb.aabbMaxY) * 0.5f
        m[14] = (hb.aabbMinZ + hb.aabbMaxZ) * 0.5f
        m[15] = 1f

        Matrix.multiplyMM(wireMvpMatrix, 0, vpMatrix, 0, m, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, wireMvpMatrix, 0)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, WIRE_VERTEX_COUNT)
    }
}
