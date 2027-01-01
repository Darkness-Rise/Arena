package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * HUD táctil multitáctil inspirado en Blood Strike (#0B0B0A + #2D2B8C).
 *
 * - Controles independientes por `pointerId`: JOYSTICK, DISPARAR, ADS, SALTAR,
 *   AGACHAR/DESLIZAR, RECARGAR y CAMBIAR ARMA.
 * - Zona libre de cámara/apuntado con sensibilidades separadas (general, ADS, giroscopio).
 * - Cero asignaciones de memoria (`String`, `FloatArray`, `RectF` ni objetos) dentro de
 *   `onTouchEvent`, `onDraw` ni `onSensorChanged`.
 */
class HudOverlayView(context: Context) : View(context), SensorEventListener {

    val layout: TouchHudLayout = TouchHudLayout()

    private var viewWidth: Float = 1f
    private var viewHeight: Float = 1f

    // Joystick dinámico / flotante en la mitad izquierda
    private var stickBaseX: Float = 0f
    private var stickBaseY: Float = 0f
    private var stickKnobX: Float = 0f
    private var stickKnobY: Float = 0f
    private var stickRadius: Float = 80f
    private var knobRadius: Float = 32f

    // Tracking multitáctil independiente por pointerId
    private var movePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lookPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var firePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var fire2PointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var adsPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var jumpPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var crouchPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var reloadPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var swapPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var cameraPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var armorPointerId: Int = MotionEvent.INVALID_POINTER_ID

    private var lastLookX: Float = 0f
    private var lastLookY: Float = 0f
    private var lastFireLookX: Float = 0f
    private var lastFireLookY: Float = 0f
    private var lastFire2LookX: Float = 0f
    private var lastFire2LookY: Float = 0f
    private var lastAdsLookX: Float = 0f
    private var lastAdsLookY: Float = 0f
    private var fireLookStarted: Boolean = false
    private var fire2LookStarted: Boolean = false
    private var adsLookStarted: Boolean = false
    private var buttonLookSlopPx: Float = 5f

    // Estados visuales locales (hilo UI)
    private var fireHeld: Boolean = false
    private var fire2Held: Boolean = false
    private var adsHeld: Boolean = false
    private var jumpHeld: Boolean = false
    private var crouchHeld: Boolean = false
    private var reloadHeld: Boolean = false
    private var swapHeld: Boolean = false
    private var cameraHeld: Boolean = false
    private var armorHeld: Boolean = false
    private var armorActsAsRevive: Boolean = false

    @Volatile
    private var reviveHeld: Boolean = false

    // Estado thread-safe consumido por GameRenderer (solo primitivos)
    private val inputLock: Any = Any()
    private var moveX: Float = 0f
    private var moveY: Float = 0f
    private var pendingYawDelta: Float = 0f
    private var pendingPitchDelta: Float = 0f
    private var fireState: Boolean = false
    private var fire2State: Boolean = false
    private var fireTapQueued: Boolean = false
    private var adsState: Boolean = false
    private var adsToggleOn: Boolean = false
    private var adsTriggeredByMainFire: Boolean = false
    private var jumpQueued: Boolean = false
    private var crouchState: Boolean = false
    private var reloadQueued: Boolean = false
    private var swapQueued: Boolean = false
    private var cameraToggleQueued: Boolean = false
    private var armorToggleQueued: Boolean = false

    // Retroalimentación de combate/movimiento actualizada desde GL/Net thread (volátiles, sin alloc)
    @Volatile
    private var feedbackPosture: Int = PlayerState.POSTURE_STAND

    @Volatile
    private var feedbackReloading: Boolean = false

    @Volatile
    private var feedbackReloadStartMs: Long = 0L

    @Volatile
    private var feedbackReloadDurationMs: Long = 0L

    @Volatile
    private var feedbackReloadSlot: Int = -1

    @Volatile
    private var feedbackHitEventSeq: Int = 0

    @Volatile
    private var feedbackHitKind: HitKind = HitKind.NONE

    @Volatile
    private var feedbackHitExpireAtMs: Long = 0L

    // Seguimiento en hilo UI para reiniciar alpha exactamente al cambiar hitEventSeq
    private var lastSeenHitEventSeq: Int = 0
    private var activeHitStartMs: Long = 0L

    @Volatile
    private var feedbackSecondaryActive: Boolean = false

    @Volatile
    private var feedbackActiveSlot: Int = 0

    @Volatile
    private var feedbackSprintReady: Boolean = false

    @Volatile
    private var feedbackAdsActive: Boolean = false

    @Volatile
    private var feedbackIsMelee: Boolean = false

    @Volatile
    private var feedbackZoomSensScale: Float = 1.0f

    @Volatile
    private var feedbackThirdPerson: Boolean = false

    @Volatile
    private var feedbackPlating: Boolean = false

    @Volatile
    private var feedbackPlatingProgress: Float = 0f

    @Volatile
    private var feedbackArmor: Int = 0

    @Volatile
    private var feedbackHeavyBlocked: Boolean = false

    @Volatile
    private var feedbackCanRevive: Boolean = false

    @Volatile
    private var feedbackReviving: Boolean = false

    @Volatile
    private var feedbackReviveProgress: Float = 0f

    @Volatile
    private var feedbackBeingRevived: Boolean = false

    // Sensibilidades y giroscopio opcional
    @Volatile
    private var generalSensitivity: Float = 0.0048f

    @Volatile
    private var adsSensitivity: Float = 0.0028f

    @Volatile
    private var gyroEnabled: Boolean = false

    @Volatile
    private var gyroScale: Float = 0.65f

    @Volatile
    var gyroYawSign: Float = 1f

    @Volatile
    var gyroPitchSign: Float = 1f

    @Volatile
    private var displayRotation: Int = Surface.ROTATION_90

    @Volatile
    private var deadZone: Float = TouchHudLayout.DEFAULT_DEAD_ZONE

    // Preferencias expandidas de disparo, ADS, accesibilidad y sensibilidad por arma (cero allocs)
    @Volatile
    private var mainFireMode: Int = SettingsPrefs.DEFAULT_MAIN_FIRE_MODE

    @Volatile
    private var adsMode: Int = SettingsPrefs.DEFAULT_ADS_MODE

    @Volatile
    private var joystickCurve: Int = SettingsPrefs.DEFAULT_JOYSTICK_CURVE

    @Volatile
    private var sensMultSmgCarbine: Float = 1.0f

    @Volatile
    private var sensMultPistol: Float = 1.0f

    @Volatile
    private var sensMultDmrSniper: Float = 1.0f

    @Volatile
    private var sensMultMelee: Float = 1.0f

    @Volatile
    private var activeSensCategory: Int = SettingsPrefs.SENS_CAT_SMG_CARBINE

    @Volatile
    private var showPlateCounter: Boolean = SettingsPrefs.DEFAULT_SHOW_PLATE_COUNTER

    @Volatile
    private var showHeadshotHitmarker: Boolean = SettingsPrefs.DEFAULT_SHOW_HEADSHOT_HITMARKER

    @Volatile
    private var hudFontScaleFactor: Float = 1.0f

    @Volatile
    private var hapticFeedbackEnabled: Boolean = SettingsPrefs.DEFAULT_HAPTIC_FEEDBACK

    private val sensorManager: SensorManager? =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val windowManager: WindowManager? =
        context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val displayManager: DisplayManager? =
        context.applicationContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val gyroRawValues: FloatArray = FloatArray(3)
    private val gyroScreenValues: FloatArray = FloatArray(3)
    private var lastGyroTimestampNs: Long = 0L

    private val displayListener: DisplayManager.DisplayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            refreshDisplayRotation()
        }

        override fun onDisplayRemoved(displayId: Int) {
            refreshDisplayRotation()
        }

        override fun onDisplayChanged(displayId: Int) {
            refreshDisplayRotation()
        }
    }

    // Paints y geometría preasignados (cero allocations en onDraw)
    private val arcRect: RectF = RectF()
    private val stickBasePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(11, 11, 10)
        style = Paint.Style.FILL
    }
    private val stickRingPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(45, 43, 140)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val rimLightPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(198, 206, 232)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val stickKnobPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(240, 244, 255)
        style = Paint.Style.FILL
    }
    private val stickKnobAccentPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(45, 43, 140)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val fireIdlePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 18, 22)
        style = Paint.Style.FILL
    }
    private val fireActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(45, 43, 140)
        style = Paint.Style.FILL
    }
    private val fireRingPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(114, 112, 230)
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
    }
    private val auxIdlePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(11, 11, 10)
        style = Paint.Style.FILL
    }
    private val auxActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(45, 43, 140)
        style = Paint.Style.FILL
    }
    private val slideActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(86, 84, 212)
        style = Paint.Style.FILL
    }
    private val progressArcPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(168, 212, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val armorActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(22, 82, 138)
        style = Paint.Style.FILL
    }
    private val armorProgressPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(66, 168, 255)
        style = Paint.Style.STROKE
        strokeWidth = 4.2f
    }
    private val reviveActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1E7E60.toInt()
        style = Paint.Style.FILL
    }
    private val reviveProgressPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4FFFB0.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val reviveCrosshairTrackPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55081210.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3.2f
    }
    private val reviveCrosshairArcPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4FFFB0.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val fireTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 22f
        isFakeBoldText = true
    }
    private val auxTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(236, 240, 250)
        textAlign = Paint.Align.CENTER
        textSize = 17f
        isFakeBoldText = true
    }
    private val subTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(168, 178, 218)
        textAlign = Paint.Align.CENTER
        textSize = 12f
    }
    private val crosshairPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 240, 248, 255)
        strokeWidth = 2.6f
    }
    private val hitMarkerPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 255, 86, 86)
        strokeWidth = 2.8f
    }
    private val headshotMarkerPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 255, 32, 68)
        strokeWidth = 3.6f
    }
    private val shieldMarkerPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 86, 198, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3.0f
    }
    private val iconPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 228, 248)
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }

    // Efectos 1P de daño (viñetas por tipo + arcos direccionales, cero asignaciones en onDraw)
    private val damageHudLock: Any = Any()
    private var dmgBulletVignette: Float = 0f
    private var dmgMeleeVignette: Float = 0f
    private var dmgBurnVignette: Float = 0f
    private var dmgExplosiveVignette: Float = 0f
    private var dmgFallVignette: Float = 0f
    private var dmgArcCount: Int = 0
    private val dmgArcAnglesRad: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val dmgArcAlphas: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val dmgArcTypes: IntArray = IntArray(DamageFxState.MAX_DIR_ARCS)
    private val drawArcAnglesRad: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val drawArcAlphas: FloatArray = FloatArray(DamageFxState.MAX_DIR_ARCS)
    private val drawArcTypes: IntArray = IntArray(DamageFxState.MAX_DIR_ARCS)
    private var hadActiveDamageHud: Boolean = false

    private val vignettePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val dirArcRect: RectF = RectF()
    private val dirArcPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 6f
    }
    private val dirArcGlowPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 12f
    }
    private var vignetteRedShader: RadialGradient? = null
    private var vignetteAmberShader: RadialGradient? = null
    private var vignetteExplosiveShader: RadialGradient? = null
    private var vignetteFallShader: RadialGradient? = null

    // Pantalla negra de muerte y bloqueo/órbita en modo espectador (cero asignaciones)
    @Volatile
    private var hudBlackAlpha: Float = 0f

    @Volatile
    private var hudDeadOrSpectating: Boolean = false

    @Volatile
    private var hudSpectatorFreeCam: Boolean = false

    private val blackOverlayPaint: Paint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private val resetCombatOnDeathRunnable: Runnable = Runnable {
        if (hudDeadOrSpectating) {
            resetCombatPointers()
        }
    }

    init {
        isFocusable = false
        isClickable = true
        reloadConfig(context)
    }

    fun reloadConfig(context: Context) {
        HudPrefs.loadInto(context, layout)
        deadZone = SettingsPrefs.getJoystickDeadZone(context)
        layout.joystickDeadZone = deadZone
        generalSensitivity = SettingsPrefs.getGeneralSensitivityRadians(context)
        adsSensitivity = SettingsPrefs.getAdsSensitivityRadians(context)
        mainFireMode = SettingsPrefs.getMainFireMode(context)
        val newAdsMode = SettingsPrefs.getAdsMode(context)
        if (newAdsMode != adsMode) {
            adsMode = newAdsMode
            synchronized(inputLock) {
                if (adsMode == SettingsPrefs.ADS_MODE_HOLD) {
                    adsToggleOn = false
                } else {
                    adsState = false
                }
            }
        }
        joystickCurve = SettingsPrefs.getJoystickCurve(context)
        sensMultSmgCarbine = SettingsPrefs.getSensMultSmgCarbinePct(context) * 0.01f
        sensMultPistol = SettingsPrefs.getSensMultPistolPct(context) * 0.01f
        sensMultDmrSniper = SettingsPrefs.getSensMultDmrSniperPct(context) * 0.01f
        sensMultMelee = SettingsPrefs.getSensMultMeleePct(context) * 0.01f
        showPlateCounter = SettingsPrefs.isPlateCounterShown(context)
        showHeadshotHitmarker = SettingsPrefs.isHeadshotHitmarkerShown(context)
        hudFontScaleFactor = SettingsPrefs.hudFontScaleFactor(SettingsPrefs.getHudFontScale(context))
        hapticFeedbackEnabled = SettingsPrefs.isHapticFeedbackEnabled(context)
        applyColorblindHitmarkerPalette(SettingsPrefs.getColorblindMode(context))
        gyroEnabled = SettingsPrefs.isGyroEnabled(context)
        layout.gyroEnabled = gyroEnabled
        gyroScale = SettingsPrefs.getGyroSensitivityScale(context)
        gyroYawSign = SettingsPrefs.getGyroYawSign(context)
        gyroPitchSign = SettingsPrefs.getGyroPitchSign(context)
        refreshDisplayRotation()
        if (viewWidth > 1f && viewHeight > 1f) {
            layout.resolvePixels(viewWidth, viewHeight)
            syncJoystickRestGeometry()
        }
        invalidate()
    }

    fun setActiveWeaponSensitivityCategory(categoryCode: Int) {
        activeSensCategory = categoryCode.coerceIn(
            SettingsPrefs.SENS_CAT_SMG_CARBINE,
            SettingsPrefs.SENS_CAT_MELEE
        )
    }

    private fun applyColorblindHitmarkerPalette(mode: Int) {
        when (mode) {
            SettingsPrefs.COLORBLIND_PROTANOPIA -> {
                hitMarkerPaint.color = 0xFFFFC107.toInt()
                headshotMarkerPaint.color = 0xFF00E5FF.toInt()
                shieldMarkerPaint.color = 0xFFFFFFFF.toInt()
            }
            SettingsPrefs.COLORBLIND_DEUTERANOPIA -> {
                hitMarkerPaint.color = 0xFFFFB300.toInt()
                headshotMarkerPaint.color = 0xFF40C4FF.toInt()
                shieldMarkerPaint.color = 0xFFE8F4FF.toInt()
            }
            SettingsPrefs.COLORBLIND_TRITANOPIA -> {
                hitMarkerPaint.color = 0xFFFF5252.toInt()
                headshotMarkerPaint.color = 0xFFFFD740.toInt()
                shieldMarkerPaint.color = 0xFF80FFE8.toInt()
            }
            else -> {
                hitMarkerPaint.color = Color.argb(255, 255, 86, 86)
                headshotMarkerPaint.color = Color.argb(255, 255, 32, 68)
                shieldMarkerPaint.color = Color.argb(255, 86, 198, 255)
            }
        }
    }

    private fun activeWeaponSensMult(): Float = when (activeSensCategory) {
        SettingsPrefs.SENS_CAT_PISTOL -> sensMultPistol
        SettingsPrefs.SENS_CAT_DMR_SNIPER -> sensMultDmrSniper
        SettingsPrefs.SENS_CAT_MELEE -> sensMultMelee
        else -> sensMultSmgCarbine
    }

    private fun maybeTriggerSoftHaptic() {
        if (hapticFeedbackEnabled) {
            performHapticFeedback(
                HapticFeedbackConstants.KEYBOARD_TAP,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }
    }

    fun setGyroInvertFlags(invertYaw: Boolean, invertPitch: Boolean) {
        gyroYawSign = if (invertYaw) -1f else 1f
        gyroPitchSign = if (invertPitch) -1f else 1f
    }

    fun setLookSensitivity(sensitivity: Float) {
        generalSensitivity = sensitivity.coerceIn(0.0012f, 0.012f)
    }

    fun setAdsSensitivity(sensitivity: Float) {
        adsSensitivity = sensitivity.coerceIn(0.0005f, 0.0095f)
    }

    fun onHostResume() {
        lastGyroTimestampNs = 0L
        refreshDisplayRotation()
        displayManager?.registerDisplayListener(displayListener, handler)
        if (gyroEnabled && gyroSensor != null && sensorManager != null) {
            sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun onHostPause() {
        sensorManager?.unregisterListener(this)
        displayManager?.unregisterDisplayListener(displayListener)
        lastGyroTimestampNs = 0L
        resetAllPointers()
    }

    private fun refreshDisplayRotation() {
        val rot = windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_90
        displayRotation = rot
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!gyroEnabled || event == null) return
        val vals = event.values
        if (vals == null || vals.size < 3) return
        val gx = vals[0]
        val gy = vals[1]
        val gz = vals[2]
        if (gx.isNaN() || gy.isNaN() || gz.isNaN() || gx.isInfinite() || gy.isInfinite() || gz.isInfinite()) {
            return
        }

        val ts = event.timestamp
        if (lastGyroTimestampNs == 0L) {
            lastGyroTimestampNs = ts
            return
        }
        val dt = (ts - lastGyroTimestampNs) * 1.0e-9f
        lastGyroTimestampNs = ts
        if (dt <= 0f || dt > 0.1f) return

        // Reutiliza arreglos preasignados y remapea ejes del sensor según la rotación real de pantalla
        gyroRawValues[0] = gx
        gyroRawValues[1] = gy
        gyroRawValues[2] = gz
        when (displayRotation) {
            Surface.ROTATION_0 -> {
                gyroScreenValues[0] = gyroRawValues[0]
                gyroScreenValues[1] = gyroRawValues[1]
            }
            Surface.ROTATION_90 -> {
                gyroScreenValues[0] = -gyroRawValues[1]
                gyroScreenValues[1] = gyroRawValues[0]
            }
            Surface.ROTATION_180 -> {
                gyroScreenValues[0] = -gyroRawValues[0]
                gyroScreenValues[1] = -gyroRawValues[1]
            }
            Surface.ROTATION_270 -> {
                gyroScreenValues[0] = gyroRawValues[1]
                gyroScreenValues[1] = -gyroRawValues[0]
            }
            else -> {
                gyroScreenValues[0] = -gyroRawValues[1]
                gyroScreenValues[1] = gyroRawValues[0]
            }
        }
        gyroScreenValues[2] = gyroRawValues[2]

        // En coordenadas de pantalla: rotar alrededor de Y (vertical) controla Yaw; rotar alrededor de X (horizontal) controla Pitch
        val yawSign = if (gyroYawSign < 0f) -1f else 1f
        val pitchSign = if (gyroPitchSign < 0f) -1f else 1f
        val rawYaw = -gyroScreenValues[1] * yawSign
        val rawPitch = gyroScreenValues[0] * pitchSign
        if (rawYaw > -0.025f && rawYaw < 0.025f && rawPitch > -0.025f && rawPitch < 0.025f) {
            return
        }
        val adsSensitivityActive = (adsState || adsToggleOn || adsTriggeredByMainFire) &&
            !feedbackPlating && !(feedbackThirdPerson && feedbackIsMelee)
        val catMult = activeWeaponSensMult()
        val gain = gyroScale * catMult * (if (adsSensitivityActive) 0.58f * feedbackZoomSensScale else 1.0f) * dt
        synchronized(inputLock) {
            pendingYawDelta += rawYaw * gain
            pendingPitchDelta += rawPitch * gain
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Sin uso
    }

    fun clearReloadFeedback() {
        feedbackReloading = false
        feedbackReloadStartMs = 0L
        feedbackReloadDurationMs = 0L
        feedbackReloadSlot = -1
        synchronized(inputLock) {
            reloadQueued = false
        }
        postInvalidate()
    }

    /**
     * Actualiza feedback visual de postura, recarga y hitmarker sin asignaciones.
     */
    fun updateHudFeedback(
        posture: Int,
        isReloading: Boolean,
        reloadStartMs: Long,
        reloadDurationMs: Long,
        reloadSlot: Int,
        hitEventSeq: Int,
        hitKind: HitKind,
        hitExpireAtMs: Long,
        secondaryActive: Boolean,
        sprinting: Boolean,
        activeSlot: Int = if (secondaryActive) 1 else 0,
        adsActive: Boolean = false,
        zoomSensScale: Float = 1.0f,
        thirdPersonView: Boolean = false,
        isMelee: Boolean = false,
        isPlating: Boolean = false,
        platingProgress: Float = 0f,
        armor: Int = 0,
        heavyWeaponBlocked: Boolean = false,
        canRevive: Boolean = false,
        isReviving: Boolean = false,
        reviveProgress: Float = 0f,
        isBeingRevived: Boolean = false
    ) {
        val prevReloading = feedbackReloading
        val prevHitSeq = feedbackHitEventSeq
        val prevAdsActive = feedbackAdsActive
        val prevThirdPerson = feedbackThirdPerson
        val prevMelee = feedbackIsMelee
        val prevPlating = feedbackPlating
        val prevArmor = feedbackArmor
        val prevHeavyBlocked = feedbackHeavyBlocked
        val prevCanRevive = feedbackCanRevive
        val prevReviving = feedbackReviving
        val prevReviveProgress = feedbackReviveProgress
        val prevBeingRevived = feedbackBeingRevived
        feedbackPosture = posture
        feedbackReloading = isReloading
        feedbackReloadStartMs = reloadStartMs
        feedbackReloadDurationMs = reloadDurationMs
        feedbackReloadSlot = reloadSlot
        feedbackHitEventSeq = hitEventSeq
        feedbackHitKind = hitKind
        feedbackHitExpireAtMs = hitExpireAtMs
        feedbackSecondaryActive = secondaryActive
        feedbackActiveSlot = activeSlot.coerceIn(0, 2)
        feedbackSprintReady = sprinting
        feedbackAdsActive = adsActive
        feedbackIsMelee = isMelee
        feedbackZoomSensScale = zoomSensScale.coerceIn(0.20f, 1.0f)
        feedbackThirdPerson = thirdPersonView
        feedbackPlating = isPlating
        feedbackPlatingProgress = platingProgress.coerceIn(0f, 1f)
        feedbackArmor = armor.coerceIn(0, PlayerState.MAX_ARMOR)
        feedbackHeavyBlocked = heavyWeaponBlocked
        feedbackCanRevive = canRevive
        feedbackReviving = isReviving
        feedbackReviveProgress = reviveProgress.coerceIn(0f, 1f)
        feedbackBeingRevived = isBeingRevived
        if (!canRevive && reviveHeld) {
            reviveHeld = false
        }
        val reviveChanged = canRevive != prevCanRevive ||
            isReviving != prevReviving ||
            isBeingRevived != prevBeingRevived ||
            abs(feedbackReviveProgress - prevReviveProgress) > 0.004f
        if (hitEventSeq != prevHitSeq || isReloading != prevReloading || adsActive != prevAdsActive ||
            thirdPersonView != prevThirdPerson || isMelee != prevMelee ||
            isPlating != prevPlating || armor != prevArmor || heavyWeaponBlocked != prevHeavyBlocked ||
            reviveChanged
        ) {
            postInvalidate()
        }
    }

    fun isReviveHeld(): Boolean {
        return reviveHeld && feedbackCanRevive && !hudDeadOrSpectating
    }

    /**
     * Actualiza viñetas perimetrales y arcos direccionales de daño desde el hilo GL sin asignaciones.
     */
    fun updateDamageHudState(
        bulletVignette: Float,
        meleeVignette: Float,
        burnVignette: Float,
        explosiveVignette: Float,
        fallVignette: Float,
        arcCount: Int,
        arcAnglesRad: FloatArray,
        arcAlphas: FloatArray,
        arcTypes: IntArray
    ) {
        val safeCount = arcCount.coerceIn(0, DamageFxState.MAX_DIR_ARCS)
        val hasActive = bulletVignette > 0.008f ||
            meleeVignette > 0.008f ||
            burnVignette > 0.008f ||
            explosiveVignette > 0.008f ||
            fallVignette > 0.008f ||
            safeCount > 0
        synchronized(damageHudLock) {
            dmgBulletVignette = bulletVignette.coerceIn(0f, 1f)
            dmgMeleeVignette = meleeVignette.coerceIn(0f, 1f)
            dmgBurnVignette = burnVignette.coerceIn(0f, 1f)
            dmgExplosiveVignette = explosiveVignette.coerceIn(0f, 1f)
            dmgFallVignette = fallVignette.coerceIn(0f, 1f)
            dmgArcCount = safeCount
            for (i in 0 until safeCount) {
                dmgArcAnglesRad[i] = arcAnglesRad[i]
                dmgArcAlphas[i] = arcAlphas[i]
                dmgArcTypes[i] = arcTypes[i]
            }
        }
        if (hasActive || hadActiveDamageHud) {
            hadActiveDamageHud = hasActive
            postInvalidate()
        }
    }

    /**
     * Sincroniza opacidad de pantalla negra al morir y bloqueo táctil en modo espectador sin allocs.
     */
    fun updateDeathSpectatorState(
        blackAlpha: Float,
        deadOrSpectating: Boolean,
        spectatorFreeCam: Boolean
    ) {
        val clampedAlpha = blackAlpha.coerceIn(0f, 1f)
        val prevAlpha = hudBlackAlpha
        val prevDead = hudDeadOrSpectating
        val prevFree = hudSpectatorFreeCam
        hudBlackAlpha = clampedAlpha
        hudDeadOrSpectating = deadOrSpectating
        hudSpectatorFreeCam = spectatorFreeCam
        if (deadOrSpectating && !prevDead) {
            synchronized(inputLock) {
                moveX = 0f
                moveY = 0f
                fireState = false
                fire2State = false
                fireTapQueued = false
                adsState = false
                adsToggleOn = false
                adsTriggeredByMainFire = false
                jumpQueued = false
                crouchState = false
                reloadQueued = false
                swapQueued = false
                cameraToggleQueued = false
                armorToggleQueued = false
            }
            post(resetCombatOnDeathRunnable)
        }
        if (clampedAlpha > 0.004f || prevAlpha > 0.004f ||
            deadOrSpectating != prevDead || spectatorFreeCam != prevFree
        ) {
            postInvalidate()
        }
    }

    private fun computeReloadProgress(nowElapsedMs: Long): Float {
        val active = feedbackReloading
        val startMs = feedbackReloadStartMs
        val durMs = feedbackReloadDurationMs
        val rSlot = feedbackReloadSlot
        if (!active || durMs <= 0L || rSlot != feedbackActiveSlot) return 0f
        return ((nowElapsedMs - startMs).toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Escribe `[moveX, moveY, yawDelta, pitchDelta]` en `outValues` y devuelve si se solicitó disparo.
     */
    fun consumeInputs(outValues: FloatArray): Boolean {
        val wantFire: Boolean
        synchronized(inputLock) {
            outValues[0] = moveX
            outValues[1] = moveY
            outValues[2] = pendingYawDelta
            outValues[3] = pendingPitchDelta
            pendingYawDelta = 0f
            pendingPitchDelta = 0f
            wantFire = fireState || fire2State || fireTapQueued
            fireTapQueued = false
        }
        return wantFire
    }

    /**
     * Bitmask sin asignaciones:
     * - bit 0 (`FLAG_JUMP`): pulso de salto
     * - bit 1 (`FLAG_CROUCH`): botón AGACHAR/DESLIZAR mantenido
     * - bit 2 (`FLAG_ADS`): botón APUNTAR (ADS) mantenido
     * - bit 3 (`FLAG_RELOAD`): pulso de recarga
     * - bit 4 (`FLAG_SWAP_WEAPON`): pulso de cambio de arma
     * - bit 5 (`FLAG_CAMERA_TOGGLE`): pulso de alternancia de cámara 1P / 3P
     */
    fun consumeActionFlags(): Int {
        var flags = 0
        synchronized(inputLock) {
            if (jumpQueued) {
                flags = flags or FLAG_JUMP
                jumpQueued = false
            }
            if (crouchState) {
                flags = flags or FLAG_CROUCH
            }
            if (adsState || adsToggleOn || adsTriggeredByMainFire) {
                flags = flags or FLAG_ADS
            }
            if (reloadQueued) {
                flags = flags or FLAG_RELOAD
                reloadQueued = false
            }
            if (swapQueued) {
                flags = flags or FLAG_SWAP_WEAPON
                swapQueued = false
            }
            if (cameraToggleQueued) {
                flags = flags or FLAG_CAMERA_TOGGLE
                cameraToggleQueued = false
            }
            if (armorToggleQueued) {
                flags = flags or FLAG_ARMOR_PLATE
                armorToggleQueued = false
            }
        }
        return flags
    }

    private fun syncJoystickRestGeometry() {
        stickRadius = layout.radius[TouchHudLayout.CTRL_JOYSTICK]
        knobRadius = stickRadius * 0.40f
        if (movePointerId == MotionEvent.INVALID_POINTER_ID) {
            stickBaseX = layout.cx[TouchHudLayout.CTRL_JOYSTICK]
            stickBaseY = layout.cy[TouchHudLayout.CTRL_JOYSTICK]
            stickKnobX = stickBaseX
            stickKnobY = stickBaseY
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewWidth = w.toFloat()
        viewHeight = h.toFloat()
        refreshDisplayRotation()
        layout.resolvePixels(viewWidth, viewHeight)
        syncJoystickRestGeometry()

        val ref = min(viewWidth, viewHeight)
        stickRingPaint.strokeWidth = ref * 0.0055f
        fireRingPaint.strokeWidth = ref * 0.0068f
        rimLightPaint.strokeWidth = ref * 0.0028f
        stickKnobAccentPaint.strokeWidth = ref * 0.0045f
        progressArcPaint.strokeWidth = ref * 0.0075f
        armorProgressPaint.strokeWidth = ref * 0.0080f
        reviveProgressPaint.strokeWidth = ref * 0.0080f
        val crossRevStroke = (ref * 0.0046f).coerceIn(2f, 4.5f)
        reviveCrosshairTrackPaint.strokeWidth = crossRevStroke
        reviveCrosshairArcPaint.strokeWidth = crossRevStroke
        crosshairPaint.strokeWidth = ref * 0.0045f
        hitMarkerPaint.strokeWidth = ref * 0.0050f
        headshotMarkerPaint.strokeWidth = ref * 0.0066f
        shieldMarkerPaint.strokeWidth = ref * 0.0052f
        iconPaint.strokeWidth = ref * 0.0042f
        dirArcPaint.strokeWidth = (ref * 0.011f).coerceIn(3f, 9f)
        dirArcGlowPaint.strokeWidth = (ref * 0.022f).coerceIn(6f, 17f)
        buttonLookSlopPx = (ref * 0.006f).coerceIn(3f, 8f)

        if (viewWidth > 1f && viewHeight > 1f) {
            val cx = viewWidth * 0.5f
            val cy = viewHeight * 0.5f
            val gradR = (if (viewWidth > viewHeight) viewWidth else viewHeight) * 0.62f
            val stops = floatArrayOf(0.0f, 0.52f, 0.78f, 1.0f)
            vignetteRedShader = RadialGradient(
                cx, cy, gradR,
                intArrayOf(0x00000000, 0x00B81214, 0x72DA181C, 0xD8EC141A.toInt()),
                stops, Shader.TileMode.CLAMP
            )
            vignetteAmberShader = RadialGradient(
                cx, cy, gradR,
                intArrayOf(0x00000000, 0x00FF6E00, 0x70FF5C00, 0xD8FF3A00.toInt()),
                stops, Shader.TileMode.CLAMP
            )
            vignetteExplosiveShader = RadialGradient(
                cx, cy, gradR,
                intArrayOf(0x00000000, 0x26FFBE58, 0x86FF7818.toInt(), 0xE2FFE4B2.toInt()),
                stops, Shader.TileMode.CLAMP
            )
            vignetteFallShader = RadialGradient(
                cx, cy, gradR,
                intArrayOf(0x00000000, 0x008A2018, 0x5E8E2A1A, 0xC29C221A.toInt()),
                stops, Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val nowElapsedMs = SystemClock.elapsedRealtime()
        val reloadProgress = computeReloadProgress(nowElapsedMs)
        val ref = min(viewWidth, viewHeight)

        val bVig: Float
        val mVig: Float
        val burnVig: Float
        val expVig: Float
        val fallVig: Float
        val arcCount: Int
        synchronized(damageHudLock) {
            bVig = dmgBulletVignette
            mVig = dmgMeleeVignette
            burnVig = dmgBurnVignette
            expVig = dmgExplosiveVignette
            fallVig = dmgFallVignette
            arcCount = dmgArcCount
            for (i in 0 until arcCount) {
                drawArcAnglesRad[i] = dmgArcAnglesRad[i]
                drawArcAlphas[i] = dmgArcAlphas[i]
                drawArcTypes[i] = dmgArcTypes[i]
            }
        }

        val deadOrSpectating = hudDeadOrSpectating
        val blackAlpha = hudBlackAlpha

        if (!deadOrSpectating) {
            drawDamageVignettes(canvas, bVig, mVig, burnVig, expVig, fallVig)
            drawJoystick(canvas)
            drawFireButton(canvas, ref)
            drawSecondaryFireButton(canvas, ref)
            drawAdsButton(canvas, ref)
            drawJumpButton(canvas, ref)
            drawCrouchSlideButton(canvas, ref)
            drawReloadButton(canvas, ref, reloadProgress)
            drawSwapWeaponButton(canvas, ref)
            drawCameraToggleButton(canvas, ref)
            drawArmorPlateButton(canvas, ref)
            drawDirectionalDamageArcs(canvas, ref, arcCount)
            drawCrosshair(canvas, ref, reloadProgress, nowElapsedMs)
        }

        if (blackAlpha > 0.004f) {
            blackOverlayPaint.alpha = (blackAlpha * 255f + 0.5f).toInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, viewWidth, viewHeight, blackOverlayPaint)
        }

        val activeReloadArc = !deadOrSpectating && feedbackReloading && feedbackReloadDurationMs > 0L && feedbackReloadSlot == feedbackActiveSlot
        val activeHitMarker = !deadOrSpectating && feedbackHitKind != HitKind.NONE && nowElapsedMs < feedbackHitExpireAtMs
        val activeDamageFx = !deadOrSpectating && (bVig > 0.008f || mVig > 0.008f || burnVig > 0.008f ||
            expVig > 0.008f || fallVig > 0.008f || arcCount > 0)
        val activeRevive = !deadOrSpectating && (feedbackReviving || feedbackBeingRevived || feedbackReviveProgress > 0.001f)
        if (activeReloadArc || activeHitMarker || (!deadOrSpectating && feedbackPlating) || activeRevive || activeDamageFx || blackAlpha > 0.004f) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawDamageVignettes(
        canvas: Canvas,
        bulletVig: Float,
        meleeVig: Float,
        burnVig: Float,
        explosiveVig: Float,
        fallVig: Float
    ) {
        val redStrength = if (meleeVig > bulletVig) meleeVig else bulletVig
        if (redStrength > 0.008f) {
            val shader = vignetteRedShader
            if (shader != null) {
                vignettePaint.shader = shader
                vignettePaint.alpha = (redStrength * 225f).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, viewWidth, viewHeight, vignettePaint)
            }
        }
        if (burnVig > 0.008f) {
            val shader = vignetteAmberShader
            if (shader != null) {
                vignettePaint.shader = shader
                vignettePaint.alpha = (burnVig * 210f).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, viewWidth, viewHeight, vignettePaint)
            }
        }
        if (fallVig > 0.008f) {
            val shader = vignetteFallShader
            if (shader != null) {
                vignettePaint.shader = shader
                vignettePaint.alpha = (fallVig * 195f).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, viewWidth, viewHeight, vignettePaint)
            }
        }
        if (explosiveVig > 0.008f) {
            val shader = vignetteExplosiveShader
            if (shader != null) {
                vignettePaint.shader = shader
                vignettePaint.alpha = (explosiveVig * 240f).toInt().coerceIn(0, 255)
                canvas.drawRect(0f, 0f, viewWidth, viewHeight, vignettePaint)
            }
        }
    }

    private fun drawDirectionalDamageArcs(canvas: Canvas, ref: Float, arcCount: Int) {
        if (arcCount <= 0) return
        val cx = viewWidth * 0.5f
        val cy = viewHeight * 0.5f
        val arcR = ref * 0.165f
        dirArcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)

        for (i in 0 until arcCount) {
            val alphaNorm = drawArcAlphas[i].coerceIn(0f, 1f)
            if (alphaNorm <= 0.01f) continue
            val angleDeg = drawArcAnglesRad[i] * RAD_TO_DEG
            val r: Int
            val g: Int
            val b: Int
            when (drawArcTypes[i]) {
                DamageType.BURN.code -> {
                    r = 255; g = 136; b = 26
                }
                DamageType.EXPLOSIVE.code -> {
                    r = 255; g = 184; b = 60
                }
                DamageType.MELEE.code -> {
                    r = 255; g = 38; b = 62
                }
                else -> {
                    r = 255; g = 56; b = 52
                }
            }
            dirArcGlowPaint.setARGB((alphaNorm * 95f).toInt().coerceIn(0, 255), r, g, b)
            dirArcPaint.setARGB((alphaNorm * 235f).toInt().coerceIn(0, 255), r, g, b)

            canvas.save()
            canvas.rotate(angleDeg, cx, cy)
            canvas.drawArc(dirArcRect, -114f, 48f, false, dirArcGlowPaint)
            canvas.drawArc(dirArcRect, -112f, 44f, false, dirArcPaint)
            canvas.restore()
        }
    }

    private fun drawJoystick(canvas: Canvas) {
        if (!layout.enabled[TouchHudLayout.CTRL_JOYSTICK]) return
        val alphaInt = toAlphaInt(layout.alpha[TouchHudLayout.CTRL_JOYSTICK])
        stickBasePaint.alpha = (alphaInt * 0.56f).toInt()
        stickRingPaint.alpha = alphaInt
        rimLightPaint.alpha = (alphaInt * 0.45f).toInt()
        stickKnobPaint.alpha = alphaInt
        stickKnobAccentPaint.alpha = alphaInt

        canvas.drawCircle(stickBaseX, stickBaseY, stickRadius, stickBasePaint)
        canvas.drawCircle(stickBaseX, stickBaseY, stickRadius, stickRingPaint)
        canvas.drawCircle(stickBaseX, stickBaseY, stickRadius * 0.88f, rimLightPaint)

        // Indicador sutil de umbral de sprint automático en el borde superior del joystick
        if (feedbackSprintReady) {
            canvas.drawCircle(stickBaseX, stickBaseY - stickRadius * 0.72f, knobRadius * 0.16f, stickKnobPaint)
        }

        canvas.drawCircle(stickKnobX, stickKnobY, knobRadius, stickKnobPaint)
        canvas.drawCircle(stickKnobX, stickKnobY, knobRadius * 0.72f, stickKnobAccentPaint)
    }

    private fun drawFireButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_FIRE
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (fireHeld && !feedbackHeavyBlocked) fireActivePaint else fireIdlePaint
        val heavyDim = if (feedbackHeavyBlocked) 0.42f else 1.0f
        fill.alpha = (a * (if (fireHeld && !feedbackHeavyBlocked) 0.92f else 0.74f) * heavyDim).toInt()
        fireRingPaint.alpha = (a * heavyDim).toInt()
        rimLightPaint.alpha = (a * 0.55f * heavyDim).toInt()
        fireTextPaint.alpha = (a * heavyDim).toInt()
        fireTextPaint.textSize = r * 0.27f * hudFontScaleFactor

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, fireRingPaint)
        canvas.drawCircle(x, y, r * 0.86f, rimLightPaint)

        val offsetY = (fireTextPaint.descent() + fireTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_FIRE, x, y - offsetY, fireTextPaint)
        // Marca táctica sutil estilo retícula superior
        val mark = r * 0.18f
        canvas.drawLine(x - mark, y - r * 0.42f, x + mark, y - r * 0.42f, rimLightPaint)
        if (ref < 0f) return
    }

    private fun drawSecondaryFireButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_FIRE_SECONDARY
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (fire2Held && !feedbackHeavyBlocked) fireActivePaint else fireIdlePaint
        val heavyDim = if (feedbackHeavyBlocked) 0.42f else 1.0f
        fill.alpha = (a * (if (fire2Held && !feedbackHeavyBlocked) 0.92f else 0.72f) * heavyDim).toInt()
        fireRingPaint.alpha = (a * heavyDim).toInt()
        rimLightPaint.alpha = (a * 0.50f * heavyDim).toInt()
        fireTextPaint.alpha = (a * heavyDim).toInt()
        fireTextPaint.textSize = r * 0.30f * hudFontScaleFactor

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, fireRingPaint)
        canvas.drawCircle(x, y, r * 0.85f, rimLightPaint)

        val offsetY = (fireTextPaint.descent() + fireTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_FIRE_SECONDARY, x, y - offsetY, fireTextPaint)
        // Marca táctica sutil coherente con el botón principal
        val mark = r * 0.19f
        canvas.drawLine(x - mark, y - r * 0.42f, x + mark, y - r * 0.42f, rimLightPaint)
        if (ref < 0f) return
    }

    private fun drawAdsButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_ADS
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val adsVisualActive = !feedbackPlating &&
            (((adsHeld || adsToggleOn || adsTriggeredByMainFire) && !(feedbackThirdPerson && feedbackIsMelee)) || feedbackAdsActive)
        val adsDim = if (feedbackPlating) 0.46f else 1.0f
        val fill = if (adsVisualActive) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (adsVisualActive) 0.90f else 0.68f) * adsDim).toInt()
        stickRingPaint.alpha = (a * adsDim).toInt()
        iconPaint.alpha = (a * adsDim).toInt()
        auxTextPaint.alpha = (a * adsDim).toInt()
        auxTextPaint.textSize = r * 0.34f * hudFontScaleFactor

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        // Icono de mira ADS minimalista
        val m = r * 0.34f
        canvas.drawCircle(x, y - r * 0.16f, m * 0.48f, iconPaint)
        canvas.drawLine(x - m * 0.82f, y - r * 0.16f, x - m * 0.32f, y - r * 0.16f, iconPaint)
        canvas.drawLine(x + m * 0.32f, y - r * 0.16f, x + m * 0.82f, y - r * 0.16f, iconPaint)

        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_ADS, x, y + r * 0.32f - offsetY, auxTextPaint)
        if (ref < 0f) return
    }

    private fun drawJumpButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_JUMP
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (jumpHeld) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (jumpHeld) 0.90f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        iconPaint.alpha = a
        auxTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.30f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        // Flecha hacia arriba
        val ah = r * 0.24f
        val ay = y - r * 0.20f
        canvas.drawLine(x - ah, ay + ah * 0.5f, x, ay - ah * 0.6f, iconPaint)
        canvas.drawLine(x + ah, ay + ah * 0.5f, x, ay - ah * 0.6f, iconPaint)

        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_JUMP, x, y + r * 0.28f - offsetY, auxTextPaint)
        if (ref < 0f) return
    }

    private fun drawCrouchSlideButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_CROUCH
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val isSliding = feedbackPosture == PlayerState.POSTURE_SLIDE
        val isCrouching = feedbackPosture == PlayerState.POSTURE_CROUCH || crouchHeld
        val fill = when {
            isSliding -> slideActivePaint
            isCrouching -> auxActivePaint
            else -> auxIdlePaint
        }
        fill.alpha = (a * (if (isSliding || isCrouching) 0.92f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        auxTextPaint.alpha = a
        subTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.30f
        subTextPaint.textSize = r * 0.21f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        val primaryLabel = if (isSliding || feedbackSprintReady) LABEL_SLIDE else LABEL_CROUCH
        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(primaryLabel, x, y - r * 0.06f - offsetY, auxTextPaint)
        val subLabel = if (isSliding) LABEL_ACTIVE else LABEL_HOLD
        val subOffsetY = (subTextPaint.descent() + subTextPaint.ascent()) * 0.5f
        canvas.drawText(subLabel, x, y + r * 0.36f - subOffsetY, subTextPaint)
        if (ref < 0f) return
    }

    private fun drawReloadButton(canvas: Canvas, ref: Float, reloadProgress: Float) {
        val idx = TouchHudLayout.CTRL_RELOAD
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val reloading = feedbackReloading && feedbackReloadSlot == feedbackActiveSlot
        val fill = if (reloadHeld || reloading) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (reloadHeld || reloading) 0.90f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        auxTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.30f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        if (reloading && reloadProgress > 0.001f) {
            progressArcPaint.alpha = a
            arcRect.set(x - r * 0.92f, y - r * 0.92f, x + r * 0.92f, y + r * 0.92f)
            canvas.drawArc(arcRect, -90f, reloadProgress * 360f, false, progressArcPaint)
        }

        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_RELOAD, x, y - offsetY, auxTextPaint)
        if (ref < 0f) return
    }

    private fun drawSwapWeaponButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_SWAP_WEAPON
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (swapHeld) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (swapHeld) 0.90f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        auxTextPaint.alpha = a
        subTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.32f
        subTextPaint.textSize = r * 0.24f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_SWAP, x, y - r * 0.12f - offsetY, auxTextPaint)
        val slotLabel = when (feedbackActiveSlot) {
            1 -> LABEL_SLOT_2
            2 -> LABEL_SLOT_3
            else -> if (feedbackSecondaryActive) LABEL_SLOT_2 else LABEL_SLOT_1
        }
        val subOffsetY = (subTextPaint.descent() + subTextPaint.ascent()) * 0.5f
        canvas.drawText(slotLabel, x, y + r * 0.32f - subOffsetY, subTextPaint)
        if (ref < 0f) return
    }

    private fun drawCameraToggleButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_CAMERA_TOGGLE
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val isThirdPerson = feedbackThirdPerson
        val fill = if (cameraHeld || isThirdPerson) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (cameraHeld) 0.92f else if (isThirdPerson) 0.84f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        rimLightPaint.alpha = (a * (if (isThirdPerson) 0.82f else 0.42f)).toInt()
        auxTextPaint.alpha = a
        subTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.38f
        subTextPaint.textSize = r * 0.24f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)
        if (isThirdPerson) {
            canvas.drawCircle(x, y, r * 0.85f, rimLightPaint)
        }

        val label = if (isThirdPerson) LABEL_CAM_3P else LABEL_CAM_1P
        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(label, x, y - r * 0.10f - offsetY, auxTextPaint)
        val subOffsetY = (subTextPaint.descent() + subTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_CAM_SUB, x, y + r * 0.34f - subOffsetY, subTextPaint)
        if (ref < 0f) return
    }

    private fun drawArmorPlateButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_ARMOR_PLATE
        if (!layout.enabled[idx]) return
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val showRevive = feedbackCanRevive
        if (showRevive) {
            val activeRev = armorHeld || feedbackReviving || feedbackReviveProgress > 0.001f
            val fill = if (activeRev) reviveActivePaint else auxIdlePaint
            fill.alpha = (a * (if (activeRev) 0.92f else 0.72f)).toInt()
            stickRingPaint.alpha = a
            iconPaint.alpha = a
            auxTextPaint.alpha = a
            auxTextPaint.textSize = r * 0.22f

            canvas.drawCircle(x, y, r, fill)
            canvas.drawCircle(x, y, r, stickRingPaint)

            if (feedbackReviveProgress > 0.001f) {
                reviveProgressPaint.alpha = a
                arcRect.set(x - r * 0.92f, y - r * 0.92f, x + r * 0.92f, y + r * 0.92f)
                canvas.drawArc(arcRect, -90f, feedbackReviveProgress * 360f, false, reviveProgressPaint)
            }

            // Cruz médica compacta (mismo tamaño/posición del ícono de placa)
            val cs = r * 0.19f
            val cyIcon = y - r * 0.24f
            canvas.drawLine(x - cs, cyIcon, x + cs, cyIcon, iconPaint)
            canvas.drawLine(x, cyIcon - cs, x, cyIcon + cs, iconPaint)

            val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
            canvas.drawText(LABEL_REVIVE, x, y + r * 0.22f - offsetY, auxTextPaint)
            if (ref < 0f) return
            return
        }

        val plating = feedbackPlating
        val fill = if (armorHeld || plating) armorActivePaint else auxIdlePaint
        fill.alpha = (a * (if (armorHeld || plating) 0.92f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        iconPaint.alpha = a
        auxTextPaint.alpha = a
        subTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.28f
        subTextPaint.textSize = r * 0.23f

        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x, y, r, stickRingPaint)

        if (plating && feedbackPlatingProgress > 0.001f) {
            armorProgressPaint.alpha = a
            arcRect.set(x - r * 0.92f, y - r * 0.92f, x + r * 0.92f, y + r * 0.92f)
            canvas.drawArc(arcRect, -90f, feedbackPlatingProgress * 360f, false, armorProgressPaint)
        }

        // Silueta compacta de placa de blindaje
        val pw = r * 0.22f
        val ph = r * 0.20f
        val py = y - r * 0.28f
        canvas.drawLine(x - pw * 0.65f, py - ph, x + pw * 0.65f, py - ph, iconPaint)
        canvas.drawLine(x - pw, py - ph * 0.35f, x - pw * 0.65f, py - ph, iconPaint)
        canvas.drawLine(x + pw, py - ph * 0.35f, x + pw * 0.65f, py - ph, iconPaint)
        canvas.drawLine(x - pw, py - ph * 0.35f, x - pw, py + ph * 0.85f, iconPaint)
        canvas.drawLine(x + pw, py - ph * 0.35f, x + pw, py + ph * 0.85f, iconPaint)
        canvas.drawLine(x - pw, py + ph * 0.85f, x + pw, py + ph * 0.85f, iconPaint)

        val offsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText(LABEL_PLATE, x, y + r * 0.08f - offsetY, auxTextPaint)

        val plateIdx = (feedbackArmor.coerceIn(0, PlayerState.MAX_ARMOR) / PlayerState.ARMOR_PLATE_VALUE)
            .coerceIn(0, PlayerState.MAX_ARMOR_PLATES)
        if (showPlateCounter) {
            val subOffsetY = (subTextPaint.descent() + subTextPaint.ascent()) * 0.5f
            canvas.drawText(PLATE_COUNT_LABELS[plateIdx], x, y + r * 0.44f - subOffsetY, subTextPaint)
        }
        if (ref < 0f) return
    }

    private fun drawCrosshair(canvas: Canvas, ref: Float, reloadProgress: Float, nowElapsedMs: Long) {
        val cx = viewWidth * 0.5f
        val cy = viewHeight * 0.5f
        val isAiming = !feedbackPlating &&
            (((adsHeld || adsToggleOn || adsTriggeredByMainFire) && !(feedbackThirdPerson && feedbackIsMelee)) || feedbackAdsActive)
        if (!isAiming) {
            val postureFactor = when (feedbackPosture) {
                PlayerState.POSTURE_SLIDE -> 1.32f
                PlayerState.POSTURE_CROUCH -> 0.80f
                else -> 1.0f
            }
            val arm = ref * 0.022f * postureFactor
            val gap = arm * 0.36f

            canvas.drawLine(cx - arm, cy, cx - gap, cy, crosshairPaint)
            canvas.drawLine(cx + gap, cy, cx + arm, cy, crosshairPaint)
            canvas.drawLine(cx, cy - arm, cx, cy - gap, crosshairPaint)
            canvas.drawLine(cx, cy + gap, cx, cy + arm, crosshairPaint)
            canvas.drawPoint(cx, cy, crosshairPaint)
        }

        val seq = feedbackHitEventSeq
        val kind = feedbackHitKind
        val expireAt = feedbackHitExpireAtMs
        if (seq != lastSeenHitEventSeq) {
            lastSeenHitEventSeq = seq
            activeHitStartMs = nowElapsedMs
        }

        if (kind != HitKind.NONE && nowElapsedMs < expireAt) {
            val totalDur = (expireAt - activeHitStartMs).coerceAtLeast(1L)
            val remMs = (expireAt - nowElapsedMs).coerceAtLeast(0L)
            val norm = (remMs.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)
            val fadeFactor = if (norm >= 0.55f) 1f else (norm / 0.55f)
            val alphaInt = (255f * fadeFactor).toInt().coerceIn(0, 255)

            val isHs = kind == HitKind.HEAD && showHeadshotHitmarker
            val isShield = kind == HitKind.SHIELD
            val p = when {
                isHs -> headshotMarkerPaint
                isShield -> shieldMarkerPaint
                else -> hitMarkerPaint
            }
            p.alpha = alphaInt

            val hOuter = ref * (if (isHs) 0.032f else if (isShield) 0.025f else 0.024f)
            val hInner = ref * (if (isHs) 0.011f else 0.010f)
            canvas.drawLine(cx - hOuter, cy - hOuter, cx - hInner, cy - hInner, p)
            canvas.drawLine(cx + hInner, cy - hInner, cx + hOuter, cy - hOuter, p)
            canvas.drawLine(cx - hOuter, cy + hOuter, cx - hInner, cy + hInner, p)
            canvas.drawLine(cx + hInner, cy + hInner, cx + hOuter, cy + hOuter, p)
            if (isHs) {
                // Doble chevron exterior carmesí para confirmar headshot crítico
                val hOuter2 = ref * 0.044f
                val hInner2 = ref * 0.036f
                canvas.drawLine(cx - hOuter2, cy - hOuter2, cx - hInner2, cy - hInner2, p)
                canvas.drawLine(cx + hInner2, cy - hInner2, cx + hOuter2, cy - hOuter2, p)
                canvas.drawLine(cx - hOuter2, cy + hOuter2, cx - hInner2, cy + hInner2, p)
                canvas.drawLine(cx + hInner2, cy + hInner2, cx + hOuter2, cy + hOuter2, p)
            } else if (isShield) {
                // Aro azul sutil para distinguir impacto bloqueado por escudo de respawn
                canvas.drawCircle(cx, cy, ref * 0.018f, p)
            }
        }

        if ((feedbackReviving || feedbackBeingRevived) && feedbackReviveProgress > 0.001f) {
            val rr = ref * 0.030f
            arcRect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            reviveCrosshairTrackPaint.alpha = 110
            canvas.drawCircle(cx, cy, rr, reviveCrosshairTrackPaint)
            reviveCrosshairArcPaint.alpha = 235
            canvas.drawArc(arcRect, -90f, feedbackReviveProgress * 360f, false, reviveCrosshairArcPaint)
        } else if (feedbackReloading && feedbackReloadSlot == feedbackActiveSlot && reloadProgress > 0.001f) {
            val rr = ref * 0.034f
            progressArcPaint.alpha = 215
            arcRect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            canvas.drawArc(arcRect, -90f, reloadProgress * 360f, false, progressArcPaint)
        } else if (feedbackPlating && feedbackPlatingProgress > 0.001f) {
            val ar = ref * 0.036f
            armorProgressPaint.alpha = 230
            arcRect.set(cx - ar, cy - ar, cx + ar, cy + ar)
            canvas.drawArc(arcRect, -90f, feedbackPlatingProgress * 360f, false, armorProgressPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val halfW = viewWidth * 0.5f

        if (hudDeadOrSpectating) {
            resetCombatPointers()
            if (hudSpectatorFreeCam) {
                when (action) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        val idx = event.actionIndex
                        val pid = event.getPointerId(idx)
                        if (lookPointerId == MotionEvent.INVALID_POINTER_ID) {
                            lookPointerId = pid
                            lastLookX = event.getX(idx)
                            lastLookY = event.getY(idx)
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val count = event.pointerCount
                        for (i in 0 until count) {
                            if (event.getPointerId(i) == lookPointerId) {
                                val x = event.getX(i)
                                val y = event.getY(i)
                                val dx = x - lastLookX
                                val dy = y - lastLookY
                                lastLookX = x
                                lastLookY = y
                                applyCameraDragDelta(dx, dy)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                        val pid = event.getPointerId(event.actionIndex)
                        if (pid == lookPointerId) {
                            lookPointerId = MotionEvent.INVALID_POINTER_ID
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        lookPointerId = MotionEvent.INVALID_POINTER_ID
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                lookPointerId = MotionEvent.INVALID_POINTER_ID
            }
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                val x = event.getX(idx)
                val y = event.getY(idx)

                val hitCtrl = layout.findControlAt(x, y)
                when (hitCtrl) {
                    TouchHudLayout.CTRL_FIRE -> {
                        if (firePointerId == MotionEvent.INVALID_POINTER_ID) {
                            firePointerId = pid
                            fireHeld = true
                            lastFireLookX = x
                            lastFireLookY = y
                            fireLookStarted = false
                            synchronized(inputLock) {
                                fireState = true
                                fireTapQueued = true
                                // Solo el botón principal puede activar ADS automático cuando está en modo "Apuntar y disparar"
                                if (mainFireMode == SettingsPrefs.FIRE_MODE_ADS_AND_FIRE &&
                                    !adsState && !adsToggleOn &&
                                    !feedbackPlating && !(feedbackThirdPerson && feedbackIsMelee)
                                ) {
                                    adsTriggeredByMainFire = true
                                }
                            }
                            maybeTriggerSoftHaptic()
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_FIRE_SECONDARY -> {
                        if (layout.enabled[TouchHudLayout.CTRL_FIRE_SECONDARY] &&
                            fire2PointerId == MotionEvent.INVALID_POINTER_ID
                        ) {
                            fire2PointerId = pid
                            fire2Held = true
                            lastFire2LookX = x
                            lastFire2LookY = y
                            fire2LookStarted = false
                            // DISP 2 siempre dispara desde cadera: nunca fuerza ni cierra ADS.
                            synchronized(inputLock) {
                                fire2State = true
                                fireTapQueued = true
                            }
                            maybeTriggerSoftHaptic()
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_ADS -> {
                        if (adsPointerId == MotionEvent.INVALID_POINTER_ID) {
                            adsPointerId = pid
                            adsHeld = true
                            lastAdsLookX = x
                            lastAdsLookY = y
                            adsLookStarted = false
                            synchronized(inputLock) {
                                if (adsMode == SettingsPrefs.ADS_MODE_TOGGLE) {
                                    adsToggleOn = !adsToggleOn
                                    adsTriggeredByMainFire = false
                                } else {
                                    adsState = true
                                    adsTriggeredByMainFire = false
                                }
                            }
                            maybeTriggerSoftHaptic()
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_JUMP -> {
                        if (jumpPointerId == MotionEvent.INVALID_POINTER_ID) {
                            jumpPointerId = pid
                            jumpHeld = true
                            synchronized(inputLock) {
                                jumpQueued = true
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_CROUCH -> {
                        if (crouchPointerId == MotionEvent.INVALID_POINTER_ID) {
                            crouchPointerId = pid
                            crouchHeld = true
                            synchronized(inputLock) {
                                crouchState = true
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_RELOAD -> {
                        if (reloadPointerId == MotionEvent.INVALID_POINTER_ID) {
                            reloadPointerId = pid
                            reloadHeld = true
                            if (!feedbackReloading) {
                                synchronized(inputLock) {
                                    reloadQueued = true
                                }
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_SWAP_WEAPON -> {
                        if (swapPointerId == MotionEvent.INVALID_POINTER_ID) {
                            swapPointerId = pid
                            swapHeld = true
                            synchronized(inputLock) {
                                reloadQueued = false
                                swapQueued = true
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_CAMERA_TOGGLE -> {
                        if (cameraPointerId == MotionEvent.INVALID_POINTER_ID) {
                            cameraPointerId = pid
                            cameraHeld = true
                            synchronized(inputLock) {
                                cameraToggleQueued = true
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_ARMOR_PLATE -> {
                        if (armorPointerId == MotionEvent.INVALID_POINTER_ID) {
                            armorPointerId = pid
                            armorHeld = true
                            if (feedbackCanRevive) {
                                armorActsAsRevive = true
                                reviveHeld = true
                            } else {
                                armorActsAsRevive = false
                                reviveHeld = false
                                synchronized(inputLock) {
                                    armorToggleQueued = true
                                }
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_JOYSTICK -> {
                        if (movePointerId == MotionEvent.INVALID_POINTER_ID) {
                            beginJoystickTouch(pid, x, y)
                            return true
                        }
                    }
                }

                // Zona libre izquierda => joystick flotante (si está visible); zona libre derecha => cámara/aim
                if (layout.enabled[TouchHudLayout.CTRL_JOYSTICK] && x < halfW && movePointerId == MotionEvent.INVALID_POINTER_ID) {
                    beginJoystickTouch(pid, x, y)
                } else if (lookPointerId == MotionEvent.INVALID_POINTER_ID) {
                    lookPointerId = pid
                    lastLookX = x
                    lastLookY = y
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                var needsRedraw = false
                val count = event.pointerCount
                for (i in 0 until count) {
                    val pid = event.getPointerId(i)
                    val x = event.getX(i)
                    val y = event.getY(i)

                    if (pid == movePointerId) {
                        val dx = x - stickBaseX
                        val dy = y - stickBaseY
                        val dist = sqrt(dx * dx + dy * dy)
                        val clampedDist = if (dist > stickRadius) stickRadius else dist
                        val nx: Float
                        val ny: Float
                        if (dist > 0.001f) {
                            nx = dx / dist
                            ny = dy / dist
                        } else {
                            nx = 0f
                            ny = 0f
                        }
                        stickKnobX = stickBaseX + nx * clampedDist
                        stickKnobY = stickBaseY + ny * clampedDist

                        val rawMag = if (stickRadius > 0.001f) clampedDist / stickRadius else 0f
                        val dz = deadZone
                        if (rawMag <= dz) {
                            updateMoveVector(0f, 0f)
                        } else {
                            val linear = ((rawMag - dz) / (1f - dz)).coerceIn(0f, 1f)
                            val curved = when (joystickCurve) {
                                SettingsPrefs.JOY_CURVE_PRECISE -> linear * (0.40f + 0.60f * linear)
                                SettingsPrefs.JOY_CURVE_FAST -> 1f - (1f - linear) * (1f - linear)
                                else -> linear
                            }
                            updateMoveVector(nx * curved, -ny * curved)
                        }
                        needsRedraw = true
                    } else if (pid == lookPointerId) {
                        val dx = x - lastLookX
                        val dy = y - lastLookY
                        lastLookX = x
                        lastLookY = y
                        applyCameraDragDelta(dx, dy)
                    } else if (pid == firePointerId) {
                        val dx = x - lastFireLookX
                        val dy = y - lastFireLookY
                        if (!fireLookStarted) {
                            val slop = buttonLookSlopPx
                            if (dx * dx + dy * dy >= slop * slop) {
                                fireLookStarted = true
                                lastFireLookX = x
                                lastFireLookY = y
                            }
                        } else {
                            lastFireLookX = x
                            lastFireLookY = y
                            applyCameraDragDelta(dx, dy)
                        }
                    } else if (pid == fire2PointerId) {
                        val dx = x - lastFire2LookX
                        val dy = y - lastFire2LookY
                        if (!fire2LookStarted) {
                            val slop = buttonLookSlopPx
                            if (dx * dx + dy * dy >= slop * slop) {
                                fire2LookStarted = true
                                lastFire2LookX = x
                                lastFire2LookY = y
                            }
                        } else {
                            lastFire2LookX = x
                            lastFire2LookY = y
                            applyCameraDragDelta(dx, dy)
                        }
                    } else if (pid == adsPointerId) {
                        val dx = x - lastAdsLookX
                        val dy = y - lastAdsLookY
                        if (!adsLookStarted) {
                            val slop = buttonLookSlopPx
                            if (dx * dx + dy * dy >= slop * slop) {
                                adsLookStarted = true
                                lastAdsLookX = x
                                lastAdsLookY = y
                            }
                        } else {
                            lastAdsLookX = x
                            lastAdsLookY = y
                            applyCameraDragDelta(dx, dy)
                        }
                    }
                }
                if (needsRedraw) {
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                releasePointer(pid)
                if (action == MotionEvent.ACTION_UP) {
                    performClick()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                resetAllPointers()
                return true
            }
        }
        return true
    }

    private fun beginJoystickTouch(pid: Int, x: Float, y: Float) {
        movePointerId = pid
        stickBaseX = x
        stickBaseY = y
        stickKnobX = x
        stickKnobY = y
        updateMoveVector(0f, 0f)
        invalidate()
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun resetCombatPointers() {
        releasePointer(movePointerId)
        releasePointer(firePointerId)
        releasePointer(fire2PointerId)
        releasePointer(adsPointerId)
        releasePointer(jumpPointerId)
        releasePointer(crouchPointerId)
        releasePointer(reloadPointerId)
        releasePointer(swapPointerId)
        releasePointer(cameraPointerId)
        releasePointer(armorPointerId)
    }

    private fun resetAllPointers() {
        resetCombatPointers()
        releasePointer(lookPointerId)
    }

    private fun releasePointer(pid: Int) {
        if (pid == MotionEvent.INVALID_POINTER_ID) return
        var needsRedraw = false

        if (pid == movePointerId) {
            movePointerId = MotionEvent.INVALID_POINTER_ID
            stickBaseX = layout.cx[TouchHudLayout.CTRL_JOYSTICK]
            stickBaseY = layout.cy[TouchHudLayout.CTRL_JOYSTICK]
            stickKnobX = stickBaseX
            stickKnobY = stickBaseY
            updateMoveVector(0f, 0f)
            needsRedraw = true
        }
        if (pid == lookPointerId) {
            lookPointerId = MotionEvent.INVALID_POINTER_ID
        }
        if (pid == firePointerId) {
            firePointerId = MotionEvent.INVALID_POINTER_ID
            fireHeld = false
            fireLookStarted = false
            synchronized(inputLock) {
                fireState = false
                // Solo cierra ADS si fue activado por el propio botón principal de disparo.
                if (adsTriggeredByMainFire) {
                    adsTriggeredByMainFire = false
                }
            }
            needsRedraw = true
        }
        if (pid == fire2PointerId) {
            fire2PointerId = MotionEvent.INVALID_POINTER_ID
            fire2Held = false
            fire2LookStarted = false
            // DISP 2 jamás altera el estado de ADS (ni lo fuerza ni lo cierra).
            synchronized(inputLock) {
                fire2State = false
            }
            needsRedraw = true
        }
        if (pid == adsPointerId) {
            adsPointerId = MotionEvent.INVALID_POINTER_ID
            adsHeld = false
            adsLookStarted = false
            if (adsMode == SettingsPrefs.ADS_MODE_HOLD) {
                synchronized(inputLock) {
                    adsState = false
                }
            }
            needsRedraw = true
        }
        if (pid == jumpPointerId) {
            jumpPointerId = MotionEvent.INVALID_POINTER_ID
            jumpHeld = false
            needsRedraw = true
        }
        if (pid == crouchPointerId) {
            crouchPointerId = MotionEvent.INVALID_POINTER_ID
            crouchHeld = false
            synchronized(inputLock) {
                crouchState = false
            }
            needsRedraw = true
        }
        if (pid == reloadPointerId) {
            reloadPointerId = MotionEvent.INVALID_POINTER_ID
            reloadHeld = false
            needsRedraw = true
        }
        if (pid == swapPointerId) {
            swapPointerId = MotionEvent.INVALID_POINTER_ID
            swapHeld = false
            needsRedraw = true
        }
        if (pid == cameraPointerId) {
            cameraPointerId = MotionEvent.INVALID_POINTER_ID
            cameraHeld = false
            needsRedraw = true
        }
        if (pid == armorPointerId) {
            armorPointerId = MotionEvent.INVALID_POINTER_ID
            armorHeld = false
            armorActsAsRevive = false
            reviveHeld = false
            needsRedraw = true
        }
        if (needsRedraw) {
            invalidate()
        }
    }

    private fun applyCameraDragDelta(dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        val adsSensitivityActive = (adsState || adsToggleOn || adsTriggeredByMainFire) &&
            !feedbackPlating && !(feedbackThirdPerson && feedbackIsMelee)
        val catMult = activeWeaponSensMult()
        val sens = (if (adsSensitivityActive) adsSensitivity * feedbackZoomSensScale else generalSensitivity) * catMult
        synchronized(inputLock) {
            pendingYawDelta += dx * sens
            pendingPitchDelta += dy * sens
        }
    }

    private fun updateMoveVector(mx: Float, my: Float) {
        synchronized(inputLock) {
            moveX = mx
            moveY = my
        }
    }

    private fun toAlphaInt(alphaNorm: Float): Int {
        return (alphaNorm.coerceIn(TouchHudLayout.MIN_ALPHA, TouchHudLayout.MAX_ALPHA) * 255f).toInt()
    }

    companion object {
        const val FLAG_JUMP: Int = 1
        const val FLAG_CROUCH: Int = 2
        const val FLAG_ADS: Int = 4
        const val FLAG_RELOAD: Int = 8
        const val FLAG_SWAP_WEAPON: Int = 16
        const val FLAG_CAMERA_TOGGLE: Int = 32
        const val FLAG_ARMOR_PLATE: Int = 64
        const val FLAG_SKILL_ACTIVATE: Int = 128

        private const val LABEL_FIRE: String = "DISPARAR"
        private const val LABEL_FIRE_SECONDARY: String = "DISP 2"
        private const val LABEL_ADS: String = "ADS"
        private const val LABEL_JUMP: String = "SALTAR"
        private const val LABEL_CROUCH: String = "AGACH"
        private const val LABEL_SLIDE: String = "DESLIZ"
        private const val LABEL_HOLD: String = "MANTEN"
        private const val LABEL_ACTIVE: String = "ACTIVO"
        private const val LABEL_RELOAD: String = "RECARG"
        private const val LABEL_SWAP: String = "ARMA"
        private const val LABEL_SLOT_1: String = "1 / P"
        private const val LABEL_SLOT_2: String = "2 / S"
        private const val LABEL_SLOT_3: String = "3 / C"
        private const val LABEL_CAM_1P: String = "1P"
        private const val LABEL_CAM_3P: String = "3P"
        private const val LABEL_CAM_SUB: String = "CAM"
        private const val LABEL_PLATE: String = "PLACA"
        private const val LABEL_REVIVE: String = "REANIMAR"
        private const val RAD_TO_DEG: Float = 57.29578f
        private val PLATE_COUNT_LABELS: Array<String> = arrayOf("0/5", "1/5", "2/5", "3/5", "4/5", "5/5")
    }
}
