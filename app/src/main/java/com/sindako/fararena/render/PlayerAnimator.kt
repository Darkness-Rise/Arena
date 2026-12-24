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

    // Ángulos suavizados (en grados) y desplazamientos
    private var curHeadPitch: Float = 0f
    private var curTorsoPitch: Float = 0f
    private var curTorsoDropY: Float = 0f
    private var curArmLeftPitch: Float = 0f
    private var curArmLeftRoll: Float = -3f
    private var curArmRightPitch: Float = 0f
    private var curArmRightRoll: Float = 3f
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

    fun reset() {
        state = AnimState.IDLE
        cyclePhase = 0f
        idlePhase = 0f
        shootPulse = 0f
        hasPrevPos = false
        smoothedHorizSpeed = 0f
        smoothedVertVel = 0f
        curHeadPitch = 0f
        curTorsoPitch = 0f
        curTorsoDropY = 0f
        curArmLeftPitch = 0f
        curArmLeftRoll = -3f
        curArmRightPitch = 0f
        curArmRightRoll = 3f
        curLegLeftPitch = 0f
        curLegRightPitch = 0f
        curWeaponRecoilZ = 0f
        curWeaponRecoilPitch = 0f
    }

    fun triggerShot() {
        shootPulse = 1.0f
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
        posture: Int = if (crouching) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND
    ) {
        if (!hasPrevPos || dt <= 0.0001f) {
            prevX = x
            prevY = y
            prevZ = z
            hasPrevPos = true
            update(0f, 0f, y <= 0.04f, crouching, firing, dt, posture)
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
        update(smoothedHorizSpeed, smoothedVertVel, y <= 0.04f, crouching, firing, dt, posture)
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
        posture: Int = if (crouching) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND
    ) {
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        smoothedHorizSpeed = horizontalSpeed
        smoothedVertVel = verticalVelocity

        if (firing) {
            shootPulse = 1.0f
        } else if (shootPulse > 0f) {
            shootPulse -= safeDt * 6.5f
            if (shootPulse < 0f) shootPulse = 0f
        }

        state = resolveState(horizontalSpeed, verticalVelocity, grounded, crouching, posture, shootPulse > 0.08f)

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
        var targetArmRightPitch = 72f // Pose táctica sosteniendo arma al frente (-Z)
        var targetArmRightRoll = 4f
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

        // Superponer retroceso del arma aunque esté corriendo/agachado (no en estado KNOCKED)
        val activeShootPulse = if (state == AnimState.KNOCKED) 0f else shootPulse
        val targetRecoilZ = activeShootPulse * 0.14f
        val targetRecoilPitch = activeShootPulse * 14f
        targetArmRightPitch += activeShootPulse * 10f

        // Interpolación exponencial simple (independiente de tasa de frames)
        val alpha = clamp01(safeDt * BLEND_SPEED)
        val recoilAlpha = clamp01(safeDt * RECOIL_BLEND_SPEED)

        curTorsoPitch = lerp(curTorsoPitch, targetTorsoPitch, alpha)
        curTorsoDropY = lerp(curTorsoDropY, targetTorsoDropY, alpha)
        curArmLeftPitch = lerp(curArmLeftPitch, targetArmLeftPitch, alpha)
        curArmLeftRoll = lerp(curArmLeftRoll, targetArmLeftRoll, alpha)
        curArmRightPitch = lerp(curArmRightPitch, targetArmRightPitch, recoilAlpha)
        curArmRightRoll = lerp(curArmRightRoll, targetArmRightRoll, alpha)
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
        Matrix.rotateM(localScratch, 0, curArmLeftPitch, 1f, 0f, 0f)
        Matrix.rotateM(localScratch, 0, curArmLeftRoll, 0f, 0f, 1f)
        Matrix.multiplyMM(armLeftMatrix, 0, torsoMatrix, 0, localScratch, 0)

        // 5. Brazo derecho (hijo del torso)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, armOffX, PlayerRig.SHOULDER_Y, 0f)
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
        private const val WALK_THRESHOLD: Float = 0.25f
        private const val RUN_THRESHOLD: Float = 4.1f
        private const val BLEND_SPEED: Float = 11.0f
        private const val RECOIL_BLEND_SPEED: Float = 22.0f
        private const val TWO_PI: Float = 6.2831855f
        private const val RAD_TO_DEG: Float = 57.29578f
    }
}
