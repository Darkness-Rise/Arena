package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * Fondo táctico oscuro con degradado sutil, halo superior y cuadrícula ligera.
 * Compatible con API 19 y cero asignaciones durante `onDraw`.
 */
class MenuGridBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val basePaint = Paint(Paint.DITHER_FLAG)
    private val topGlowPaint = Paint(Paint.DITHER_FLAG)
    private val rightGlowPaint = Paint(Paint.DITHER_FLAG)
    private val minorGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x10FFFFFF
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }
    private val majorGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1F8A93C8
        strokeWidth = 1.2f
        style = Paint.Style.STROKE
    }
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2A5B57D8
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }
    private val vignettePaint = Paint(Paint.DITHER_FLAG)

    private var gridStepPx: Float = 28f * resources.displayMetrics.density
    private var horizonY: Float = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()

        val density = resources.displayMetrics.density
        gridStepPx = (26f * density).coerceIn(22f, 52f)
        horizonY = hf * 0.25f

        basePaint.shader = LinearGradient(
            0f, 0f, 0f, hf,
            intArrayOf(0xFF0A0B12.toInt(), 0xFF101321.toInt(), 0xFF090A0F.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )

        topGlowPaint.shader = RadialGradient(
            wf * 0.50f, hf * 0.08f, wf * 0.42f,
            intArrayOf(0x364E4AC8, 0x142D2B8C, 0x00000000),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        rightGlowPaint.shader = RadialGradient(
            wf * 0.80f, hf * 0.56f, hf * 0.62f,
            intArrayOf(0x2E3F449C, 0x1222264D, 0x00000000),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        vignettePaint.shader = RadialGradient(
            wf * 0.50f, hf * 0.50f, wf * 0.68f,
            intArrayOf(0x00000000, 0x00000000, 0x6E040508),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, basePaint)
        canvas.drawRect(0f, 0f, w, h, topGlowPaint)
        canvas.drawRect(0f, 0f, w, h, rightGlowPaint)

        val step = gridStepPx
        var col = 0
        var x = 0f
        while (x <= w) {
            val paint = if ((col and 3) == 0) majorGridPaint else minorGridPaint
            canvas.drawLine(x, 0f, x, h, paint)
            x += step
            col++
        }

        var row = 0
        var y = 0f
        while (y <= h) {
            val paint = if ((row and 3) == 0) majorGridPaint else minorGridPaint
            canvas.drawLine(0f, y, w, y, paint)
            y += step
            row++
        }

        canvas.drawLine(w * 0.06f, horizonY, w * 0.94f, horizonY, horizonPaint)
        canvas.drawRect(0f, 0f, w, h, vignettePaint)
    }
}
