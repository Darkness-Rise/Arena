package com.sindako.fararena.render

import android.opengl.Matrix
import com.sindako.fararena.PlayerState
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import kotlin.math.abs
import kotlin.math.sin

/**
 * Motor de animaciones fluidas para jugadores tipo Minecraft.
 *
 * - Interpolación suave (`lerp`) en `Float` para hombros, caderas, torso, cabeza y retroceso.
 * - Reutiliza exclusivamente `FloatArray(16)` preasignados (cero allocations por frame).
 */
class PlayerAnimator {

    enum class AnimState {
        IDLE,
        WALK,
        RUN,
        JUMP,
        FALL,
        CROUCH,
        SLIDE,
        SHOOT,
        KNOCKED
    }

    var state: AnimState = AnimState.IDLE
        private set

    private var cyclePhase: Float = 0f
    private var idlePhase: Float = 0f
    private var shootPulse: Float = 0f
    private var punchTimer: Float = 0f
    private var shotTriggeredLocally: Boolean = false
    private var prevFiringInput: Boolean = false

    var isPunchRightHand: Boolean = true
        private set

    // Ángulos suavizados (en grados) y desplazamientos
    private var curHeadPitch: Float = 0f
    private var curTorsoPitch: Float = 0f
    private var curTorsoDropY: Float = 0f
    private var curArmLeftPitch: Float = 0f
    private var curArmLeftRoll: Float = -3f
    private var curArmLeftYaw: Float = 0f
    private var curArmRightPitch: Float = 0f
    private var curArmRightRoll: Float = 3f
    private var curArmRightYaw: Float = 0f
    private var curLegLeftPitch: Float = 0f
    private var curLegRightPitch: Float = 0f
    private var curWeaponRecoilZ: Float = 0f
    private var curWeaponRecoilPitch: Float = 0f

    // Estado previo para calcular velocidad horizontal/vertical en jugadores remotos
    private var hasPrevPos: Boolean = false
    private var prevX: Float = 0f
    private var prevY: Float = 0f
    private var prevZ: Float = 0f
    private var smoothedHorizSpeed: Float = 0f
    private var smoothedVertVel: Float = 0f

    // Matrices preasignadas (cero allocations dentro de onDrawFrame)
    val rootMatrix: FloatArray = FloatArray(16)
    val torsoMatrix: FloatArray = FloatArray(16)
    val headMatrix: FloatArray = FloatArray(16)
    val armLeftMatrix: FloatArray = FloatArray(16)
    val armRightMatrix: FloatArray = FloatArray(16)
    val legLeftMatrix: FloatArray = FloatArray(16)
    val legRightMatrix: FloatArray = FloatArray(16)
    val weaponMatrix: FloatArray = FloatArray(16)
    private val localScratch: FloatArray = FloatArray(16)

    // Valores públicos para cámara/viewmodel en primera persona
    val recoilZ: Float get() = curWeaponRecoilZ
    val recoilPitchDeg: Float get() = curWeaponRecoilPitch
    val bobY: Float get() = curTorsoDropY
    val horizSpeed: Float get() = smoothedHorizSpeed
    val punchElapsedNorm: Float
        get() = if (punchTimer > 0f) (1f - punchTimer / FISTS_PUNCH_DURATION_SEC).coerceIn(0f, 1f) else 0f
    val activePunchWave: Float
        get() = if (punchTimer > 0f) samplePunchCurve(punchElapsedNorm) else 0f

    fun reset() {
        state = AnimState.IDLE
        cyclePhase = 0f
        idlePhase = 0f
        shootPulse = 0f
        punchTimer = 0f
        shotTriggeredLocally = false
        prevFiringInput = false
        isPunchRightHand = true
        hasPrevPos = false
        smoothedHorizSpeed = 0f
        smoothedVertVel = 0f
        curHeadPitch = 0f
        curTorsoPitch = 0f
        curTorsoDropY = 0f
        curArmLeftPitch = 0f
        curArmLeftRoll = -3f
        curArmLeftYaw = 0f
        curArmRightPitch = 0f
        curArmRightRoll = 3f
        curArmRightYaw = 0f
        curLegLeftPitch = 0f
        curLegRightPitch = 0f
        curWeaponRecoilZ = 0f
        curWeaponRecoilPitch = 0f
    }

