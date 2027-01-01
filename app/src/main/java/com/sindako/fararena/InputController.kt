package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.min
import kotlin.math.sqrt

class InputController(context: Context) : View(context) {

    // Layout geometry precomputed on resize (zero allocation in onDraw/onTouchEvent)
    private var viewWidth: Float = 1f
    private var viewHeight: Float = 1f

    private var stickRestX: Float = 0f
    private var stickRestY: Float = 0f
    private var stickBaseX: Float = 0f
    private var stickBaseY: Float = 0f
    private var stickKnobX: Float = 0f
    private var stickKnobY: Float = 0f
    private var stickRadius: Float = 80f
    private var knobRadius: Float = 32f

    private var fireCx: Float = 0f
    private var fireCy: Float = 0f
    private var fireRadius: Float = 60f

    private var jumpCx: Float = 0f
    private var jumpCy: Float = 0f
    private var jumpRadius: Float = 42f

    private var crouchCx: Float = 0f
    private var crouchCy: Float = 0f
    private var crouchRadius: Float = 38f

    // Multi-touch pointer tracking
    private var movePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lookPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var firePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var jumpPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var crouchPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lastLookX: Float = 0f
    private var lastLookY: Float = 0f
    private var firePressed: Boolean = false
    private var jumpPressed: Boolean = false
    private var crouchToggled: Boolean = false

    // Thread-safe input state consumed by GL thread (zero allocation)
    private val inputLock: Any = Any()
    private var moveX: Float = 0f
    private var moveY: Float = 0f
    private var pendingYawDelta: Float = 0f
    private var pendingPitchDelta: Float = 0f
    private var pendingFire: Boolean = false
    private var pendingJump: Boolean = false
    private var crouchState: Boolean = false

