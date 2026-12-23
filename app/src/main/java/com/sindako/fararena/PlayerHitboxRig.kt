package com.sindako.fararena

import android.opengl.GLES20
import android.opengl.Matrix
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import com.sindako.fararena.render.PlayerAnimator
import com.sindako.fararena.render.PlayerRig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Hitboxes múltiples tipo OBB (Oriented Bounding Box) alineadas 1:1 con el rig Minecraft.
 *
 * - Soporta las 6 zonas: `HEAD`, `TORSO`, `ARM_L`, `ARM_R`, `LEG_L`, `LEG_R`.
 * - Respeta automáticamente el ancho de brazo `CLASSIC` (4 px) vs `SLIM` (3 px).
 * - Sincroniza con las matrices jerárquicas de [PlayerAnimator] (`IDLE`, `WALK`, `RUN`,
 *   `JUMP`, `FALL`, `CROUCH`, `SLIDE`, `SHOOT`).
 * - Realiza intersección Ray-vs-OBB en espacio local (método *slab*) con cero asignaciones.
 * - Incluye buffer wireframe opcional de líneas (`GL_LINES`) preasignado para depuración.
 */
object PlayerHitboxRig {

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

    // Centros locales (en el espacio del pivote de cada parte del PlayerRig)
    // Orden: HEAD(0), TORSO(1), ARM_L(2), ARM_R(3), LEG_L(4), LEG_R(5)
    private val CENTER_Y: FloatArray = floatArrayOf(
        4f * U,  // HEAD: [0, 8u]
        6f * U,  // TORSO: [0, 12u]
        -4f * U, // ARM_L: [-10u, 2u]
        -4f * U, // ARM_R: [-10u, 2u]
        -6f * U, // LEG_L: [-12u, 0]
        -6f * U  // LEG_R: [-12u, 0]
    )

    private val HALF_X_CLASSIC: FloatArray = floatArrayOf(
        4f * U, // HEAD
        4f * U, // TORSO
        2f * U, // ARM_L (4px)
        2f * U, // ARM_R (4px)
        2f * U, // LEG_L
        2f * U  // LEG_R
    )

    private val HALF_X_SLIM: FloatArray = floatArrayOf(
        4f * U,   // HEAD
        4f * U,   // TORSO
        1.5f * U, // ARM_L (3px)
        1.5f * U, // ARM_R (3px)
        2f * U,   // LEG_L
        2f * U    // LEG_R
    )

    private val HALF_Y: FloatArray = floatArrayOf(
        4f * U, // HEAD
        6f * U, // TORSO
        6f * U, // ARM_L
        6f * U, // ARM_R
        6f * U, // LEG_L
        6f * U  // LEG_R
    )

    private val HALF_Z: FloatArray = floatArrayOf(
        4f * U, // HEAD
        2f * U, // TORSO
        2f * U, // ARM_L
        2f * U, // ARM_R
        2f * U, // LEG_L
        2f * U  // LEG_R
    )

    // Wireframe unitario ([-1..1]^3) en 12 aristas = 24 vértices * 3 floats (cero allocations)
    private const val WIRE_VERTEX_COUNT: Int = 24
    private const val WIRE_STRIDE_BYTES: Int = 3 * 4
    private val wireLocalMatrix: FloatArray = FloatArray(16)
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
     * Evalúa intersección Ray-vs-OBB contra las 6 extremidades del [animator].
     * Actualiza [outHit] únicamente si encuentra un impacto más cercano (`0 < t < outHit.distance`).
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
        val halfXs = if (armModel == ArmModel.SLIM) HALF_X_SLIM else HALF_X_CLASSIC
        var anyCloser = false

        var bestT = outHit.distance
        var bestZone = outHit.zone

