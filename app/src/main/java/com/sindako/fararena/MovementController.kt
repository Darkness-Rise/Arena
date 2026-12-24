package com.sindako.fararena

import kotlin.math.sqrt

/**
 * Controlador contextual de movimiento para **FAR: Arena FPS** (cero asignaciones por frame).
 *
 * Lógica contextual de Agacharse / Deslizar:
 * - Quieto o caminando + mantener presionado Agacharse => `CROUCH` (baja cámara/hitbox).
 *   Al soltar, vuelve limpiamente a `STAND`.
 * - Corriendo (`isSprinting && isGrounded && speed >= slideMinSpeed`) + presionar Agacharse
 *   (flanco ascendente, cooldown listo) => `SLIDE` (curva corta de velocidad, cámara baja y
 *   `slideCooldownMs`). Al finalizar el deslizamiento, si el botón sigue pulsado transiciona
 *   a `CROUCH`; si se soltó, vuelve a movimiento normal.
 */
class MovementController {

    var posture: Int = PlayerState.POSTURE_STAND
        private set

    var isSprinting: Boolean = false
        private set

    var outVelX: Float = 0f
        private set

    var outVelZ: Float = 0f
        private set

    var horizSpeed: Float = 0f
        private set

    var currentEyeOffset: Float = 0f
        private set

    var currentFovDeg: Float = BASE_FOV_DEG
        private set

    var slideCameraRollDeg: Float = 0f
        private set

    private var prevCrouchHeld: Boolean = false
    private var prevHorizSpeed: Float = 0f
    private var slideTimer: Float = 0f
    private var slideCooldownTimer: Float = 0f
    private var slideDirX: Float = 0f
    private var slideDirZ: Float = -1f
    private var slideSignRoll: Float = 1f

    fun reset() {
        posture = PlayerState.POSTURE_STAND
        isSprinting = false
        outVelX = 0f
        outVelZ = 0f
        horizSpeed = 0f
        currentEyeOffset = 0f
        currentFovDeg = BASE_FOV_DEG
        slideCameraRollDeg = 0f
        prevCrouchHeld = false
        prevHorizSpeed = 0f
        slideTimer = 0f
        slideCooldownTimer = 0f
        slideDirX = 0f
        slideDirZ = -1f
        slideSignRoll = 1f
    }

