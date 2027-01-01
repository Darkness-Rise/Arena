package com.sindako.fararena

import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Controlador contextual de movimiento global para **FAR: Arena FPS** (cero asignaciones por frame).
 *
 * Aplica de forma uniforme en cualquier mapa y modo de juego (`FFA_SKIRMISH`, `TEAM_DEATHMATCH`, etc.):
 * - Quieto o caminando + mantener presionado Agacharse => `CROUCH` (baja cámara/hitbox).
 * - Corriendo (`isGrounded && prevHorizSpeed >= SLIDE_MIN_SPEED`) + presionar Agacharse
 *   (flanco ascendente, cooldown listo) => `SLIDE` (impulso ágil ~5–9 m con decaimiento exponencial
 *   independiente de FPS, salida limpia por velocidad mínima, duración/distancia máxima, choque
 *   frontal real o salto encadenado).
 */
class MovementController {

    var posture: Int = PlayerState.POSTURE_STAND
        private set

    val isSliding: Boolean
        get() = posture == PlayerState.POSTURE_SLIDE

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

    var baseFov1pDeg: Float = DEFAULT_FOV_1P_DEG
        private set

    var baseFov3pDeg: Float = DEFAULT_FOV_3P_DEG
        private set

    var dynamicFovEnabled: Boolean = true
        private set

    var baseFovDeg: Float = DEFAULT_FOV_1P_DEG
        private set

    var targetFovDeg: Float = DEFAULT_FOV_1P_DEG
        private set

    var currentFovDeg: Float = DEFAULT_FOV_1P_DEG
        private set

    var slideCameraRollDeg: Float = 0f
        private set

    /** Progreso normalizado [0..1] del slide activo (`0f` fuera de SLIDE). */
    var slideProgress: Float = 0f
        private set

    /** Curva de descenso/intensidad Blood Strike / CODM [0..1] (bajada rápida, rasante, ease-out). */
    var slideDropCurve: Float = 0f
        private set

    /** Mezcla suave [0..1] de deslizamiento para viewmodel y dispersión dinámica. */
    var slideBlend: Float = 0f
        private set

    /** Signo lateral del último slide (+1 derecha / -1 izquierda). */
    var slideRollSign: Float = 1f
        private set

    private var prevCrouchHeld: Boolean = false
    private var suppressCrouchAfterSlide: Boolean = false
    private var prevHorizSpeed: Float = 0f
    private var slideElapsedSec: Float = 0f
    private var slideDistanceM: Float = 0f
    private var slideStartSpeed: Float = 0f
    private var slideSpeed: Float = 0f
    private var slideCooldownTimer: Float = 0f
    private var slideAirTimer: Float = 0f
    private var slideBlockedTimer: Float = 0f
    private var slideDirX: Float = 0f
    private var slideDirZ: Float = -1f
    private var weaponMoveSpeedMult: Float = 1.0f
    private var weaponSprintSpeedMult: Float = 1.0f
    private var weaponAdsSpeedMult: Float = 1.0f
    private var skillSlideSpeedMult: Float = 1.0f

    fun setWeaponSpeedMultipliers(
        moveSpeedMult: Float,
        sprintSpeedMult: Float,
        adsSpeedMult: Float
    ) {
        weaponMoveSpeedMult = sanitizeSpeedMult(moveSpeedMult)
        weaponSprintSpeedMult = sanitizeSpeedMult(sprintSpeedMult)
        weaponAdsSpeedMult = sanitizeSpeedMult(adsSpeedMult)
    }

    fun setSkillSlideSpeedMult(mult: Float) {
        skillSlideSpeedMult = when {
            mult.isNaN() || mult.isInfinite() || mult <= 0f -> 1.0f
            mult < 0.85f -> 0.85f
            mult > 1.30f -> 1.30f
            else -> mult
        }
    }