        var t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.headMatrix, 0, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.HEAD; anyCloser = true }

        t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.torsoMatrix, 1, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.TORSO; anyCloser = true }

        t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.armLeftMatrix, 2, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.ARM_L; anyCloser = true }

        t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.armRightMatrix, 3, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.ARM_R; anyCloser = true }

        t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.legLeftMatrix, 4, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.LEG_L; anyCloser = true }

        t = intersectPartObb(ox, oy, oz, dx, dy, dz, animator.legRightMatrix, 5, halfXs, bestT)
        if (t > 0f && t < bestT) { bestT = t; bestZone = HitboxZone.LEG_R; anyCloser = true }

        if (anyCloser) {
            outHit.hit = true
            outHit.targetId = targetId
            outHit.zone = bestZone
            outHit.distance = bestT
            outHit.pointX = ox + dx * bestT
            outHit.pointY = oy + dy * bestT
            outHit.pointZ = oz + dz * bestT
        }
        return anyCloser
    }

    /**
     * Intersección Ray-vs-OBB en espacio local de la parte mediante método *slab*.
     * Asume matriz rígida (rotación ortonormal + traslación, sin escala).
     */
    private fun intersectPartObb(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        m: FloatArray,
        partIdx: Int,
        halfXs: FloatArray,
        maxDist: Float
    ): Float {
        // Delta desde el origen de la parte (columna 3 de la matriz)
        val px = ox - m[12]
        val py = oy - m[13]
        val pz = oz - m[14]

        // Ejes ortonormales (columnas 0, 1, 2 en formato column-major de OpenGL)
        val xx = m[0]; val xy = m[1]; val xz = m[2]
        val yx = m[4]; val yy = m[5]; val yz = m[6]
        val zx = m[8]; val zy = m[9]; val zz = m[10]

        // Proyectar origen (restando centro local Y) y dirección al espacio local de la caja
        val lOx = px * xx + py * xy + pz * xz
        val lOy = (px * yx + py * yy + pz * yz) - CENTER_Y[partIdx]
        val lOz = px * zx + py * zy + pz * zz

        val lDx = dx * xx + dy * xy + dz * xz
        val lDy = dx * yx + dy * yy + dz * yz
        val lDz = dx * zx + dy * zy + dz * zz

        val hx = halfXs[partIdx]
        val hy = HALF_Y[partIdx]
        val hz = HALF_Z[partIdx]

        var tMin = 0f
        var tMax = maxDist

        // Eje X local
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

        // Eje Y local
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

        // Eje Z local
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

        return if (tMin > 0f) tMin else if (tMax > 0f) tMax else -1f
    }

    /**
     * Dibuja el wireframe de las 6 hitboxes OBB para depuración (cero allocations).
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
        val halfXs = if (armModel == ArmModel.SLIM) HALF_X_SLIM else HALF_X_CLASSIC
        unitCubeWireBuffer.position(0)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, WIRE_STRIDE_BYTES, unitCubeWireBuffer)

        // HEAD: magenta/carmesí brillante
        drawPartWire(animator.headMatrix, 0, halfXs, vpMatrix, mvpHandle, colorHandle, 1.0f, 0.25f, 0.55f)
        // TORSO: cian brillante
        drawPartWire(animator.torsoMatrix, 1, halfXs, vpMatrix, mvpHandle, colorHandle, 0.25f, 0.90f, 1.0f)
        // ARM_L / ARM_R: ámbar
        drawPartWire(animator.armLeftMatrix, 2, halfXs, vpMatrix, mvpHandle, colorHandle, 1.0f, 0.78f, 0.22f)
        drawPartWire(animator.armRightMatrix, 3, halfXs, vpMatrix, mvpHandle, colorHandle, 1.0f, 0.78f, 0.22f)
        // LEG_L / LEG_R: índigo claro (#7270E6)
        drawPartWire(animator.legLeftMatrix, 4, halfXs, vpMatrix, mvpHandle, colorHandle, 0.45f, 0.44f, 0.96f)
        drawPartWire(animator.legRightMatrix, 5, halfXs, vpMatrix, mvpHandle, colorHandle, 0.45f, 0.44f, 0.96f)
    }

    private fun drawPartWire(
        partMatrix: FloatArray,
        partIdx: Int,
        halfXs: FloatArray,
        vpMatrix: FloatArray,
        mvpHandle: Int,
        colorHandle: Int,
        r: Float,
        g: Float,
        b: Float
    ) {
        Matrix.setIdentityM(wireLocalMatrix, 0)
        Matrix.translateM(wireLocalMatrix, 0, 0f, CENTER_Y[partIdx], 0f)
        Matrix.scaleM(wireLocalMatrix, 0, halfXs[partIdx], HALF_Y[partIdx], HALF_Z[partIdx])
        Matrix.multiplyMM(wireModelMatrix, 0, partMatrix, 0, wireLocalMatrix, 0)
        Matrix.multiplyMM(wireMvpMatrix, 0, vpMatrix, 0, wireModelMatrix, 0)

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, wireMvpMatrix, 0)
        GLES20.glUniform3f(colorHandle, r, g, b)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, WIRE_VERTEX_COUNT)
    }
}
