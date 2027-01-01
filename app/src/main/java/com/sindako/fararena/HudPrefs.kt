package com.sindako.fararena

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistencia dedicada del HUD táctil personalizable en `SharedPreferences("far_arena_hud")`.
 *
 * Compatible con Android 4.4.2 (API 19). Se lee al iniciar/reanudar partida o en el editor;
 * nunca se accede dentro de `onTouchEvent` ni `onDrawFrame`.
 */
object HudPrefs {

    const val PREFS_NAME: String = "far_arena_hud"

    private const val KEY_DEAD_ZONE: String = "joystick_dead_zone"
    private const val KEY_ADS_SENS_PCT: String = "ads_sensitivity_pct"
    private const val KEY_GYRO_ENABLED: String = "gyro_enabled"
    private const val KEY_GYRO_SENS_PCT: String = "gyro_sensitivity_pct"
    private const val KEY_SNAP_TO_GRID: String = "snap_to_grid"

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun loadInto(context: Context, layout: TouchHudLayout) {
        layout.resetDefaults()
        val p = prefs(context)

        for (i in 0 until TouchHudLayout.CTRL_COUNT) {
            val key = TouchHudLayout.CONTROL_KEYS[i]
            val x = p.getFloat("${key}_x", layout.xNorm[i])
            val y = p.getFloat("${key}_y", layout.yNorm[i])
            val sc = p.getFloat("${key}_scale", layout.scale[i])
            val al = p.getFloat("${key}_alpha", layout.alpha[i])
            layout.setControl(i, x, y, sc, al)
            layout.enabled[i] = p.getBoolean("${key}_enabled", true)
        }

        layout.joystickDeadZone = p.getFloat(
            KEY_DEAD_ZONE,
            TouchHudLayout.DEFAULT_DEAD_ZONE
        ).coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)

        layout.generalSensPct = GamePrefs.getSensitivityPct(context)
        layout.adsSensPct = p.getInt(
            KEY_ADS_SENS_PCT,
            TouchHudLayout.DEFAULT_ADS_SENS_PCT
        ).coerceIn(10, 100)
        layout.gyroEnabled = p.getBoolean(KEY_GYRO_ENABLED, false)
        layout.gyroSensPct = p.getInt(
            KEY_GYRO_SENS_PCT,
            TouchHudLayout.DEFAULT_GYRO_SENS_PCT
        ).coerceIn(10, 100)
        layout.snapToGrid = p.getBoolean(KEY_SNAP_TO_GRID, true)
    }

    fun saveFrom(context: Context, layout: TouchHudLayout) {
        val editor = prefs(context).edit()
        for (i in 0 until TouchHudLayout.CTRL_COUNT) {
            val key = TouchHudLayout.CONTROL_KEYS[i]
            editor.putFloat("${key}_x", layout.xNorm[i])
            editor.putFloat("${key}_y", layout.yNorm[i])
            editor.putFloat("${key}_scale", layout.scale[i])
            editor.putFloat("${key}_alpha", layout.alpha[i])
            editor.putBoolean("${key}_enabled", layout.enabled[i])
        }
        editor.putFloat(
            KEY_DEAD_ZONE,
            layout.joystickDeadZone.coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)
        )
        editor.putInt(KEY_ADS_SENS_PCT, layout.adsSensPct.coerceIn(10, 100))
        editor.putBoolean(KEY_GYRO_ENABLED, layout.gyroEnabled)
        editor.putInt(KEY_GYRO_SENS_PCT, layout.gyroSensPct.coerceIn(10, 100))
        editor.putBoolean(KEY_SNAP_TO_GRID, layout.snapToGrid)
        editor.apply()
    }

    fun resetDefaults(context: Context) {
        val defaults = TouchHudLayout()
        saveFrom(context, defaults)
    }

    fun getJoystickDeadZone(context: Context): Float {
        return prefs(context).getFloat(KEY_DEAD_ZONE, TouchHudLayout.DEFAULT_DEAD_ZONE)
            .coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)
    }

    fun setJoystickDeadZone(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat(
                KEY_DEAD_ZONE,
                value.coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)
            )
            .apply()
    }

    fun getAdsSensitivityPct(context: Context): Int {
        return prefs(context).getInt(KEY_ADS_SENS_PCT, TouchHudLayout.DEFAULT_ADS_SENS_PCT)
            .coerceIn(10, 100)
    }

    fun setAdsSensitivityPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_ADS_SENS_PCT, pct.coerceIn(10, 100)).apply()
    }

    fun getAdsSensitivityRadians(context: Context): Float {
        val base = GamePrefs.getSensitivityRadians(context)
        val ratio = getAdsSensitivityPct(context) / 100f
        return (base * (0.25f + ratio * 0.85f)).coerceIn(0.0005f, 0.0095f)
    }

    fun isGyroEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_GYRO_ENABLED, false)
    }

    fun setGyroEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GYRO_ENABLED, enabled).apply()
    }

    fun getGyroSensitivityPct(context: Context): Int {
        return prefs(context).getInt(KEY_GYRO_SENS_PCT, TouchHudLayout.DEFAULT_GYRO_SENS_PCT)
            .coerceIn(10, 100)
    }

    fun setGyroSensitivityPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_GYRO_SENS_PCT, pct.coerceIn(10, 100)).apply()
    }

    fun getGyroSensitivityScale(context: Context): Float {
        val pct = getGyroSensitivityPct(context)
        return 0.15f + (pct * 0.014f)
    }

    fun isSnapToGridEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SNAP_TO_GRID, true)
    }

    fun setSnapToGridEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SNAP_TO_GRID, enabled).apply()
    }
}
