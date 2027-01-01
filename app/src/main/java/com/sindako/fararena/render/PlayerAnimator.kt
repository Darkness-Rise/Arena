package com.sindako.fararena.render

import android.opengl.Matrix
import com.sindako.fararena.PlayerHitboxRig
import com.sindako.fararena.PlayerState
import com.sindako.fararena.render.MinecraftSkinMapper.ArmModel
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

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
    private var platePhase: Float = 0f
    private var shootPulse: Float = 0f
    private var punchTimer: Float = 0f
    private var shotTriggeredLocally: Boolean = false
    private var prevFiringInput: Boolean = false

    var isPunchRightHand: Boolean = true
        private set

    private var activeGripMode: Int = WeaponVisualSpec.TP_GRIP_RIFLE

    // Ángulos suavizados (en grados) y desplazamientos
    private var curHeadPitch: Float = 0f
    private var curTorsoPitch: Float = 0f
    private var curTorsoRoll: Float = 0f
    private var curTorsoYaw: Float = 0f
    private var curTorsoDropY: Float = 0f
    private var curArmLeftPitch: Float = 0f
    private var curArmLeftRoll: Float = -3f
    private var curArmLeftYaw: Float = 0f
    private var curElbowLeftDeg: Float = 0f
    private var curArmRightPitch: Float = 0f
    private var curArmRightRoll: Float = 3f
    private var curArmRightYaw: Float = 0f
    private var curElbowRightDeg: Float = 0f
    private var curLegLeftPitch: Float = 0f
    private var curLegLeftRoll: Float = 0f
    private var curLegLeftYaw: Float = 0f
    private var curKneeLeftDeg: Float = 0f
    private var curLegRightPitch: Float = 0f
    private var curLegRightRoll: Float = 0f
    private var curLegRightYaw: Float = 0f
    private var curKneeRightDeg: Float = 0f
    private var curWeaponRecoilZ: Float = 0f
    private var curWeaponRecoilPitch: Float = 0f
    private var curWeaponReadyYawDeg: Float = 54f
    private var curGripX: Float = 0.11f
    private var curGripY: Float = 0.46f
    private var curGripZ: Float = -0.29f
    private var curPlatingActive: Boolean = false
    private var curPlatingProgress: Float = 0f
    private var curPlatingBlend: Float = 0f
    private var inferredPlatingTimer: Float = 0f
    private var curRevivingActive: Boolean = false
    private var curRevivingBlend: Float = 0f
    private var curBeingRevivedActive: Boolean = false
    private var curBeingRevivedBlend: Float = 0f
    private var curReviveProgress: Float = 0f
    private var revivePulsePhase: Float = 0f
    private var curKnockedBlend: Float = 0f
    private var knockedFallProgress: Float = 0f
    private var crawlPhase: Float = 0f
    private var curCrawlWeight: Float = 0f
    private var curKnockedHeadExhaustDeg: Float = 0f
    private var curAdsBlend: Float = 0f
    private var fireHoldWeight: Float = 0f
    private var curAimWeight: Float = 0f
    private var fireAlignHoldTimer: Float = 0f
    private var isActivelyAimingOrFiring: Boolean = false
    private var curWeaponClass: Int = STANCE_STANDARD
    private var curWeaponKnockDropDeg: Float = 0f
    private var curSlideProgress: Float = 0f
    private var curSlideRollSign: Float = 1f
    private var inferredSlideTimer: Float = 0f
    private var prevSlideActiveForTimer: Boolean = false
    private var curReloadBlend: Float = 0f
    private var curReloadProgress: Float = 0f
    private var staggerTimer: Float = 0f
    private var staggerDuration: Float = 0.14f
    private var staggerTargetPitchDeg: Float = 0f
    private var staggerTargetRollDeg: Float = 0f
    private var curStaggerPitchDeg: Float = 0f
    private var curStaggerRollDeg: Float = 0f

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
    val forearmLeftMatrix: FloatArray = FloatArray(16)
    val armRightMatrix: FloatArray = FloatArray(16)
    val forearmRightMatrix: FloatArray = FloatArray(16)
    val legLeftMatrix: FloatArray = FloatArray(16)
    val legRightMatrix: FloatArray = FloatArray(16)
    val thighLeftMatrix: FloatArray = FloatArray(16)
    val shinLeftMatrix: FloatArray = FloatArray(16)
    val thighRightMatrix: FloatArray = FloatArray(16)
    val shinRightMatrix: FloatArray = FloatArray(16)
    val weaponMatrix: FloatArray = FloatArray(16)
    val hitboxes: PlayerHitboxRig.EntityHitboxes = PlayerHitboxRig.EntityHitboxes()
    private val localScratch: FloatArray = FloatArray(16)
    private val invTorsoScratch: FloatArray = FloatArray(16)
    private val vec4Scratch: FloatArray = FloatArray(4)
    private val worldVecScratch: FloatArray = FloatArray(4)

    // Valores públicos para cámara/viewmodel en primera persona y flexión de codo/rodilla en 3P
    val recoilZ: Float get() = curWeaponRecoilZ
    val recoilPitchDeg: Float get() = curWeaponRecoilPitch
    val bobY: Float get() = curTorsoDropY
    val horizSpeed: Float get() = smoothedHorizSpeed
    val elbowBendLeftDeg: Float get() = curElbowLeftDeg
    val elbowBendRightDeg: Float get() = curElbowRightDeg
    val kneeBendLeftDeg: Float get() = curKneeLeftDeg
    val kneeBendRightDeg: Float get() = curKneeRightDeg
    val punchElapsedNorm: Float
        get() = if (punchTimer > 0f) (1f - punchTimer / FISTS_PUNCH_DURATION_SEC).coerceIn(0f, 1f) else 0f
    val activePunchWave: Float
        get() = if (punchTimer > 0f) samplePunchCurve(punchElapsedNorm) else 0f

    fun reset() {
        state = AnimState.IDLE
        cyclePhase = 0f
        idlePhase = 0f
        platePhase = 0f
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
        curTorsoRoll = 0f
        curTorsoYaw = 0f
        curTorsoDropY = 0f
        curArmLeftPitch = 0f
        curArmLeftRoll = -3f
        curArmLeftYaw = 0f
        curElbowLeftDeg = 0f
        curArmRightPitch = 0f
        curArmRightRoll = 3f
        curArmRightYaw = 0f
        curElbowRightDeg = 0f
        curLegLeftPitch = 0f
        curLegLeftRoll = 0f
        curLegLeftYaw = 0f
        curKneeLeftDeg = 0f
        curLegRightPitch = 0f
        curLegRightRoll = 0f
        curLegRightYaw = 0f
        curKneeRightDeg = 0f
        curWeaponRecoilZ = 0f
        curWeaponRecoilPitch = 0f
        curWeaponReadyYawDeg = 54f
        curGripX = 0.11f
        curGripY = 0.46f
        curGripZ = -0.29f
        curPlatingActive = false
        curKnockedBlend = 0f
        knockedFallProgress = 0f
        crawlPhase = 0f
        curCrawlWeight = 0f
        curKnockedHeadExhaustDeg = 0f
        curAdsBlend = 0f
        fireHoldWeight = 0f
        curAimWeight = 0f
        fireAlignHoldTimer = 0f
        isActivelyAimingOrFiring = false
        curWeaponClass = STANCE_STANDARD
        curWeaponKnockDropDeg = 0f
        curSlideProgress = 0f
        curSlideRollSign = 1f
        inferredSlideTimer = 0f
        prevSlideActiveForTimer = false
        curReloadBlend = 0f
        curReloadProgress = 0f
        staggerTimer = 0f
        staggerDuration = 0.14f
        staggerTargetPitchDeg = 0f
        staggerTargetRollDeg = 0f
        curStaggerPitchDeg = 0f
        curStaggerRollDeg = 0f
        curPlatingActive = false
        curPlatingProgress = 0f
        curPlatingBlend = 0f
        inferredPlatingTimer = 0f
        curRevivingActive = false
        curRevivingBlend = 0f
        curBeingRevivedActive = false
        curBeingRevivedBlend = 0f
        curReviveProgress = 0f
        revivePulsePhase = 0f
        hitboxes.reset()
    }

    fun triggerShot() {
        shootPulse = 1.0f
        fireAlignHoldTimer = FIRE_ALIGN_HOLD_SEC
        shotTriggeredLocally = true
        isPunchRightHand = !isPunchRightHand
        punchTimer = FISTS_PUNCH_DURATION_SEC
    }

    /**
     * Retroceso visual en torso/cabeza al recibir impacto de bala, cuerpo a cuerpo o explosión.
     * `dirLocalX`/`dirLocalZ` expresan la dirección hacia el atacante en espacio local del jugador
     * (Z < 0 = frente, X > 0 = derecha). Cero asignaciones.
     */
    fun triggerHitStagger(
        dirLocalX: Float,
        dirLocalZ: Float,
        strength: Float,
        isMelee: Boolean,
        isExplosive: Boolean = false
    ) {
        val power = strength.coerceIn(0.25f, 1.0f)
        val dur = when {
            isExplosive -> 0.24f
            isMelee -> 0.21f
            else -> 0.13f
        }
        val pitchMag = when {
            isExplosive -> 18f + 7f * power
            isMelee -> 15f + 7f * power
            else -> 7.5f + 5.5f * power
        }
        val rollMag = when {
            isExplosive -> 11f + 5f * power
            isMelee -> 10f + 6f * power
            else -> 4.5f + 4.5f * power
        }
        val lenSq = dirLocalX * dirLocalX + dirLocalZ * dirLocalZ
        val nx: Float
        val nz: Float
        if (lenSq > 0.0004f) {
            val inv = 1f / sqrt(lenSq)
            nx = dirLocalX * inv
            nz = dirLocalZ * inv
        } else {
            nx = 0f
            nz = -1f
        }
        // Impacto frontal (nz < 0) empuja el torso hacia atrás (+rotX); impacto derecho (nx > 0) inclina a la izquierda (+rotZ)
        staggerTargetPitchDeg = (-nz * pitchMag + 2.5f).coerceIn(-24f, 24f)
        staggerTargetRollDeg = (nx * rollMag).coerceIn(-16f, 16f)
        staggerDuration = dur
        staggerTimer = dur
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
        fistsActive: Boolean = false,
        thirdPersonGrip: Int = if (fistsActive) WeaponVisualSpec.TP_GRIP_FISTS else WeaponVisualSpec.TP_GRIP_RIFLE,
        plating: Boolean = false,
        aiming: Boolean = false,
        adsBlendInput: Float = if (aiming) 1f else 0f,
        stanceClass: Int = if (thirdPersonGrip == WeaponVisualSpec.TP_GRIP_PISTOL) STANCE_PISTOL else STANCE_STANDARD,
        slideProgress: Float = -1f,
        slideRollSign: Float = 1f,
        reloading: Boolean = false,
        reloadProgress: Float = 0f,
        platingProgress: Float = -1f,
        reviving: Boolean = false,
        revivingProgress: Float = 0f,
        beingRevived: Boolean = false
    ) {
        val sx = sanitizeFinite(x, prevX)
        val sy = sanitizeFinite(y, prevY)
        val sz = sanitizeFinite(z, prevZ)
        val safeInputDt = sanitizeFinite(dt, 0f)
        if (!hasPrevPos || safeInputDt <= 0.0001f) {
            prevX = sx
            prevY = sy
            prevZ = sz
            hasPrevPos = true
            update(0f, 0f, sy <= 0.04f, crouching, firing, safeInputDt, posture, fistsActive, thirdPersonGrip, plating, aiming, adsBlendInput, stanceClass, slideProgress, slideRollSign, reloading, reloadProgress, platingProgress, reviving, revivingProgress, beingRevived)
            return
        }

        val dx = sx - prevX
        val dy = sy - prevY
        val dz = sz - prevZ
        prevX = sx
        prevY = sy
        prevZ = sz

        val rawHoriz = sanitizeFinite(kotlin.math.sqrt(dx * dx + dz * dz) / safeInputDt, 0f)
        val rawVert = sanitizeFinite(dy / safeInputDt, 0f)
        val velAlpha = clamp01(safeInputDt * 12f)
        // Ignora teletransportes / respawn
        if (rawHoriz < 18f) {
            smoothedHorizSpeed = lerp(smoothedHorizSpeed, rawHoriz, velAlpha)
        }
        if (abs(rawVert) < 22f) {
            smoothedVertVel = lerp(smoothedVertVel, rawVert, velAlpha)
        }
        update(smoothedHorizSpeed, smoothedVertVel, sy <= 0.04f, crouching, firing, safeInputDt, posture, fistsActive, thirdPersonGrip, plating, aiming, adsBlendInput, stanceClass, slideProgress, slideRollSign, reloading, reloadProgress, platingProgress, reviving, revivingProgress, beingRevived)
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
        fistsActive: Boolean = false,
        thirdPersonGrip: Int = if (fistsActive) WeaponVisualSpec.TP_GRIP_FISTS else WeaponVisualSpec.TP_GRIP_RIFLE,
        plating: Boolean = false,
        aiming: Boolean = false,
        adsBlendInput: Float = if (aiming) 1f else 0f,
        stanceClass: Int = if (thirdPersonGrip == WeaponVisualSpec.TP_GRIP_PISTOL) STANCE_PISTOL else STANCE_STANDARD,
        slideProgress: Float = -1f,
        slideRollSign: Float = 1f,
        reloading: Boolean = false,
        reloadProgress: Float = 0f,
        platingProgress: Float = -1f,
        reviving: Boolean = false,
        revivingProgress: Float = 0f,
        beingRevived: Boolean = false
    ) {
        val cleanDt = sanitizeFinite(dt, 0f)
        val safeDt = if (cleanDt > 0.05f) 0.05f else if (cleanDt < 0f) 0f else cleanDt
        val safeHorizSpeed = sanitizeFinite(horizontalSpeed, 0f).coerceIn(0f, 25f)
        val safeVertVel = sanitizeFinite(verticalVelocity, 0f).coerceIn(-40f, 40f)
        smoothedHorizSpeed = safeHorizSpeed
        smoothedVertVel = safeVertVel
        activeGripMode = if (fistsActive) WeaponVisualSpec.TP_GRIP_FISTS else thirdPersonGrip
        curWeaponClass = if (activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL) STANCE_PISTOL else stanceClass
        curPlatingActive = plating
        curRevivingActive = reviving && posture != PlayerState.POSTURE_KNOCKED
        curBeingRevivedActive = beingRevived && posture == PlayerState.POSTURE_KNOCKED
        val cleanReviveProg = sanitizeFinite(revivingProgress, 0f).coerceIn(0f, 1f)
        curReviveProgress = if (curRevivingActive || curBeingRevivedActive) cleanReviveProg else 0f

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
        state = resolveState(safeHorizSpeed, safeVertVel, grounded, crouching, posture, activeAttack)

        // Prioridad absoluta de DOWNED sobre SLIDE; calcula progreso/curva estilo Blood Strike / CODM
        val slideActiveForAnim = state != AnimState.KNOCKED && posture == PlayerState.POSTURE_SLIDE
        if (slideActiveForAnim) {
            inferredSlideTimer = if (!prevSlideActiveForTimer) {
                0f
            } else {
                (inferredSlideTimer + safeDt).coerceAtMost(SLIDE_FALLBACK_DURATION_SEC)
            }
            val cleanSlideInput = sanitizeFinite(slideProgress, -1f)
            if (cleanSlideInput > 0.001f) {
                curSlideProgress = cleanSlideInput.coerceIn(0f, 1f)
                inferredSlideTimer = curSlideProgress * SLIDE_FALLBACK_DURATION_SEC
            } else {
                val inferredNorm = (inferredSlideTimer / SLIDE_FALLBACK_DURATION_SEC).coerceIn(0f, 1f)
                curSlideProgress = if (inferredNorm < 0.06f) 0.06f else inferredNorm
            }
            curSlideRollSign = if (slideRollSign < 0f) -1f else 1f
        } else {
            inferredSlideTimer = 0f
            curSlideProgress = 0f
        }
        prevSlideActiveForTimer = slideActiveForAnim
        val slideCurve = if (slideActiveForAnim) sampleSlideDropCurve(curSlideProgress) else 0f
        val slideLegCurve = if (slideActiveForAnim) sqrt(slideCurve.toDouble()).toFloat() else 0f
        val slideRollS = curSlideRollSign

        idlePhase += safeDt * 2.2f
        if (idlePhase > TWO_PI) idlePhase -= TWO_PI
        if (plating && state != AnimState.KNOCKED) {
            platePhase += safeDt * TWO_PI
            if (platePhase > TWO_PI) platePhase -= TWO_PI
            val cleanPlateIn = sanitizeFinite(platingProgress, -1f)
            if (cleanPlateIn >= 0f) {
                curPlatingProgress = cleanPlateIn.coerceIn(0f, 1f)
                inferredPlatingTimer = curPlatingProgress
            } else {
                inferredPlatingTimer += safeDt
                if (inferredPlatingTimer >= 1f) inferredPlatingTimer -= 1f
                curPlatingProgress = inferredPlatingTimer
            }
            curPlatingBlend = lerp(curPlatingBlend, 1f, clamp01(safeDt * 14f))
        } else {
            platePhase = 0f
            inferredPlatingTimer = 0f
            curPlatingProgress = 0f
            curPlatingBlend = lerp(curPlatingBlend, 0f, clamp01(safeDt * 12f))
        }
        if (curRevivingActive || curBeingRevivedActive) {
            revivePulsePhase += safeDt * 4.2f
            if (revivePulsePhase > TWO_PI) revivePulsePhase -= TWO_PI
        } else {
            revivePulsePhase = 0f
        }
        curRevivingBlend = lerp(curRevivingBlend, if (curRevivingActive && state != AnimState.KNOCKED) 1f else 0f, clamp01(safeDt * 12f))
        curBeingRevivedBlend = lerp(curBeingRevivedBlend, if (curBeingRevivedActive && state == AnimState.KNOCKED) 1f else 0f, clamp01(safeDt * 10f))

        val fallDelta = safeDt / KNOCKED_FALL_DURATION_SEC
        knockedFallProgress = if (state == AnimState.KNOCKED) {
            (knockedFallProgress + fallDelta).coerceIn(0f, 1f)
        } else {
            (knockedFallProgress - fallDelta).coerceIn(0f, 1f)
        }
        val fallSmooth = knockedFallProgress * knockedFallProgress * (3f - 2f * knockedFallProgress)
        val fallLateralRoll = sin((knockedFallProgress * PI_F).toDouble()).toFloat() * -14f

        val targetCrawlWeight = if (state == AnimState.KNOCKED && safeHorizSpeed > CRAWL_THRESHOLD) {
            ((safeHorizSpeed - CRAWL_THRESHOLD) / CRAWL_SPEED_REF).coerceIn(0f, 1f)
        } else {
            0f
        }
        curCrawlWeight = lerp(curCrawlWeight, targetCrawlWeight, clamp01(safeDt * CRAWL_BLEND_SPEED))
        if (curCrawlWeight > 0.01f) {
            crawlPhase += safeDt * (3.8f + curCrawlWeight * 4.4f)
            if (crawlPhase > TWO_PI) crawlPhase -= TWO_PI
        }

        val strideRate = when {
            state == AnimState.KNOCKED -> 0f
            safeHorizSpeed > RUN_THRESHOLD -> 11.5f
            safeHorizSpeed > WALK_THRESHOLD -> 7.6f
            else -> 0f
        }
        if (strideRate > 0f && grounded) {
            cyclePhase += safeDt * strideRate
            if (cyclePhase > TWO_PI) cyclePhase -= TWO_PI
        }

        val swingSin = sin(cyclePhase.toDouble()).toFloat()
        val bobSin = abs(sin((cyclePhase * 0.5f).toDouble()).toFloat())
        val idleBreath = sin(idlePhase.toDouble()).toFloat()
        val crawlSin = sin(crawlPhase.toDouble()).toFloat()
        val crawlCos = cos(crawlPhase.toDouble()).toFloat()

        // Objetivos base según estado (empuñe táctico a dos manos estilo CODM en 3P)
        val isPistolGrip = activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL
        val isMeleeGrip = activeGripMode == WeaponVisualSpec.TP_GRIP_MELEE
        var targetTorsoPitch = 0f
        var targetTorsoRoll = 0f
        var targetTorsoYaw = 0f
        var targetTorsoDropY = 0f
        var targetArmLeftPitch = when {
            isMeleeGrip -> 28f
            isPistolGrip -> 48f
            else -> 58f
        }
        var targetArmLeftRoll = when {
            isMeleeGrip -> 8f
            isPistolGrip -> 8f
            else -> 6f
        }
        var targetArmLeftYaw = when {
            isMeleeGrip -> -18f
            isPistolGrip -> -30f
            else -> -34f
        }
        var targetElbowLeftDeg = when {
            isMeleeGrip -> 48f
            isPistolGrip -> 40f
            else -> 28f
        }
        var targetArmRightPitch = when {
            isMeleeGrip -> 24f
            isPistolGrip -> 14f
            else -> -8f
        }
        var targetArmRightRoll = when {
            isMeleeGrip -> -6f
            isPistolGrip -> -4f
            else -> -6f
        }
        var targetArmRightYaw = when {
            isMeleeGrip -> 12f
            isPistolGrip -> 20f
            else -> 16f
        }
        var targetElbowRightDeg = when {
            isMeleeGrip -> 54f
            isPistolGrip -> 68f
            else -> 82f
        }
        var targetWeaponReadyYaw = 0f
        var targetLegLeftPitch = 0f
        var targetLegLeftRoll = 0f
        var targetLegLeftYaw = 0f
        var targetKneeLeftDeg = 0f
        var targetLegRightPitch = 0f
        var targetLegRightRoll = 0f
        var targetLegRightYaw = 0f
        var targetKneeRightDeg = 0f

        when (state) {
            AnimState.IDLE -> {
                // Pose de combate de pie: leve inclinación frontal, pierna delantera flexionada, trasera extendida
                // y empuñe articulado a dos manos con silueta clara del arma
                targetTorsoPitch = 8f
                targetTorsoYaw = -4f
                targetTorsoDropY = -0.014f + idleBreath * 0.010f
                targetLegLeftPitch = 22f
                targetLegLeftRoll = -3f
                targetLegLeftYaw = 8f
                targetKneeLeftDeg = -28f
                targetLegRightPitch = -18f
                targetLegRightRoll = 3f
                targetLegRightYaw = -8f
                targetKneeRightDeg = -4f
                targetArmLeftPitch += idleBreath * 1.3f
                targetArmRightPitch += idleBreath * 1.3f
                targetWeaponReadyYaw = when {
                    isMeleeGrip -> 0f
                    isPistolGrip -> 8f
                    else -> 16f
                }
            }

            AnimState.WALK -> {
                targetTorsoPitch = 8f
                targetTorsoDropY = bobSin * 0.032f
                targetLegLeftPitch = swingSin * 30f
                targetLegRightPitch = -swingSin * 30f
                if (isMeleeGrip) {
                    targetArmLeftPitch = 26f - swingSin * 12f
                    targetElbowLeftDeg = 46f
                    targetArmRightPitch = 26f + swingSin * 12f
                    targetElbowRightDeg = 52f
                } else {
                    targetArmLeftPitch += swingSin * 2.5f
                    targetArmRightPitch += swingSin * 2.5f
                    targetWeaponReadyYaw = if (isPistolGrip) 6f else 14f
                }
            }

            AnimState.RUN -> {
                targetTorsoPitch = 12f
                targetTorsoDropY = bobSin * 0.055f
                targetLegLeftPitch = swingSin * 50f
                targetLegRightPitch = -swingSin * 50f
                if (isMeleeGrip) {
                    targetArmLeftPitch = 22f - swingSin * 18f
                    targetElbowLeftDeg = 44f
                    targetArmRightPitch = 22f + swingSin * 16f
                    targetElbowRightDeg = 50f
                } else if (isPistolGrip) {
                    targetArmLeftPitch = 42f + swingSin * 4f
                    targetElbowLeftDeg = 44f
                    targetArmRightPitch = 12f + swingSin * 4f
                    targetElbowRightDeg = 70f
                    targetWeaponReadyYaw = 14f
                } else {
                    // Porte táctico compacto a dos manos cruzando diagonalmente al esprintar
                    targetArmLeftPitch = 44f + swingSin * 4f
                    targetArmLeftYaw = -40f
                    targetElbowLeftDeg = 44f
                    targetArmRightPitch = -10f + swingSin * 4f
                    targetArmRightYaw = 18f
                    targetElbowRightDeg = 80f
                    targetWeaponReadyYaw = 26f
                }
            }

            AnimState.JUMP -> {
                targetTorsoPitch = 6f
                targetTorsoDropY = 0.02f
                targetLegLeftPitch = 20f
                targetLegRightPitch = -16f
                if (isMeleeGrip) {
                    targetArmLeftPitch = 24f
                    targetElbowLeftDeg = 46f
                    targetArmRightPitch = 30f
                    targetElbowRightDeg = 52f
                } else {
                    targetArmLeftPitch = 52f
                    targetElbowLeftDeg = 32f
                    targetArmRightPitch = 0f
                    targetElbowRightDeg = 78f
                }
            }

            AnimState.FALL -> {
                targetTorsoPitch = -4f
                targetTorsoDropY = -0.02f
                targetLegLeftPitch = -22f
                targetLegRightPitch = 18f
                if (isMeleeGrip) {
                    targetArmLeftPitch = 18f
                    targetArmLeftRoll = -8f
                    targetElbowLeftDeg = 40f
                    targetArmRightPitch = 28f
                    targetElbowRightDeg = 50f
                } else {
                    targetArmLeftPitch = 46f
                    targetElbowLeftDeg = 34f
                    targetArmRightPitch = -4f
                    targetElbowRightDeg = 74f
                }
            }

            AnimState.CROUCH -> {
                // Cuclillas/rodilla asimétrica en AGACH: cadera baja sin ladeo, pierna delantera plantada
                // y trasera apoyada detrás; brazos articulados en codo sosteniendo el arma en diagonal frente al pecho
                val isMoving = safeHorizSpeed > WALK_THRESHOLD
                targetTorsoPitch = 12f
                targetTorsoYaw = -4f
                if (!isMoving) {
                    targetTorsoDropY = CROUCH_KNEEL_DROP_Y
                    targetLegLeftPitch = 76f
                    targetLegLeftRoll = -3f
                    targetLegLeftYaw = 10f
                    targetKneeLeftDeg = -84f
                    targetLegRightPitch = -16f
                    targetLegRightRoll = 4f
                    targetLegRightYaw = -10f
                    targetKneeRightDeg = -78f
                } else {
                    val stepL = swingSin
                    val stepR = -stepL
                    targetTorsoDropY = CROUCH_DROP_Y + bobSin * 0.016f
                    targetLegLeftPitch = 86f + if (stepL >= 0f) stepL * 12f else stepL * 3f
                    targetLegLeftRoll = -4f
                    targetLegLeftYaw = 12f
                    targetKneeLeftDeg = -94f + if (stepL >= 0f) -stepL * 12f else stepL * 22f
                    targetLegRightPitch = 86f + if (stepR >= 0f) stepR * 12f else stepR * 3f
                    targetLegRightRoll = 4f
                    targetLegRightYaw = -12f
                    targetKneeRightDeg = -94f + if (stepR >= 0f) -stepR * 12f else stepR * 22f
                }
                val walkSwing = if (isMoving) swingSin else 0f
                if (isMeleeGrip) {
                    targetArmLeftPitch = 26f - walkSwing * 5f
                    targetArmLeftRoll = 6f
                    targetArmLeftYaw = -20f
                    targetElbowLeftDeg = 52f
                    targetArmRightPitch = 24f + walkSwing * 5f
                    targetArmRightRoll = -6f
                    targetArmRightYaw = 14f
                    targetElbowRightDeg = 56f
                } else if (isPistolGrip) {
                    targetArmLeftPitch = 40f + walkSwing * 2.5f
                    targetArmLeftRoll = 8f
                    targetArmLeftYaw = -34f
                    targetElbowLeftDeg = 50f
                    targetArmRightPitch = 10f + walkSwing * 2.5f
                    targetArmRightRoll = -4f
                    targetArmRightYaw = 20f
                    targetElbowRightDeg = 72f
                    targetWeaponReadyYaw = 18f
                } else {
                    targetArmLeftPitch = 44f + walkSwing * 2.5f
                    targetArmLeftRoll = 10f
                    targetArmLeftYaw = -44f
                    targetElbowLeftDeg = 46f
                    targetArmRightPitch = -12f + walkSwing * 2.5f
                    targetArmRightRoll = -8f
                    targetArmRightYaw = 18f
                    targetElbowRightDeg = 82f
                    targetWeaponReadyYaw = 32f
                }
            }

            AnimState.SLIDE -> {
                // Slide agresivo estilo Blood Strike / CODM:
                // - Bajada rápida de cadera al inicio, fase rasante marcada y recuperación ease-out limpia
                // - Ambas piernas hacia adelante (silueta Blood Strike): izquierda extendida/larga y derecha recogida bajo el asiento
                // - Signos de yaw/roll fijos hacia afuera para evitar cruce de rodillas al alternar slideRollSign
                targetTorsoPitch = -31f * slideCurve
                targetTorsoRoll = 11f * slideRollS * slideCurve
                targetTorsoYaw = -9f * slideRollS * slideCurve
                targetTorsoDropY = SLIDE_DROP_Y * slideCurve
                targetLegLeftPitch = 80f * slideLegCurve
                targetLegLeftRoll = -2f * slideLegCurve
                targetLegLeftYaw = 6f * slideLegCurve
                targetKneeLeftDeg = -2f * slideLegCurve
                targetLegRightPitch = 84f * slideLegCurve
                targetLegRightRoll = 8f * slideLegCurve
                targetLegRightYaw = -22f * slideLegCurve
                targetKneeRightDeg = -150f * slideLegCurve
                if (isMeleeGrip) {
                    targetArmLeftPitch = 36f
                    targetArmLeftRoll = 8f
                    targetArmLeftYaw = -16f
                    targetElbowLeftDeg = 42f
                    targetArmRightPitch = 46f
                    targetArmRightRoll = -8f
                    targetArmRightYaw = 12f
                    targetElbowRightDeg = 48f
                } else if (isPistolGrip) {
                    targetArmLeftPitch = 52f
                    targetArmLeftRoll = 8f
                    targetArmLeftYaw = -28f
                    targetElbowLeftDeg = 38f
                    targetArmRightPitch = 20f
                    targetArmRightRoll = -4f
                    targetArmRightYaw = 18f
                    targetElbowRightDeg = 64f
                    targetWeaponReadyYaw = 12f
                } else {
                    targetArmLeftPitch = 54f
                    targetArmLeftRoll = 8f
                    targetArmLeftYaw = -34f
                    targetElbowLeftDeg = 30f
                    targetArmRightPitch = 8f
                    targetArmRightRoll = -6f
                    targetArmRightYaw = 16f
                    targetElbowRightDeg = 76f
                    targetWeaponReadyYaw = 22f
                }
            }

            AnimState.SHOOT -> {
                val moveAmp = (safeHorizSpeed / 5.5f).coerceIn(0f, 1f)
                val isSlide = posture == PlayerState.POSTURE_SLIDE
                val isCrouch = posture == PlayerState.POSTURE_CROUCH || crouching
                val crouchWalking = isCrouch && safeHorizSpeed > WALK_THRESHOLD
                targetTorsoPitch = when {
                    isSlide -> -31f * slideCurve - shootPulse * 2.2f
                    isCrouch -> 12f - shootPulse * 2.5f
                    else -> 8f - shootPulse * 2.5f
                }
                if (isSlide) {
                    targetTorsoRoll = 11f * slideRollS * slideCurve
                    targetTorsoYaw = -9f * slideRollS * slideCurve
                } else {
                    targetTorsoYaw = -2f
                }
                targetTorsoDropY = when {
                    isSlide -> SLIDE_DROP_Y * slideCurve
                    crouchWalking -> CROUCH_DROP_Y + bobSin * 0.016f
                    isCrouch -> CROUCH_KNEEL_DROP_Y
                    else -> -0.014f * (1f - moveAmp) + bobSin * 0.025f * moveAmp
                }
                if (isSlide) {
                    targetLegLeftPitch = 80f * slideLegCurve
                    targetLegLeftRoll = -2f * slideLegCurve
                    targetLegLeftYaw = 6f * slideLegCurve
                    targetKneeLeftDeg = -2f * slideLegCurve
                    targetLegRightPitch = 84f * slideLegCurve
                    targetLegRightRoll = 8f * slideLegCurve
                    targetLegRightYaw = -22f * slideLegCurve
                    targetKneeRightDeg = -150f * slideLegCurve
                } else if (crouchWalking) {
                    val stepL = swingSin * moveAmp
                    val stepR = -stepL
                    targetLegLeftPitch = 86f + if (stepL >= 0f) stepL * 12f else stepL * 3f
                    targetLegLeftRoll = -4f
                    targetLegLeftYaw = 12f
                    targetKneeLeftDeg = -94f + if (stepL >= 0f) -stepL * 12f else stepL * 22f
                    targetLegRightPitch = 86f + if (stepR >= 0f) stepR * 12f else stepR * 3f
                    targetLegRightRoll = 4f
                    targetLegRightYaw = -12f
                    targetKneeRightDeg = -94f + if (stepR >= 0f) -stepR * 12f else stepR * 22f
                } else if (isCrouch) {
                    targetLegLeftPitch = 76f
                    targetLegLeftRoll = -3f
                    targetLegLeftYaw = 10f
                    targetKneeLeftDeg = -84f
                    targetLegRightPitch = -16f
                    targetLegRightRoll = 4f
                    targetLegRightYaw = -10f
                    targetKneeRightDeg = -78f
                } else {
                    val standBlend = 1f - moveAmp
                    targetLegLeftPitch = 22f * standBlend + swingSin * 30f * moveAmp
                    targetLegLeftRoll = -3f * standBlend
                    targetLegLeftYaw = 8f * standBlend
                    targetKneeLeftDeg = -28f * standBlend
                    targetLegRightPitch = -18f * standBlend - swingSin * 30f * moveAmp
                    targetLegRightRoll = 3f * standBlend
                    targetLegRightYaw = -8f * standBlend
                    targetKneeRightDeg = -4f * standBlend
                }
                if (isMeleeGrip) {
                    if (isSlide) {
                        targetArmLeftPitch = 36f
                        targetArmLeftRoll = 8f
                        targetArmLeftYaw = -16f
                        targetElbowLeftDeg = 42f
                        targetArmRightPitch = 52f + shootPulse * 24f
                        targetArmRightRoll = -8f
                        targetArmRightYaw = 12f - shootPulse * 16f
                        targetElbowRightDeg = 48f - shootPulse * 24f
                    } else {
                        targetArmLeftPitch = (if (isCrouch) 26f else 24f) - shootPulse * 6f
                        targetArmLeftRoll = 6f
                        targetArmLeftYaw = -18f
                        targetElbowLeftDeg = 50f
                        targetArmRightPitch = (if (isCrouch) 28f else 34f) + shootPulse * 24f
                        targetArmRightRoll = -6f
                        targetArmRightYaw = 12f - shootPulse * 18f
                        targetElbowRightDeg = 54f - shootPulse * 26f
                    }
                } else if (isSlide) {
                    targetArmLeftPitch = (if (isPistolGrip) 54f else 58f) + shootPulse * 3f
                    targetArmLeftRoll = 8f
                    targetArmLeftYaw = if (isPistolGrip) -26f else -30f
                    targetElbowLeftDeg = if (isPistolGrip) 36f else 28f
                    targetArmRightPitch = (if (isPistolGrip) 22f else 12f) + shootPulse * 5f
                    targetArmRightRoll = -4f
                    targetArmRightYaw = if (isPistolGrip) 16f else 14f
                    targetElbowRightDeg = (if (isPistolGrip) 64f else 76f) + shootPulse * 4f
                } else if (isCrouch) {
                    targetArmLeftPitch = (if (isPistolGrip) 50f else 56f) + shootPulse * 3f
                    targetArmLeftRoll = 6f
                    targetArmLeftYaw = -32f
                    targetElbowLeftDeg = if (isPistolGrip) 38f else 32f
                    targetArmRightPitch = (if (isPistolGrip) 14f else -2f) + shootPulse * 5f
                    targetArmRightRoll = -6f
                    targetArmRightYaw = if (isPistolGrip) 20f else 16f
                    targetElbowRightDeg = (if (isPistolGrip) 68f else 82f) + shootPulse * 4f
                } else {
                    targetArmLeftPitch = (if (isPistolGrip) 54f else 64f) + shootPulse * 3f
                    targetArmLeftRoll = 6f
                    targetArmLeftYaw = -28f
                    targetElbowLeftDeg = if (isPistolGrip) 34f else 24f
                    targetArmRightPitch = (if (isPistolGrip) 16f else 2f) + shootPulse * 5f
                    targetArmRightRoll = -6f
                    targetArmRightYaw = if (isPistolGrip) 18f else 14f
                    targetElbowRightDeg = (if (isPistolGrip) 64f else 80f) + shootPulse * 4f
                }
            }

            AnimState.KNOCKED -> {
                // Caída interpolada (~0.25 s) con giro lateral suave + ciclo de arrastre impulsado por velocidad
                // (estilo Free Fire / Call of Duty). Al detenerse (velocidad 0), curCrawlWeight decae limpiamente a 0.
                val cw = curCrawlWeight * fallSmooth
                targetTorsoPitch = (56f + idleBreath * 2.0f) * fallSmooth
                targetTorsoRoll = -5f * fallSmooth + fallLateralRoll + crawlSin * 5.0f * cw
                targetTorsoYaw = -8f * fallSmooth + crawlCos * 4.5f * cw
                targetTorsoDropY = KNOCKED_DROP_Y * fallSmooth
                targetLegLeftPitch = -64f * fallSmooth + crawlSin * 10f * cw
                targetLegLeftRoll = -8f * fallSmooth
                targetLegLeftYaw = 10f * fallSmooth
                targetKneeLeftDeg = -38f * fallSmooth - crawlSin * 6f * cw - crawlCos * 8f * cw
                targetLegRightPitch = -58f * fallSmooth - crawlSin * 10f * cw
                targetLegRightRoll = 9f * fallSmooth
                targetLegRightYaw = -12f * fallSmooth
                targetKneeRightDeg = -48f * fallSmooth + crawlSin * 6f * cw + crawlCos * 8f * cw
                targetArmLeftPitch = (66f + idleBreath * 2.0f) * fallSmooth + crawlSin * 20f * cw
                targetArmLeftRoll = -10f * fallSmooth + crawlCos * 5f * cw
                targetArmLeftYaw = 10f * fallSmooth + crawlSin * 6f * cw
                targetElbowLeftDeg = (46f + idleBreath * 2.5f) * fallSmooth + crawlCos * 18f * cw
                targetArmRightPitch = (56f - idleBreath * 1.8f) * fallSmooth - crawlSin * 18f * cw
                targetArmRightRoll = 12f * fallSmooth - crawlCos * 4f * cw
                targetArmRightYaw = -14f * fallSmooth - crawlSin * 5f * cw
                targetElbowRightDeg = (56f - idleBreath * 2.2f) * fallSmooth - crawlCos * 16f * cw
                if (curBeingRevivedBlend > 0.01f) {
                    // Incorporación progresiva y estabilización al ser reanimado (0%..100%)
                    val bw = curBeingRevivedBlend
                    val rp = curReviveProgress
                    val riseSmooth = rp * rp * (3f - 2f * rp)
                    val revPulse = sin(revivePulsePhase.toDouble()).toFloat() * 0.5f + 0.5f
                    targetTorsoPitch = lerp(targetTorsoPitch, (52f - riseSmooth * 34f) * fallSmooth, bw)
                    targetTorsoRoll = lerp(targetTorsoRoll, 0f, bw * (0.4f + 0.5f * riseSmooth))
                    targetTorsoYaw = lerp(targetTorsoYaw, 0f, bw * (0.35f + 0.55f * riseSmooth))
                    targetTorsoDropY = lerp(targetTorsoDropY, (KNOCKED_DROP_Y + 0.28f * riseSmooth) * fallSmooth, bw)
                    targetArmLeftPitch = lerp(targetArmLeftPitch, (34f + riseSmooth * 18f + revPulse * 3f) * fallSmooth, bw)
                    targetArmLeftRoll = lerp(targetArmLeftRoll, 12f * fallSmooth, bw)
                    targetElbowLeftDeg = lerp(targetElbowLeftDeg, (68f - riseSmooth * 18f) * fallSmooth, bw)
                    targetArmRightPitch = lerp(targetArmRightPitch, (32f + riseSmooth * 16f + revPulse * 3f) * fallSmooth, bw)
                    targetArmRightRoll = lerp(targetArmRightRoll, -12f * fallSmooth, bw)
                    targetElbowRightDeg = lerp(targetElbowRightDeg, (70f - riseSmooth * 18f) * fallSmooth, bw)
                    targetKneeLeftDeg = lerp(targetKneeLeftDeg, (-50f + riseSmooth * 12f) * fallSmooth, bw)
                    targetKneeRightDeg = lerp(targetKneeRightDeg, (-56f + riseSmooth * 12f) * fallSmooth, bw)
                }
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
            if (state == AnimState.SLIDE) {
                targetArmLeftPitch = 50f + guardBob
                targetArmLeftRoll = 12f
                targetArmLeftYaw = 12f
                targetElbowLeftDeg = 0f
                targetArmRightPitch = 56f - guardBob
                targetArmRightRoll = -12f
                targetArmRightYaw = -12f
                targetElbowRightDeg = 0f
            } else {
                val baseUpperL = if (state == AnimState.CROUCH) 24f else 28f
                val baseUpperR = if (state == AnimState.CROUCH) 22f else 24f
                val baseElbowL = if (state == AnimState.CROUCH) 64f else 62f
                val baseElbowR = if (state == AnimState.CROUCH) 66f else 64f
                targetArmLeftPitch = baseUpperL + guardBob
                targetArmLeftRoll = 12f
                targetArmLeftYaw = 12f
                targetElbowLeftDeg = baseElbowL
                targetArmRightPitch = baseUpperR - guardBob
                targetArmRightRoll = -12f
                targetArmRightYaw = -12f
                targetElbowRightDeg = baseElbowR

                if (punchWave > 0f) {
                    if (isPunchRightHand || plating) {
                        targetArmRightPitch = baseUpperR + punchWave * 66f
                        targetArmRightRoll = -12f - punchWave * 18f
                        targetArmRightYaw = -12f - punchWave * 14f
                        targetElbowRightDeg = baseElbowR * (1f - punchWave * 0.90f)
                        targetArmLeftPitch -= punchWave * 12f
                        targetTorsoPitch += punchWave * 7f
                    } else {
                        targetArmLeftPitch = baseUpperL + punchWave * 64f
                        targetArmLeftRoll = 12f + punchWave * 18f
                        targetArmLeftYaw = 12f + punchWave * 14f
                        targetElbowLeftDeg = baseElbowL * (1f - punchWave * 0.90f)
                        targetArmRightPitch -= punchWave * 12f
                        targetTorsoPitch += punchWave * 6f
                    }
                }
            }
        }

        // Colocación realista de placa 3P en 3 fases: desenfunde -> inserción con micro-rebote -> recuperación
        if (plating && state != AnimState.KNOCKED) {
            val pp = curPlatingProgress
            val drawWave = when {
                pp < 0.28f -> {
                    val u = pp / 0.28f
                    u * u * (3f - 2f * u)
                }
                pp < 0.72f -> 1f
                else -> {
                    val u = (pp - 0.72f) / 0.28f
                    1f - u * u * (3f - 2f * u)
                }
            }
            val insertWave = if (pp in 0.28f..0.72f) {
                sin((((pp - 0.28f) / 0.44f) * PI_F).toDouble()).toFloat()
            } else {
                0f
            }
            val settleBounce = if (pp in 0.54f..0.72f) {
                sin((((pp - 0.54f) / 0.18f) * PI_F).toDouble()).toFloat()
            } else {
                0f
            }
            if (state == AnimState.SLIDE) {
                targetArmLeftPitch = 28f + drawWave * 24f + insertWave * 10f - settleBounce * 4f
                targetArmLeftRoll = 14f + drawWave * 12f
                targetArmLeftYaw = 18f + drawWave * 26f + insertWave * 8f
                targetElbowLeftDeg = 46f + drawWave * 30f + insertWave * 14f - settleBounce * 6f
            } else {
                targetArmLeftPitch = 26f + drawWave * 26f + insertWave * 12f - settleBounce * 4f
                targetArmLeftRoll = 12f + drawWave * 16f
                targetArmLeftYaw = 18f + drawWave * 30f + insertWave * 10f
                targetElbowLeftDeg = 48f + drawWave * 34f + insertWave * 16f - settleBounce * 6f
            }
            targetTorsoPitch += insertWave * 3.5f - settleBounce * 1.2f
            targetTorsoRoll += drawWave * 2.5f
            if (!fistsActive && activeGripMode != WeaponVisualSpec.TP_GRIP_MELEE) {
                targetWeaponReadyYaw = if (isPistolGrip) 8f else 18f
            }
        }

        // Animación 3P del reanimador: tronco inclinado hacia el aliado y mano izquierda de asistencia
        if (curRevivingBlend > 0.01f && state != AnimState.KNOCKED) {
            val rw = curRevivingBlend
            val revWave = sin(revivePulsePhase.toDouble()).toFloat()
            targetTorsoPitch += (18f + revWave * 2.0f) * rw
            targetTorsoRoll += 4f * rw
            targetTorsoDropY -= 0.08f * rw
            targetArmLeftPitch = lerp(targetArmLeftPitch, 62f + revWave * 7f, rw)
            targetArmLeftRoll = lerp(targetArmLeftRoll, 10f, rw)
            targetArmLeftYaw = lerp(targetArmLeftYaw, 18f + revWave * 4f, rw)
            targetElbowLeftDeg = lerp(targetElbowLeftDeg, 30f + revWave * 8f, rw)
            if (!fistsActive && activeGripMode != WeaponVisualSpec.TP_GRIP_MELEE && !isPistolGrip) {
                targetWeaponReadyYaw = lerp(targetWeaponReadyYaw, 22f, rw)
            }
        }

        // Capa de apuntado / disparo sobre IDLE / MOVE / CROUCH / SLIDE (sin afectar KNOCKED ni puños/melee)
        val isSlidePosture = state == AnimState.SLIDE || (state == AnimState.SHOOT && posture == PlayerState.POSTURE_SLIDE)
        val isCrouchPosture = state == AnimState.CROUCH || (state == AnimState.SHOOT && (posture == PlayerState.POSTURE_CROUCH || crouching))
        val isFirearmStance = state != AnimState.KNOCKED && !fistsActive && !isMeleeGrip
        // Regla: las pistolas SÍ pueden recargar mientras se plaquean
        val reloadActive = isFirearmStance && (!plating || isPistolGrip) && reloading
        curReloadBlend = lerp(
            curReloadBlend,
            if (reloadActive) 1f else 0f,
            clamp01(safeDt * RELOAD_BLEND_SPEED)
        )
        curReloadProgress = if (reloadActive) {
            sanitizeFinite(reloadProgress, 0f).coerceIn(0f, 1f)
        } else {
            curReloadProgress * (1f - clamp01(safeDt * RELOAD_BLEND_SPEED))
        }
        if (isFirearmStance && firing && !reloadActive) {
            fireAlignHoldTimer = FIRE_ALIGN_HOLD_SEC
        } else if (fireAlignHoldTimer > 0f && isFirearmStance && !reloadActive) {
            fireAlignHoldTimer -= safeDt
            if (fireAlignHoldTimer < 0f) fireAlignHoldTimer = 0f
        } else {
            fireAlignHoldTimer = 0f
        }
        val fullAlignRequested = isFirearmStance && !reloadActive && (firing || aiming || fireAlignHoldTimer > 0f)
        isActivelyAimingOrFiring = fullAlignRequested

        val targetAdsBlend = if (isFirearmStance && (firing || aiming)) {
            1.0f
        } else if (isFirearmStance && adsBlendInput > 0.01f) {
            clamp01(adsBlendInput)
        } else {
            0f
        }
        val activeShootPulse = if (state == AnimState.KNOCKED || fistsActive) 0f else shootPulse
        val targetFireHoldWeight = if (fullAlignRequested) {
            1.0f
        } else if (isFirearmStance) {
            activeShootPulse
        } else {
            0f
        }

        val adsAlpha = clamp01(safeDt * ADS_BLEND_SPEED)
        curAdsBlend = if (isFirearmStance && (aiming || firing)) 1.0f else lerp(curAdsBlend, targetAdsBlend, adsAlpha)
        if (state == AnimState.KNOCKED || !isFirearmStance) {
            fireHoldWeight = 0f
        } else if (fullAlignRequested) {
            fireHoldWeight = 1.0f
        } else if (targetFireHoldWeight >= fireHoldWeight) {
            fireHoldWeight = targetFireHoldWeight
        } else {
            fireHoldWeight = lerp(fireHoldWeight, targetFireHoldWeight, adsAlpha)
        }
        val aimPoseWeight = if (isFirearmStance) {
            if (fullAlignRequested) {
                1.0f
            } else if (curAdsBlend > fireHoldWeight) {
                curAdsBlend
            } else {
                fireHoldWeight
            }
        } else {
            0f
        }
        curAimWeight = if (fullAlignRequested) {
            1.0f
        } else if (isFirearmStance) {
            aimPoseWeight
        } else {
            lerp(curAimWeight, 0f, adsAlpha)
        }

        if (isFirearmStance && curAimWeight > 0.01f) {
            val engage = curAimWeight
            // Elimina torsión lateral/roll residual del torso superior al disparar o apuntar
            targetTorsoYaw = lerp(targetTorsoYaw, 0f, engage)
            targetTorsoRoll = lerp(targetTorsoRoll, 0f, engage)
            if (isSlidePosture) {
                val slideAimLean = -14f * slideCurve
                targetTorsoPitch = lerp(targetTorsoPitch, slideAimLean, engage)
                targetTorsoPitch -= activeShootPulse * 2.0f
            } else {
                val aimLeanPitch = when (curWeaponClass) {
                    STANCE_LMG -> 12f
                    STANCE_MARKSMAN -> 10f
                    else -> 11f
                }
                targetTorsoPitch = lerp(targetTorsoPitch, aimLeanPitch, engage * 0.65f)
                targetTorsoPitch -= activeShootPulse * (if (curWeaponClass == STANCE_MARKSMAN) 3.8f else 2.6f)
            }
        }

        // Superponer retroceso del arma (escalado por clase, cero retroceso en KNOCKED ni fists)
        val targetRecoilZ = activeShootPulse * 0.14f
        val targetRecoilPitch = activeShootPulse * when (curWeaponClass) {
            STANCE_MARKSMAN -> 18f
            STANCE_SHOTGUN -> 16f
            STANCE_LMG -> 13f
            STANCE_PISTOL -> 12f
            else -> 14f
        }
        targetArmRightPitch += activeShootPulse * 10f

        val knockedAlpha = clamp01(safeDt * KNOCKED_BLEND_SPEED)
        val transitioningKnocked = state == AnimState.KNOCKED || knockedFallProgress > 0.005f || curKnockedBlend > 0.01f
        curKnockedBlend = fallSmooth
        val targetKnockDropDeg = if (state == AnimState.KNOCKED) -38f * fallSmooth else 0f
        curWeaponKnockDropDeg = lerp(curWeaponKnockDropDeg, targetKnockDropDeg, knockedAlpha)
        val targetHeadExhaustDeg = if (state == AnimState.KNOCKED) {
            (-22f + idleBreath * 2.5f - curCrawlWeight * 4.0f) * fallSmooth
        } else {
            0f
        }
        curKnockedHeadExhaustDeg = lerp(curKnockedHeadExhaustDeg, targetHeadExhaustDeg, knockedAlpha)

        // Interpolación exponencial simple (bajada rápida en SLIDE, transición limpia al salir)
        val baseAlpha = when {
            transitioningKnocked -> knockedAlpha
            isSlidePosture -> clamp01(safeDt * SLIDE_BLEND_SPEED)
            else -> clamp01(safeDt * BLEND_SPEED)
        }
        val recoilAlpha = clamp01(safeDt * RECOIL_BLEND_SPEED)
        val fistPunchActive = fistsActive && punchWave > 0f
        val armLeftAlpha = if (fistPunchActive) clamp01(safeDt * PUNCH_BLEND_SPEED) else baseAlpha
        val armRightAlpha = if (fistPunchActive) clamp01(safeDt * PUNCH_BLEND_SPEED) else if (transitioningKnocked) knockedAlpha else recoilAlpha

        curTorsoPitch = lerp(curTorsoPitch, targetTorsoPitch, baseAlpha)
        curTorsoRoll = if (fullAlignRequested) 0f else lerp(curTorsoRoll, targetTorsoRoll, baseAlpha)
        curTorsoYaw = if (fullAlignRequested) 0f else lerp(curTorsoYaw, targetTorsoYaw, baseAlpha)
        curTorsoDropY = lerp(curTorsoDropY, targetTorsoDropY, baseAlpha)
        curArmLeftPitch = lerp(curArmLeftPitch, targetArmLeftPitch, armLeftAlpha)
        curArmLeftRoll = lerp(curArmLeftRoll, targetArmLeftRoll, armLeftAlpha)
        curArmLeftYaw = lerp(curArmLeftYaw, targetArmLeftYaw, armLeftAlpha)
        curElbowLeftDeg = lerp(curElbowLeftDeg, targetElbowLeftDeg, armLeftAlpha)
        curArmRightPitch = lerp(curArmRightPitch, targetArmRightPitch, armRightAlpha)
        curArmRightRoll = lerp(curArmRightRoll, targetArmRightRoll, armRightAlpha)
        curArmRightYaw = lerp(curArmRightYaw, targetArmRightYaw, armRightAlpha)
        curElbowRightDeg = lerp(curElbowRightDeg, targetElbowRightDeg, armRightAlpha)
        curLegLeftPitch = lerp(curLegLeftPitch, targetLegLeftPitch, baseAlpha)
        curLegLeftRoll = lerp(curLegLeftRoll, targetLegLeftRoll, baseAlpha)
        curLegLeftYaw = lerp(curLegLeftYaw, targetLegLeftYaw, baseAlpha)
        curKneeLeftDeg = lerp(curKneeLeftDeg, targetKneeLeftDeg, baseAlpha)
        curLegRightPitch = lerp(curLegRightPitch, targetLegRightPitch, baseAlpha)
        curLegRightRoll = lerp(curLegRightRoll, targetLegRightRoll, baseAlpha)
        curLegRightYaw = lerp(curLegRightYaw, targetLegRightYaw, baseAlpha)
        curKneeRightDeg = lerp(curKneeRightDeg, targetKneeRightDeg, baseAlpha)

        // Objetivos de anclaje del arma en espacio torso centrados frente al eje de mira (adsIkYaw = 0f)
        val engage = if (isFirearmStance) curAimWeight else 0f
        val baseGripX: Float
        val baseGripY: Float
        val baseGripZ: Float
        val baseIkYaw: Float
        val adsGripX: Float
        val adsGripY: Float
        val adsGripZ: Float
        val adsIkYaw: Float
        when (curWeaponClass) {
            STANCE_PISTOL -> {
                baseGripX = 0.060f; baseGripY = 0.485f + idleBreath * 0.008f; baseGripZ = -0.315f; baseIkYaw = 16f
                adsGripX = 0f; adsGripY = 0.535f; adsGripZ = -0.340f; adsIkYaw = 0f
            }
            STANCE_MARKSMAN -> {
                baseGripX = 0.105f; baseGripY = 0.485f + idleBreath * 0.007f; baseGripZ = -0.305f; baseIkYaw = 34f
                adsGripX = 0f; adsGripY = 0.530f; adsGripZ = -0.185f; adsIkYaw = 0f
            }
            STANCE_LMG -> {
                baseGripX = 0.118f; baseGripY = 0.450f + idleBreath * 0.007f; baseGripZ = -0.295f; baseIkYaw = 38f
                adsGripX = 0f; adsGripY = 0.505f; adsGripZ = -0.185f; adsIkYaw = 0f
            }
            STANCE_SHOTGUN -> {
                baseGripX = 0.110f; baseGripY = 0.460f + idleBreath * 0.007f; baseGripZ = -0.290f; baseIkYaw = 40f
                adsGripX = 0f; adsGripY = 0.515f; adsGripZ = -0.185f; adsIkYaw = 0f
            }
            else -> {
                baseGripX = 0.108f; baseGripY = 0.465f + idleBreath * 0.008f; baseGripZ = -0.290f; baseIkYaw = 38f
                adsGripX = 0f; adsGripY = 0.520f; adsGripZ = -0.185f; adsIkYaw = 0f
            }
        }
        var targetGripX = lerp(baseGripX, adsGripX, engage)
        var targetGripY = lerp(baseGripY, adsGripY, engage)
        var targetGripZ = lerp(baseGripZ, adsGripZ, engage)
        var targetIkYaw = lerp(baseIkYaw, adsIkYaw, engage)
        if (state == AnimState.RUN && engage < 0.25f) {
            targetGripY += -0.032f + bobSin * 0.014f
            targetGripZ += 0.018f
            targetIkYaw += 10f
        } else if (isCrouchPosture) {
            targetGripY -= 0.018f
        } else if (isSlidePosture) {
            val slideAdsZ = if (curWeaponClass == STANCE_PISTOL) -0.320f else -0.205f
            targetGripX -= 0.010f * (1f - engage)
            targetGripY = lerp(baseGripY + 0.012f, adsGripY - 0.012f, engage)
            targetGripZ = lerp(baseGripZ - 0.035f, slideAdsZ, engage)
            targetIkYaw *= 0.75f
        }
        val finalTargetYaw = if (fullAlignRequested) {
            0f
        } else if (activeGripMode == WeaponVisualSpec.TP_GRIP_RIFLE || isPistolGrip) {
            if (plating) (targetIkYaw * 0.65f) else targetIkYaw
        } else {
            targetWeaponReadyYaw
        }

        curWeaponRecoilZ = lerp(curWeaponRecoilZ, targetRecoilZ, recoilAlpha)
        curWeaponRecoilPitch = lerp(curWeaponRecoilPitch, targetRecoilPitch, recoilAlpha)

        if (staggerTimer > 0f && state != AnimState.KNOCKED) {
            staggerTimer = (staggerTimer - safeDt).coerceAtLeast(0f)
            val norm = (staggerTimer / staggerDuration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val env = norm * norm
            val snapAlpha = clamp01(safeDt * 44f)
            curStaggerPitchDeg = lerp(curStaggerPitchDeg, staggerTargetPitchDeg * env, snapAlpha)
            curStaggerRollDeg = lerp(curStaggerRollDeg, staggerTargetRollDeg * env, snapAlpha)
        } else {
            val relaxAlpha = clamp01(safeDt * 24f)
            curStaggerPitchDeg = lerp(curStaggerPitchDeg, 0f, relaxAlpha)
            curStaggerRollDeg = lerp(curStaggerRollDeg, 0f, relaxAlpha)
        }

        if (fullAlignRequested) {
            curWeaponReadyYawDeg = 0f
            curGripX = targetGripX
            curGripY = targetGripY
            curGripZ = targetGripZ
        } else {
            curWeaponReadyYawDeg = lerp(curWeaponReadyYawDeg, finalTargetYaw, adsAlpha)
            curGripX = lerp(curGripX, targetGripX, adsAlpha)
            curGripY = lerp(curGripY, targetGripY, adsAlpha)
            curGripZ = lerp(curGripZ, targetGripZ, adsAlpha)
        }
    }

    /**
     * Pose de vitrina relajada (sin arma, brazos sueltos a los lados con respiración suave)
     * para el previsualizador 3D de la pantalla Skin / Personaje. Cero asignaciones.
     */
    fun updateShowcaseIdle(dt: Float) {
        val cleanDt = sanitizeFinite(dt, 0f)
        val safeDt = if (cleanDt > 0.05f) 0.05f else if (cleanDt < 0f) 0f else cleanDt
        idlePhase += safeDt * 1.9f
        if (idlePhase > TWO_PI) idlePhase -= TWO_PI
        val breath = sin(idlePhase.toDouble()).toFloat()
        val alpha = clamp01(safeDt * 10f)

        state = AnimState.IDLE
        activeGripMode = WeaponVisualSpec.TP_GRIP_FISTS
        curPlatingActive = false
        curReloadBlend = 0f
        curReloadProgress = 0f
        curAimWeight = 0f
        curAdsBlend = 0f
        isActivelyAimingOrFiring = false

        curTorsoPitch = lerp(curTorsoPitch, breath * 0.9f, alpha)
        curTorsoRoll = lerp(curTorsoRoll, 0f, alpha)
        curTorsoYaw = lerp(curTorsoYaw, 0f, alpha)
        curTorsoDropY = lerp(curTorsoDropY, breath * 0.008f, alpha)
        curArmLeftPitch = lerp(curArmLeftPitch, breath * 2.2f, alpha)
        curArmLeftRoll = lerp(curArmLeftRoll, -5.5f - breath * 1.2f, alpha)
        curArmLeftYaw = lerp(curArmLeftYaw, 0f, alpha)
        curElbowLeftDeg = lerp(curElbowLeftDeg, 6.0f + breath * 1.2f, alpha)
        curArmRightPitch = lerp(curArmRightPitch, -breath * 2.2f, alpha)
        curArmRightRoll = lerp(curArmRightRoll, 5.5f + breath * 1.2f, alpha)
        curArmRightYaw = lerp(curArmRightYaw, 0f, alpha)
        curElbowRightDeg = lerp(curElbowRightDeg, 6.0f - breath * 1.2f, alpha)
        curLegLeftPitch = lerp(curLegLeftPitch, 0f, alpha)
        curLegLeftRoll = lerp(curLegLeftRoll, 0f, alpha)
        curLegLeftYaw = lerp(curLegLeftYaw, 0f, alpha)
        curKneeLeftDeg = lerp(curKneeLeftDeg, 0f, alpha)
        curLegRightPitch = lerp(curLegRightPitch, 0f, alpha)
        curLegRightRoll = lerp(curLegRightRoll, 0f, alpha)
        curLegRightYaw = lerp(curLegRightYaw, 0f, alpha)
        curKneeRightDeg = lerp(curKneeRightDeg, 0f, alpha)
        curStaggerPitchDeg = lerp(curStaggerPitchDeg, 0f, alpha)
        curStaggerRollDeg = lerp(curStaggerRollDeg, 0f, alpha)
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
        armModel: ArmModel,
        foregripOffsetY: Float = 0.032f,
        foregripOffsetZ: Float = -0.195f
    ) {
        val safeX = sanitizeFinite(x, 0f)
        val safeY = sanitizeFinite(y, 0f)
        val safeZ = sanitizeFinite(z, 0f)
        val safeYawRad = sanitizeFinite(yawRad, 0f)
        val safePitchRad = sanitizeFinite(pitchRad, 0f).coerceIn(-1.55f, 1.55f)

        val exactAimPitchDeg = safePitchRad * RAD_TO_DEG
        val targetHeadDeg = exactAimPitchDeg.coerceIn(-55f, 55f)
        val isFirearmAimable = state != AnimState.KNOCKED &&
            (activeGripMode == WeaponVisualSpec.TP_GRIP_RIFLE || activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL)
        val isReloadPoseActive = state != AnimState.KNOCKED &&
            (!curPlatingActive || activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL) &&
            curReloadBlend > 0.005f
        val isFullAimAligned = isFirearmAimable && !isReloadPoseActive &&
            (isActivelyAimingOrFiring || curAimWeight >= 0.999f)
        if (isFullAimAligned) {
            curHeadPitch = targetHeadDeg
        } else {
            curHeadPitch = lerp(curHeadPitch, targetHeadDeg, 0.35f)
        }

        val yawDeg = -safeYawRad * RAD_TO_DEG
        val armOffX = PlayerRig.armOffsetX(armModel)
        val waistY = PlayerRig.WAIST_Y + sanitizeFinite(curTorsoDropY, 0f)

        // 1. Root en el suelo (pies)
        Matrix.setIdentityM(rootMatrix, 0)
        Matrix.translateM(rootMatrix, 0, safeX, safeY, safeZ)
        Matrix.rotateM(rootMatrix, 0, yawDeg, 0f, 1f, 0f)

        // 2. Torso (pivote en cintura; sin torsión lateral residual durante disparo/ADS)
        val effTorsoYaw = if (isFullAimAligned) 0f else curTorsoYaw
        val effTorsoRoll = if (isFullAimAligned) 0f else curTorsoRoll
        val aimTorsoPitchDeg = if (isFirearmAimable) {
            (curHeadPitch * (0.28f * if (isFullAimAligned) 1f else curAimWeight)).coerceIn(-18f, 18f)
        } else {
            0f
        }
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, 0f, waistY, 0f)
        if (effTorsoYaw != 0f) {
            Matrix.rotateM(localScratch, 0, effTorsoYaw, 0f, 1f, 0f)
        }
        Matrix.rotateM(localScratch, 0, -curTorsoPitch + aimTorsoPitchDeg + curStaggerPitchDeg, 1f, 0f, 0f)
        val totalTorsoRoll = effTorsoRoll + curStaggerRollDeg
        if (totalTorsoRoll != 0f) {
            Matrix.rotateM(localScratch, 0, totalTorsoRoll, 0f, 0f, 1f)
        }
        Matrix.multiplyMM(torsoMatrix, 0, rootMatrix, 0, localScratch, 0)

        // 3. Cabeza (hija del torso; compensa inclinación de torso y aimTorsoPitchDeg para mantener mira exacta)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, 0f, PlayerRig.TORSO_HEIGHT, 0f)
        if (effTorsoRoll != 0f || curStaggerRollDeg != 0f) {
            Matrix.rotateM(localScratch, 0, -effTorsoRoll * 0.75f + curStaggerRollDeg * 0.40f, 0f, 0f, 1f)
        }
        val headPitchComp = when {
            curTorsoPitch < -4f -> curTorsoPitch * 0.92f
            curTorsoPitch > 4f -> curTorsoPitch * 0.85f
            else -> 0f
        }
        val effectiveHeadPitch = curHeadPitch * (1f - curKnockedBlend * 0.70f)
        val finalHeadPitchDeg = (effectiveHeadPitch + headPitchComp - aimTorsoPitchDeg + curKnockedHeadExhaustDeg + curStaggerPitchDeg * 0.35f).coerceIn(-62f, 60f)
        Matrix.rotateM(localScratch, 0, finalHeadPitchDeg, 1f, 0f, 0f)
        if (effTorsoYaw != 0f) {
            Matrix.rotateM(localScratch, 0, -effTorsoYaw * 0.70f, 0f, 1f, 0f)
        }
        Matrix.multiplyMM(headMatrix, 0, torsoMatrix, 0, localScratch, 0)

        if (isFirearmAimable) {
            // 4-6. Encare 3P frontal sincronizado (cero allocs, 1:1 con las 10 hitboxes):
            // Sobreescribe orientación mundial con yaw+pitch reales antes de retroceso en Z y escala 1.50f,
            // y transforma empuñadura + guardamanos a espacio torso para alinear ambos brazos al arma final.
            val gripX = sanitizeFinite(if (isFullAimAligned) 0f else curGripX, 0f)
            val gripY = sanitizeFinite(curGripY, 0.50f)
            val gripZ = sanitizeFinite(curGripZ, -0.20f)
            vec4Scratch[0] = gripX
            vec4Scratch[1] = gripY
            vec4Scratch[2] = gripZ
            vec4Scratch[3] = 1f
            Matrix.multiplyMV(worldVecScratch, 0, torsoMatrix, 0, vec4Scratch, 0)
            val pivotWorldX = sanitizeFinite(worldVecScratch[0], safeX)
            val pivotWorldY = sanitizeFinite(worldVecScratch[1], safeY + waistY + gripY)
            val pivotWorldZ = sanitizeFinite(worldVecScratch[2], safeZ)

            val recoilScale = when (curWeaponClass) {
                STANCE_MARKSMAN -> 0.52f
                STANCE_SHOTGUN -> 0.50f
                STANCE_LMG -> 0.36f
                STANCE_PISTOL -> 0.26f
                else -> 0.32f
            }
            val recoilKickZ = sanitizeFinite(curWeaponRecoilZ * recoilScale, 0f).coerceIn(0f, 0.075f)

            val reloadW = if (state != AnimState.KNOCKED &&
                (!curPlatingActive || activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL)
            ) clamp01(curReloadBlend) else 0f
            val reloadWave = if (reloadW > 0.005f) {
                sin((curReloadProgress.coerceIn(0f, 1f) * PI_F).toDouble()).toFloat()
            } else {
                0f
            }
            val reloadMagPulse = if (reloadW > 0.005f && curReloadProgress in 0.16f..0.84f) {
                sin((((curReloadProgress - 0.16f) / 0.68f) * PI_F).toDouble()).toFloat()
            } else {
                0f
            }
            val reloadPivotDropY = (0.072f + 0.026f * reloadMagPulse) * reloadW

            val plateCantW = if (state != AnimState.KNOCKED) clamp01(curPlatingBlend) else 0f
            val platePivotDropY = 0.036f * plateCantW
            val plateRollDeg = -18f * plateCantW
            val platePitchDeg = -8f * plateCantW

            val weaponWorldYawDeg: Float
            val weaponWorldPitchDeg: Float
            val weaponWorldRollDeg: Float
            if (isFullAimAligned) {
                weaponWorldYawDeg = yawDeg
                weaponWorldPitchDeg = exactAimPitchDeg
                weaponWorldRollDeg = plateRollDeg
            } else {
                val blendW = clamp01(curAimWeight) * (1f - reloadW * 0.85f)
                val readyYawDeg = sanitizeFinite(curWeaponReadyYawDeg, 38f)
                val hipPitchDeg = (curHeadPitch * 0.76f - curTorsoPitch * 0.45f).coerceIn(-44f, 44f)
                weaponWorldYawDeg = yawDeg + (effTorsoYaw + readyYawDeg) * (1f - blendW) + 12f * reloadW
                weaponWorldPitchDeg = (lerp(hipPitchDeg, exactAimPitchDeg, blendW) - (22f + 8f * reloadWave) * reloadW + platePitchDeg).coerceIn(-88f, 88f)
                weaponWorldRollDeg = effTorsoRoll * (1f - blendW) + (24f + 8f * reloadWave) * reloadW + plateRollDeg
            }

            Matrix.setIdentityM(weaponMatrix, 0)
            Matrix.translateM(weaponMatrix, 0, pivotWorldX, pivotWorldY - reloadPivotDropY - platePivotDropY, pivotWorldZ)
            if (weaponWorldYawDeg != 0f) {
                Matrix.rotateM(weaponMatrix, 0, weaponWorldYawDeg, 0f, 1f, 0f)
            }
            if (weaponWorldPitchDeg != 0f) {
                Matrix.rotateM(weaponMatrix, 0, weaponWorldPitchDeg, 1f, 0f, 0f)
            }
            if (weaponWorldRollDeg != 0f) {
                Matrix.rotateM(weaponMatrix, 0, weaponWorldRollDeg, 0f, 0f, 1f)
            }
            if (recoilKickZ != 0f) {
                Matrix.translateM(weaponMatrix, 0, 0f, 0f, recoilKickZ)
            }

            // Convertir empuñadura y guardamanos del arma final a espacio torso para la IK analítica
            invertRigidMatrix(torsoMatrix, invTorsoScratch)
            Matrix.multiplyMM(localScratch, 0, invTorsoScratch, 0, weaponMatrix, 0)
            val socketX = sanitizeFinite(localScratch[12], gripX)
            val socketY = sanitizeFinite(localScratch[13], gripY)
            val socketZ = sanitizeFinite(localScratch[14], gripZ)

            val fgLocalX: Float
            val fgLocalY: Float
            val fgLocalZ: Float
            if (activeGripMode == WeaponVisualSpec.TP_GRIP_PISTOL) {
                fgLocalX = -0.024f
                fgLocalY = sanitizeFinite(foregripOffsetY, -0.020f)
                fgLocalZ = sanitizeFinite(foregripOffsetZ, -0.015f)
            } else {
                fgLocalX = 0f
                fgLocalY = sanitizeFinite(foregripOffsetY, 0.032f)
                fgLocalZ = sanitizeFinite(foregripOffsetZ, -0.195f)
            }
            val fgX = sanitizeFinite(
                localScratch[0] * fgLocalX + localScratch[4] * fgLocalY + localScratch[8] * fgLocalZ + socketX,
                socketX
            )
            val fgY = sanitizeFinite(
                localScratch[1] * fgLocalX + localScratch[5] * fgLocalY + localScratch[9] * fgLocalZ + socketY,
                socketY
            )
            val fgZ = sanitizeFinite(
                localScratch[2] * fgLocalX + localScratch[6] * fgLocalY + localScratch[10] * fgLocalZ + socketZ,
                socketZ + fgLocalZ
            )

            // Mano dominante (derecha) -> empuñadura exacta
            curElbowRightDeg = solveAndWriteArmIkTorso(
                shoulderX = armOffX,
                shoulderY = PlayerRig.SHOULDER_Y,
                targetX = socketX,
                targetY = socketY,
                targetZ = socketZ,
                poleX = 0.75f,
                poleY = -0.65f,
                poleZ = 0.25f,
                outArmMatrix = armRightMatrix,
                outForearmMatrix = forearmRightMatrix
            )

            // Mano de apoyo (izquierda) -> guardamanos (o pecho/aliado al colocar placa o reanimar)
            if (curPlatingActive || curRevivingActive) {
                Matrix.setIdentityM(localScratch, 0)
                Matrix.translateM(localScratch, 0, -armOffX, PlayerRig.SHOULDER_Y, 0f)
                if (curArmLeftYaw != 0f) {
                    Matrix.rotateM(localScratch, 0, curArmLeftYaw, 0f, 1f, 0f)
                }
                Matrix.rotateM(localScratch, 0, curArmLeftPitch, 1f, 0f, 0f)
                Matrix.rotateM(localScratch, 0, curArmLeftRoll, 0f, 0f, 1f)
                Matrix.multiplyMM(armLeftMatrix, 0, torsoMatrix, 0, localScratch, 0)

                Matrix.setIdentityM(localScratch, 0)
                Matrix.translateM(localScratch, 0, 0f, PlayerRig.ELBOW_Y_OFFSET, 0f)
                if (curElbowLeftDeg != 0f) {
                    Matrix.rotateM(localScratch, 0, curElbowLeftDeg, 1f, 0f, 0f)
                }
                Matrix.multiplyMM(forearmLeftMatrix, 0, armLeftMatrix, 0, localScratch, 0)
            } else {
                val tuckPoleX = if (curWeaponClass == STANCE_MARKSMAN || curWeaponClass == STANCE_LMG) {
                    -0.52f + curAimWeight * 0.18f
                } else {
                    -0.72f + curAimWeight * 0.16f
                }
                val leftTargetX = if (reloadW > 0.005f) lerp(fgX, socketX - 0.025f, reloadW) else fgX
                val leftTargetY = if (reloadW > 0.005f) {
                    lerp(fgY, socketY - (0.045f + 0.115f * reloadMagPulse), reloadW)
                } else {
                    fgY
                }
                val leftTargetZ = if (reloadW > 0.005f) lerp(fgZ, socketZ - 0.095f, reloadW) else fgZ
                curElbowLeftDeg = solveAndWriteArmIkTorso(
                    shoulderX = -armOffX,
                    shoulderY = PlayerRig.SHOULDER_Y,
                    targetX = leftTargetX,
                    targetY = leftTargetY,
                    targetZ = leftTargetZ,
                    poleX = tuckPoleX,
                    poleY = -0.78f,
                    poleZ = 0.20f,
                    outArmMatrix = armLeftMatrix,
                    outForearmMatrix = forearmLeftMatrix
                )
            }
        } else {
            // 4. Brazo izquierdo + antebrazo articulado en codo (melee, puños o derribado)
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, -armOffX, PlayerRig.SHOULDER_Y, 0f)
            if (curArmLeftYaw != 0f) {
                Matrix.rotateM(localScratch, 0, curArmLeftYaw, 0f, 1f, 0f)
            }
            Matrix.rotateM(localScratch, 0, curArmLeftPitch, 1f, 0f, 0f)
            Matrix.rotateM(localScratch, 0, curArmLeftRoll, 0f, 0f, 1f)
            Matrix.multiplyMM(armLeftMatrix, 0, torsoMatrix, 0, localScratch, 0)

            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.ELBOW_Y_OFFSET, 0f)
            if (curElbowLeftDeg != 0f) {
                Matrix.rotateM(localScratch, 0, curElbowLeftDeg, 1f, 0f, 0f)
            }
            Matrix.multiplyMM(forearmLeftMatrix, 0, armLeftMatrix, 0, localScratch, 0)

            // 5. Brazo derecho + antebrazo articulado en codo (melee, puños o derribado)
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, armOffX, PlayerRig.SHOULDER_Y, 0f)
            if (curArmRightYaw != 0f) {
                Matrix.rotateM(localScratch, 0, curArmRightYaw, 0f, 1f, 0f)
            }
            Matrix.rotateM(localScratch, 0, curArmRightPitch, 1f, 0f, 0f)
            Matrix.rotateM(localScratch, 0, curArmRightRoll, 0f, 0f, 1f)
            Matrix.multiplyMM(armRightMatrix, 0, torsoMatrix, 0, localScratch, 0)

            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.ELBOW_Y_OFFSET, 0f)
            if (curElbowRightDeg != 0f) {
                Matrix.rotateM(localScratch, 0, curElbowRightDeg, 1f, 0f, 0f)
            }
            Matrix.multiplyMM(forearmRightMatrix, 0, armRightMatrix, 0, localScratch, 0)

            // 6. Arma melee / puños / arma en reposo bajo cuando está derribado (sin apuntar)
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(
                localScratch, 0,
                0f,
                HAND_GRIP_FROM_ELBOW_Y,
                0f
            )
            val dropOrRecoilPitch = curWeaponRecoilPitch + curWeaponKnockDropDeg
            if (dropOrRecoilPitch != 0f) {
                Matrix.rotateM(localScratch, 0, dropOrRecoilPitch, 1f, 0f, 0f)
            }
            Matrix.multiplyMM(weaponMatrix, 0, forearmRightMatrix, 0, localScratch, 0)
        }

        // 7. Piernas (hijas de root para que no roten con el torso; articulan muslo + pantorrilla en crouch)
        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, -PlayerRig.HIP_X, waistY, 0f)
        if (curLegLeftYaw != 0f) {
            Matrix.rotateM(localScratch, 0, curLegLeftYaw, 0f, 1f, 0f)
        }
        Matrix.rotateM(localScratch, 0, curLegLeftPitch, 1f, 0f, 0f)
        if (curLegLeftRoll != 0f) {
            Matrix.rotateM(localScratch, 0, curLegLeftRoll, 0f, 0f, 1f)
        }
        Matrix.multiplyMM(thighLeftMatrix, 0, rootMatrix, 0, localScratch, 0)

        if (curKneeLeftDeg < -0.5f || curKneeLeftDeg > 0.5f) {
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.KNEE_Y_OFFSET, 0f)
            Matrix.rotateM(localScratch, 0, curKneeLeftDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(shinLeftMatrix, 0, thighLeftMatrix, 0, localScratch, 0)

            val kneeFactorL = (-curKneeLeftDeg / 92f).coerceIn(0f, 1f)
            val hbYL = waistY + (PlayerRig.WAIST_Y - waistY) * kneeFactorL * 0.82f
            val hbPitchL = curLegLeftPitch + curKneeLeftDeg * 0.50f
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, -PlayerRig.HIP_X, hbYL, 0f)
            if (curLegLeftYaw != 0f) {
                Matrix.rotateM(localScratch, 0, curLegLeftYaw, 0f, 1f, 0f)
            }
            Matrix.rotateM(localScratch, 0, hbPitchL, 1f, 0f, 0f)
            if (curLegLeftRoll != 0f) {
                Matrix.rotateM(localScratch, 0, curLegLeftRoll, 0f, 0f, 1f)
            }
            Matrix.multiplyMM(legLeftMatrix, 0, rootMatrix, 0, localScratch, 0)
        } else {
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.KNEE_Y_OFFSET, 0f)
            Matrix.multiplyMM(shinLeftMatrix, 0, thighLeftMatrix, 0, localScratch, 0)
            System.arraycopy(thighLeftMatrix, 0, legLeftMatrix, 0, 16)
        }

        Matrix.setIdentityM(localScratch, 0)
        Matrix.translateM(localScratch, 0, PlayerRig.HIP_X, waistY, 0f)
        if (curLegRightYaw != 0f) {
            Matrix.rotateM(localScratch, 0, curLegRightYaw, 0f, 1f, 0f)
        }
        Matrix.rotateM(localScratch, 0, curLegRightPitch, 1f, 0f, 0f)
        if (curLegRightRoll != 0f) {
            Matrix.rotateM(localScratch, 0, curLegRightRoll, 0f, 0f, 1f)
        }
        Matrix.multiplyMM(thighRightMatrix, 0, rootMatrix, 0, localScratch, 0)

        if (curKneeRightDeg < -0.5f || curKneeRightDeg > 0.5f) {
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.KNEE_Y_OFFSET, 0f)
            Matrix.rotateM(localScratch, 0, curKneeRightDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(shinRightMatrix, 0, thighRightMatrix, 0, localScratch, 0)

            val kneeFactorR = (-curKneeRightDeg / 92f).coerceIn(0f, 1f)
            val hbYR = waistY + (PlayerRig.WAIST_Y - waistY) * kneeFactorR * 0.82f
            val hbPitchR = curLegRightPitch + curKneeRightDeg * 0.50f
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, PlayerRig.HIP_X, hbYR, 0f)
            if (curLegRightYaw != 0f) {
                Matrix.rotateM(localScratch, 0, curLegRightYaw, 0f, 1f, 0f)
            }
            Matrix.rotateM(localScratch, 0, hbPitchR, 1f, 0f, 0f)
            if (curLegRightRoll != 0f) {
                Matrix.rotateM(localScratch, 0, curLegRightRoll, 0f, 0f, 1f)
            }
            Matrix.multiplyMM(legRightMatrix, 0, rootMatrix, 0, localScratch, 0)
        } else {
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.KNEE_Y_OFFSET, 0f)
            Matrix.multiplyMM(shinRightMatrix, 0, thighRightMatrix, 0, localScratch, 0)
            System.arraycopy(thighRightMatrix, 0, legRightMatrix, 0, 16)
        }

        // Actualiza in-place las 10 sub-cajas OBB y su AABB contenedor (broad-phase)
        PlayerHitboxRig.updateEntityHitboxes(hitboxes, this, armModel)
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
            isShooting && posture == PlayerState.POSTURE_SLIDE -> AnimState.SHOOT
            posture == PlayerState.POSTURE_SLIDE -> AnimState.SLIDE
            !grounded && verticalVelocity > 0.35f -> AnimState.JUMP
            !grounded && verticalVelocity < -0.35f -> AnimState.FALL
            isShooting -> AnimState.SHOOT
            posture == PlayerState.POSTURE_CROUCH || crouching -> AnimState.CROUCH
            horizontalSpeed > RUN_THRESHOLD -> AnimState.RUN
            horizontalSpeed > WALK_THRESHOLD -> AnimState.WALK
            else -> AnimState.IDLE
        }
    }

    /**
     * Solver analítico de 2 huesos (hombro -> codo -> muñeca) en espacio torso sin asignaciones.
     * Escribe directamente `outArmMatrix` y `outForearmMatrix` (mismas matrices usadas por PlayerRigRenderer
     * y PlayerHitboxRig) y retorna el ángulo de flexión del codo en grados.
     */
    private fun solveAndWriteArmIkTorso(
        shoulderX: Float,
        shoulderY: Float,
        targetX: Float,
        targetY: Float,
        targetZ: Float,
        poleX: Float,
        poleY: Float,
        poleZ: Float,
        outArmMatrix: FloatArray,
        outForearmMatrix: FloatArray
    ): Float {
        val dx = targetX - shoulderX
        val dy = targetY - shoulderY
        val dz = targetZ
        val rawDist = sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
        if (rawDist.isNaN() || rawDist.isInfinite() || rawDist < 1e-5f) {
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, shoulderX, shoulderY, 0f)
            Matrix.multiplyMM(outArmMatrix, 0, torsoMatrix, 0, localScratch, 0)
            Matrix.setIdentityM(localScratch, 0)
            Matrix.translateM(localScratch, 0, 0f, PlayerRig.ELBOW_Y_OFFSET, 0f)
            Matrix.multiplyMM(outForearmMatrix, 0, outArmMatrix, 0, localScratch, 0)
            return 1f
        }

        val l1 = UPPER_ARM_LEN
        val l2 = FOREARM_GRIP_LEN
        val minReach = (l2 - l1) + 0.02f
        val maxReach = (l1 + l2) - 0.010f
        val clamped = rawDist.coerceIn(minReach, maxReach)

        val invDist = 1f / rawDist
        val fwdX = dx * invDist
        val fwdY = dy * invDist
        val fwdZ = dz * invDist

        val cosA = ((l1 * l1 + clamped * clamped - l2 * l2) / (2f * l1 * clamped)).coerceIn(-1f, 1f)
        val sinA = sqrt((1f - cosA * cosA).coerceAtLeast(0f).toDouble()).toFloat()

        // Proyección del pole vector perpendicular a la línea hombro -> muñeca
        val poleDot = poleX * fwdX + poleY * fwdY + poleZ * fwdZ
        var bx = poleX - fwdX * poleDot
        var by = poleY - fwdY * poleDot
        var bz = poleZ - fwdZ * poleDot
        val bLen = sqrt((bx * bx + by * by + bz * bz).toDouble()).toFloat()
        if (bLen > 1e-5f) {
            val invB = 1f / bLen
            bx *= invB; by *= invB; bz *= invB
        } else {
            bx = if (shoulderX >= 0f) 1f else -1f
            by = 0f
            bz = 0f
        }

        // Dirección unitaria del brazo superior (hombro -> codo)
        var ux = fwdX * cosA + bx * sinA
        var uy = fwdY * cosA + by * sinA
        var uz = fwdZ * cosA + bz * sinA
        val uLen = sqrt((ux * ux + uy * uy + uz * uz).toDouble()).toFloat()
        if (uLen > 1e-5f) {
            val invU = 1f / uLen
            ux *= invU; uy *= invU; uz *= invU
        } else {
            ux = 0f; uy = -1f; uz = 0f
        }

        // Dirección unitaria del antebrazo (codo -> muñeca)
        var fx = fwdX * clamped - ux * l1
        var fy = fwdY * clamped - uy * l1
        var fz = fwdZ * clamped - uz * l1
        val fLen = sqrt((fx * fx + fy * fy + fz * fz).toDouble()).toFloat()
        if (fLen > 1e-5f) {
            val invF = 1f / fLen
            fx *= invF; fy *= invF; fz *= invF
        } else {
            fx = ux; fy = uy; fz = uz
        }

        val cosE = (ux * fx + uy * fy + uz * fz).coerceIn(-1f, 1f)
        val elbowDeg = (acos(cosE.toDouble()).toFloat() * RAD_TO_DEG).coerceIn(1.0f, 135.0f)

        // Base ortonormal en espacio torso: -Y apunta hacia el codo; +Rx(elbowDeg) flexiona -Y hacia -Z
        val yx = -ux; val yy = -uy; val yz = -uz
        val fDotU = fx * ux + fy * uy + fz * uz
        var px = fx - ux * fDotU
        var py = fy - uy * fDotU
        var pz = fz - uz * fDotU
        val pLen = sqrt((px * px + py * py + pz * pz).toDouble()).toFloat()
        var zx: Float
        var zy: Float
        var zz: Float
        if (pLen > 1e-4f) {
            val invP = -1f / pLen
            zx = px * invP; zy = py * invP; zz = pz * invP
        } else {
            zx = -bx; zy = -by; zz = -bz
        }

        // X = normalize(Y x Z)
        var xx = yy * zz - yz * zy
        var xy = yz * zx - yx * zz
        var xz = yx * zy - yy * zx
        val xLen = sqrt((xx * xx + xy * xy + xz * xz).toDouble()).toFloat()
        if (xLen > 1e-5f) {
            val invX = 1f / xLen
            xx *= invX; xy *= invX; xz *= invX
        } else {
            xx = 1f; xy = 0f; xz = 0f
        }

        // Re-ortogonaliza Z = X x Y
        zx = xy * yz - xz * yy
        zy = xz * yx - xx * yz
        zz = xx * yy - xy * yx

        val m = localScratch
        m[0] = xx; m[1] = xy; m[2] = xz; m[3] = 0f
        m[4] = yx; m[5] = yy; m[6] = yz; m[7] = 0f
        m[8] = zx; m[9] = zy; m[10] = zz; m[11] = 0f
        m[12] = shoulderX; m[13] = shoulderY; m[14] = 0f; m[15] = 1f
        Matrix.multiplyMM(outArmMatrix, 0, torsoMatrix, 0, m, 0)

        Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, 0f, PlayerRig.ELBOW_Y_OFFSET, 0f)
        Matrix.rotateM(m, 0, elbowDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(outForearmMatrix, 0, outArmMatrix, 0, m, 0)
        return elbowDeg
    }

    private fun invertRigidMatrix(m: FloatArray, out: FloatArray) {
        out[0] = m[0]; out[1] = m[4]; out[2] = m[8]; out[3] = 0f
        out[4] = m[1]; out[5] = m[5]; out[6] = m[9]; out[7] = 0f
        out[8] = m[2]; out[9] = m[6]; out[10] = m[10]; out[11] = 0f
        val tx = m[12]
        val ty = m[13]
        val tz = m[14]
        out[12] = -(out[0] * tx + out[4] * ty + out[8] * tz)
        out[13] = -(out[1] * tx + out[5] * ty + out[9] * tz)
        out[14] = -(out[2] * tx + out[6] * ty + out[10] * tz)
        out[15] = 1f
    }

    private fun sanitizeFinite(v: Float, fallback: Float = 0f): Float {
        return if (v.isNaN() || v.isInfinite()) fallback else v
    }

    private fun lerp(a: Float, b: Float, t: Float): Float {
        val safeB = sanitizeFinite(b, 0f)
        val safeA = sanitizeFinite(a, safeB)
        val safeT = clamp01(t)
        return safeA + (safeB - safeA) * safeT
    }

    private fun clamp01(v: Float): Float {
        if (v.isNaN() || v.isInfinite()) return 0f
        return if (v < 0f) 0f else if (v > 1f) 1f else v
    }

    companion object {
        const val CROUCH_DROP_Y: Float = -0.30f
        const val CROUCH_KNEEL_DROP_Y: Float = -0.24f
        const val SLIDE_DROP_Y: Float = -0.40f
        const val KNOCKED_DROP_Y: Float = -0.42f
        const val KNOCKED_FALL_DURATION_SEC: Float = 0.25f
        const val FISTS_PUNCH_DURATION_SEC: Float = 0.32f
        const val FISTS_HIT_WINDOW_START: Float = 0.18f
        const val FISTS_HIT_WINDOW_END: Float = 0.48f

        const val STANCE_STANDARD: Int = 0
        const val STANCE_PISTOL: Int = 1
        const val STANCE_MARKSMAN: Int = 2
        const val STANCE_LMG: Int = 3
        const val STANCE_SHOTGUN: Int = 4

        fun resolveThirdPersonStance(meshId: String): Int {
            return when (meshId) {
                WeaponVisualRegistry.MESH_BERETTA,
                WeaponVisualRegistry.MESH_GLOCK19 -> STANCE_PISTOL
                WeaponVisualRegistry.MESH_KAR98K,
                WeaponVisualRegistry.MESH_M24,
                WeaponVisualRegistry.MESH_AWP -> STANCE_MARKSMAN
                WeaponVisualRegistry.MESH_CETME_AMELI -> STANCE_LMG
                WeaponVisualRegistry.MESH_M1887,
                WeaponVisualRegistry.MESH_BENELLI,
                WeaponVisualRegistry.MESH_AA12 -> STANCE_SHOTGUN
                else -> STANCE_STANDARD
            }
        }

        private const val WALK_THRESHOLD: Float = 0.25f
        private const val RUN_THRESHOLD: Float = 4.1f
        private const val CRAWL_THRESHOLD: Float = 0.08f
        private const val CRAWL_SPEED_REF: Float = 1.6f
        private const val CRAWL_BLEND_SPEED: Float = 8.5f
        private const val BLEND_SPEED: Float = 11.0f
        private const val SLIDE_BLEND_SPEED: Float = 20.0f
        private const val SLIDE_FALLBACK_DURATION_SEC: Float = 0.72f
        private const val ADS_BLEND_SPEED: Float = 14.0f
        private const val RELOAD_BLEND_SPEED: Float = 14.0f
        private const val FIRE_ALIGN_HOLD_SEC: Float = 0.22f
        private const val KNOCKED_BLEND_SPEED: Float = 18.0f
        private const val RECOIL_BLEND_SPEED: Float = 22.0f
        private const val PUNCH_BLEND_SPEED: Float = 32.0f
        private const val PI_F: Float = 3.1415927f
        private const val TWO_PI: Float = 6.2831855f
        private const val RAD_TO_DEG: Float = 57.29578f
        private const val DEG_TO_RAD: Float = 0.017453292f
        private const val UPPER_ARM_LEN: Float = 4.0f * PlayerRig.UNIT
        private const val FOREARM_GRIP_LEN: Float = 5.25f * PlayerRig.UNIT
        private const val HAND_GRIP_FROM_ELBOW_Y: Float = -5.25f * PlayerRig.UNIT
        private const val PUNCH_LUT_STEPS: Int = 32

        fun sampleSlideDropCurve(progress: Float): Float {
            val p = if (progress.isNaN() || progress.isInfinite()) 0f else if (progress < 0f) 0f else if (progress > 1f) 1f else progress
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
                    1f - 0.80f * (1f - inv * inv)
                }
            }
        }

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
