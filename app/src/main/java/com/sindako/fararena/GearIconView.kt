package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Icono vectorial ligero de engranaje para el botón de pausa (API 19, cero asignaciones en `onDraw`).
 * Evita inconsistencias de fuentes Unicode en Android 4.4.2.
 */
class GearIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val gearPath: Path = Path()
    private val gearPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(232, 238, 250)
        style = Paint.Style.FILL
    }
    private val holePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(16, 18, 26)
        style = Paint.Style.FILL
    }

    private var cx: Float = 0f
    private var cy: Float = 0f
    private var innerHoleR: Float = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w * 0.5f
        cy = h * 0.5f
        val size = min(w, h).toFloat()
        val outerR = size * 0.34f
        val rootR = size * 0.25f
        innerHoleR = size * 0.13f

        gearPath.reset()
        val teeth = 8
        val step = (Math.PI * 2.0) / (teeth * 4.0)
        for (i in 0 until teeth * 4) {
            val angle = i * step - Math.PI * 0.5
            val phase = i % 4
            val r = if (phase == 1 || phase == 2) outerR else rootR
            val px = cx + (cos(angle) * r).toFloat()
            val py = cy + (sin(angle) * r).toFloat()
            if (i == 0) {
                gearPath.moveTo(px, py)
            } else {
                gearPath.lineTo(px, py)
            }
        }
        gearPath.close()
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        gearPaint.alpha = if (isPressed) 180 else 255
        canvas.drawPath(gearPath, gearPaint)
        canvas.drawCircle(cx, cy, innerHoleR, holePaint)
    }
}
