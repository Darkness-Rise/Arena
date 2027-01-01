package com.sindako.fararena

import kotlin.math.min
import kotlin.math.round

/**
 * Modelo de layout táctil estilo Blood Strike con arrays primitivos preasignados.
 *
 * - Almacena posiciones normalizadas (0..1), escala y opacidad para cada control.
 * - Resuelve coordenadas en píxeles respetando márgenes seguros en cualquier resolución API 19.
 * - Cero asignaciones de memoria durante `onTouchEvent`, `onDraw` y `onDrawFrame`.
 */
class TouchHudLayout {

    // Configuración persistible (arrays paralelos de tamaño fijo CTRL_COUNT)
    val xNorm: FloatArray = FloatArray(CTRL_COUNT)
    val yNorm: FloatArray = FloatArray(CTRL_COUNT)
    val scale: FloatArray = FloatArray(CTRL_COUNT)
    val alpha: FloatArray = FloatArray(CTRL_COUNT)
    val enabled: BooleanArray = BooleanArray(CTRL_COUNT) { true }

    // Parámetros globales de control y sensibilidad
    var joystickDeadZone: Float = DEFAULT_DEAD_ZONE
    var generalSensPct: Int = DEFAULT_GENERAL_SENS_PCT
    var adsSensPct: Int = DEFAULT_ADS_SENS_PCT
    var gyroEnabled: Boolean = false
    var gyroSensPct: Int = DEFAULT_GYRO_SENS_PCT
    var snapToGrid: Boolean = true

    // Geometría en píxeles precalculada (reutilizada sin allocations en draw/touch)
    val cx: FloatArray = FloatArray(CTRL_COUNT)
    val cy: FloatArray = FloatArray(CTRL_COUNT)
    val radius: FloatArray = FloatArray(CTRL_COUNT)
    val hitRadius: FloatArray = FloatArray(CTRL_COUNT)

    private var cachedWidth: Float = 1f
    private var cachedHeight: Float = 1f

    init {
        resetDefaults()
    }

    fun resetDefaults() {
        // Ergonomía inspirada en Blood Strike (arco de pulgar derecho + joystick izquierdo)
        setControl(CTRL_JOYSTICK, 0.145f, 0.720f, 1.00f, 0.80f)
        setControl(CTRL_FIRE, 0.855f, 0.700f, 1.05f, 0.90f)
        setControl(CTRL_ADS, 0.725f, 0.560f, 0.95f, 0.85f)
        setControl(CTRL_JUMP, 0.895f, 0.435f, 0.95f, 0.82f)
        setControl(CTRL_CROUCH, 0.720f, 0.815f, 0.98f, 0.84f)
        setControl(CTRL_RELOAD, 0.610f, 0.835f, 0.86f, 0.80f)
        setControl(CTRL_SWAP_WEAPON, 0.500f, 0.865f, 0.84f, 0.82f)
        setControl(CTRL_FIRE_SECONDARY, 0.105f, 0.340f, 0.90f, 0.85f)
        setControl(CTRL_CAMERA_TOGGLE, 0.905f, 0.285f, 0.88f, 0.82f)
        setControl(CTRL_ARMOR_PLATE, 0.605f, 0.695f, 0.92f, 0.84f)
        for (i in 0 until CTRL_COUNT) {
            enabled[i] = true
        }

        joystickDeadZone = DEFAULT_DEAD_ZONE
        generalSensPct = DEFAULT_GENERAL_SENS_PCT
        adsSensPct = DEFAULT_ADS_SENS_PCT
        gyroEnabled = false
        gyroSensPct = DEFAULT_GYRO_SENS_PCT
        snapToGrid = true
    }

    fun setControl(index: Int, x: Float, y: Float, sc: Float, al: Float) {
        if (index !in 0 until CTRL_COUNT) return
        xNorm[index] = x.coerceIn(0.05f, 0.95f)
        yNorm[index] = y.coerceIn(0.08f, 0.92f)
        scale[index] = sc.coerceIn(MIN_SCALE, MAX_SCALE)
        alpha[index] = al.coerceIn(MIN_ALPHA, MAX_ALPHA)
    }

