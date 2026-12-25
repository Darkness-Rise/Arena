package com.sindako.fararena

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistencia centralizada de ajustes en `SharedPreferences("far_arena_settings")`.
 *
 * Compatible con Android 4.4.2 (API 19). Se lee fuera del loop OpenGL ES 2.0 y sincroniza
 * los valores espejo con [GamePrefs], [HudPrefs] y [LoadoutPrefs] para mantener coherencia
 * total con todas las pantallas sin asignaciones por frame.
 */
object SettingsPrefs {

    const val PREFS_NAME: String = "far_arena_settings"

    const val FILTER_NEAREST: String = "NEAREST"
    const val FILTER_LINEAR: String = "LINEAR"

    const val EFFECTS_OFF: Int = 0
    const val EFFECTS_LOW: Int = 1
    const val EFFECTS_HIGH: Int = 2

    // Claves en SharedPreferences
    private const val KEY_GENERAL_SENS_PCT: String = "generalSensitivityPct"
    private const val KEY_ADS_SENS_PCT: String = "adsSensitivityPct"
    private const val KEY_GYRO_ENABLED: String = "gyroEnabled"
    private const val KEY_GYRO_SENS_PCT: String = "gyroSensitivityPct"
    private const val KEY_JOYSTICK_DEAD_ZONE: String = "joystickDeadZone"
    private const val KEY_TEXTURE_FILTER: String = "textureFilter"
    private const val KEY_OVERLAY_ENABLED: String = "overlayEnabled"
    private const val KEY_HITBOX_DEBUG_WIREFRAME: String = "hitboxDebugWireframe"
    private const val KEY_QUALITY: String = "quality"
    private const val KEY_TARGET_FPS: String = "targetFps"
    private const val KEY_EFFECTS_LEVEL: String = "effectsLevel"
    private const val KEY_FX_SHELLS: String = "fxShellsEnabled"
    private const val KEY_FX_MUZZLE_FLASH: String = "fxMuzzleFlashEnabled"
    private const val KEY_FX_IMPACTS_TRACERS: String = "fxImpactsTracersEnabled"
    private const val KEY_INTERP_DELAY_MS: String = "interpDelayMs"
    private const val KEY_NET_STATS_OVERLAY: String = "netStatsOverlay"
    private const val KEY_MASTER_VOLUME: String = "masterVolume"
    private const val KEY_SFX_VOLUME: String = "sfxVolume"

    // Valores por defecto
    const val DEFAULT_GENERAL_SENS_PCT: Int = 50
    const val DEFAULT_ADS_SENS_PCT: Int = 55
    const val DEFAULT_GYRO_ENABLED: Boolean = false
    const val DEFAULT_GYRO_SENS_PCT: Int = 45
    const val DEFAULT_DEAD_ZONE: Float = TouchHudLayout.DEFAULT_DEAD_ZONE
    const val DEFAULT_TEXTURE_FILTER: String = FILTER_NEAREST
    const val DEFAULT_OVERLAY_ENABLED: Boolean = true
    const val DEFAULT_HITBOX_DEBUG: Boolean = false
    const val DEFAULT_QUALITY: Int = GamePrefs.QUALITY_MEDIUM
    const val DEFAULT_TARGET_FPS: Int = 60
    const val DEFAULT_EFFECTS_LEVEL: Int = EFFECTS_HIGH
    const val DEFAULT_FX_SHELLS: Boolean = true
    const val DEFAULT_FX_MUZZLE_FLASH: Boolean = true
    const val DEFAULT_FX_IMPACTS_TRACERS: Boolean = true
    const val DEFAULT_INTERP_DELAY_MS: Int = 100
    const val DEFAULT_NET_STATS_OVERLAY: Boolean = false
    const val DEFAULT_MASTER_VOLUME: Int = 80
    const val DEFAULT_SFX_VOLUME: Int = 90

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // --- Controles ---
    fun getGeneralSensitivityPct(context: Context): Int {
        val p = prefs(context)
        val fallback = GamePrefs.getSensitivityPct(context)
        return p.getInt(KEY_GENERAL_SENS_PCT, fallback).coerceIn(10, 100)
    }

    fun setGeneralSensitivityPct(context: Context, pct: Int) {
        val safe = pct.coerceIn(10, 100)
        prefs(context).edit().putInt(KEY_GENERAL_SENS_PCT, safe).apply()
        GamePrefs.setSensitivityPct(context, safe)
    }

    fun getGeneralSensitivityRadians(context: Context): Float {
        val pct = getGeneralSensitivityPct(context)
        return 0.0008f + (pct * 0.00008f)
    }

    fun getAdsSensitivityPct(context: Context): Int {
        val p = prefs(context)
        val fallback = HudPrefs.getAdsSensitivityPct(context)
        return p.getInt(KEY_ADS_SENS_PCT, fallback).coerceIn(10, 100)
    }

    fun setAdsSensitivityPct(context: Context, pct: Int) {
        val safe = pct.coerceIn(10, 100)
        prefs(context).edit().putInt(KEY_ADS_SENS_PCT, safe).apply()
        HudPrefs.setAdsSensitivityPct(context, safe)
    }

