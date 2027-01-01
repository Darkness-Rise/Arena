package com.sindako.fararena

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Icono compacto de habilidad activa/semipasiva pegado al HUD inferior de salud (200 HP).
 *
 * Muestra los 3 estados claros (`LISTA`, `ACTIVA`, `ENFRIANDO`) con indicador radial + barra
 * inferior de progreso y contador numérico preasignado (`CharArray`), garantizando compatibilidad
 * API 19, cero asignaciones y cero formateo de strings por frame.
 */
class SkillHudIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density: Float = resources.displayMetrics.density

    private val bgPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_TILE_BG
    }
    private val activeTintPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_ACTIVE_TINT
    }
    private val borderPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = COLOR_READY_ACCENT
    }
    private val sweepOverlayPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_COOLDOWN_SWEEP
    }
    private val ringTrackPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        color = COLOR_TRACK
    }
    private val ringProgressPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.0f * density
        color = COLOR_ACTIVE_ACCENT
    }
    private val barTrackPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_BAR_TRACK
    }
    private val barFillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_READY_ACCENT
    }
    private val glyphStrokePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.8f * density
        color = COLOR_ICON_READY
    }
    private val glyphFillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_ICON_READY
    }
    private val timerBgPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_TIMER_BADGE_BG
    }
    private val timerTextPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_TEXT_ACTIVE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = 9.5f * density
    }

    private val tileRect: RectF = RectF()
    private val ringRect: RectF = RectF()
    private val sweepRect: RectF = RectF()
    private val barRect: RectF = RectF()
    private val barFillRect: RectF = RectF()
    private val timerBadgeRect: RectF = RectF()
    private val iconPath: Path = Path()

    private val secChars: CharArray = CharArray(4)
    private var secLen: Int = 0
    private var lastDisplaySec: Int = -1

    private var skillState: Int = SkillRuntime.STATE_READY
    private var categoryCode: Int = SkillCatalog.SkillCategory.MOVILIDAD.code
    private var categoryColor: Int = SkillCatalog.SkillCategory.MOVILIDAD.accentColor
    private var quantizedProgress: Int = 100
    private var progressNorm: Float = 1f
    private var cornerRadiusPx: Float = 4.5f * density
    private var iconBuiltCategory: Int = -1
    private var builtW: Int = 0
    private var builtH: Int = 0

    fun setSkillState(
        state: Int,
        durationLeftSec: Float,
        durationMaxSec: Float,
        cooldownLeftSec: Float,
        cooldownMaxSec: Float,
        catCode: Int,
        catColor: Int
    ) {
        val safeState = when (state) {
            SkillRuntime.STATE_ACTIVE,
            SkillRuntime.STATE_COOLDOWN -> state
            else -> SkillRuntime.STATE_READY
        }

        val rawProgress: Float
        val displaySec: Int
        when (safeState) {
            SkillRuntime.STATE_ACTIVE -> {
                rawProgress = if (durationMaxSec > 0.01f) {
                    (durationLeftSec / durationMaxSec).coerceIn(0f, 1f)
                } else {
                    1f
                }
                displaySec = ceilSec(durationLeftSec)
            }
            SkillRuntime.STATE_COOLDOWN -> {
                val remRatio = if (cooldownMaxSec > 0.01f) {
                    (cooldownLeftSec / cooldownMaxSec).coerceIn(0f, 1f)
                } else {
                    0f
                }
                // Progreso de recarga de 0 -> 1 mientras baja cooldownRemainingSec
                rawProgress = (1f - remRatio).coerceIn(0f, 1f)
                displaySec = ceilSec(cooldownLeftSec)
            }
            else -> {
                rawProgress = 1f
                displaySec = 0
            }
        }

        val qProg = (rawProgress * 100f + 0.5f).toInt().coerceIn(0, 100)
        val catChanged = categoryCode != catCode || categoryColor != catColor
        val stateChanged = skillState != safeState
        val secChanged = displaySec != lastDisplaySec
        val progChanged = qProg != quantizedProgress

        if (!catChanged && !stateChanged && !secChanged && !progChanged) {
            return
        }

        skillState = safeState
        categoryCode = catCode
        categoryColor = catColor
        quantizedProgress = qProg
        progressNorm = rawProgress

        if (catChanged) {
            rebuildCategoryPathIfNeeded()
        }
        if (secChanged || stateChanged) {
            lastDisplaySec = displaySec
            if (safeState == SkillRuntime.STATE_ACTIVE || safeState == SkillRuntime.STATE_COOLDOWN) {
                writeSecondsChars(displaySec)
            } else {
                secLen = 0
            }
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        builtW = w
        builtH = h
        val pad = 1.2f * density
        tileRect.set(pad, pad, w - pad, h - pad)
        val ringPad = 3.2f * density
        ringRect.set(ringPad, ringPad, w - ringPad, h - ringPad - 2.4f * density)
        sweepRect.set(pad, pad, w - pad, h - pad)
        val barH = 2.4f * density
        val barPadH = 2.6f * density
        val barBottom = h - 2.2f * density
        barRect.set(barPadH, barBottom - barH, w - barPadH, barBottom)
        timerBadgeRect.set(w * 0.14f, h * 0.24f, w * 0.86f, h * 0.74f)
        rebuildCategoryPathIfNeeded(force = true)
    }

    override fun onDraw(canvas: Canvas) {
        if (builtW <= 0 || builtH <= 0) return

        canvas.drawRoundRect(tileRect, cornerRadiusPx, cornerRadiusPx, bgPaint)

        when (skillState) {
            SkillRuntime.STATE_ACTIVE -> {
                canvas.drawRoundRect(tileRect, cornerRadiusPx, cornerRadiusPx, activeTintPaint)
                borderPaint.color = COLOR_ACTIVE_ACCENT
                canvas.drawRoundRect(tileRect, cornerRadiusPx, cornerRadiusPx, borderPaint)

                // Aro radial que se consume en sentido horario durante la duración activa
                canvas.drawOval(ringRect, ringTrackPaint)
                ringProgressPaint.color = COLOR_ACTIVE_ACCENT
                canvas.drawArc(ringRect, -90f, 360f * progressNorm, false, ringProgressPaint)

                drawCategoryEmblem(canvas, COLOR_ACTIVE_ICON, alphaInt = 245)

                // Barra inferior de duración activa
                canvas.drawRect(barRect, barTrackPaint)
                barFillPaint.color = COLOR_ACTIVE_ACCENT
                val fillW = (barRect.width() * progressNorm).coerceAtLeast(0f)
                barFillRect.set(barRect.left, barRect.top, barRect.left + fillW, barRect.bottom)
                canvas.drawRect(barFillRect, barFillPaint)

                if (secLen > 0) {
                    timerTextPaint.textSize = 8.5f * density
                    timerTextPaint.color = COLOR_TEXT_ACTIVE
                    val cx = builtW * 0.5f
                    val cy = builtH * 0.66f
                    canvas.drawRoundRect(timerBadgeRect, 2.5f * density, 2.5f * density, timerBgPaint)
                    canvas.drawText(secChars, 0, secLen, cx, cy, timerTextPaint)
                }
            }
            SkillRuntime.STATE_COOLDOWN -> {
                borderPaint.color = COLOR_COOLDOWN_BORDER
                canvas.drawRoundRect(tileRect, cornerRadiusPx, cornerRadiusPx, borderPaint)

                drawCategoryEmblem(canvas, COLOR_ICON_COOLDOWN, alphaInt = 115)

                // Barrido oscuro restante + arco de progreso de recarga
                val remNorm = (1f - progressNorm).coerceIn(0f, 1f)
                if (remNorm > 0.01f) {
                    canvas.drawArc(sweepRect, -90f, -360f * remNorm, true, sweepOverlayPaint)
                }
                canvas.drawOval(ringRect, ringTrackPaint)
                ringProgressPaint.color = COLOR_COOLDOWN_PROGRESS
                canvas.drawArc(ringRect, -90f, 360f * progressNorm, false, ringProgressPaint)

                // Barra inferior de recarga
                canvas.drawRect(barRect, barTrackPaint)
                barFillPaint.color = COLOR_COOLDOWN_PROGRESS
                val fillW = (barRect.width() * progressNorm).coerceAtLeast(0f)
                barFillRect.set(barRect.left, barRect.top, barRect.left + fillW, barRect.bottom)
                canvas.drawRect(barFillRect, barFillPaint)

                if (secLen > 0) {
                    timerTextPaint.textSize = 9.5f * density
                    timerTextPaint.color = COLOR_TEXT_COOLDOWN
                    val cx = builtW * 0.5f
                    val cy = builtH * 0.58f
                    canvas.drawRoundRect(timerBadgeRect, 2.5f * density, 2.5f * density, timerBgPaint)
                    canvas.drawText(secChars, 0, secLen, cx, cy, timerTextPaint)
                }
            }
            else -> {
                // LISTA: borde verde táctico, emblema nítido y barra llena
                borderPaint.color = COLOR_READY_ACCENT
                canvas.drawRoundRect(tileRect, cornerRadiusPx, cornerRadiusPx, borderPaint)

                drawCategoryEmblem(canvas, categoryColor, alphaInt = 255)

                barFillPaint.color = COLOR_READY_ACCENT
                canvas.drawRect(barRect, barFillPaint)
            }
        }
    }

    private fun drawCategoryEmblem(canvas: Canvas, tint: Int, alphaInt: Int) {
        glyphStrokePaint.color = tint
        glyphStrokePaint.alpha = alphaInt
        glyphFillPaint.color = tint
        glyphFillPaint.alpha = alphaInt
        when (categoryCode) {
            SkillCatalog.SkillCategory.ASALTO.code,
            SkillCatalog.SkillCategory.MAESTRIA_ARMA.code,
            SkillCatalog.SkillCategory.ALL.code -> {
                canvas.drawPath(iconPath, glyphFillPaint)
            }
            SkillCatalog.SkillCategory.SOPORTE.code -> {
                canvas.drawPath(iconPath, glyphFillPaint)
            }
            else -> {
                canvas.drawPath(iconPath, glyphStrokePaint)
            }
        }
    }

    private fun rebuildCategoryPathIfNeeded(force: Boolean = false) {
        if (!force && iconBuiltCategory == categoryCode) return
        if (builtW <= 0 || builtH <= 0) return
        iconBuiltCategory = categoryCode
        iconPath.reset()

        val cx = builtW * 0.5f
        val cy = builtH * 0.45f
        val r = (minOf(builtW, builtH) * 0.25f)

        when (categoryCode) {
            SkillCatalog.SkillCategory.ASALTO.code -> {
                // Rayo táctico
                iconPath.moveTo(cx + r * 0.12f, cy - r * 0.95f)
                iconPath.lineTo(cx - r * 0.55f, cy + r * 0.08f)
                iconPath.lineTo(cx - r * 0.05f, cy + r * 0.08f)
                iconPath.lineTo(cx - r * 0.18f, cy + r * 0.95f)
                iconPath.lineTo(cx + r * 0.55f, cy - r * 0.08f)
                iconPath.lineTo(cx + r * 0.05f, cy - r * 0.08f)
                iconPath.close()
            }
            SkillCatalog.SkillCategory.DEFENSA.code -> {
                // Escudo compacto
                iconPath.moveTo(cx, cy - r * 0.85f)
                iconPath.lineTo(cx + r * 0.72f, cy - r * 0.45f)
                iconPath.lineTo(cx + r * 0.58f, cy + r * 0.35f)
                iconPath.lineTo(cx, cy + r * 0.88f)
                iconPath.lineTo(cx - r * 0.58f, cy + r * 0.35f)
                iconPath.lineTo(cx - r * 0.72f, cy - r * 0.45f)
                iconPath.close()
            }
            SkillCatalog.SkillCategory.RECONOCIMIENTO.code -> {
                // Ojo/radar táctico
                iconPath.moveTo(cx - r * 0.88f, cy)
                iconPath.quadTo(cx, cy - r * 0.75f, cx + r * 0.88f, cy)
                iconPath.quadTo(cx, cy + r * 0.75f, cx - r * 0.88f, cy)
                iconPath.addCircle(cx, cy, r * 0.24f, Path.Direction.CW)
            }
            SkillCatalog.SkillCategory.MOVILIDAD.code -> {
                // Doble chevron >>
                iconPath.moveTo(cx - r * 0.75f, cy - r * 0.62f)
                iconPath.lineTo(cx - r * 0.15f, cy)
                iconPath.lineTo(cx - r * 0.75f, cy + r * 0.62f)
                iconPath.moveTo(cx + r * 0.05f, cy - r * 0.62f)
                iconPath.lineTo(cx + r * 0.68f, cy)
                iconPath.lineTo(cx + r * 0.05f, cy + r * 0.62f)
            }
            SkillCatalog.SkillCategory.SIGILO.code -> {
                // Rombo sigilo con corte
                iconPath.moveTo(cx, cy - r * 0.85f)
                iconPath.lineTo(cx + r * 0.75f, cy)
                iconPath.lineTo(cx, cy + r * 0.85f)
                iconPath.lineTo(cx - r * 0.75f, cy)
                iconPath.close()
                iconPath.moveTo(cx - r * 0.35f, cy)
                iconPath.lineTo(cx + r * 0.35f, cy)
            }
            SkillCatalog.SkillCategory.DISTANCIA.code -> {
                // Retícula de precisión
                iconPath.addCircle(cx, cy, r * 0.58f, Path.Direction.CW)
                iconPath.moveTo(cx, cy - r * 0.92f)
                iconPath.lineTo(cx, cy - r * 0.35f)
                iconPath.moveTo(cx, cy + r * 0.35f)
                iconPath.lineTo(cx, cy + r * 0.92f)
                iconPath.moveTo(cx - r * 0.92f, cy)
                iconPath.lineTo(cx - r * 0.35f, cy)
                iconPath.moveTo(cx + r * 0.35f, cy)
                iconPath.lineTo(cx + r * 0.92f, cy)
            }
            SkillCatalog.SkillCategory.SOPORTE.code -> {
                // Cruz médica
                val arm = r * 0.30f
                val len = r * 0.82f
                iconPath.addRect(cx - arm, cy - len, cx + arm, cy + len, Path.Direction.CW)
                iconPath.addRect(cx - len, cy - arm, cx + len, cy + arm, Path.Direction.CW)
            }
            SkillCatalog.SkillCategory.MELEE.code -> {
                // Hoja inclinada
                iconPath.moveTo(cx - r * 0.65f, cy + r * 0.65f)
                iconPath.lineTo(cx + r * 0.75f, cy - r * 0.75f)
                iconPath.moveTo(cx - r * 0.45f, cy + r * 0.12f)
                iconPath.lineTo(cx - r * 0.12f, cy + r * 0.45f)
            }
            else -> {
                // Estrella de 4 puntas (Maestría de Arma / General)
                iconPath.moveTo(cx, cy - r * 0.90f)
                iconPath.lineTo(cx + r * 0.28f, cy - r * 0.28f)
                iconPath.lineTo(cx + r * 0.90f, cy)
                iconPath.lineTo(cx + r * 0.28f, cy + r * 0.28f)
                iconPath.lineTo(cx, cy + r * 0.90f)
                iconPath.lineTo(cx - r * 0.28f, cy + r * 0.28f)
                iconPath.lineTo(cx - r * 0.90f, cy)
                iconPath.lineTo(cx - r * 0.28f, cy - r * 0.28f)
                iconPath.close()
            }
        }
    }

    private fun ceilSec(sec: Float): Int {
        if (sec <= 0f) return 0
        val trunc = sec.toInt()
        return if (sec > trunc.toFloat()) trunc + 1 else trunc
    }

    private fun writeSecondsChars(secInt: Int) {
        val v = if (secInt < 0) 0 else if (secInt > 999) 999 else secInt
        var pos = 0
        when {
            v >= 100 -> {
                secChars[pos++] = ('0'.code + (v / 100)).toChar()
                val rem = v % 100
                secChars[pos++] = ('0'.code + (rem / 10)).toChar()
                secChars[pos++] = ('0'.code + (rem % 10)).toChar()
            }
            v >= 10 -> {
                secChars[pos++] = ('0'.code + (v / 10)).toChar()
                secChars[pos++] = ('0'.code + (v % 10)).toChar()
            }
            else -> {
                secChars[pos++] = ('0'.code + v).toChar()
            }
        }
        secChars[pos++] = 's'
        secLen = pos
    }

    private companion object {
        val COLOR_TILE_BG: Int = 0xCC0D111A.toInt()
        val COLOR_ACTIVE_TINT: Int = 0x3820A8E8.toInt()
        val COLOR_ACTIVE_ACCENT: Int = 0xFF80D8FF.toInt()
        val COLOR_ACTIVE_ICON: Int = 0xFFEAF8FF.toInt()
        val COLOR_READY_ACCENT: Int = 0xFF8BE2A8.toInt()
        val COLOR_ICON_READY: Int = 0xFFEEF4FF.toInt()
        val COLOR_ICON_COOLDOWN: Int = 0xFFB0BDD8.toInt()
        val COLOR_COOLDOWN_BORDER: Int = 0xFF4A5672.toInt()
        val COLOR_COOLDOWN_SWEEP: Int = 0x9906080E.toInt()
        val COLOR_COOLDOWN_PROGRESS: Int = 0xFFFFCA68.toInt()
        val COLOR_TRACK: Int = 0x33FFFFFF.toInt()
        val COLOR_BAR_TRACK: Int = 0x66121722.toInt()
        val COLOR_TIMER_BADGE_BG: Int = 0xB80A0D16.toInt()
        val COLOR_TEXT_ACTIVE: Int = 0xFF9CE6FF.toInt()
        val COLOR_TEXT_COOLDOWN: Int = 0xFFF2F6FF.toInt()
    }
}
