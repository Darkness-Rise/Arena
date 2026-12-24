package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Vista previa cenital ligera (2D Canvas, API 19) del mapa seleccionado en Crear Sala.
 * No asigna objetos en `onDraw` para mantener fluidez incluso en dispositivos Android 4.4.2.
 */
class MapPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var mapId: MapId = MapId.ARENA_CORE
    private var gameMode: GameMode = GameMode.FFA_SKIRMISH

    private val outerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF0B0B0A.toInt()
    }
    private val floorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF101218.toInt()
    }
    private val gridPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0xFF1A1D28.toInt()
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0xFF3E4460.toInt()
    }
    private val wallPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF343A52.toInt()
    }
    private val wallOutlinePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0xFF4F5778.toInt()
    }
    private val coverPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF4A5372.toInt()
    }
    private val centerPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF2D2B8C.toInt()
    }
    private val centerStrokePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = 0xFF6B68EC.toInt()
    }
    private val alphaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF4D80F0.toInt()
    }
    private val bravoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFE05260.toInt()
    }
    private val ffaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF8C97EC.toInt()
    }
    private val spawnRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f
        color = 0xAAFFFFFF.toInt()
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xCC161822.toInt()
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD0D6E4.toInt()
        textAlign = Paint.Align.RIGHT
        textSize = 10f * resources.displayMetrics.density
    }

    private val mapRect = RectF()
    private val boxRect = RectF()
    private val badgeRect = RectF()
    private val spawnRadiusPx = 3.2f * resources.displayMetrics.density

    fun setMapAndMode(selectedMap: MapId, selectedMode: GameMode) {
        if (mapId == selectedMap && gameMode == selectedMode) return
        mapId = selectedMap
        gameMode = selectedMode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 4f || h <= 4f) return

        canvas.drawRect(0f, 0f, w, h, outerBgPaint)

        val spec = ArenaMapData.specFor(mapId)
        val worldW = spec.halfX * 2f
        val worldH = spec.halfZ * 2f

        val pad = 8f * resources.displayMetrics.density
        val availW = (w - pad * 2f).coerceAtLeast(10f)
        val availH = (h - pad * 2f).coerceAtLeast(10f)

        // Rotamos 90° la vista cenital en paisaje (Z como eje horizontal, X como vertical)
        // para aprovechar mejor el recuadro panorámico sin encoger el mapa.
        val scaleX = availW / worldH
        val scaleY = availH / worldW
        val scale = if (scaleX < scaleY) scaleX else scaleY

        val drawW = worldH * scale
        val drawH = worldW * scale
        val left = (w - drawW) * 0.5f
        val top = (h - drawH) * 0.5f
        val right = left + drawW
        val bottom = top + drawH
        mapRect.set(left, top, right, bottom)

        canvas.drawRect(mapRect, floorPaint)

        // Rejilla táctica ligera (cada 6 metros aprox.)
        val stepWorld = 6.0f
        var gz = -spec.halfZ + stepWorld
        while (gz < spec.halfZ) {
            val px = left + (gz + spec.halfZ) * scale
            canvas.drawLine(px, top, px, bottom, gridPaint)
            gz += stepWorld
        }
        var gx = -spec.halfX + stepWorld
        while (gx < spec.halfX) {
            val py = top + (gx + spec.halfX) * scale
            canvas.drawLine(left, py, right, py, gridPaint)
            gx += stepWorld
        }

        // Obstáculos y coberturas según estilo
        val obstacles = spec.obstacles
        for (i in obstacles.indices) {
            val obs = obstacles[i]
            val bx0 = left + (obs.minZ + spec.halfZ) * scale
            val bx1 = left + (obs.maxZ + spec.halfZ) * scale
            val by0 = top + (obs.minX + spec.halfX) * scale
            val by1 = top + (obs.maxX + spec.halfX) * scale
            boxRect.set(bx0, by0, bx1, by1)

            when (obs.style) {
                ArenaMapData.STYLE_CENTER -> {
                    canvas.drawRect(boxRect, centerPaint)
                    canvas.drawRect(boxRect, centerStrokePaint)
                }
                ArenaMapData.STYLE_WALL -> {
                    canvas.drawRect(boxRect, wallPaint)
                    canvas.drawRect(boxRect, wallOutlinePaint)
                }
                else -> {
                    canvas.drawRect(boxRect, coverPaint)
                }
            }
        }

        // Marcadores de spawn según modo
        if (gameMode.allowsTeams) {
            val alphaSpawns = spec.alphaSpawns
            for (i in alphaSpawns.indices) {
                val sp = alphaSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, spawnRadiusPx, alphaPaint)
                canvas.drawCircle(sx, sy, spawnRadiusPx, spawnRingPaint)
            }
            val bravoSpawns = spec.bravoSpawns
            for (i in bravoSpawns.indices) {
                val sp = bravoSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, spawnRadiusPx, bravoPaint)
                canvas.drawCircle(sx, sy, spawnRadiusPx, spawnRingPaint)
            }
        } else {
            val ffaSpawns = spec.ffaSpawns
            for (i in ffaSpawns.indices) {
                val sp = ffaSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, spawnRadiusPx, ffaPaint)
                canvas.drawCircle(sx, sy, spawnRadiusPx, spawnRingPaint)
            }
        }

        // Marco exterior del mapa
        canvas.drawRect(mapRect, borderPaint)

        // Etiqueta compacta con dimensiones del mapa sin asignar strings nuevos
        val dimText = mapId.dimensionsLabel
        val textW = badgeTextPaint.measureText(dimText)
        val badgePadH = 5f * resources.displayMetrics.density
        val badgePadV = 3f * resources.displayMetrics.density
        val textH = badgeTextPaint.textSize
        badgeRect.set(
            right - textW - badgePadH * 2f - 4f,
            bottom - textH - badgePadV * 2f - 4f,
            right - 4f,
            bottom - 4f
        )
        canvas.drawRoundRect(badgeRect, 3f, 3f, badgeBgPaint)
        canvas.drawText(
            dimText,
            badgeRect.right - badgePadH,
            badgeRect.bottom - badgePadV - 1f,
            badgeTextPaint
        )
    }
}