    fun copyFrom(other: TouchHudLayout) {
        for (i in 0 until CTRL_COUNT) {
            xNorm[i] = other.xNorm[i]
            yNorm[i] = other.yNorm[i]
            scale[i] = other.scale[i]
            alpha[i] = other.alpha[i]
            enabled[i] = other.enabled[i]
        }
        joystickDeadZone = other.joystickDeadZone
        generalSensPct = other.generalSensPct
        adsSensPct = other.adsSensPct
        gyroEnabled = other.gyroEnabled
        gyroSensPct = other.gyroSensPct
        snapToGrid = other.snapToGrid
    }

    fun resolvePixels(width: Float, height: Float) {
        val safeW = if (width > 1f) width else 1f
        val safeH = if (height > 1f) height else 1f
        cachedWidth = safeW
        cachedHeight = safeH

        val ref = min(safeW, safeH)
        val edgePad = ref * EDGE_PADDING_RATIO

        for (i in 0 until CTRL_COUNT) {
            val sc = scale[i].coerceIn(MIN_SCALE, MAX_SCALE)
            scale[i] = sc
            alpha[i] = alpha[i].coerceIn(MIN_ALPHA, MAX_ALPHA)

            val r = ref * BASE_RADIUS_RATIOS[i] * sc
            radius[i] = r
            hitRadius[i] = r * HIT_SLOP_FACTORS[i]

            val minX = r + edgePad
            val maxX = if (safeW - minX > minX) safeW - minX else safeW * 0.5f
            val minY = r + edgePad
            val maxY = if (safeH - minY > minY) safeH - minY else safeH * 0.5f

            val rawX = xNorm[i] * safeW
            val rawY = yNorm[i] * safeH
            val clampedX = rawX.coerceIn(minX, maxX)
            val clampedY = rawY.coerceIn(minY, maxY)

            cx[i] = clampedX
            cy[i] = clampedY
            xNorm[i] = clampedX / safeW
            yNorm[i] = clampedY / safeH
        }
    }

    fun clampControlNormalized(index: Int, width: Float, height: Float, applySnap: Boolean) {
        if (index !in 0 until CTRL_COUNT) return
        val safeW = if (width > 1f) width else cachedWidth
        val safeH = if (height > 1f) height else cachedHeight
        val ref = min(safeW, safeH)
        val edgePad = ref * EDGE_PADDING_RATIO

        var nx = xNorm[index]
        var ny = yNorm[index]
        if (applySnap) {
            nx = round(nx / GRID_STEP) * GRID_STEP
            ny = round(ny / GRID_STEP) * GRID_STEP
        }

        val r = ref * BASE_RADIUS_RATIOS[index] * scale[index].coerceIn(MIN_SCALE, MAX_SCALE)
        val minX = r + edgePad
        val maxX = if (safeW - minX > minX) safeW - minX else safeW * 0.5f
        val minY = r + edgePad
        val maxY = if (safeH - minY > minY) safeH - minY else safeH * 0.5f

        val clampedX = (nx * safeW).coerceIn(minX, maxX)
        val clampedY = (ny * safeH).coerceIn(minY, maxY)
        cx[index] = clampedX
        cy[index] = clampedY
        radius[index] = r
        hitRadius[index] = r * HIT_SLOP_FACTORS[index]
        xNorm[index] = clampedX / safeW
        yNorm[index] = clampedY / safeH
    }

    fun findControlAt(x: Float, y: Float): Int {
        // Priorizar botones pequeños sobre el joystick si se solapan ligeramente
        for (i in CTRL_COUNT - 1 downTo 0) {
            if (!enabled[i]) continue
            val dx = x - cx[i]
            val dy = y - cy[i]
            val hr = hitRadius[i]
            if (dx * dx + dy * dy <= hr * hr) {
                return i
            }
        }
        return -1
    }