    fun setFovSettings(fov1pDeg: Float, fov3pDeg: Float, dynamicEnabled: Boolean) {
        baseFov1pDeg = sanitizeFov(fov1pDeg, MIN_FOV_1P_DEG, MAX_FOV_1P_DEG, DEFAULT_FOV_1P_DEG)
        baseFov3pDeg = sanitizeFov(fov3pDeg, MIN_FOV_3P_DEG, MAX_FOV_3P_DEG, DEFAULT_FOV_3P_DEG)
        dynamicFovEnabled = dynamicEnabled
        baseFovDeg = baseFov1pDeg
    }

    fun setBaseFovDeg(fovDeg: Float) {
        val safe = sanitizeFov(fovDeg, MIN_FOV_1P_DEG, MAX_FOV_1P_DEG, DEFAULT_FOV_1P_DEG)
        baseFov1pDeg = safe
        baseFovDeg = safe
    }

    private fun sanitizeFov(fovDeg: Float, minDeg: Float, maxDeg: Float, fallback: Float): Float {
        return when {
            fovDeg.isNaN() || fovDeg.isInfinite() -> fallback
            fovDeg < minDeg -> minDeg
            fovDeg > maxDeg -> maxDeg
            else -> fovDeg
        }
    }

    private fun sanitizeSpeedMult(v: Float): Float {
        if (v.isNaN() || v.isInfinite() || v <= 0f) return 1.0f
        return when {
            v < 0.25f -> 0.25f
            v > 1.50f -> 1.50f
            else -> v
        }
    }

    fun reset() {
        posture = PlayerState.POSTURE_STAND
        isSprinting = false
        outVelX = 0f
        outVelZ = 0f
        horizSpeed = 0f
        currentEyeOffset = 0f
        baseFovDeg = baseFov1pDeg
        targetFovDeg = baseFov1pDeg
        currentFovDeg = baseFov1pDeg
        slideCameraRollDeg = 0f
        slideProgress = 0f
        slideDropCurve = 0f
        slideBlend = 0f
        slideRollSign = 1f
        prevCrouchHeld = false
        suppressCrouchAfterSlide = false
        prevHorizSpeed = 0f
        slideElapsedSec = 0f
        slideDistanceM = 0f
        slideStartSpeed = 0f
        slideSpeed = 0f
        slideCooldownTimer = 0f
        slideAirTimer = 0f
        slideBlockedTimer = 0f
        slideDirX = 0f
        slideDirZ = -1f
    }

    /**
     * Cancela el deslizamiento de forma inmediata y limpia (nunca deja el jugador pegado en AGACH al salir).
     */
    fun cancelSlide(toCrouch: Boolean = false) {
        if (posture == PlayerState.POSTURE_SLIDE) {
            posture = if (toCrouch) PlayerState.POSTURE_CROUCH else PlayerState.POSTURE_STAND
            slideCooldownTimer = SLIDE_COOLDOWN_SEC
        }
        slideElapsedSec = 0f
        slideDistanceM = 0f
        slideStartSpeed = 0f
        slideSpeed = 0f
        slideProgress = 0f
        slideDropCurve = 0f
        slideAirTimer = 0f
        slideBlockedTimer = 0f
    }

