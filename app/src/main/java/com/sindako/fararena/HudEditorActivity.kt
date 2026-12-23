package com.sindako.fararena

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

/**
 * Editor visual del HUD táctil estilo Blood Strike.
 *
 * Permite arrastrar cada botón, ajustar escala y opacidad con cuadrícula/snap opcional,
 * y valida bordes para que ningún control quede fuera de pantalla en API 19.
 */
class HudEditorActivity : Activity() {

    private lateinit var editorView: HudEditorCanvasView
    private lateinit var selectedLabel: TextView
    private lateinit var scaleLabel: TextView
    private lateinit var alphaLabel: TextView
    private lateinit var scaleSeek: SeekBar
    private lateinit var alphaSeek: SeekBar
    private lateinit var snapCheck: CheckBox
    private var updatingSliders: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_hud_editor)

        selectedLabel = findViewById(R.id.tv_hud_selected)
        scaleLabel = findViewById(R.id.tv_hud_scale)
        alphaLabel = findViewById(R.id.tv_hud_alpha)
        scaleSeek = findViewById(R.id.sb_hud_scale)
        alphaSeek = findViewById(R.id.sb_hud_alpha)
        snapCheck = findViewById(R.id.cb_hud_snap)

        val host = findViewById<FrameLayout>(R.id.hud_editor_canvas_host)
        editorView = HudEditorCanvasView(this) { idx ->
            syncControlsPanel(idx)
        }
        HudPrefs.loadInto(this, editorView.layout)
        host.addView(
            editorView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        snapCheck.isChecked = editorView.layout.snapToGrid
        snapCheck.setOnCheckedChangeListener { _, isChecked ->
            editorView.layout.snapToGrid = isChecked
            editorView.invalidate()
        }

        // Scale SeekBar: 0..95 => 65%..160%
        scaleSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (updatingSliders) return
                val pct = 65 + progress
                val sc = pct / 100f
                scaleLabel.text = "Escala: $pct%"
                editorView.setSelectedScale(sc)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Alpha SeekBar: 0..75 => 25%..100%
        alphaSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (updatingSliders) return
                val pct = 25 + progress
                val al = pct / 100f
                alphaLabel.text = "Opacidad: $pct%"
                editorView.setSelectedAlpha(al)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        findViewById<Button>(R.id.btn_hud_reset).setOnClickListener {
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
            syncControlsPanel(editorView.selectedIndex)
            Toast.makeText(this, "HUD restablecido", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btn_hud_cancel).setOnClickListener {
            finish()
        }

        findViewById<Button>(R.id.btn_hud_save).setOnClickListener {
            editorView.clampAllToBounds()
            HudPrefs.saveFrom(this, editorView.layout)
            Toast.makeText(this, "Diseño de HUD guardado", Toast.LENGTH_SHORT).show()
            finish()
        }

        syncControlsPanel(editorView.selectedIndex)
        applyImmersiveFullscreen()
    }

    private fun syncControlsPanel(index: Int) {
        val safeIdx = index.coerceIn(0, TouchHudLayout.CTRL_COUNT - 1)
        val name = TouchHudLayout.CONTROL_DISPLAY_NAMES[safeIdx]
        val scalePct = (editorView.layout.scale[safeIdx] * 100f).toInt().coerceIn(65, 160)
        val alphaPct = (editorView.layout.alpha[safeIdx] * 100f).toInt().coerceIn(25, 100)

        updatingSliders = true
        selectedLabel.text = "Control: $name (arrastra para mover)"
        scaleSeek.progress = scalePct - 65
        scaleLabel.text = "Escala: $scalePct%"
        alphaSeek.progress = alphaPct - 25
        alphaLabel.text = "Opacidad: $alphaPct%"
        updatingSliders = false
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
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
        private val onControlSelected: (Int) -> Unit
    ) : View(context) {

        val layout: TouchHudLayout = TouchHudLayout()
        var selectedIndex: Int = TouchHudLayout.CTRL_FIRE
            private set

        private var viewW: Float = 1f
        private var viewH: Float = 1f
        private var draggingIndex: Int = -1
        private var dragOffsetX: Float = 0f
        private var dragOffsetY: Float = 0f

        private val arenaSkyPaint = Paint().apply {
            color = Color.rgb(15, 17, 26)
            style = Paint.Style.FILL
        }
        private val arenaFloorPaint = Paint().apply {
            color = Color.rgb(24, 26, 34)
            style = Paint.Style.FILL
        }
        private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(130, 45, 43, 140)
            strokeWidth = 2f
        }
        private val gridPaint = Paint().apply {
            color = Color.argb(46, 150, 162, 210)
            strokeWidth = 1f
        }
        private val borderWarnPaint = Paint().apply {
            color = Color.argb(80, 45, 43, 140)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 11, 10)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 43, 140)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val selectedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(168, 212, 255)
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val crosshairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 240, 248, 255)
            strokeWidth = 2.5f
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

        fun resolveAndRedraw() {
            layout.resolvePixels(viewW, viewH)
            invalidate()
        }

        fun clampAllToBounds() {
            layout.resolvePixels(viewW, viewH)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            viewW = w.toFloat()
            viewH = h.toFloat()
            layout.resolvePixels(viewW, viewH)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // Fondo de previsualización tipo arena
            val horizonY = viewH * 0.52f
            canvas.drawRect(0f, 0f, viewW, horizonY, arenaSkyPaint)
            canvas.drawRect(0f, horizonY, viewW, viewH, arenaFloorPaint)
            canvas.drawLine(0f, horizonY, viewW, horizonY, horizonPaint)

            // Líneas de perspectiva de suelo
            val midX = viewW * 0.5f
            for (k in -4..4) {
                canvas.drawLine(
                    midX + k * viewW * 0.04f,
                    horizonY,
                    midX + k * viewW * 0.22f,
                    viewH,
                    gridPaint
                )
            }

            // Cuadrícula de snap opcional
            if (layout.snapToGrid) {
                var gx = TouchHudLayout.GRID_STEP * 2f
                while (gx < 1f) {
                    val px = gx * viewW
                    canvas.drawLine(px, 0f, px, viewH, gridPaint)
                    gx += TouchHudLayout.GRID_STEP * 2f
                }
                var gy = TouchHudLayout.GRID_STEP * 2f
                while (gy < 1f) {
                    val py = gy * viewH
                    canvas.drawLine(0f, py, viewW, py, gridPaint)
                    gy += TouchHudLayout.GRID_STEP * 2f
                }
            }

            // Marco de bordes seguros
            val pad = min(viewW, viewH) * 0.022f
            canvas.drawRect(pad, pad, viewW - pad, viewH - pad, borderWarnPaint)

            // Mira central de referencia
            val arm = min(viewW, viewH) * 0.022f
            val cy = viewH * 0.5f
            canvas.drawLine(midX - arm, cy, midX - arm * 0.35f, cy, crosshairPaint)
            canvas.drawLine(midX + arm * 0.35f, cy, midX + arm, cy, crosshairPaint)
            canvas.drawLine(midX, cy - arm, midX, cy - arm * 0.35f, crosshairPaint)
            canvas.drawLine(midX, cy + arm * 0.35f, midX, cy + arm, crosshairPaint)

            // Dibujar todos los controles
            for (i in 0 until TouchHudLayout.CTRL_COUNT) {
                val x = layout.cx[i]
                val y = layout.cy[i]
                val r = layout.radius[i]
                val a = (layout.alpha[i] * 255f).toInt().coerceIn(64, 255)
                val isSelected = i == selectedIndex

                fillPaint.color = if (i == TouchHudLayout.CTRL_FIRE) {
                    Color.rgb(36, 22, 34)
                } else {
                    Color.rgb(11, 11, 10)
                }
                fillPaint.alpha = (a * 0.78f).toInt()
                ringPaint.alpha = a
                labelPaint.alpha = a
                labelPaint.textSize = r * 0.28f

                canvas.drawCircle(x, y, r, fillPaint)
                canvas.drawCircle(x, y, r, if (isSelected) selectedRingPaint else ringPaint)

                if (i == TouchHudLayout.CTRL_JOYSTICK) {
                    canvas.drawCircle(x, y, r * 0.38f, ringPaint)
                }

                val textOffsetY = (labelPaint.descent() + labelPaint.ascent()) * 0.5f
                canvas.drawText(TouchHudLayout.CONTROL_SHORT_LABELS[i], x, y - textOffsetY, labelPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val hit = layout.findControlAt(x, y)
                    if (hit >= 0) {
                        selectedIndex = hit
                        draggingIndex = hit
                        dragOffsetX = layout.cx[hit] - x
                        dragOffsetY = layout.cy[hit] - y
                        onControlSelected(hit)
                        invalidate()
                        return true
                    }
                    return false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (draggingIndex >= 0 && viewW > 1f && viewH > 1f) {
                        layout.xNorm[draggingIndex] = (x + dragOffsetX) / viewW
                        layout.yNorm[draggingIndex] = (y + dragOffsetY) / viewH
                        layout.clampControlNormalized(draggingIndex, viewW, viewH, layout.snapToGrid)
                        invalidate()
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (draggingIndex >= 0) {
                        layout.clampControlNormalized(draggingIndex, viewW, viewH, layout.snapToGrid)
                        draggingIndex = -1
                        invalidate()
                        performClick()
                    }
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            return super.performClick()
        }
    }
}