    fun triggerShot() {
        shootPulse = 1.0f
        shotTriggeredLocally = true
        isPunchRightHand = !isPunchRightHand
        punchTimer = FISTS_PUNCH_DURATION_SEC
    }

    /**
     * Actualiza la animación estimando velocidad desde la posición actual (ideal para red LAN).
     */
    fun updateFromWorldPos(
        x: Float,
        y: Float,
        z: Float,
        crouching: Boolean,
        firing: Boolean,
        dt: Float,
        posture: Int = if (crouching) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND,
        fistsActive: Boolean = false
    ) {
        if (!hasPrevPos || dt <= 0.0001f) {
            prevX = x
            prevY = y
            prevZ = z
            hasPrevPos = true
            update(0f, 0f, y <= 0.04f, crouching, firing, dt, posture, fistsActive)
            return
        }

        val dx = x - prevX
        val dy = y - prevY
        val dz = z - prevZ
        prevX = x
        prevY = y
        prevZ = z

        val rawHoriz = kotlin.math.sqrt(dx * dx + dz * dz) / dt
        val rawVert = dy / dt
        val velAlpha = clamp01(dt * 12f)
        // Ignora teletransportes / respawn
        if (rawHoriz < 18f) {
            smoothedHorizSpeed = lerp(smoothedHorizSpeed, rawHoriz, velAlpha)
        }
        if (abs(rawVert) < 22f) {
            smoothedVertVel = lerp(smoothedVertVel, rawVert, velAlpha)
        }
        update(smoothedHorizSpeed, smoothedVertVel, y <= 0.04f, crouching, firing, dt, posture, fistsActive)
    }