    /**
     * Evalúa el desplazamiento real resuelto por las colisiones AABB genéricas del mundo activo.
     * - Si el jugador roza bordes u obstáculos en ángulo, conserva velocidad tangencial y continúa.
     * - Solo cancela el slide ante un bloqueo frontal sostenido (`SLIDE_BLOCK_CANCEL_SEC`).
     */
    fun notifyCollisionResult(
        wantDx: Float,
        wantDz: Float,
        actualDx: Float,
        actualDz: Float,
        dt: Float
    ) {
        if (posture != PlayerState.POSTURE_SLIDE) {
            slideBlockedTimer = 0f
            return
        }
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        val wantLenSq = wantDx * wantDx + wantDz * wantDz
        if (wantLenSq < 1.0e-6f) {
            slideBlockedTimer = 0f
            return
        }
        val wantLen = sqrt(wantLenSq)
        val actualLenSq = actualDx * actualDx + actualDz * actualDz
        val actualLen = sqrt(actualLenSq)
        slideDistanceM += actualLen

        val forwardProg = actualDx * slideDirX + actualDz * slideDirZ
        val headOnBlocked = forwardProg < wantLen * SLIDE_HEAD_ON_DOT_MAX &&
            actualLen < wantLen * SLIDE_HEAD_ON_RATIO_MAX

        if (headOnBlocked) {
            slideBlockedTimer += safeDt
            if (slideBlockedTimer >= SLIDE_BLOCK_CANCEL_SEC) {
                cancelSlide(toCrouch = false)
            }
        } else {
            slideBlockedTimer = 0f
            val maxSlideDist = SLIDE_MAX_DISTANCE_M * (0.5f + 0.5f * skillSlideSpeedMult)
            if (slideDistanceM >= maxSlideDist) {
                cancelSlide(toCrouch = false)
            }
        }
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
        isKnocked: Boolean = false,
        adsFovDeg: Float = ADS_FOV_DEG,
        isThirdPerson: Boolean = false,
        mobilityBoostActive: Boolean = false,
        isReviving: Boolean = false
    ) {
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        if (posture != PlayerState.POSTURE_SLIDE && slideCooldownTimer > 0f) {
            slideCooldownTimer -= safeDt
            if (slideCooldownTimer < 0f) slideCooldownTimer = 0f
        }

        // Vector de dirección deseado en coordenadas horizontales de mundo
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
            slideElapsedSec = 0f
            slideDistanceM = 0f
            slideStartSpeed = 0f
            slideSpeed = 0f
            slideProgress = 0f
            slideDropCurve = 0f
            slideAirTimer = 0f
            slideBlockedTimer = 0f
            prevCrouchHeld = false
            suppressCrouchAfterSlide = false
            outVelX = wishX * KNOCKED_SPEED
            outVelZ = wishZ * KNOCKED_SPEED
            horizSpeed = sqrt(outVelX * outVelX + outVelZ * outVelZ)
            prevHorizSpeed = horizSpeed
            val activeBaseFov = if (isThirdPerson) baseFov3pDeg else baseFov1pDeg
            baseFovDeg = activeBaseFov
            targetFovDeg = activeBaseFov
            val eyeBlend = clamp01(safeDt * EYE_BLEND_SPEED)
            val fovBlend = clamp01(safeDt * FOV_BLEND_SPEED)
            currentEyeOffset = lerp(currentEyeOffset, KNOCKED_EYE_OFFSET, eyeBlend)
            currentFovDeg = lerp(currentFovDeg, activeBaseFov, fovBlend)
            slideCameraRollDeg = lerp(slideCameraRollDeg, 0f, eyeBlend)
            slideBlend = lerp(slideBlend, 0f, eyeBlend)
            return
        }

        if (isReviving) {
            if (posture == PlayerState.POSTURE_SLIDE) {
                cancelSlide(toCrouch = true)
            }
            posture = PlayerState.POSTURE_CROUCH
            isSprinting = false
            prevCrouchHeld = crouchHeld
            suppressCrouchAfterSlide = false
            outVelX = 0f
            outVelZ = 0f
            horizSpeed = 0f
            prevHorizSpeed = 0f
            val activeBaseFov = if (isThirdPerson) baseFov3pDeg else baseFov1pDeg
            baseFovDeg = activeBaseFov
            targetFovDeg = if (adsActive && !isThirdPerson) adsFovDeg else activeBaseFov
            val eyeBlend = clamp01(safeDt * EYE_BLEND_SPEED)
            val fovBlend = clamp01(safeDt * FOV_BLEND_SPEED)
            currentEyeOffset = lerp(currentEyeOffset, CROUCH_EYE_OFFSET, eyeBlend)
            currentFovDeg = lerp(currentFovDeg, targetFovDeg, fovBlend)
            slideCameraRollDeg = lerp(slideCameraRollDeg, 0f, eyeBlend)
            slideBlend = lerp(slideBlend, 0f, eyeBlend)
            return
        }

