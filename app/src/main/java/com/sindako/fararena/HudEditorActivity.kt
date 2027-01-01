package com.sindako.fararena

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Editor visual del HUD táctil estilo Blood Strike (API 19, cero asignaciones por frame).
 *
 * - Cuadrícula fina precalculada (`canvas.drawLines`) con líneas principales cada `GRID_MAJOR_EVERY`
 *   celdas y snap activable/desactivable desde la barra superior mínima.
 * - Cuadro flotante táctico único, arrastrable por su cabecera y colapsable, con `pointerId`
 *   independiente del arrastre de los controles del HUD y clamp estricto a los bordes.
 * - Controles ocultos visibles y seleccionables únicamente dentro del editor con contorno tenue.
 */
class HudEditorActivity : Activity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var editorView: HudEditorCanvasView
    private lateinit var floatingPanel: LinearLayout
    private lateinit var floatingHeader: LinearLayout
    private lateinit var floatingDivider: View
    private lateinit var floatingBody: LinearLayout
    private lateinit var snapBtn: Button
    private lateinit var statusLabel: TextView
    private lateinit var selectedLabel: TextView
    private lateinit var collapseBtn: Button
    private lateinit var scaleLabel: TextView
    private lateinit var alphaLabel: TextView
    private lateinit var visibleBtn: Button

    private var isPanelCollapsed: Boolean = false
    private var panelPositioned: Boolean = false
    private var hasUnsavedChanges: Boolean = false

    // Estado de arrastre del cuadro flotante con pointerId independiente del canvas del HUD
    private var panelDragPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var panelGrabOffsetX: Float = 0f
    private var panelGrabOffsetY: Float = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_hud_editor)

        rootContainer = findViewById(R.id.hud_editor_root)
        floatingPanel = findViewById(R.id.hud_floating_panel)
        floatingHeader = findViewById(R.id.hud_floating_header)
        floatingDivider = findViewById(R.id.hud_floating_divider)
        floatingBody = findViewById(R.id.hud_floating_body)
        snapBtn = findViewById(R.id.btn_hud_snap)
        statusLabel = findViewById(R.id.tv_hud_status)
        selectedLabel = findViewById(R.id.tv_hud_selected)
        collapseBtn = findViewById(R.id.btn_hud_collapse)
        scaleLabel = findViewById(R.id.tv_hud_scale)
        alphaLabel = findViewById(R.id.tv_hud_alpha)
        visibleBtn = findViewById(R.id.btn_hud_visible)

        val host = findViewById<FrameLayout>(R.id.hud_editor_canvas_host)
        editorView = HudEditorCanvasView(
            context = this,
            onControlSelected = { idx ->
                syncControlsPanel(idx)
            },
            onControlMoved = {
                markDirty()
            }
        )
        HudPrefs.loadInto(this, editorView.layout)
        host.addView(
            editorView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setupFloatingPanelDragging()
        setupFloatingPanelBoundsGuard()
        setupButtons()

        syncSnapChip()
        syncControlsPanel(editorView.selectedIndex)
        applyImmersiveFullscreen()
    }

    private fun setupButtons() {
        snapBtn.setOnClickListener {
            SoundManager.playUiClick()
            editorView.layout.snapToGrid = !editorView.layout.snapToGrid
            syncSnapChip()
            editorView.invalidate()
        }

        collapseBtn.setOnClickListener {
            SoundManager.playUiClick()
            isPanelCollapsed = !isPanelCollapsed
            val vis = if (isPanelCollapsed) View.GONE else View.VISIBLE
            floatingDivider.visibility = vis
            floatingBody.visibility = vis
            collapseBtn.text = if (isPanelCollapsed) "+" else "−"
            floatingPanel.post { clampFloatingPanel() }
        }

        findViewById<Button>(R.id.btn_scale_dec).setOnClickListener {
            SoundManager.playUiClick()
            adjustSelectedScalePct(-TouchHudLayout.SCALE_STEP_PCT)
        }
        findViewById<Button>(R.id.btn_scale_inc).setOnClickListener {
            SoundManager.playUiClick()
            adjustSelectedScalePct(TouchHudLayout.SCALE_STEP_PCT)
        }

        findViewById<Button>(R.id.btn_alpha_dec).setOnClickListener {
            SoundManager.playUiClick()
            adjustSelectedAlphaPct(-TouchHudLayout.ALPHA_STEP_PCT)
        }
        findViewById<Button>(R.id.btn_alpha_inc).setOnClickListener {
            SoundManager.playUiClick()
            adjustSelectedAlphaPct(TouchHudLayout.ALPHA_STEP_PCT)
        }

        visibleBtn.setOnClickListener {
            SoundManager.playUiClick()
            val idx = editorView.selectedIndex
            val nextEnabled = !editorView.layout.enabled[idx]
            editorView.setSelectedEnabled(nextEnabled)
            markDirty()
            syncControlsPanel(idx)
        }

        findViewById<Button>(R.id.btn_hud_reset).setOnClickListener {
            SoundManager.playUiClick()
            val prevSnap = editorView.layout.snapToGrid
            val prevDeadZone = editorView.layout.joystickDeadZone
            val prevAdsSens = editorView.layout.adsSensPct
            val prevGyro = editorView.layout.gyroEnabled
            val prevGyroSens = editorView.layout.gyroSensPct
            editorView.layout.resetDefaults()
            editorView.layout.snapToGrid = prevSnap
            editorView.layout.joystickDeadZone = prevDeadZone
            editorView.layout.adsSensPct = prevAdsSens
            editorView.layout.gyroEnabled = prevGyro
            editorView.layout.gyroSensPct = prevGyroSens
            editorView.resolveAndRedraw()
            markDirty()
            syncControlsPanel(editorView.selectedIndex)
            Toast.makeText(this, "HUD restablecido", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btn_hud_cancel).setOnClickListener {
            SoundManager.playUiClick()
            // Descartar cambios no guardados
            finish()
        }

        findViewById<Button>(R.id.btn_hud_save).setOnClickListener {
            SoundManager.playUiClick()
            editorView.clampAllToBounds()
            HudPrefs.saveFrom(this, editorView.layout)
            hasUnsavedChanges = false
            syncSnapChip()
            Toast.makeText(this, "Diseño de HUD guardado", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun setupFloatingPanelDragging() {
        floatingHeader.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    val pid = event.getPointerId(idx)
                    if (panelDragPointerId == MotionEvent.INVALID_POINTER_ID) {
                        panelDragPointerId = pid
                        panelGrabOffsetX = event.getX(idx)
                        panelGrabOffsetY = event.getY(idx)
                        return@setOnTouchListener true
                    }
                    return@setOnTouchListener true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (panelDragPointerId != MotionEvent.INVALID_POINTER_ID) {
                        val pIdx = event.findPointerIndex(panelDragPointerId)
                        if (pIdx >= 0) {
                            // Coordenadas locales por pointerId: seguro con multitouch sin depender de rawX/rawY
                            floatingPanel.x += event.getX(pIdx) - panelGrabOffsetX
                            floatingPanel.y += event.getY(pIdx) - panelGrabOffsetY
                            clampFloatingPanel()
                            return@setOnTouchListener true
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == panelDragPointerId) {
                        panelDragPointerId = MotionEvent.INVALID_POINTER_ID
                        clampFloatingPanel()
                        return@setOnTouchListener true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (panelDragPointerId != MotionEvent.INVALID_POINTER_ID) {
                        panelDragPointerId = MotionEvent.INVALID_POINTER_ID
                        clampFloatingPanel()
                        return@setOnTouchListener true
                    }
                }
            }
            false
        }
    }

    private fun setupFloatingPanelBoundsGuard() {
        rootContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!panelPositioned) {
                positionFloatingPanelDefault()
            } else {
                clampFloatingPanel()
            }
        }
        floatingPanel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (panelPositioned) {
                clampFloatingPanel()
            }
        }
    }

    private fun positionFloatingPanelDefault() {
        val parentW = rootContainer.width
        val parentH = rootContainer.height
        val panelW = floatingPanel.width
        val panelH = floatingPanel.height
        if (parentW <= 0 || parentH <= 0 || panelW <= 0 || panelH <= 0) return

        // Ubicación inicial limpia en zona superior abierta, sin cubrir JOY/DISP 2/SALTAR/ADS/DISPARAR/AGACH
        val topBarClear = (40f * resources.displayMetrics.density)
        val aspect = parentW.toFloat() / parentH.toFloat()
        val horizFactor = if (aspect < 1.5f) 0.40f else 0.50f
        floatingPanel.x = (parentW - panelW) * horizFactor
        floatingPanel.y = topBarClear
        panelPositioned = true
        clampFloatingPanel()
    }

    private fun clampFloatingPanel() {
        val parentW = rootContainer.width.toFloat()
        val parentH = rootContainer.height.toFloat()
        val panelW = floatingPanel.width.toFloat()
        val panelH = floatingPanel.height.toFloat()
        if (parentW <= 1f || parentH <= 1f || panelW <= 1f || panelH <= 1f) return

        val pad = (6f * resources.displayMetrics.density)
        val maxX = if (parentW - panelW - pad > pad) parentW - panelW - pad else 0f
        val maxY = if (parentH - panelH - pad > pad) parentH - panelH - pad else 0f
        floatingPanel.x = floatingPanel.x.coerceIn(pad, maxX)
        floatingPanel.y = floatingPanel.y.coerceIn(pad, maxY)
    }

    private fun adjustSelectedScalePct(deltaPct: Int) {
        val idx = editorView.selectedIndex
        val curPct = quantizePct(
            rawPct = (editorView.layout.scale[idx] * 100f).roundToInt(),
            minPct = 40,
            maxPct = 160,
            step = TouchHudLayout.SCALE_STEP_PCT
        )
        val nextPct = (curPct + deltaPct).coerceIn(40, 160)
        if (nextPct != curPct) {
            editorView.setSelectedScale(nextPct / 100f)
            markDirty()
            syncControlsPanel(idx)
        }
    }

    private fun adjustSelectedAlphaPct(deltaPct: Int) {
        val idx = editorView.selectedIndex
        val curPct = quantizePct(
            rawPct = (editorView.layout.alpha[idx] * 100f).roundToInt(),
            minPct = 10,
            maxPct = 100,
            step = TouchHudLayout.ALPHA_STEP_PCT
        )
        val nextPct = (curPct + deltaPct).coerceIn(10, 100)
        if (nextPct != curPct) {
            editorView.setSelectedAlpha(nextPct / 100f)
            markDirty()
            syncControlsPanel(idx)
        }
    }

    private fun quantizePct(rawPct: Int, minPct: Int, maxPct: Int, step: Int): Int {
        val clamped = rawPct.coerceIn(minPct, maxPct)
        val rounded = ((clamped + step / 2) / step) * step
        return rounded.coerceIn(minPct, maxPct)
    }

    private fun markDirty() {
        if (!hasUnsavedChanges) {
            hasUnsavedChanges = true
            syncSnapChip()
        }
    }

    private fun syncSnapChip() {
        val snapOn = editorView.layout.snapToGrid
        snapBtn.text = if (snapOn) "SNAP ON" else "SNAP OFF"
        snapBtn.setBackgroundResource(
            if (snapOn) R.drawable.bg_hud_btn_primary else R.drawable.bg_stepper_btn
        )
        snapBtn.setTextColor(if (snapOn) Color.WHITE else Color.rgb(185, 194, 218))
        val gridTxt = if (snapOn) "GRID FINO" else "LIBRE"
        statusLabel.text = if (hasUnsavedChanges) "$gridTxt · SIN GUARDAR" else "$gridTxt · LISTO"
        statusLabel.setTextColor(
            if (hasUnsavedChanges) Color.rgb(255, 209, 128) else Color.rgb(184, 192, 214)
        )
    }

    private fun syncControlsPanel(index: Int) {
        val safeIdx = index.coerceIn(0, TouchHudLayout.CTRL_COUNT - 1)
        val shortName = TouchHudLayout.CONTROL_SHORT_LABELS[safeIdx]
        val scalePct = (editorView.layout.scale[safeIdx] * 100f).roundToInt().coerceIn(40, 160)
        val alphaPct = (editorView.layout.alpha[safeIdx] * 100f).roundToInt().coerceIn(10, 100)
        val isEnabled = editorView.layout.enabled[safeIdx]

        selectedLabel.text = if (isEnabled) shortName else "$shortName · OFF"
        selectedLabel.setTextColor(if (isEnabled) Color.rgb(242, 244, 250) else Color.rgb(218, 160, 170))
        scaleLabel.text = "$scalePct%"
        alphaLabel.text = "$alphaPct%"

        visibleBtn.text = if (isEnabled) "VISIBLE" else "OCULTO"
        visibleBtn.setBackgroundResource(
            if (isEnabled) R.drawable.bg_hud_btn_primary else R.drawable.bg_hud_btn_off
        )
        visibleBtn.setTextColor(if (isEnabled) Color.WHITE else Color.rgb(242, 205, 210))
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        SoundManager.releaseRef()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveFullscreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private class HudEditorCanvasView(
        context: Context,
        private val onControlSelected: (Int) -> Unit,
        private val onControlMoved: () -> Unit
    ) : View(context) {

        val layout: TouchHudLayout = TouchHudLayout()
        var selectedIndex: Int = TouchHudLayout.CTRL_FIRE
            private set

        private var viewW: Float = 1f
        private var viewH: Float = 1f
        private var dragPointerId: Int = MotionEvent.INVALID_POINTER_ID
        private var draggingIndex: Int = -1
        private var dragOffsetX: Float = 0f
        private var dragOffsetY: Float = 0f

        // Buffers preasignados para renderizar la cuadrícula fina con drawLines (cero allocs en onDraw)
        private var minorGridLines: FloatArray = FloatArray(0)
        private var majorGridLines: FloatArray = FloatArray(0)
        private var minorGridFloatCount: Int = 0
        private var majorGridFloatCount: Int = 0

        private val arenaSkyPaint = Paint().apply {
            color = Color.rgb(14, 16, 24)
            style = Paint.Style.FILL
        }
        private val arenaFloorPaint = Paint().apply {
            color = Color.rgb(22, 24, 32)
            style = Paint.Style.FILL
        }
        private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 62, 66, 152)
            strokeWidth = 2f
        }
        private val gridMinorPaint = Paint().apply {
            color = Color.argb(30, 148, 162, 214)
            strokeWidth = 1f
        }
        private val gridMajorPaint = Paint().apply {
            color = Color.argb(66, 162, 178, 232)
            strokeWidth = 1.4f
        }
        private val centerAxisPaint = Paint().apply {
            color = Color.argb(95, 118, 138, 224)
            strokeWidth = 1.6f
        }
        private val dragGuidePaint = Paint().apply {
            color = Color.argb(145, 148, 206, 255)
            strokeWidth = 1.5f
        }
        private val borderWarnPaint = Paint().apply {
            color = Color.argb(85, 72, 76, 168)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 11, 10)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(66, 72, 178)
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        private val hiddenRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 198, 136, 146)
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        private val selectedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(168, 212, 255)
            style = Paint.Style.STROKE
            strokeWidth = 4.2f
        }
        private val selectedHiddenRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 190, 202)
            style = Paint.Style.STROKE
            strokeWidth = 3.8f
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val subLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 240, 178, 188)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 240, 248, 255)
            strokeWidth = 2.4f
        }

        fun setSelectedScale(scale: Float) {
            layout.scale[selectedIndex] = scale.coerceIn(TouchHudLayout.MIN_SCALE, TouchHudLayout.MAX_SCALE)
            layout.clampControlNormalized(selectedIndex, viewW, viewH, false)
            invalidate()
        }

        fun setSelectedAlpha(alpha: Float) {
            layout.alpha[selectedIndex] = alpha.coerceIn(TouchHudLayout.MIN_ALPHA, TouchHudLayout.MAX_ALPHA)
            invalidate()
        }

        fun setSelectedEnabled(enabled: Boolean) {
            layout.enabled[selectedIndex] = enabled
            invalidate()
        }

        fun resolveAndRedraw() {
            layout.resolvePixels(viewW, viewH)
            invalidate()
        }

        fun clampAllToBounds() {
            layout.resolvePixels(viewW, viewH)
        }

        private fun rebuildGridBuffers(w: Float, h: Float) {
            val step = TouchHudLayout.GRID_STEP
            val maxCells = (1f / step).roundToInt()
            val maxLines = (maxCells + 2) * 2
            val needed = maxLines * 4
            if (minorGridLines.size < needed) {
                minorGridLines = FloatArray(needed)
            }
            if (majorGridLines.size < needed) {
                majorGridLines = FloatArray(needed)
            }

            var minorIdx = 0
            var majorIdx = 0
            val majorEvery = TouchHudLayout.GRID_MAJOR_EVERY
            for (c in 1 until maxCells) {
                val frac = c * step
                val isMajor = (c % majorEvery) == 0
                val px = frac * w
                val py = frac * h
                if (isMajor) {
                    majorGridLines[majorIdx++] = px
                    majorGridLines[majorIdx++] = 0f
                    majorGridLines[majorIdx++] = px
                    majorGridLines[majorIdx++] = h
                    majorGridLines[majorIdx++] = 0f
                    majorGridLines[majorIdx++] = py
                    majorGridLines[majorIdx++] = w
                    majorGridLines[majorIdx++] = py
                } else {
                    minorGridLines[minorIdx++] = px
                    minorGridLines[minorIdx++] = 0f
                    minorGridLines[minorIdx++] = px
                    minorGridLines[minorIdx++] = h
                    minorGridLines[minorIdx++] = 0f
                    minorGridLines[minorIdx++] = py
                    minorGridLines[minorIdx++] = w
                    minorGridLines[minorIdx++] = py
                }
            }
            minorGridFloatCount = minorIdx
            majorGridFloatCount = majorIdx
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            viewW = w.toFloat()
            viewH = h.toFloat()
            layout.resolvePixels(viewW, viewH)
            rebuildGridBuffers(viewW, viewH)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // Fondo de referencia tipo arena
            val horizonY = viewH * 0.52f
            val midX = viewW * 0.5f
            val midY = viewH * 0.5f
            canvas.drawRect(0f, 0f, viewW, horizonY, arenaSkyPaint)
            canvas.drawRect(0f, horizonY, viewW, viewH, arenaFloorPaint)
            canvas.drawLine(0f, horizonY, viewW, horizonY, horizonPaint)

            // Cuadrícula de precisión precalculada (líneas menores y principales cada 4 celdas)
            if (layout.snapToGrid) {
                if (minorGridFloatCount > 0) {
                    canvas.drawLines(minorGridLines, 0, minorGridFloatCount, gridMinorPaint)
                }
                if (majorGridFloatCount > 0) {
                    canvas.drawLines(majorGridLines, 0, majorGridFloatCount, gridMajorPaint)
                }
            } else if (majorGridFloatCount > 0) {
                canvas.drawLines(majorGridLines, 0, majorGridFloatCount, gridMinorPaint)
            }

            // Ejes centrales de simetría
            canvas.drawLine(midX, 0f, midX, viewH, centerAxisPaint)
            canvas.drawLine(0f, midY, viewW, midY, centerAxisPaint)

            // Guías activas sobre el control arrastrado
            if (draggingIndex >= 0) {
                val dx = layout.cx[draggingIndex]
                val dy = layout.cy[draggingIndex]
                canvas.drawLine(dx, 0f, dx, viewH, dragGuidePaint)
                canvas.drawLine(0f, dy, viewW, dy, dragGuidePaint)
            }

            // Marco de bordes seguros
            val pad = min(viewW, viewH) * 0.022f
            canvas.drawRect(pad, pad, viewW - pad, viewH - pad, borderWarnPaint)

            // Mira central de referencia
            val arm = min(viewW, viewH) * 0.022f
            canvas.drawLine(midX - arm, midY, midX - arm * 0.35f, midY, crosshairPaint)
            canvas.drawLine(midX + arm * 0.35f, midY, midX + arm, midY, crosshairPaint)
            canvas.drawLine(midX, midY - arm, midX, midY - arm * 0.35f, crosshairPaint)
            canvas.drawLine(midX, midY + arm * 0.35f, midX, midY + arm, crosshairPaint)

            // Dibujar todos los controles (los ocultos siguen visibles/seleccionables con contorno tenue discontinuo)
            for (i in 0 until TouchHudLayout.CTRL_COUNT) {
                val x = layout.cx[i]
                val y = layout.cy[i]
                val r = layout.radius[i]
                val rawAlpha = (layout.alpha[i] * 255f).toInt().coerceIn(32, 255)
                val isSelected = i == selectedIndex
                val isCtrlEnabled = layout.enabled[i]

                fillPaint.color = if (i == TouchHudLayout.CTRL_FIRE || i == TouchHudLayout.CTRL_FIRE_SECONDARY) {
                    Color.rgb(38, 22, 34)
                } else {
                    Color.rgb(12, 13, 18)
                }

                if (isCtrlEnabled) {
                    val visAlpha = rawAlpha.coerceAtLeast(68)
                    fillPaint.alpha = (visAlpha * 0.78f).toInt()
                    ringPaint.alpha = visAlpha
                    labelPaint.alpha = visAlpha
                    canvas.drawCircle(x, y, r, fillPaint)
                    canvas.drawCircle(x, y, r, if (isSelected) selectedRingPaint else ringPaint)
                    if (i == TouchHudLayout.CTRL_JOYSTICK) {
                        canvas.drawCircle(x, y, r * 0.38f, ringPaint)
                    }
                    labelPaint.textSize = (r * 0.30f).coerceAtLeast(11f)
                    val textOffsetY = (labelPaint.descent() + labelPaint.ascent()) * 0.5f
                    canvas.drawText(TouchHudLayout.CONTROL_SHORT_LABELS[i], x, y - textOffsetY, labelPaint)
                } else {
                    fillPaint.alpha = 52
                    hiddenRingPaint.alpha = 140
                    labelPaint.alpha = 155
                    canvas.drawCircle(x, y, r, fillPaint)
                    canvas.drawCircle(x, y, r, if (isSelected) selectedHiddenRingPaint else hiddenRingPaint)
                    if (i == TouchHudLayout.CTRL_JOYSTICK) {
                        canvas.drawCircle(x, y, r * 0.38f, hiddenRingPaint)
                    }
                    labelPaint.textSize = (r * 0.28f).coerceAtLeast(10f)
                    val textOffsetY = (labelPaint.descent() + labelPaint.ascent()) * 0.5f
                    canvas.drawText(TouchHudLayout.CONTROL_SHORT_LABELS[i], x, y - r * 0.14f - textOffsetY, labelPaint)
                    subLabelPaint.textSize = (r * 0.21f).coerceAtLeast(8.5f)
                    val subOffsetY = (subLabelPaint.descent() + subLabelPaint.ascent()) * 0.5f
                    canvas.drawText("OCULTO", x, y + r * 0.24f - subOffsetY, subLabelPaint)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (dragPointerId != MotionEvent.INVALID_POINTER_ID) {
                        return false
                    }
                    val idx = event.actionIndex
                    val pid = event.getPointerId(idx)
                    val x = event.getX(idx)
                    val y = event.getY(idx)
                    val hit = layout.findControlAtIncludingDisabled(x, y)
                    if (hit >= 0) {
                        selectedIndex = hit
                        draggingIndex = hit
                        dragPointerId = pid
                        dragOffsetX = layout.cx[hit] - x
                        dragOffsetY = layout.cy[hit] - y
                        onControlSelected(hit)
                        invalidate()
                        return true
                    }
                    return false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (dragPointerId != MotionEvent.INVALID_POINTER_ID && draggingIndex >= 0 && viewW > 1f && viewH > 1f) {
                        val pIdx = event.findPointerIndex(dragPointerId)
                        if (pIdx >= 0) {
                            val x = event.getX(pIdx)
                            val y = event.getY(pIdx)
                            layout.xNorm[draggingIndex] = (x + dragOffsetX) / viewW
                            layout.yNorm[draggingIndex] = (y + dragOffsetY) / viewH
                            layout.clampControlNormalized(draggingIndex, viewW, viewH, layout.snapToGrid)
                            onControlMoved()
                            invalidate()
                            return true
                        }
                    }
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == dragPointerId) {
                        finishControlDrag()
                        return true
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragPointerId != MotionEvent.INVALID_POINTER_ID) {
                        finishControlDrag()
                        performClick()
                    }
                    return true
                }
            }
            return true
        }

        private fun finishControlDrag() {
            if (draggingIndex >= 0) {
                layout.clampControlNormalized(draggingIndex, viewW, viewH, layout.snapToGrid)
            }
            dragPointerId = MotionEvent.INVALID_POINTER_ID
            draggingIndex = -1
            invalidate()
        }

        override fun performClick(): Boolean {
            return super.performClick()
        }
    }
}