    /**
     * Avanza ángulos suavizados usando `lerp` en `Float`.
     */
    fun update(
        horizontalSpeed: Float,
        verticalVelocity: Float,
        grounded: Boolean,
        crouching: Boolean,
        firing: Boolean,
        dt: Float,
        posture: Int = if (crouching) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND,
        fistsActive: Boolean = false
    ) {
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        smoothedHorizSpeed = horizontalSpeed
        smoothedVertVel = verticalVelocity

        // Sincroniza alternancia jab/cross para rigs remotos usando únicamente `p.fired` existente
        val firingRisingEdge = firing && !prevFiringInput
        prevFiringInput = firing
        if (!shotTriggeredLocally && (firingRisingEdge || (fistsActive && firing && punchTimer <= 0f))) {
            isPunchRightHand = !isPunchRightHand
            punchTimer = FISTS_PUNCH_DURATION_SEC
        }
        shotTriggeredLocally = false

        if (punchTimer > 0f) {
            punchTimer -= safeDt
            if (punchTimer < 0f) punchTimer = 0f
        }

        if (firing) {
            shootPulse = 1.0f
        } else if (shootPulse > 0f) {
            shootPulse -= safeDt * 6.5f
            if (shootPulse < 0f) shootPulse = 0f
        }

        val activeAttack = shootPulse > 0.08f || (fistsActive && punchTimer > 0f)
        state = resolveState(horizontalSpeed, verticalVelocity, grounded, crouching, posture, activeAttack)

        idlePhase += safeDt * 2.2f
        if (idlePhase > TWO_PI) idlePhase -= TWO_PI

        val strideRate = when {
            horizontalSpeed > RUN_THRESHOLD -> 11.5f
            horizontalSpeed > WALK_THRESHOLD -> 7.6f
            else -> 0f
        }
        if (strideRate > 0f && grounded) {
            cyclePhase += safeDt * strideRate
            if (cyclePhase > TWO_PI) cyclePhase -= TWO_PI
        }

        val swingSin = sin(cyclePhase.toDouble()).toFloat()
        val bobSin = abs(sin((cyclePhase * 0.5f).toDouble()).toFloat())
        val idleBreath = sin(idlePhase.toDouble()).toFloat()

        // Objetivos base según estado
        var targetTorsoPitch = 0f
        var targetTorsoDropY = 0f
        var targetArmLeftPitch = idleBreath * 2.5f
        var targetArmLeftRoll = -4f - idleBreath * 1.5f
        var targetArmLeftYaw = 0f
        var targetArmRightPitch = 72f // Pose táctica sosteniendo arma al frente (-Z)
        var targetArmRightRoll = 4f
        var targetArmRightYaw = 0f
        var targetLegLeftPitch = 0f
        var targetLegRightPitch = 0f

        when (state) {
            AnimState.IDLE -> {
                targetTorsoPitch = 0f
                targetTorsoDropY = idleBreath * 0.012f
                targetArmLeftPitch = 14f + idleBreath * 2.2f
                targetArmRightPitch = 74f + idleBreath * 1.8f
                targetLegLeftPitch = 0f
                targetLegRightPitch = 0f
            }

            AnimState.WALK -> {
                targetTorsoPitch = 4f
                targetTorsoDropY = bobSin * 0.032f
                targetLegLeftPitch = swingSin * 30f
                targetLegRightPitch = -swingSin * 30f
                targetArmLeftPitch = -swingSin * 26f
                targetArmRightPitch = 76f + swingSin * 6f
            }

            AnimState.RUN -> {
                targetTorsoPitch = 12f
                targetTorsoDropY = bobSin * 0.055f
                targetLegLeftPitch = swingSin * 50f
                targetLegRightPitch = -swingSin * 50f
                targetArmLeftPitch = -swingSin * 46f
                targetArmRightPitch = 80f + swingSin * 10f
            }

            AnimState.JUMP -> {
                targetTorsoPitch = 6f
                targetTorsoDropY = 0.02f
                targetLegLeftPitch = 20f
                targetLegRightPitch = -16f
                targetArmLeftPitch = -24f
                targetArmRightPitch = 84f
            }

            AnimState.FALL -> {
                targetTorsoPitch = -5f
                targetTorsoDropY = -0.02f
                targetLegLeftPitch = -22f
                targetLegRightPitch = 18f
                targetArmLeftPitch = -42f
                targetArmLeftRoll = -14f
                targetArmRightPitch = 68f
                targetArmRightRoll = 12f
            }

            AnimState.CROUCH -> {
                targetTorsoPitch = 24f
                targetTorsoDropY = CROUCH_DROP_Y
                targetLegLeftPitch = -22f + swingSin * (if (horizontalSpeed > WALK_THRESHOLD) 18f else 0f)
                targetLegRightPitch = -22f - swingSin * (if (horizontalSpeed > WALK_THRESHOLD) 18f else 0f)
                targetArmLeftPitch = 24f
                targetArmRightPitch = 66f
            }

            AnimState.SLIDE -> {
                // Deslizamiento táctico bajo: torso inclinado atrás, pierna frontal extendida
                targetTorsoPitch = -28f
                targetTorsoDropY = SLIDE_DROP_Y
                targetLegLeftPitch = 66f
                targetLegRightPitch = -36f
                targetArmLeftPitch = -22f
                targetArmLeftRoll = -16f
                targetArmRightPitch = 92f
                targetArmRightRoll = 6f
            }

            AnimState.SHOOT -> {
                val moveAmp = (horizontalSpeed / 5.5f).coerceIn(0f, 1f)
                val isSlide = posture == PlayerState.POSTURE_SLIDE
                val isCrouch = posture == PlayerState.POSTURE_CROUCH || crouching
                targetTorsoPitch = when {
                    isSlide -> -26f - shootPulse * 2.5f
                    isCrouch -> 24f - shootPulse * 3.5f
                    else -> 4f - shootPulse * 3.5f
                }
                targetTorsoDropY = when {
                    isSlide -> SLIDE_DROP_Y
                    isCrouch -> CROUCH_DROP_Y + bobSin * 0.02f * moveAmp
                    else -> bobSin * 0.025f * moveAmp
                }
                targetLegLeftPitch = if (isSlide) 66f else swingSin * 30f * moveAmp
                targetLegRightPitch = if (isSlide) -36f else -swingSin * 30f * moveAmp
                targetArmLeftPitch = if (isSlide) -18f else 56f + shootPulse * 10f
                targetArmRightPitch = 88f + shootPulse * 12f
            }

            AnimState.KNOCKED -> {
                val crawlSwing = if (horizontalSpeed > WALK_THRESHOLD) swingSin * 14f else 0f
                targetTorsoPitch = 62f
                targetTorsoDropY = KNOCKED_DROP_Y
                targetLegLeftPitch = -76f + crawlSwing
                targetLegRightPitch = -66f - crawlSwing
                targetArmLeftPitch = 28f + idleBreath * 3.0f + crawlSwing
                targetArmLeftRoll = -12f
                targetArmRightPitch = 30f - idleBreath * 3.0f - crawlSwing
                targetArmRightRoll = 12f
            }
        }

        // Pose de guardia de boxeo y ciclo jab/cross en 3P / rigs remotos para "fists"
        val punchWave = if (fistsActive && state != AnimState.KNOCKED) activePunchWave else 0f
        if (fistsActive && state != AnimState.KNOCKED && state != AnimState.JUMP && state != AnimState.FALL) {
            val guardBob = when (state) {
                AnimState.RUN -> swingSin * 9f
                AnimState.WALK -> swingSin * 5f
                else -> idleBreath * 2.2f
            }
            val baseGuardLeft = when (state) {
                AnimState.SLIDE -> 50f
                AnimState.CROUCH -> 60f
                else -> 68f
            }
            val baseGuardRight = when (state) {
                AnimState.SLIDE -> 56f
                AnimState.CROUCH -> 56f
                else -> 62f
            }
            targetArmLeftPitch = baseGuardLeft + guardBob
            targetArmLeftRoll = 12f
            targetArmLeftYaw = 12f
            targetArmRightPitch = baseGuardRight - guardBob
            targetArmRightRoll = -12f
            targetArmRightYaw = -12f

            if (punchWave > 0f) {
                if (isPunchRightHand) {
                    targetArmRightPitch = baseGuardRight + punchWave * 42f
                    targetArmRightRoll = -12f - punchWave * 20f
                    targetArmRightYaw = -12f - punchWave * 16f
                    targetArmLeftPitch -= punchWave * 14f
                    targetTorsoPitch += punchWave * 7f
                } else {
                    targetArmLeftPitch = baseGuardLeft + punchWave * 40f
                    targetArmLeftRoll = 12f + punchWave * 20f
                    targetArmLeftYaw = 12f + punchWave * 16f
                    targetArmRightPitch -= punchWave * 14f
                    targetTorsoPitch += punchWave * 6f
                }
            }
        }

        // Superponer retroceso del arma aunque esté corriendo/agachado (no en estado KNOCKED ni fists)
        val activeShootPulse = if (state == AnimState.KNOCKED || fistsActive) 0f else shootPulse
        val targetRecoilZ = activeShootPulse * 0.14f
        val targetRecoilPitch = activeShootPulse * 14f
        targetArmRightPitch += activeShootPulse * 10f

        // Interpolación exponencial simple (independiente de tasa de frames)
        val alpha = clamp01(safeDt * BLEND_SPEED)
        val recoilAlpha = clamp01(safeDt * RECOIL_BLEND_SPEED)
        val fistPunchActive = fistsActive && punchWave > 0f
        val armLeftAlpha = if (fistPunchActive) clamp01(safeDt * PUNCH_BLEND_SPEED) else alpha
        val armRightAlpha = if (fistPunchActive) clamp01(safeDt * PUNCH_BLEND_SPEED) else recoilAlpha

        curTorsoPitch = lerp(curTorsoPitch, targetTorsoPitch, alpha)
        curTorsoDropY = lerp(curTorsoDropY, targetTorsoDropY, alpha)
        curArmLeftPitch = lerp(curArmLeftPitch, targetArmLeftPitch, armLeftAlpha)
        curArmLeftRoll = lerp(curArmLeftRoll, targetArmLeftRoll, armLeftAlpha)
        curArmLeftYaw = lerp(curArmLeftYaw, targetArmLeftYaw, armLeftAlpha)
        curArmRightPitch = lerp(curArmRightPitch, targetArmRightPitch, armRightAlpha)
        curArmRightRoll = lerp(curArmRightRoll, targetArmRightRoll, armRightAlpha)
        curArmRightYaw = lerp(curArmRightYaw, targetArmRightYaw, armRightAlpha)
        curLegLeftPitch = lerp(curLegLeftPitch, targetLegLeftPitch, alpha)
        curLegRightPitch = lerp(curLegRightPitch, targetLegRightPitch, alpha)
        curWeaponRecoilZ = lerp(curWeaponRecoilZ, targetRecoilZ, recoilAlpha)
        curWeaponRecoilPitch = lerp(curWeaponRecoilPitch, targetRecoilPitch, recoilAlpha)
    }