    fun getAdsSensitivityRadians(context: Context): Float {
        val base = getGeneralSensitivityRadians(context)
        val ratio = getAdsSensitivityPct(context) / 100f
        return (base * (0.25f + ratio * 0.85f)).coerceIn(0.0005f, 0.0095f)
    }

    fun isGyroEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_GYRO_ENABLED, HudPrefs.isGyroEnabled(context))
    }

    fun setGyroEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GYRO_ENABLED, enabled).apply()
        HudPrefs.setGyroEnabled(context, enabled)
    }

    fun getGyroSensitivityPct(context: Context): Int {
        val p = prefs(context)
        val fallback = HudPrefs.getGyroSensitivityPct(context)
        return p.getInt(KEY_GYRO_SENS_PCT, fallback).coerceIn(10, 100)
    }

    fun setGyroSensitivityPct(context: Context, pct: Int) {
        val safe = pct.coerceIn(10, 100)
        prefs(context).edit().putInt(KEY_GYRO_SENS_PCT, safe).apply()
        HudPrefs.setGyroSensitivityPct(context, safe)
    }

    fun getGyroSensitivityScale(context: Context): Float {
        val pct = getGyroSensitivityPct(context)
        return 0.15f + (pct * 0.014f)
    }

    fun getJoystickDeadZone(context: Context): Float {
        val p = prefs(context)
        val fallback = HudPrefs.getJoystickDeadZone(context)
        return p.getFloat(KEY_JOYSTICK_DEAD_ZONE, fallback)
            .coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)
    }

    fun setJoystickDeadZone(context: Context, value: Float) {
        val safe = value.coerceIn(TouchHudLayout.MIN_DEAD_ZONE, TouchHudLayout.MAX_DEAD_ZONE)
        prefs(context).edit().putFloat(KEY_JOYSTICK_DEAD_ZONE, safe).apply()
        HudPrefs.setJoystickDeadZone(context, safe)
    }

    // --- Gráficos ---
    fun getTextureFilter(context: Context): String {
        val p = prefs(context)
        val fallback = if (GamePrefs.isLinearSkinFilter(context)) FILTER_LINEAR else FILTER_NEAREST
        val raw = p.getString(KEY_TEXTURE_FILTER, fallback)
        return if (raw == FILTER_LINEAR) FILTER_LINEAR else FILTER_NEAREST
    }

    fun setTextureFilter(context: Context, filter: String) {
        val safe = if (filter == FILTER_LINEAR) FILTER_LINEAR else FILTER_NEAREST
        prefs(context).edit().putString(KEY_TEXTURE_FILTER, safe).apply()
        GamePrefs.setLinearSkinFilter(context, safe == FILTER_LINEAR)
    }

    fun isLinearTextureFilter(context: Context): Boolean {
        return getTextureFilter(context) == FILTER_LINEAR
    }

    fun isOverlayEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_OVERLAY_ENABLED, SkinPrefs.isOverlayEnabled(context))
    }

    fun setOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
        SkinPrefs.setOverlayEnabled(context, enabled)
        GamePrefs.setOverlayEnabled(context, enabled)
    }

    fun isHitboxDebugWireframeEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_HITBOX_DEBUG_WIREFRAME, GamePrefs.isDebugHitboxesEnabled(context))
    }

    fun setHitboxDebugWireframeEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HITBOX_DEBUG_WIREFRAME, enabled).apply()
        GamePrefs.setDebugHitboxesEnabled(context, enabled)
    }

    fun getQuality(context: Context): Int {
        val p = prefs(context)
        return p.getInt(KEY_QUALITY, GamePrefs.getQuality(context))
            .coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
    }

    fun setQuality(context: Context, quality: Int) {
        val safe = quality.coerceIn(GamePrefs.QUALITY_LOW, GamePrefs.QUALITY_HIGH)
        prefs(context).edit().putInt(KEY_QUALITY, safe).apply()
        GamePrefs.setQuality(context, safe)
    }

    fun getTargetFps(context: Context): Int {
        val p = prefs(context)
        val raw = p.getInt(KEY_TARGET_FPS, GamePrefs.getTargetFps(context))
        return if (raw == 30) 30 else 60
    }

    fun setTargetFps(context: Context, fps: Int) {
        val safe = if (fps == 30) 30 else 60
        prefs(context).edit().putInt(KEY_TARGET_FPS, safe).apply()
        GamePrefs.setTargetFps(context, safe)
    }

    // --- Efectos de combate ---
    fun getEffectsLevel(context: Context): Int {
        return prefs(context).getInt(KEY_EFFECTS_LEVEL, DEFAULT_EFFECTS_LEVEL)
            .coerceIn(EFFECTS_OFF, EFFECTS_HIGH)
    }

    fun setEffectsLevel(context: Context, level: Int) {
        val safe = level.coerceIn(EFFECTS_OFF, EFFECTS_HIGH)
        val editor = prefs(context).edit().putInt(KEY_EFFECTS_LEVEL, safe)
        if (safe == EFFECTS_OFF) {
            editor.putBoolean(KEY_FX_SHELLS, false)
            editor.putBoolean(KEY_FX_MUZZLE_FLASH, false)
            editor.putBoolean(KEY_FX_IMPACTS_TRACERS, false)
        } else {
            val p = prefs(context)
            val noneEnabled = !p.getBoolean(KEY_FX_SHELLS, DEFAULT_FX_SHELLS) &&
                !p.getBoolean(KEY_FX_MUZZLE_FLASH, DEFAULT_FX_MUZZLE_FLASH) &&
                !p.getBoolean(KEY_FX_IMPACTS_TRACERS, DEFAULT_FX_IMPACTS_TRACERS)
            if (noneEnabled) {
                editor.putBoolean(KEY_FX_SHELLS, true)
                editor.putBoolean(KEY_FX_MUZZLE_FLASH, true)
                editor.putBoolean(KEY_FX_IMPACTS_TRACERS, true)
            }
        }
        editor.apply()
    }

    fun isFxShellsEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_FX_SHELLS, DEFAULT_FX_SHELLS)
    }

    fun setFxShellsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FX_SHELLS, enabled).apply()
    }

    fun isFxMuzzleFlashEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_FX_MUZZLE_FLASH, DEFAULT_FX_MUZZLE_FLASH)
    }

    fun setFxMuzzleFlashEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FX_MUZZLE_FLASH, enabled).apply()
    }

    fun isFxImpactsTracersEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_FX_IMPACTS_TRACERS, DEFAULT_FX_IMPACTS_TRACERS)
    }

    fun setFxImpactsTracersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_FX_IMPACTS_TRACERS, enabled).apply()
    }

    // --- Red LAN ---
    fun getInterpDelayMs(context: Context): Int {
        val p = prefs(context)
        val raw = p.getInt(KEY_INTERP_DELAY_MS, GamePrefs.getInterpDelayMs(context))
        return when (raw) {
            50, 100, 150 -> raw
            else -> DEFAULT_INTERP_DELAY_MS
        }
    }

    fun setInterpDelayMs(context: Context, delayMs: Int) {
        val safe = when {
            delayMs <= 60 -> 50
            delayMs >= 140 -> 150
            else -> 100
        }
        prefs(context).edit().putInt(KEY_INTERP_DELAY_MS, safe).apply()
        GamePrefs.setInterpDelayMs(context, safe)
    }

    fun isNetStatsOverlayEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_NET_STATS_OVERLAY, GamePrefs.isNetDebugOverlayEnabled(context))
    }

    fun setNetStatsOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_NET_STATS_OVERLAY, enabled).apply()
        GamePrefs.setNetDebugOverlayEnabled(context, enabled)
    }

    // --- Audio ---
    fun getMasterVolume(context: Context): Int {
        val p = prefs(context)
        return p.getInt(KEY_MASTER_VOLUME, GamePrefs.getVolumePct(context)).coerceIn(0, 100)
    }

    fun setMasterVolume(context: Context, pct: Int) {
        val safe = pct.coerceIn(0, 100)
        prefs(context).edit().putInt(KEY_MASTER_VOLUME, safe).apply()
        GamePrefs.setVolumePct(context, safe)
    }

    fun getSfxVolume(context: Context): Int {
        return prefs(context).getInt(KEY_SFX_VOLUME, DEFAULT_SFX_VOLUME).coerceIn(0, 100)
    }

    fun setSfxVolume(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SFX_VOLUME, pct.coerceIn(0, 100)).apply()
    }

    fun resetDefaults(context: Context) {
        setGeneralSensitivityPct(context, DEFAULT_GENERAL_SENS_PCT)
        setAdsSensitivityPct(context, DEFAULT_ADS_SENS_PCT)
        setGyroEnabled(context, DEFAULT_GYRO_ENABLED)
        setGyroSensitivityPct(context, DEFAULT_GYRO_SENS_PCT)
        setJoystickDeadZone(context, DEFAULT_DEAD_ZONE)
        setTextureFilter(context, DEFAULT_TEXTURE_FILTER)
        setOverlayEnabled(context, DEFAULT_OVERLAY_ENABLED)
        setHitboxDebugWireframeEnabled(context, DEFAULT_HITBOX_DEBUG)
        setQuality(context, DEFAULT_QUALITY)
        setTargetFps(context, DEFAULT_TARGET_FPS)
        setEffectsLevel(context, DEFAULT_EFFECTS_LEVEL)
        setFxShellsEnabled(context, DEFAULT_FX_SHELLS)
        setFxMuzzleFlashEnabled(context, DEFAULT_FX_MUZZLE_FLASH)
        setFxImpactsTracersEnabled(context, DEFAULT_FX_IMPACTS_TRACERS)
        setInterpDelayMs(context, DEFAULT_INTERP_DELAY_MS)
        setNetStatsOverlayEnabled(context, DEFAULT_NET_STATS_OVERLAY)
        setMasterVolume(context, DEFAULT_MASTER_VOLUME)
        setSfxVolume(context, DEFAULT_SFX_VOLUME)
    }
}