    // Pre-allocated paints
    private val stickBasePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 220, 232, 245)
        style = Paint.Style.FILL
    }
    private val stickRingPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 220, 232, 245)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val stickKnobPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 240, 246, 252)
        style = Paint.Style.FILL
    }
    private val fireIdlePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 196, 54, 48)
        style = Paint.Style.FILL
    }
    private val fireActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 242, 148, 38)
        style = Paint.Style.FILL
    }
    private val auxIdlePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 22, 24, 34)
        style = Paint.Style.FILL
    }
    private val auxActivePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 45, 43, 140)
        style = Paint.Style.FILL
    }
    private val fireTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 22f
    }
    private val auxTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 18f
    }
    private val crosshairPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 240, 255, 240)
        strokeWidth = 3f
    }

    // Adjustable look sensitivity (updated from SettingsActivity / GamePrefs)
    @Volatile
    private var lookSensitivity: Float = 0.0048f

    init {
        isFocusable = false
        isClickable = true
    }

    fun setLookSensitivity(sensitivity: Float) {
        lookSensitivity = sensitivity.coerceIn(0.0012f, 0.012f)
    }

    fun consumeInputs(outValues: FloatArray): Boolean {
        val didFire: Boolean
        synchronized(inputLock) {
            outValues[0] = moveX
            outValues[1] = moveY
            outValues[2] = pendingYawDelta
            outValues[3] = pendingPitchDelta
            pendingYawDelta = 0f
            pendingPitchDelta = 0f
            didFire = pendingFire
            pendingFire = false
        }
        return didFire
    }

    /**
     * Devuelve bitmask sin asignaciones: bit 0 = salto, bit 1 = agachado.
     */
    fun consumeActionFlags(): Int {
        var flags = 0
        synchronized(inputLock) {
            if (pendingJump) {
                flags = flags or FLAG_JUMP
                pendingJump = false
            }
            if (crouchState) {
                flags = flags or FLAG_CROUCH
            }
        }
        return flags
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewWidth = w.toFloat()
        viewHeight = h.toFloat()
        val ref = min(viewWidth, viewHeight)

        stickRadius = ref * 0.16f
        knobRadius = stickRadius * 0.42f
        stickRestX = viewWidth * 0.15f
        stickRestY = viewHeight * 0.72f
        stickBaseX = stickRestX
        stickBaseY = stickRestY
        stickKnobX = stickRestX
        stickKnobY = stickRestY

        fireRadius = ref * 0.12f
        fireCx = viewWidth * 0.87f
        fireCy = viewHeight * 0.73f

        jumpRadius = ref * 0.075f
        jumpCx = fireCx - fireRadius * 1.48f
        jumpCy = fireCy - fireRadius * 0.92f

        crouchRadius = ref * 0.07f
        crouchCx = fireCx - fireRadius * 1.85f
        crouchCy = fireCy + fireRadius * 0.36f

        fireTextPaint.textSize = ref * 0.042f
        auxTextPaint.textSize = ref * 0.028f
        stickRingPaint.strokeWidth = ref * 0.006f
        crosshairPaint.strokeWidth = ref * 0.005f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Left virtual joystick
        canvas.drawCircle(stickBaseX, stickBaseY, stickRadius, stickBasePaint)
        canvas.drawCircle(stickBaseX, stickBaseY, stickRadius, stickRingPaint)
        canvas.drawCircle(stickKnobX, stickKnobY, knobRadius, stickKnobPaint)

        // Right DISPARAR button
        val btnPaint = if (firePressed) fireActivePaint else fireIdlePaint
        canvas.drawCircle(fireCx, fireCy, fireRadius, btnPaint)
        canvas.drawCircle(fireCx, fireCy, fireRadius, stickRingPaint)
        val textOffsetY = (fireTextPaint.descent() + fireTextPaint.ascent()) * 0.5f
        canvas.drawText("DISPARAR", fireCx, fireCy - textOffsetY, fireTextPaint)

        // SALTAR button
        val jPaint = if (jumpPressed) auxActivePaint else auxIdlePaint
        canvas.drawCircle(jumpCx, jumpCy, jumpRadius, jPaint)
        canvas.drawCircle(jumpCx, jumpCy, jumpRadius, stickRingPaint)
        val auxOffsetY = (auxTextPaint.descent() + auxTextPaint.ascent()) * 0.5f
        canvas.drawText("SALTAR", jumpCx, jumpCy - auxOffsetY, auxTextPaint)

        // AGACHAR toggle button
        val cPaint = if (crouchToggled) auxActivePaint else auxIdlePaint
        canvas.drawCircle(crouchCx, crouchCy, crouchRadius, cPaint)
        canvas.drawCircle(crouchCx, crouchCy, crouchRadius, stickRingPaint)
        canvas.drawText("AGACH", crouchCx, crouchCy - auxOffsetY, auxTextPaint)

        // Center crosshair
        val cx = viewWidth * 0.5f
        val cy = viewHeight * 0.5f
        val arm = min(viewWidth, viewHeight) * 0.022f
        val gap = arm * 0.35f
        canvas.drawLine(cx - arm, cy, cx - gap, cy, crosshairPaint)
        canvas.drawLine(cx + gap, cy, cx + arm, cy, crosshairPaint)
        canvas.drawLine(cx, cy - arm, cx, cy - gap, crosshairPaint)
        canvas.drawLine(cx, cy + gap, cx, cy + arm, crosshairPaint)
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

                if (x < halfW) {
                    if (movePointerId == MotionEvent.INVALID_POINTER_ID) {
                        movePointerId = pid
                        stickBaseX = x
                        stickBaseY = y
                        stickKnobX = x
                        stickKnobY = y
                        updateMoveVector(0f, 0f)
                        invalidate()
                    }
                } else if (isInsideCircle(x, y, fireCx, fireCy, fireRadius * 1.18f)) {
                    if (firePointerId == MotionEvent.INVALID_POINTER_ID) {
                        firePointerId = pid
                        firePressed = true
                        synchronized(inputLock) {
                            pendingFire = true
                        }
                        invalidate()
                    }
                } else if (isInsideCircle(x, y, jumpCx, jumpCy, jumpRadius * 1.25f)) {
                    if (jumpPointerId == MotionEvent.INVALID_POINTER_ID) {
                        jumpPointerId = pid
                        jumpPressed = true
                        synchronized(inputLock) {
                            pendingJump = true
                        }
                        invalidate()
                    }
                } else if (isInsideCircle(x, y, crouchCx, crouchCy, crouchRadius * 1.25f)) {
                    if (crouchPointerId == MotionEvent.INVALID_POINTER_ID) {
                        crouchPointerId = pid
                        crouchToggled = !crouchToggled
                        synchronized(inputLock) {
                            crouchState = crouchToggled
                        }
                        invalidate()
                    }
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
                        val mag = clampedDist / stickRadius
                        updateMoveVector(nx * mag, -ny * mag)
                        needsRedraw = true
                    } else if (pid == lookPointerId) {
                        val dx = x - lastLookX
                        val dy = y - lastLookY
                        lastLookX = x
                        lastLookY = y
                        synchronized(inputLock) {
                            pendingYawDelta += dx * lookSensitivity
                            pendingPitchDelta += dy * lookSensitivity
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
                releasePointer(movePointerId)
                releasePointer(lookPointerId)
                releasePointer(firePointerId)
                releasePointer(jumpPointerId)
                releasePointer(crouchPointerId)
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun releasePointer(pid: Int) {
        var needsRedraw = false
        if (pid != MotionEvent.INVALID_POINTER_ID && pid == movePointerId) {
            movePointerId = MotionEvent.INVALID_POINTER_ID
            stickBaseX = stickRestX
            stickBaseY = stickRestY
            stickKnobX = stickRestX
            stickKnobY = stickRestY
            updateMoveVector(0f, 0f)
            needsRedraw = true
        }
        if (pid != MotionEvent.INVALID_POINTER_ID && pid == lookPointerId) {
            lookPointerId = MotionEvent.INVALID_POINTER_ID
        }
        if (pid != MotionEvent.INVALID_POINTER_ID && pid == firePointerId) {
            firePointerId = MotionEvent.INVALID_POINTER_ID
            firePressed = false
            needsRedraw = true
        }
        if (pid != MotionEvent.INVALID_POINTER_ID && pid == jumpPointerId) {
            jumpPointerId = MotionEvent.INVALID_POINTER_ID
            jumpPressed = false
            needsRedraw = true
        }
        if (pid != MotionEvent.INVALID_POINTER_ID && pid == crouchPointerId) {
            crouchPointerId = MotionEvent.INVALID_POINTER_ID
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

    private fun isInsideCircle(x: Float, y: Float, cx: Float, cy: Float, hitR: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        return (dx * dx + dy * dy) <= (hitR * hitR)
    }

    companion object {
        const val FLAG_JUMP: Int = 1
        const val FLAG_CROUCH: Int = 2
    }
}