    /**
     * Calcula las 7 matrices jerárquicas (root, torso, head, 2 brazos, 2 piernas) + arma
     * usando únicamente arrays preasignados.
     */
    fun computeMatrices(
        x: Float,
        y: Float,
        z: Float,
        yawRad: Float,
        pitchRad: Float,
        armModel: ArmModel
    ) {
        val targetHeadDeg = (pitchRad * RAD_TO_DEG).coerceIn(-55f, 55f)
        curHeadPitch = lerp(curHeadPitch, targetHeadDeg, 0.35f)

        val yawDeg = -yawRad * RAD_TO_DEG
        val armOffX = PlayerRig.armOffsetX(armModel)
        val waistY = PlayerRig.WAIST_Y + curTorsoDropY

        // 1. Root en el suelo (pies)
        Matrix.setIdentityM(rootMatrix, 0)
        Matrix.translateM(rootMatrix, 0, x, y, z)
        Matrix.rotateM(rootMatrix, 0, yawDeg, 0f, 1f, 0f)

        // 2. Torso (pivote en cintura; se inclina hacia -Z al correr/agacharse)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, 0f, waistY, 0f)
        Matrix.rotateM(localScratch, 0, -curTorsoPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(torsoMatrix, 0, rootMatrix, 0, localScratch, 0)

        // 3. Cabeza (hija del torso)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, 0f, PlayerRig.TORSO_HEIGHT, 0f)
        Matrix.rotateM(localScratch, 0, curHeadPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(headMatrix, 0, torsoMatrix, 0, localScratch, 0)

        // 4. Brazo izquierdo (hijo del torso)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, -armOffX, PlayerRig.SHOULDER_Y, 0f)
        if (curArmLeftYaw != 0f) {
            Matrix.rotateM(localScratch, 0, curArmLeftYaw, 0f, 1f, 0f)
        }
        Matrix.rotateM(localScratch, 0, curArmLeftPitch, 1f, 0f, 0f)
        Matrix.rotateM(localScratch, 0, curArmLeftRoll, 0f, 0f, 1f)
        Matrix.multiplyMM(armLeftMatrix, 0, torsoMatrix, 0, localScratch, 0)

        // 5. Brazo derecho (hijo del torso)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, armOffX, PlayerRig.SHOULDER_Y, 0f)
        if (curArmRightYaw != 0f) {
            Matrix.rotateM(localScratch, 0, curArmRightYaw, 0f, 1f, 0f)
        }
        Matrix.rotateM(localScratch, 0, curArmRightPitch, 1f, 0f, 0f)
        Matrix.rotateM(localScratch, 0, curArmRightRoll, 0f, 0f, 1f)
        Matrix.multiplyMM(armRightMatrix, 0, torsoMatrix, 0, localScratch, 0)

        // 6. Arma (hija de la mano derecha, incluye retroceso)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(
            localScratch, 0,
            0f,
            PlayerRig.HAND_OFFSET_Y,
            -PlayerRig.HAND_FORWARD_Z + curWeaponRecoilZ
        )
        // Compensa la rotación del brazo hacia adelante para que el arma apunte a -Z
        Matrix.rotateM(localScratch, 0, -curArmRightPitch + curWeaponRecoilPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(weaponMatrix, 0, armRightMatrix, 0, localScratch, 0)

        // 7. Piernas (hijas de root para que no roten con el torso al agacharse)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, -PlayerRig.HIP_X, waistY, 0f)
        Matrix.rotateM(localScratch, 0, curLegLeftPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(legLeftMatrix, 0, rootMatrix, 0, localScratch, 0)

        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, PlayerRig.HIP_X, waistY, 0f)
        Matrix.rotateM(localScratch, 0, curLegRightPitch, 1f, 0f, 0f)
        Matrix.multiplyMM(legRightMatrix, 0, rootMatrix, 0, localScratch, 0)
    }

    private fun resolveState(
        horizontalSpeed: Float,
        verticalVelocity: Float,
        grounded: Boolean,
        crouching: Boolean,
        posture: Int,
        isShooting: Boolean
    ): AnimState {
        return when {
            posture == PlayerState.POSTURE_KNOCKED -> AnimState.KNOCKED
            !grounded && verticalVelocity > 0.35f -> AnimState.JUMP
            !grounded && verticalVelocity < -0.35f -> AnimState.FALL
            isShooting -> AnimState.SHOOT
            posture == PlayerState.POSTURE_SLIDE -> AnimState.SLIDE
            posture == PlayerState.POSTURE_CROUCH || crouching -> AnimState.CROUCH
            horizontalSpeed > RUN_THRESHOLD -> AnimState.RUN
            horizontalSpeed > WALK_THRESHOLD -> AnimState.WALK
            else -> AnimState.IDLE
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float {
        return a + (b - a) * t
    }

    private fun clamp01(v: Float): Float {
        return if (v < 0f) 0f else if (v > 1f) 1f else v
    }

    companion object {
        const val CROUCH_DROP_Y: Float = -0.22f
        const val SLIDE_DROP_Y: Float = -0.44f
        const val KNOCKED_DROP_Y: Float = -0.58f
        const val FISTS_PUNCH_DURATION_SEC: Float = 0.32f
        const val FISTS_HIT_WINDOW_START: Float = 0.18f
        const val FISTS_HIT_WINDOW_END: Float = 0.48f

        private const val WALK_THRESHOLD: Float = 0.25f
        private const val RUN_THRESHOLD: Float = 4.1f
        private const val BLEND_SPEED: Float = 11.0f
        private const val RECOIL_BLEND_SPEED: Float = 22.0f
        private const val PUNCH_BLEND_SPEED: Float = 32.0f
        private const val TWO_PI: Float = 6.2831855f
        private const val RAD_TO_DEG: Float = 57.29578f
        private const val PUNCH_LUT_STEPS: Int = 32

        // Curva temporal precalculada para jab/cross (empuje rápido, pico de impacto y retroceso limpio)
        private val PUNCH_CURVE_LUT: FloatArray = FloatArray(PUNCH_LUT_STEPS + 1) { idx ->
            val t = idx.toFloat() / PUNCH_LUT_STEPS.toFloat()
            when {
                t <= 0.22f -> {
                    val u = t / 0.22f
                    1f - (1f - u) * (1f - u)
                }
                t <= 0.36f -> {
                    val u = (t - 0.22f) / 0.14f
                    1f - 0.08f * u * u
                }
                else -> {
                    val u = (t - 0.36f) / 0.64f
                    0.92f * (1f - (3f * u * u - 2f * u * u * u))
                }
            }
        }

        fun samplePunchCurve(elapsedNorm: Float): Float {
            if (elapsedNorm <= 0f) return 0f
            if (elapsedNorm >= 1f) return 0f
            val scaled = elapsedNorm * PUNCH_LUT_STEPS
            val lo = scaled.toInt().coerceIn(0, PUNCH_LUT_STEPS - 1)
            val frac = scaled - lo
            val a = PUNCH_CURVE_LUT[lo]
            val b = PUNCH_CURVE_LUT[lo + 1]
            return a + (b - a) * frac
        }
    }
}