        val crouchJustPressed = crouchHeld && !prevCrouchHeld
        prevCrouchHeld = crouchHeld
        if (!crouchHeld) {
            suppressCrouchAfterSlide = false
        }

        // Auto-sprint al empujar el joystick hacia adelante
        val canSprint = grounded && !adsActive && !crouchHeld && posture != PlayerState.POSTURE_SLIDE && moveY > SPRINT_INPUT_THRESHOLD
        isSprinting = canSprint

        // 1. Transición a SLIDE al pulsar agacharse en carrera rápida (sin bloquear por ángulo de entrada)
        val wasRunningFast = prevHorizSpeed >= SLIDE_MIN_SPEED
        if (crouchJustPressed && grounded && wasRunningFast && posture != PlayerState.POSTURE_SLIDE && slideCooldownTimer <= 0f) {
            posture = PlayerState.POSTURE_SLIDE
            isSprinting = false
            suppressCrouchAfterSlide = crouchHeld
            slideElapsedSec = 0f
            slideDistanceM = 0f
            slideAirTimer = 0f
            slideBlockedTimer = 0f

            // Dirección horizontal del joystick/movimiento; si está en reposo, usa el frente de la cámara
            if (wishMag > SLIDE_DIR_INPUT_EPS) {
                val inv = 1.0f / wishMag
                slideDirX = wishX * inv
                slideDirZ = wishZ * inv
            } else {
                slideDirX = fwdX
                slideDirZ = fwdZ
            }
            val startTarget = SPRINT_SPEED * SLIDE_SPEED_MULT * skillSlideSpeedMult
            val maxSlideSpeed = SLIDE_MAX_SPEED * skillSlideSpeedMult
            val boosted = if (prevHorizSpeed > startTarget) prevHorizSpeed else startTarget
            val clampedStart = if (boosted > maxSlideSpeed) maxSlideSpeed else boosted
            slideStartSpeed = clampedStart
            slideSpeed = clampedStart
            slideProgress = 0f
            slideDropCurve = 0f
            slideRollSign = if (moveX < -0.1f) -1f else 1f
        }

