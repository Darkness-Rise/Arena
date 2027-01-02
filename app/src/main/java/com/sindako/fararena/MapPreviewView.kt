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

    private var mapId: MapId = MapId.SUN_ARENA
    private var gameMode: GameMode = GameMode.FFA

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

    // Pinceles preasignados para vista cenital brillante de SUN_ARENA
    private val sunGrassPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF4FB340.toInt()
    }
    private val sunDirtPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFC2955E.toInt()
    }
    private val sunGridPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = 0xFF449E37.toInt()
    }
    private val sunVehiclePaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF4A3F3B.toInt()
    }
    private val sunVehicleStrokePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = 0xFF282B30.toInt()
    }
    private val sunTowerPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFA87444.toInt()
    }
    private val sunRampPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFC48B54.toInt()
    }
    private val sunContainerPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFD95838.toInt()
    }
    private val sunTreePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF39A331.toInt()
    }
    private val sunCoverPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFE5A124.toInt()
    }
    // Pinceles preasignados para Nexterra Basin (sci-fi + naturaleza, cero allocs)
    private val nexGrassDarkPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF3A8139.toInt()
    }
    private val nexGrassLightPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF5AAD4D.toInt()
    }
    private val nexPadPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF5D6773.toInt()
    }
    private val nexTechPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFE4E9F0.toInt()
    }
    private val nexCyanStrokePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
        color = 0xFF18C4E0.toInt()
    }
    private val nexModulePaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF18C4E0.toInt()
    }
    private val nexOrangePaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFF27D24.toInt()
    }
    private val nexRockPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFF6B675E.toInt()
    }
    private val nexDirtPaint = Paint().apply {
        style = Paint.Style.FILL
        color = 0xFFB8A683.toInt()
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

        val isSun = mapId == MapId.SUN_ARENA
        val isOpen = mapId == MapId.OPEN_FIELD
        val isNexterra = mapId == MapId.NEXTERRA_BASIN
        val isBrightMap = isSun || isOpen || isNexterra
        canvas.drawRect(mapRect, if (isBrightMap) sunGrassPaint else floorPaint)

        if (isSun) {
            // Caminos de tierra centrales y cruce E-O en vista cenital
            val rdX0 = left + (-3.1f + spec.halfZ) * scale
            val rdX1 = left + (3.1f + spec.halfZ) * scale
            canvas.drawRect(rdX0, top, rdX1, bottom, sunDirtPaint)
            val rdY0 = top + (-3.9f + spec.halfX) * scale
            val rdY1 = top + (3.9f + spec.halfX) * scale
            canvas.drawRect(left, rdY0, right, rdY1, sunDirtPaint)
        } else if (isOpen) {
            // Caminos cruzados de tierra/grava (spawns -> búnker central y flancos) sin allocs
            val rdNsY0 = top + (-4.0f + spec.halfX) * scale
            val rdNsY1 = top + (4.0f + spec.halfX) * scale
            canvas.drawRect(left + (-44.0f + spec.halfZ) * scale, rdNsY0, left + (44.0f + spec.halfZ) * scale, rdNsY1, sunDirtPaint)
            val rdEwX0 = left + (-3.2f + spec.halfZ) * scale
            val rdEwX1 = left + (3.2f + spec.halfZ) * scale
            canvas.drawRect(rdEwX0, top + (-35.0f + spec.halfX) * scale, rdEwX1, top + (35.0f + spec.halfX) * scale, sunDirtPaint)
            // Senderos laterales hacia flancos (vehículos y ruinas)
            val flX0 = left + (-35.0f + spec.halfZ) * scale
            val flX1 = left + (35.0f + spec.halfZ) * scale
            canvas.drawRect(flX0, top + (-29.0f + spec.halfX) * scale, flX1, top + (-24.5f + spec.halfX) * scale, sunDirtPaint)
            canvas.drawRect(flX0, top + (24.5f + spec.halfX) * scale, flX1, top + (29.0f + spec.halfX) * scale, sunDirtPaint)
        } else if (isNexterra) {
            // Franjas de vegetación verde clara y oscura
            canvas.drawRect(left + (-56f + spec.halfZ) * scale, top + (-56f + spec.halfX) * scale, left + (-18f + spec.halfZ) * scale, top + (-18f + spec.halfX) * scale, nexGrassLightPaint)
            canvas.drawRect(left + (18f + spec.halfZ) * scale, top + (18f + spec.halfX) * scale, left + (56f + spec.halfZ) * scale, top + (56f + spec.halfX) * scale, nexGrassLightPaint)
            canvas.drawRect(left + (18f + spec.halfZ) * scale, top + (-56f + spec.halfX) * scale, left + (56f + spec.halfZ) * scale, top + (-18f + spec.halfX) * scale, nexGrassDarkPaint)
            canvas.drawRect(left + (-56f + spec.halfZ) * scale, top + (18f + spec.halfX) * scale, left + (-18f + spec.halfZ) * scale, top + (56f + spec.halfX) * scale, nexGrassDarkPaint)
            // Anillo y ejes de rotación de tierra
            canvas.drawRect(left + (-49f + spec.halfZ) * scale, top + (-49f + spec.halfX) * scale, left + (49f + spec.halfZ) * scale, top + (-44f + spec.halfX) * scale, nexDirtPaint)
            canvas.drawRect(left + (-49f + spec.halfZ) * scale, top + (44f + spec.halfX) * scale, left + (49f + spec.halfZ) * scale, top + (49f + spec.halfX) * scale, nexDirtPaint)
            canvas.drawRect(left + (-49f + spec.halfZ) * scale, top + (-44f + spec.halfX) * scale, left + (-44f + spec.halfZ) * scale, top + (44f + spec.halfX) * scale, nexDirtPaint)
            canvas.drawRect(left + (44f + spec.halfZ) * scale, top + (-44f + spec.halfX) * scale, left + (49f + spec.halfZ) * scale, top + (44f + spec.halfX) * scale, nexDirtPaint)
            canvas.drawRect(left + (-54f + spec.halfZ) * scale, top + (-4.5f + spec.halfX) * scale, left + (54f + spec.halfZ) * scale, top + (4.5f + spec.halfX) * scale, nexDirtPaint)
            canvas.drawRect(left + (-4.5f + spec.halfZ) * scale, top + (-54f + spec.halfX) * scale, left + (4.5f + spec.halfZ) * scale, top + (54f + spec.halfX) * scale, nexDirtPaint)
            // Losas industriales Norte/Sur y plaza central
            canvas.drawRect(left + (-45.5f + spec.halfZ) * scale, top + (-38f + spec.halfX) * scale, left + (-25f + spec.halfZ) * scale, top + (38f + spec.halfX) * scale, nexPadPaint)
            canvas.drawRect(left + (25f + spec.halfZ) * scale, top + (-38f + spec.halfX) * scale, left + (45.5f + spec.halfZ) * scale, top + (38f + spec.halfX) * scale, nexPadPaint)
            boxRect.set(left + (-19f + spec.halfZ) * scale, top + (-19f + spec.halfX) * scale, left + (19f + spec.halfZ) * scale, top + (19f + spec.halfX) * scale)
            canvas.drawRect(boxRect, nexPadPaint)
            canvas.drawRect(boxRect, nexCyanStrokePaint)
        }

        // Rejilla táctica ligera (cada 6 m o 12 m en campo abierto)
        val activeGridPaint = if (isBrightMap) sunGridPaint else gridPaint
        val stepWorld = if (worldW > 45f) 12.0f else 6.0f
        var gz = -spec.halfZ + stepWorld
        while (gz < spec.halfZ) {
            val px = left + (gz + spec.halfZ) * scale
            canvas.drawLine(px, top, px, bottom, activeGridPaint)
            gz += stepWorld
        }
        var gx = -spec.halfX + stepWorld
        while (gx < spec.halfX) {
            val py = top + (gx + spec.halfX) * scale
            canvas.drawLine(left, py, right, py, activeGridPaint)
            gx += stepWorld
        }

        // Rampas escalables (si el mapa las posee)
        val ramps = spec.ramps
        for (i in ramps.indices) {
            val rmp = ramps[i]
            val rx0 = left + (rmp.minZ + spec.halfZ) * scale
            val rx1 = left + (rmp.maxZ + spec.halfZ) * scale
            val ry0 = top + (rmp.minX + spec.halfX) * scale
            val ry1 = top + (rmp.maxX + spec.halfX) * scale
            boxRect.set(rx0, ry0, rx1, ry1)
            canvas.drawRect(boxRect, sunRampPaint)
            canvas.drawRect(boxRect, wallOutlinePaint)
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
                ArenaMapData.STYLE_VEHICLE -> {
                    canvas.drawRect(boxRect, sunVehiclePaint)
                    canvas.drawRect(boxRect, sunVehicleStrokePaint)
                }
                ArenaMapData.STYLE_TOWER -> {
                    canvas.drawRect(boxRect, sunTowerPaint)
                    canvas.drawRect(boxRect, sunVehicleStrokePaint)
                }
                ArenaMapData.STYLE_TREE -> {
                    val cx = (bx0 + bx1) * 0.5f
                    val cy = (by0 + by1) * 0.5f
                    canvas.drawCircle(cx, cy, if (isNexterra) spawnRadiusPx * 1.15f else spawnRadiusPx * 1.45f, sunTreePaint)
                }
                ArenaMapData.STYLE_TECH -> {
                    canvas.drawRect(boxRect, nexTechPaint)
                    canvas.drawRect(boxRect, nexCyanStrokePaint)
                }
                ArenaMapData.STYLE_MODULE -> {
                    canvas.drawRect(boxRect, nexModulePaint)
                    canvas.drawRect(boxRect, wallOutlinePaint)
                }
                ArenaMapData.STYLE_ROCK -> {
                    canvas.drawRect(boxRect, nexRockPaint)
                }
                ArenaMapData.STYLE_WALL -> {
                    canvas.drawRect(boxRect, if (isNexterra) nexOrangePaint else if (isBrightMap) sunContainerPaint else wallPaint)
                    canvas.drawRect(boxRect, wallOutlinePaint)
                }
                else -> {
                    canvas.drawRect(boxRect, if (isBrightMap) sunCoverPaint else coverPaint)
                }
            }
        }

        // Marcadores de spawn según modo (en BR se muestran los 20 spawns perimetrales)
        val dotRadius = if (gameMode == GameMode.BR) spawnRadiusPx * 0.72f else spawnRadiusPx
        if (gameMode.allowsTeams && gameMode != GameMode.BR) {
            val alphaSpawns = spec.alphaSpawns
            for (i in alphaSpawns.indices) {
                val sp = alphaSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, dotRadius, alphaPaint)
                canvas.drawCircle(sx, sy, dotRadius, spawnRingPaint)
            }
            val bravoSpawns = spec.bravoSpawns
            for (i in bravoSpawns.indices) {
                val sp = bravoSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, dotRadius, bravoPaint)
                canvas.drawCircle(sx, sy, dotRadius, spawnRingPaint)
            }
        } else {
            val ffaSpawns = spec.ffaSpawns
            for (i in ffaSpawns.indices) {
                val sp = ffaSpawns[i]
                val sx = left + (sp.z + spec.halfZ) * scale
                val sy = top + (sp.x + spec.halfX) * scale
                canvas.drawCircle(sx, sy, dotRadius, if (gameMode == GameMode.BR) nexOrangePaint else ffaPaint)
                canvas.drawCircle(sx, sy, dotRadius, spawnRingPaint)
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
