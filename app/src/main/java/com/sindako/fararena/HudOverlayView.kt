package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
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
    private var adsPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var jumpPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var crouchPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var reloadPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var swapPointerId: Int = MotionEvent.INVALID_POINTER_ID

    private var lastLookX: Float = 0f
    private var lastLookY: Float = 0f

    // Estados visuales locales (hilo UI)
    private var fireHeld: Boolean = false
    private var adsHeld: Boolean = false
    private var jumpHeld: Boolean = false
    private var crouchHeld: Boolean = false
    private var reloadHeld: Boolean = false
    private var swapHeld: Boolean = false

    // Estado thread-safe consumido por GameRenderer (solo primitivos)
    private val inputLock: Any = Any()
    private var moveX: Float = 0f
    private var moveY: Float = 0f
    private var pendingYawDelta: Float = 0f
    private var pendingPitchDelta: Float = 0f
    private var fireState: Boolean = false
    private var fireTapQueued: Boolean = false
    private var adsState: Boolean = false
    private var jumpQueued: Boolean = false
    private var crouchState: Boolean = false
    private var reloadQueued: Boolean = false
    private var swapQueued: Boolean = false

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
    private var deadZone: Float = TouchHudLayout.DEFAULT_DEAD_ZONE

    private val sensorManager: SensorManager? =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var lastGyroTimestampNs: Long = 0L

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
        gyroEnabled = SettingsPrefs.isGyroEnabled(context)
        layout.gyroEnabled = gyroEnabled
        gyroScale = SettingsPrefs.getGyroSensitivityScale(context)
        if (viewWidth > 1f && viewHeight > 1f) {
            layout.resolvePixels(viewWidth, viewHeight)
            syncJoystickRestGeometry()
        }
        invalidate()
    }

    fun setLookSensitivity(sensitivity: Float) {
        generalSensitivity = sensitivity.coerceIn(0.0012f, 0.012f)
    }

    fun setAdsSensitivity(sensitivity: Float) {
        adsSensitivity = sensitivity.coerceIn(0.0005f, 0.0095f)
    }

    fun onHostResume() {
        lastGyroTimestampNs = 0L
        if (gyroEnabled && gyroSensor != null && sensorManager != null) {
            sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun onHostPause() {
        sensorManager?.unregisterListener(this)
        lastGyroTimestampNs = 0L
        resetAllPointers()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!gyroEnabled || event == null) return
        val ts = event.timestamp
        if (lastGyroTimestampNs == 0L) {
            lastGyroTimestampNs = ts
            return
        }
        val dt = (ts - lastGyroTimestampNs) * 1.0e-9f
        lastGyroTimestampNs = ts
        if (dt <= 0f || dt > 0.1f) return

        // En modo landscape: rotación alrededor de X (pitch) e Y (yaw)
        val rawYaw = -event.values[1]
        val rawPitch = -event.values[0]
        if (rawYaw > -0.025f && rawYaw < 0.025f && rawPitch > -0.025f && rawPitch < 0.025f) {
            return
        }
        val gain = gyroScale * (if (adsState) 0.58f else 1.0f) * dt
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
        activeSlot: Int = if (secondaryActive) 1 else 0
    ) {
        val prevReloading = feedbackReloading
        val prevHitSeq = feedbackHitEventSeq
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
        if (hitEventSeq != prevHitSeq || isReloading != prevReloading) {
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
            wantFire = fireState || fireTapQueued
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
            if (adsState) {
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
        layout.resolvePixels(viewWidth, viewHeight)
        syncJoystickRestGeometry()

        val ref = min(viewWidth, viewHeight)
        stickRingPaint.strokeWidth = ref * 0.0055f
        fireRingPaint.strokeWidth = ref * 0.0068f
        rimLightPaint.strokeWidth = ref * 0.0028f
        stickKnobAccentPaint.strokeWidth = ref * 0.0045f
        progressArcPaint.strokeWidth = ref * 0.0075f
        crosshairPaint.strokeWidth = ref * 0.0045f
        hitMarkerPaint.strokeWidth = ref * 0.0050f
        headshotMarkerPaint.strokeWidth = ref * 0.0066f
        shieldMarkerPaint.strokeWidth = ref * 0.0052f
        iconPaint.strokeWidth = ref * 0.0042f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val nowElapsedMs = SystemClock.elapsedRealtime()
        val reloadProgress = computeReloadProgress(nowElapsedMs)
        val ref = min(viewWidth, viewHeight)
        drawJoystick(canvas)
        drawFireButton(canvas, ref)
        drawAdsButton(canvas, ref)
        drawJumpButton(canvas, ref)
        drawCrouchSlideButton(canvas, ref)
        drawReloadButton(canvas, ref, reloadProgress)
        drawSwapWeaponButton(canvas, ref)
        drawCrosshair(canvas, ref, reloadProgress, nowElapsedMs)

        val activeReloadArc = feedbackReloading && feedbackReloadDurationMs > 0L && feedbackReloadSlot == feedbackActiveSlot
        val activeHitMarker = feedbackHitKind != HitKind.NONE && nowElapsedMs < feedbackHitExpireAtMs
        if (activeReloadArc || activeHitMarker) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawJoystick(canvas: Canvas) {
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
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (fireHeld) fireActivePaint else fireIdlePaint
        fill.alpha = (a * (if (fireHeld) 0.92f else 0.74f)).toInt()
        fireRingPaint.alpha = a
        rimLightPaint.alpha = (a * 0.55f).toInt()
        fireTextPaint.alpha = a
        fireTextPaint.textSize = r * 0.27f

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

    private fun drawAdsButton(canvas: Canvas, ref: Float) {
        val idx = TouchHudLayout.CTRL_ADS
        val x = layout.cx[idx]
        val y = layout.cy[idx]
        val r = layout.radius[idx]
        val a = toAlphaInt(layout.alpha[idx])

        val fill = if (adsHeld) auxActivePaint else auxIdlePaint
        fill.alpha = (a * (if (adsHeld) 0.90f else 0.68f)).toInt()
        stickRingPaint.alpha = a
        iconPaint.alpha = a
        auxTextPaint.alpha = a
        auxTextPaint.textSize = r * 0.34f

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

    private fun drawCrosshair(canvas: Canvas, ref: Float, reloadProgress: Float, nowElapsedMs: Long) {
        val cx = viewWidth * 0.5f
        val cy = viewHeight * 0.5f
        val postureFactor = when (feedbackPosture) {
            PlayerState.POSTURE_SLIDE -> 1.32f
            PlayerState.POSTURE_CROUCH -> 0.80f
            else -> 1.0f
        }
        val adsFactor = if (adsHeld) 0.58f else 1.0f
        val arm = ref * 0.022f * postureFactor * adsFactor
        val gap = arm * 0.36f

        canvas.drawLine(cx - arm, cy, cx - gap, cy, crosshairPaint)
        canvas.drawLine(cx + gap, cy, cx + arm, cy, crosshairPaint)
        canvas.drawLine(cx, cy - arm, cx, cy - gap, crosshairPaint)
        canvas.drawLine(cx, cy + gap, cx, cy + arm, crosshairPaint)
        canvas.drawPoint(cx, cy, crosshairPaint)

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

            val isHs = kind == HitKind.HEAD
            val isShield = kind == HitKind.SHIELD
            val p = when (kind) {
                HitKind.HEAD -> headshotMarkerPaint
                HitKind.SHIELD -> shieldMarkerPaint
                HitKind.BODY, HitKind.NONE -> hitMarkerPaint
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

        if (feedbackReloading && feedbackReloadSlot == feedbackActiveSlot && reloadProgress > 0.001f) {
            val rr = ref * 0.034f
            progressArcPaint.alpha = 215
            arcRect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            canvas.drawArc(arcRect, -90f, reloadProgress * 360f, false, progressArcPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val halfW = viewWidth * 0.5f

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
                            synchronized(inputLock) {
                                fireState = true
                                fireTapQueued = true
                            }
                            invalidate()
                            return true
                        }
                    }
                    TouchHudLayout.CTRL_ADS -> {
                        if (adsPointerId == MotionEvent.INVALID_POINTER_ID) {
                            adsPointerId = pid
                            adsHeld = true
                            synchronized(inputLock) {
                                adsState = true
                            }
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
                    TouchHudLayout.CTRL_JOYSTICK -> {
                        if (movePointerId == MotionEvent.INVALID_POINTER_ID) {
                            beginJoystickTouch(pid, x, y)
                            return true
                        }
                    }
                }

                // Zona libre izquierda => joystick flotante; zona libre derecha => cámara/aim
                if (x < halfW && movePointerId == MotionEvent.INVALID_POINTER_ID) {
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
                            val remapped = (rawMag - dz) / (1f - dz)
                            updateMoveVector(nx * remapped, -ny * remapped)
                        }
                        needsRedraw = true
                    } else if (pid == lookPointerId) {
                        val dx = x - lastLookX
                        val dy = y - lastLookY
                        lastLookX = x
                        lastLookY = y
                        val sens = if (adsState) adsSensitivity else generalSensitivity
                        synchronized(inputLock) {
                            pendingYawDelta += dx * sens
                            pendingPitchDelta += dy * sens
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

    private fun resetAllPointers() {
        releasePointer(movePointerId)
        releasePointer(lookPointerId)
        releasePointer(firePointerId)
        releasePointer(adsPointerId)
        releasePointer(jumpPointerId)
        releasePointer(crouchPointerId)
        releasePointer(reloadPointerId)
        releasePointer(swapPointerId)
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
            synchronized(inputLock) {
                fireState = false
            }
            needsRedraw = true
        }
        if (pid == adsPointerId) {
            adsPointerId = MotionEvent.INVALID_POINTER_ID
            adsHeld = false
            synchronized(inputLock) {
                adsState = false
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
        if (needsRedraw) {
            invalidate()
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

        private const val LABEL_FIRE: String = "DISPARAR"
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
    }
}