    /**
     * Avanza la máquina de estados contextual (`STAND`, `CROUCH`, `SLIDE`) sin asignaciones.
     */
    fun step(
        moveX: Float,
        moveY: Float,
        sinYaw: Float,
        cosYaw: Float,
        grounded: Boolean,
        crouchHeld: Boolean,
        adsActive: Boolean,
        wantJump: Boolean,
        dt: Float,
        isKnocked: Boolean = false
    ) {
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        if (slideCooldownTimer > 0f) {
            slideCooldownTimer -= safeDt
            if (slideCooldownTimer < 0f) slideCooldownTimer = 0f
        }

        // Vector de dirección deseado en coordenadas de mundo
        val fwdX = sinYaw
        val fwdZ = -cosYaw
        val rightX = cosYaw
        val rightZ = sinYaw

        var wishX = fwdX * moveY + rightX * moveX
        var wishZ = fwdZ * moveY + rightZ * moveX
        val wishLenSq = wishX * wishX + wishZ * wishZ
        val wishMag: Float
        if (wishLenSq > 1.0f) {
            val inv = 1.0f / sqrt(wishLenSq)
            wishX *= inv
            wishZ *= inv
            wishMag = 1.0f
        } else {
            wishMag = sqrt(wishLenSq)
        }

        if (isKnocked) {
            posture = PlayerState.POSTURE_KNOCKED
            isSprinting = false
            slideTimer = 0f
            prevCrouchHeld = false
            outVelX = wishX * KNOCKED_SPEED
            outVelZ = wishZ * KNOCKED_SPEED
            horizSpeed = sqrt(outVelX * outVelX + outVelZ * outVelZ)
            prevHorizSpeed = horizSpeed
            val eyeBlend = clamp01(safeDt * EYE_BLEND_SPEED)
            val fovBlend = clamp01(safeDt * FOV_BLEND_SPEED)
            currentEyeOffset = lerp(currentEyeOffset, KNOCKED_EYE_OFFSET, eyeBlend)
            currentFovDeg = lerp(currentFovDeg, BASE_FOV_DEG, fovBlend)
            slideCameraRollDeg = lerp(slideCameraRollDeg, 0f, eyeBlend)
            return
        }

        val crouchJustPressed = crouchHeld && !prevCrouchHeld
        prevCrouchHeld = crouchHeld

        // Auto-sprint estilo Blood Strike al empujar el joystick hacia adelante
        val canSprint = grounded && !adsActive && !crouchHeld && posture != PlayerState.POSTURE_SLIDE && moveY > SPRINT_INPUT_THRESHOLD
        isSprinting = canSprint

        // 1. Transición a SLIDE si estaba corriendo + pulsa agacharse con cooldown listo
        val wasRunningFast = prevHorizSpeed >= SLIDE_MIN_SPEED && moveY > SPRINT_INPUT_THRESHOLD * 0.85f
        if (crouchJustPressed && grounded && wasRunningFast && posture != PlayerState.POSTURE_SLIDE && slideCooldownTimer <= 0f) {
            posture = PlayerState.POSTURE_SLIDE
            slideTimer = SLIDE_DURATION_SEC
            slideCooldownTimer = SLIDE_COOLDOWN_SEC
            if (wishMag > 0.05f) {
                val inv = 1.0f / wishMag
                slideDirX = wishX * inv
                slideDirZ = wishZ * inv
            } else {
                slideDirX = fwdX
                slideDirZ = fwdZ
            }
            slideSignRoll = if (moveX < -0.1f) -1f else 1f
        }

        // 2. Actualizar estado actual
        when (posture) {
            PlayerState.POSTURE_SLIDE -> {
                if (wantJump && grounded) {
                    // Slide-cancel táctico al saltar
                    slideTimer = 0f
                    posture = PlayerState.POSTURE_STAND
                    outVelX = slideDirX * (SPRINT_SPEED * 0.96f)
                    outVelZ = slideDirZ * (SPRINT_SPEED * 0.96f)
                } else {
                    slideTimer -= safeDt
                    val progress = (1f - (slideTimer / SLIDE_DURATION_SEC)).coerceIn(0f, 1f)
                    // Curva de velocidad decreciente (ease-out cuadrática)
                    val ease = (1f - progress) * (1f - progress)
                    val curSpeed = CROUCH_SPEED + (SLIDE_START_SPEED - CROUCH_SPEED) * ease

                    // Pequeño control direccional lateral durante el deslizamiento
                    val dirX = slideDirX + rightX * (moveX * 0.14f)
                    val dirZ = slideDirZ + rightZ * (moveX * 0.14f)
                    val len = sqrt(dirX * dirX + dirZ * dirZ)
                    val inv = if (len > 0.001f) 1f / len else 0f
                    outVelX = dirX * inv * curSpeed
                    outVelZ = dirZ * inv * curSpeed

                    if (slideTimer <= 0f || !grounded) {
                        slideTimer = 0f
                        posture = if (crouchHeld) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND
                    }
                }
            }

            PlayerState.POSTURE_CROUCH -> {
                if (!crouchHeld) {
                    posture = PlayerState.POSTURE_STAND
                    val speed = resolveStandSpeed(isSprinting, adsActive)
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                } else {
                    val speed = if (adsActive) CROUCH_SPEED * 0.78f else CROUCH_SPEED
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                }
            }

            else -> {
                if (crouchHeld && grounded) {
                    posture = PlayerState.POSTURE_CROUCH
                    val speed = if (adsActive) CROUCH_SPEED * 0.78f else CROUCH_SPEED
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                } else {
                    val speed = resolveStandSpeed(isSprinting, adsActive)
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                }
            }
        }

        horizSpeed = sqrt(outVelX * outVelX + outVelZ * outVelZ)
        prevHorizSpeed = horizSpeed

        // Suavizado de cámara (altura de ojo, FOV dinámico ADS/sprint/slide y ligero roll)
        val targetEyeOffset = when (posture) {
            PlayerState.POSTURE_SLIDE -> SLIDE_EYE_OFFSET
            PlayerState.POSTURE_CROUCH -> CROUCH_EYE_OFFSET
            else -> 0f
        }
        val targetFov = when {
            adsActive -> ADS_FOV_DEG
            posture == PlayerState.POSTURE_SLIDE -> SLIDE_FOV_DEG
            isSprinting && horizSpeed > WALK_SPEED -> SPRINT_FOV_DEG
            else -> BASE_FOV_DEG
        }
        val targetRoll = if (posture == PlayerState.POSTURE_SLIDE) {
            SLIDE_CAMERA_ROLL_DEG * slideSignRoll
        } else {
            0f
        }

        val eyeBlend = clamp01(safeDt * EYE_BLEND_SPEED)
        val fovBlend = clamp01(safeDt * FOV_BLEND_SPEED)
        currentEyeOffset = lerp(currentEyeOffset, targetEyeOffset, eyeBlend)
        currentFovDeg = lerp(currentFovDeg, targetFov, fovBlend)
        slideCameraRollDeg = lerp(slideCameraRollDeg, targetRoll, eyeBlend)
    }

    private fun resolveStandSpeed(sprinting: Boolean, adsActive: Boolean): Float {
        return when {
            adsActive -> ADS_MOVE_SPEED
            sprinting -> SPRINT_SPEED
            else -> WALK_SPEED
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun clamp01(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v

    companion object {
        const val WALK_SPEED: Float = 5.4f
        const val SPRINT_SPEED: Float = 7.4f
        const val CROUCH_SPEED: Float = 2.9f
        const val KNOCKED_SPEED: Float = 1.65f
        const val ADS_MOVE_SPEED: Float = 3.4f

        const val SLIDE_MIN_SPEED: Float = 5.2f
        const val SLIDE_START_SPEED: Float = 9.4f
        const val SLIDE_DURATION_SEC: Float = 0.62f
        const val SLIDE_COOLDOWN_MS: Long = 650L
        private const val SLIDE_COOLDOWN_SEC: Float = SLIDE_COOLDOWN_MS * 0.001f

        private const val SPRINT_INPUT_THRESHOLD: Float = 0.72f
        private const val CROUCH_EYE_OFFSET: Float = -0.40f
        private const val SLIDE_EYE_OFFSET: Float = -0.62f
        private const val KNOCKED_EYE_OFFSET: Float = -0.82f
        private const val SLIDE_CAMERA_ROLL_DEG: Float = 3.6f

        const val BASE_FOV_DEG: Float = 70f
        const val ADS_FOV_DEG: Float = 50f
        const val SPRINT_FOV_DEG: Float = 74f
        const val SLIDE_FOV_DEG: Float = 77f

        private const val EYE_BLEND_SPEED: Float = 13.5f
        private const val FOV_BLEND_SPEED: Float = 11.0f
    }
}