    fun findControlAtIncludingDisabled(x: Float, y: Float): Int {
        for (i in CTRL_COUNT - 1 downTo 0) {
            val dx = x - cx[i]
            val dy = y - cy[i]
            val hr = hitRadius[i]
            if (dx * dx + dy * dy <= hr * hr) {
                return i
            }
        }
        return -1
    }

    fun isInside(index: Int, x: Float, y: Float): Boolean {
        val dx = x - cx[index]
        val dy = y - cy[index]
        val hr = hitRadius[index]
        return (dx * dx + dy * dy) <= (hr * hr)
    }

    companion object {
        const val CTRL_JOYSTICK: Int = 0
        const val CTRL_FIRE: Int = 1
        const val CTRL_ADS: Int = 2
        const val CTRL_JUMP: Int = 3
        const val CTRL_CROUCH: Int = 4
        const val CTRL_RELOAD: Int = 5
        const val CTRL_SWAP_WEAPON: Int = 6
        const val CTRL_FIRE_SECONDARY: Int = 7
        const val CTRL_CAMERA_TOGGLE: Int = 8
        const val CTRL_ARMOR_PLATE: Int = 9
        const val CTRL_COUNT: Int = 10

        const val MIN_SCALE: Float = 0.40f
        const val MAX_SCALE: Float = 1.60f
        const val SCALE_STEP_PCT: Int = 5
        const val MIN_ALPHA: Float = 0.10f
        const val MAX_ALPHA: Float = 1.00f
        const val ALPHA_STEP_PCT: Int = 5
        const val MIN_DEAD_ZONE: Float = 0.04f
        const val MAX_DEAD_ZONE: Float = 0.35f
        const val DEFAULT_DEAD_ZONE: Float = 0.10f
        const val DEFAULT_GENERAL_SENS_PCT: Int = 50
        const val DEFAULT_ADS_SENS_PCT: Int = 55
        const val DEFAULT_GYRO_SENS_PCT: Int = 45
        const val GRID_STEP: Float = 0.0125f
        const val GRID_MAJOR_EVERY: Int = 4
        private const val EDGE_PADDING_RATIO: Float = 0.022f

        val CONTROL_KEYS: Array<String> = arrayOf(
            "joystick",
            "fire",
            "ads",
            "jump",
            "crouch",
            "reload",
            "swap",
            "fire_secondary",
            "camera_toggle",
            "armor_plate"
        )

        val CONTROL_DISPLAY_NAMES: Array<String> = arrayOf(
            "Joystick",
            "Disparar",
            "Apuntar (ADS)",
            "Saltar",
            "Agachar / Deslizar",
            "Recargar",
            "Cambiar arma",
            "Disparo secundario",
            "Cámara 1P / 3P",
            "Placas de blindaje"
        )

        val CONTROL_SHORT_LABELS: Array<String> = arrayOf(
            "JOY",
            "DISPARAR",
            "ADS",
            "SALTAR",
            "AGACH",
            "RECARG",
            "ARMA",
            "DISP 2",
            "1P/3P",
            "PLACA"
        )

        val BASE_RADIUS_RATIOS: FloatArray = floatArrayOf(
            0.155f, // JOYSTICK
            0.116f, // FIRE
            0.072f, // ADS
            0.070f, // JUMP
            0.074f, // CROUCH / SLIDE
            0.058f, // RELOAD
            0.056f, // SWAP WEAPON
            0.088f, // FIRE SECONDARY
            0.054f, // CAMERA TOGGLE 1P/3P
            0.062f  // ARMOR PLATE
        )

        private val HIT_SLOP_FACTORS: FloatArray = floatArrayOf(
            1.15f, // JOYSTICK
            1.18f, // FIRE
            1.22f, // ADS
            1.22f, // JUMP
            1.24f, // CROUCH / SLIDE
            1.24f, // RELOAD
            1.24f, // SWAP WEAPON
            1.20f, // FIRE SECONDARY
            1.22f, // CAMERA TOGGLE 1P/3P
            1.22f  // ARMOR PLATE
        )
    }
}