        // 2. Actualizar estado actual (curva Blood Strike / CODM: impulso inicial + rasante + ease-out sin quedarse en AGACH)
        when (posture) {
            PlayerState.POSTURE_SLIDE -> {
                if (wantJump && grounded) {
                    // Slide-cancel táctico al saltar conservando inercia ágil
                    val jumpCarry = slideSpeed * SLIDE_JUMP_CARRY_MULT
                    val minCarry = SPRINT_SPEED * 1.04f
                    val carrySpeed = if (jumpCarry > minCarry) jumpCarry else minCarry
                    outVelX = slideDirX * carrySpeed
                    outVelZ = slideDirZ * carrySpeed
                    suppressCrouchAfterSlide = crouchHeld
                    cancelSlide(toCrouch = false)
                } else {
                    if (grounded) {
                        slideAirTimer = 0f
                    } else {
                        slideAirTimer += safeDt
                    }

                    val p0 = (slideElapsedSec / SLIDE_DURATION_SEC).coerceIn(0f, 1f)
                    slideElapsedSec += safeDt
                    val p1 = (slideElapsedSec / SLIDE_DURATION_SEC).coerceIn(0f, 1f)
                    val speed0 = sampleSlideSpeed(slideStartSpeed, p0)
                    val speed1 = sampleSlideSpeed(slideStartSpeed, p1)
                    val stepSpeed = 0.5f * (speed0 + speed1)
                    slideSpeed = speed1
                    slideProgress = p1
                    slideDropCurve = sampleSlideDropCurve(p1)

                    // Pequeño control direccional lateral durante el deslizamiento
                    val dirX = slideDirX + rightX * (moveX * SLIDE_STEER_STRENGTH)
                    val dirZ = slideDirZ + rightZ * (moveX * SLIDE_STEER_STRENGTH)
                    val len = sqrt(dirX * dirX + dirZ * dirZ)
                    val inv = if (len > 0.001f) 1f / len else 0f
                    outVelX = dirX * inv * stepSpeed
                    outVelZ = dirZ * inv * stepSpeed

                    val airExpired = !grounded && slideAirTimer >= SLIDE_AIR_GRACE_SEC
                    val maxSlideDist = SLIDE_MAX_DISTANCE_M * (0.5f + 0.5f * skillSlideSpeedMult)
                    if (slideElapsedSec >= SLIDE_DURATION_SEC ||
                        slideDistanceM >= maxSlideDist ||
                        slideSpeed <= SLIDE_MIN_EXIT_SPEED ||
                        airExpired
                    ) {
                        suppressCrouchAfterSlide = crouchHeld
                        cancelSlide(toCrouch = false)
                    }
                }
            }

            PlayerState.POSTURE_CROUCH -> {
                slideProgress = 0f
                slideDropCurve = 0f
                if (!crouchHeld) {
                    posture = PlayerState.POSTURE_STAND
                    val speed = resolveStandSpeed(isSprinting, adsActive)
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                } else {
                    val speed = resolveCrouchSpeed(adsActive)
                    outVelX = wishX * speed
                    outVelZ = wishZ * speed
                }
            }

            else -> {
                slideProgress = 0f
                slideDropCurve = 0f
                if (crouchHeld && grounded && !suppressCrouchAfterSlide) {
                    posture = PlayerState.POSTURE_CROUCH
                    val speed = resolveCrouchSpeed(adsActive)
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

        // Suavizado de cámara (bajada rápida de cadera en slide + ease-out limpio hacia stand)
        val slidingNow = posture == PlayerState.POSTURE_SLIDE
        val targetEyeOffset = when (posture) {
            PlayerState.POSTURE_SLIDE -> SLIDE_EYE_OFFSET * slideDropCurve
            PlayerState.POSTURE_CROUCH -> CROUCH_EYE_OFFSET
            else -> 0f
        }
        val activeBaseFov = if (isThirdPerson) baseFov3pDeg else baseFov1pDeg
        baseFovDeg = activeBaseFov
        val targetFov = when {
            adsActive -> adsFovDeg.coerceIn(MIN_ADS_FOV_DEG, activeBaseFov)
            !dynamicFovEnabled -> activeBaseFov
            slidingNow -> {
                val boostExtra = if (mobilityBoostActive) 2.0f else 0f
                val dynOffset = (SLIDE_FOV_OFFSET_DEG * slideDropCurve + boostExtra)
                    .coerceIn(0f, MAX_DYNAMIC_FOV_OFFSET_DEG)
                activeBaseFov + dynOffset
            }
            isSprinting && horizSpeed > WALK_SPEED -> {
                val dynOffset = if (mobilityBoostActive) SLIDE_FOV_OFFSET_DEG else SPRINT_FOV_OFFSET_DEG
                activeBaseFov + dynOffset
            }
            mobilityBoostActive && horizSpeed > 1.2f -> {
                activeBaseFov + MOBILITY_BOOST_FOV_OFFSET_DEG
            }
            else -> activeBaseFov
        }
        targetFovDeg = targetFov
        val targetRoll = if (slidingNow) SLIDE_CAMERA_ROLL_DEG * slideRollSign * slideDropCurve else 0f
        val targetSlideBlend = if (slidingNow) slideDropCurve else 0f

        val eyeSpeed = if (slidingNow && slideProgress < 0.25f) SLIDE_EYE_ENTER_SPEED else EYE_BLEND_SPEED
        val eyeBlend = clamp01(safeDt * eyeSpeed)
        val fovSpeed = if (adsActive) ADS_FOV_BLEND_SPEED else FOV_BLEND_SPEED
        val fovBlend = clamp01(safeDt * fovSpeed)
        currentEyeOffset = lerp(currentEyeOffset, targetEyeOffset, eyeBlend)
        currentFovDeg = lerp(currentFovDeg, targetFov, fovBlend)
        slideCameraRollDeg = lerp(slideCameraRollDeg, targetRoll, eyeBlend)
        slideBlend = lerp(slideBlend, targetSlideBlend, eyeBlend)
    }

    /**
     * Mantiene la interpolación de FOV hacia el modo activo (1P/3P) cuando el jugador no puede moverse.
     */
    fun stepFovOnly(isThirdPerson: Boolean, dt: Float) {
        val safeDt = if (dt > 0.05f) 0.05f else if (dt < 0f) 0f else dt
        val activeBaseFov = if (isThirdPerson) baseFov3pDeg else baseFov1pDeg
        baseFovDeg = activeBaseFov
        targetFovDeg = activeBaseFov
        val fovBlend = clamp01(safeDt * FOV_BLEND_SPEED)
        currentFovDeg = lerp(currentFovDeg, activeBaseFov, fovBlend)
    }

    private fun resolveStandSpeed(sprinting: Boolean, adsActive: Boolean): Float {
        return when {
            adsActive -> ADS_MOVE_SPEED * weaponAdsSpeedMult
            sprinting -> SPRINT_SPEED * weaponSprintSpeedMult
            else -> WALK_SPEED * weaponMoveSpeedMult
        }
    }

    private fun resolveCrouchSpeed(adsActive: Boolean): Float {
        val base = CROUCH_SPEED * weaponMoveSpeedMult
        return if (adsActive) base * 0.78f * weaponAdsSpeedMult else base
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun clamp01(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v

    companion object {
        const val WALK_SPEED: Float = 5.4f
        const val SPRINT_SPEED: Float = 7.4f
        const val CROUCH_SPEED: Float = 2.9f
        const val KNOCKED_SPEED: Float = 1.65f
        const val ADS_MOVE_SPEED: Float = 3.4f

        // =========================================================================
        // Configuración global de Slide (agnóstica de mapa y modo de juego)
        // v0 = 7.4 * 1.85 = 13.69 m/s, fricción = 1.05, duración = 0.72 s:
        //   recorrido ~7.0 m (tope 8.6 m), salida limpia ~6.3 m/s (30/60/120 FPS).
        // =========================================================================
        private fun sampleSlideSpeed(startSpeed: Float, progress: Float): Float {
            val p = if (progress < 0f) 0f else if (progress > 1f) 1f else progress
            val midSpeed = startSpeed * 0.84f
            val endSpeed = if (SLIDE_EXIT_SPEED < midSpeed) SLIDE_EXIT_SPEED else midSpeed
            return when {
                p < 0.14f -> startSpeed
                p < 0.64f -> {
                    val u = (p - 0.14f) / 0.50f
                    startSpeed + (midSpeed - startSpeed) * (u * u * 0.75f + u * 0.25f)
                }
                else -> {
                    val u = (p - 0.64f) / 0.36f
                    val inv = 1f - u
                    val easeOut = 1f - inv * inv
                    midSpeed + (endSpeed - midSpeed) * easeOut
                }
            }
        }

        private fun sampleSlideDropCurve(progress: Float): Float {
            val p = if (progress < 0f) 0f else if (progress > 1f) 1f else progress
            return when {
                p < 0.14f -> {
                    val u = p / 0.14f
                    val inv = 1f - u
                    1f - inv * inv * inv
                }
                p < 0.64f -> 1f
                else -> {
                    val u = (p - 0.64f) / 0.36f
                    val inv = 1f - u
                    val easeOut = 1f - inv * inv
                    1f - 0.80f * easeOut
                }
            }
        }

        const val SLIDE_SPEED_MULT: Float = 1.82f
        const val SLIDE_DURATION_SEC: Float = 0.72f
        const val SLIDE_FRICTION: Float = 1.05f
        const val SLIDE_COOLDOWN_SEC: Float = 0.58f
        const val SLIDE_MIN_SPEED: Float = 5.0f       // Velocidad mínima de entrada para activar slide
        const val SLIDE_MIN_EXIT_SPEED: Float = 5.2f  // Velocidad mínima de salida limpia
        private const val SLIDE_EXIT_SPEED: Float = 6.8f
        const val SLIDE_MAX_DISTANCE_M: Float = 8.6f  // Límite global de recorrido (~5–9 m)
        const val SLIDE_COOLDOWN_MS: Long = 580L
        private const val SLIDE_MAX_SPEED: Float = 18.0f
        private const val SLIDE_DIR_INPUT_EPS: Float = 0.05f
        private const val SLIDE_STEER_STRENGTH: Float = 0.14f
        private const val SLIDE_JUMP_CARRY_MULT: Float = 0.88f
        private const val SLIDE_AIR_GRACE_SEC: Float = 0.14f
        private const val SLIDE_BLOCK_CANCEL_SEC: Float = 0.06f
        private const val SLIDE_HEAD_ON_DOT_MAX: Float = 0.25f
        private const val SLIDE_HEAD_ON_RATIO_MAX: Float = 0.35f

        private const val SPRINT_INPUT_THRESHOLD: Float = 0.72f
        private const val CROUCH_EYE_OFFSET: Float = -0.40f
        private const val SLIDE_EYE_OFFSET: Float = -0.68f
        private const val KNOCKED_EYE_OFFSET: Float = -0.82f
        private const val SLIDE_CAMERA_ROLL_DEG: Float = 4.6f

        const val BASE_FOV_DEG: Float = 70f
        const val MIN_FOV_1P_DEG: Float = 70f
        const val MAX_FOV_1P_DEG: Float = 105f
        const val DEFAULT_FOV_1P_DEG: Float = 75f
        const val MIN_FOV_3P_DEG: Float = 65f
        const val MAX_FOV_3P_DEG: Float = 100f
        const val DEFAULT_FOV_3P_DEG: Float = 75f
        const val ADS_FOV_DEG: Float = 50f
        const val MIN_ADS_FOV_DEG: Float = 14f
        const val SPRINT_FOV_OFFSET_DEG: Float = 6.0f
        const val MOBILITY_BOOST_FOV_OFFSET_DEG: Float = 7.5f
        const val SLIDE_FOV_OFFSET_DEG: Float = 10.0f
        const val MAX_DYNAMIC_FOV_OFFSET_DEG: Float = 12.0f
        const val SPRINT_FOV_DEG: Float = 76f
        const val SLIDE_FOV_DEG: Float = 80f

        private const val DEG_TO_RAD: Double = Math.PI / 180.0
        private const val REF_ADS_HALF_TAN: Float = 0.46630766f // tan(25 deg)

        private const val EYE_BLEND_SPEED: Float = 14.5f
        private const val SLIDE_EYE_ENTER_SPEED: Float = 24.0f
        private const val FOV_BLEND_SPEED: Float = 11.5f
        private const val ADS_FOV_BLEND_SPEED: Float = 14.5f

        /**
         * Escala la sensibilidad de apuntado según la longitud focal (`tan(fov / 2)`)
         * respecto al zoom de referencia ADS (`50°`), sin asignaciones.
         */
        fun computeAdsSensitivityScale(fovDeg: Float, maxBaseFovDeg: Float = BASE_FOV_DEG): Float {
            val safeMax = if (maxBaseFovDeg < MIN_FOV_3P_DEG) MIN_FOV_3P_DEG else if (maxBaseFovDeg > MAX_FOV_1P_DEG) MAX_FOV_1P_DEG else maxBaseFovDeg
            val safeFov = if (fovDeg < MIN_ADS_FOV_DEG) MIN_ADS_FOV_DEG else if (fovDeg > safeMax) safeMax else fovDeg
            val halfTan = tan(safeFov.toDouble() * 0.5 * DEG_TO_RAD).toFloat()
            val ratio = halfTan / REF_ADS_HALF_TAN
            return if (ratio < 0.24f) 0.24f else if (ratio > 1.0f) 1.0f else ratio
        }
    }
}
