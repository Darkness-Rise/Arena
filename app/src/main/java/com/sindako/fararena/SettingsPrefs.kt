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

    // Modos de disparo y apuntado
    const val FIRE_MODE_ADS_AND_FIRE: Int = 0
    const val FIRE_MODE_HIP_ONLY: Int = 1

    const val ADS_MODE_HOLD: Int = 0
    const val ADS_MODE_TOGGLE: Int = 1

    // Curvas de joystick
    const val JOY_CURVE_LINEAR: Int = 0
    const val JOY_CURVE_PRECISE: Int = 1
    const val JOY_CURVE_FAST: Int = 2

    // Categorías de multiplicador de sensibilidad por arma
    const val SENS_CAT_SMG_CARBINE: Int = 0
    const val SENS_CAT_PISTOL: Int = 1
    const val SENS_CAT_DMR_SNIPER: Int = 2
    const val SENS_CAT_MELEE: Int = 3

    // FOV y escala de resolución
    const val MIN_FOV_1P_DEG: Int = 70
    const val MAX_FOV_1P_DEG: Int = 105
    const val MIN_FOV_3P_DEG: Int = 65
    const val MAX_FOV_3P_DEG: Int = 100
    const val MIN_FOV_DEG: Int = MIN_FOV_1P_DEG
    const val MAX_FOV_DEG: Int = MAX_FOV_1P_DEG
    const val FOV_STEP_DEG: Int = 5

    const val RES_SCALE_LOW: Int = 0
    const val RES_SCALE_MEDIUM: Int = 1
    const val RES_SCALE_NATIVE: Int = 2

    // HUD / Jugabilidad
    const val KILLFEED_NARRATIVE: Int = 0
    const val KILLFEED_COMPACT: Int = 1
    const val KILLFEED_HIDDEN: Int = 2

    // Red (LAN UDP local vs Online Relay por código)
    const val NET_MODE_LAN: Int = 0
    const val NET_MODE_ONLINE: Int = 1
    const val NET_MODE_ONLINE_SOON: Int = NET_MODE_ONLINE

    // Audio
    const val AUDIO_OUTPUT_STEREO: Int = 0
    const val AUDIO_OUTPUT_MONO: Int = 1

    // Accesibilidad
    const val FONT_SCALE_NORMAL: Int = 0
    const val FONT_SCALE_LARGE: Int = 1
    const val FONT_SCALE_XLARGE: Int = 2

    const val COLORBLIND_NONE: Int = 0
    const val COLORBLIND_PROTANOPIA: Int = 1
    const val COLORBLIND_DEUTERANOPIA: Int = 2
    const val COLORBLIND_TRITANOPIA: Int = 3

    // Claves en SharedPreferences
    private const val KEY_GENERAL_SENS_PCT: String = "generalSensitivityPct"
    private const val KEY_ADS_SENS_PCT: String = "adsSensitivityPct"
    private const val KEY_GYRO_ENABLED: String = "gyroEnabled"
    private const val KEY_GYRO_SENS_PCT: String = "gyroSensitivityPct"
    private const val KEY_GYRO_INVERT_YAW: String = "gyroInvertYaw"
    private const val KEY_GYRO_INVERT_PITCH: String = "gyroInvertPitch"
    private const val KEY_JOYSTICK_DEAD_ZONE: String = "joystickDeadZone"
    private const val KEY_TEXTURE_FILTER: String = "textureFilter"
    private const val KEY_OVERLAY_ENABLED: String = "overlayEnabled"
    private const val KEY_HITBOX_DEBUG_WIREFRAME: String = "hitboxDebugWireframe"
    private const val KEY_QUALITY: String = "quality"
    private const val KEY_TARGET_FPS: String = "targetFps"
    private const val KEY_SHOW_FPS: String = "showFps"
    private const val KEY_EFFECTS_LEVEL: String = "effectsLevel"
    private const val KEY_FX_SHELLS: String = "fxShellsEnabled"
    private const val KEY_FX_MUZZLE_FLASH: String = "fxMuzzleFlashEnabled"
    private const val KEY_FX_IMPACTS_TRACERS: String = "fxImpactsTracersEnabled"
    private const val KEY_INTERP_DELAY_MS: String = "interpDelayMs"
    private const val KEY_NET_STATS_OVERLAY: String = "netStatsOverlay"
    private const val KEY_MASTER_VOLUME: String = "masterVolume"
    private const val KEY_MUSIC_VOLUME: String = "musicVolume"
    private const val KEY_SFX_VOLUME: String = "sfxVolume"
    private const val KEY_PRACTICE_BOT_DIFFICULTY: String = "practiceBotDifficulty"
    private const val KEY_PRACTICE_MODE_CODE: String = "practiceModeCode"
    private const val KEY_PRACTICE_TIME_MINUTES: String = "practiceTimeMinutes"
    private const val KEY_PRACTICE_BOT_RELOAD_MODE: String = "practiceBotReloadMode"
    private const val KEY_PRACTICE_BOT_FIRE_ENABLED: String = "practiceBotFireEnabled"
    private const val KEY_PRACTICE_BOT_COUNT: String = "practiceBotCount"
    private const val KEY_MAIN_FIRE_MODE: String = "mainFireMode"
    private const val KEY_ADS_MODE: String = "adsMode"
    private const val KEY_JOYSTICK_CURVE: String = "joystickCurve"
    private const val KEY_SENS_MULT_SMG_CARBINE: String = "sensMultSmgCarbinePct"
    private const val KEY_SENS_MULT_PISTOL: String = "sensMultPistolPct"
    private const val KEY_SENS_MULT_DMR_SNIPER: String = "sensMultDmrSniperPct"
    private const val KEY_SENS_MULT_MELEE: String = "sensMultMeleePct"
    private const val KEY_FOV_DEG: String = "fovDeg"
    private const val KEY_FOV_1P_DEG: String = "fov1pDeg"
    private const val KEY_FOV_3P_DEG: String = "fov3pDeg"
    private const val KEY_DYNAMIC_FOV_ENABLED: String = "dynamicFovEnabled"
    private const val KEY_RES_SCALE: String = "resolutionScale"
    private const val KEY_KILLFEED_FORMAT: String = "killfeedFormat"
    private const val KEY_SHOW_PLATE_COUNTER: String = "showPlateCounter"
    private const val KEY_SHOW_HEADSHOT_HITMARKER: String = "showHeadshotHitmarker"
    private const val KEY_SHOW_SKILL_COOLDOWN_HUD: String = "showSkillCooldownHud"
    private const val KEY_SHOW_WEAPON_MASTERY_ALERT: String = "showWeaponMasteryAlert"
    private const val KEY_SHOW_ACTIVE_SKILL_NOTICE: String = "showActiveSkillNotice"
    private const val KEY_NETWORK_MODE_RESERVED: String = "networkModeReserved"
    private const val KEY_ONLINE_SERVER_URL: String = "onlineServerUrl"
    private const val KEY_ONLINE_RELAY_HOST: String = "onlineRelayHost"
    private const val KEY_ONLINE_RELAY_PORT: String = "onlineRelayPort"
    private const val KEY_HUD_VOLUME: String = "hudVolume"
    private const val KEY_FOOTSTEPS_ALERTS_VOLUME: String = "footstepsAlertsVolume"
    private const val KEY_AUDIO_OUTPUT_MODE: String = "audioOutputMode"
    private const val KEY_HUD_FONT_SCALE: String = "hudFontScale"
    private const val KEY_COLORBLIND_MODE: String = "colorblindMode"
    private const val KEY_HAPTIC_FEEDBACK: String = "hapticFeedbackEnabled"

    // Valores por defecto
    const val DEFAULT_GENERAL_SENS_PCT: Int = 50
    const val DEFAULT_ADS_SENS_PCT: Int = 55
    const val DEFAULT_MAIN_FIRE_MODE: Int = FIRE_MODE_ADS_AND_FIRE
    const val DEFAULT_ADS_MODE: Int = ADS_MODE_HOLD
    const val DEFAULT_JOYSTICK_CURVE: Int = JOY_CURVE_LINEAR
    const val DEFAULT_SENS_MULT_PCT: Int = 100
    const val DEFAULT_GYRO_ENABLED: Boolean = false
    const val DEFAULT_GYRO_SENS_PCT: Int = 45
    const val DEFAULT_GYRO_INVERT_YAW: Boolean = false
    const val DEFAULT_GYRO_INVERT_PITCH: Boolean = false
    const val DEFAULT_DEAD_ZONE: Float = TouchHudLayout.DEFAULT_DEAD_ZONE
    const val DEFAULT_TEXTURE_FILTER: String = FILTER_NEAREST
    const val DEFAULT_OVERLAY_ENABLED: Boolean = true
    const val DEFAULT_HITBOX_DEBUG: Boolean = false
    const val DEFAULT_QUALITY: Int = GamePrefs.QUALITY_MEDIUM
    const val DEFAULT_TARGET_FPS: Int = 60
    const val DEFAULT_SHOW_FPS: Boolean = false
    const val DEFAULT_FOV_1P_DEG: Int = 75
    const val DEFAULT_FOV_3P_DEG: Int = 75
    const val DEFAULT_FOV_DEG: Int = DEFAULT_FOV_1P_DEG
    const val DEFAULT_DYNAMIC_FOV_ENABLED: Boolean = true
    const val DEFAULT_RES_SCALE: Int = RES_SCALE_NATIVE
    const val DEFAULT_EFFECTS_LEVEL: Int = EFFECTS_HIGH
    const val DEFAULT_FX_SHELLS: Boolean = true
    const val DEFAULT_FX_MUZZLE_FLASH: Boolean = true
    const val DEFAULT_FX_IMPACTS_TRACERS: Boolean = true
    const val DEFAULT_KILLFEED_FORMAT: Int = KILLFEED_NARRATIVE
    const val DEFAULT_SHOW_PLATE_COUNTER: Boolean = true
    @Deprecated("Aviso visual eliminado; la recarga se bloquea silenciosamente al plaquear")
    const val DEFAULT_SHOW_RELOAD_BLOCKED_ALERT: Boolean = false
    const val DEFAULT_SHOW_HEADSHOT_HITMARKER: Boolean = true
    const val DEFAULT_SHOW_SKILL_COOLDOWN_HUD: Boolean = true
    const val DEFAULT_SHOW_WEAPON_MASTERY_ALERT: Boolean = true
    const val DEFAULT_SHOW_ACTIVE_SKILL_NOTICE: Boolean = true
    const val DEFAULT_INTERP_DELAY_MS: Int = 100
    const val DEFAULT_NET_STATS_OVERLAY: Boolean = false
    const val DEFAULT_NETWORK_MODE_RESERVED: Int = NET_MODE_LAN
    const val DEFAULT_ONLINE_SERVER_URL: String = com.sindako.fararena.network.OnlineRelayTransport.DEFAULT_SERVER_URL
    const val DEFAULT_ONLINE_RELAY_HOST: String = com.sindako.fararena.network.OnlineRelayTransport.DEFAULT_SERVER_HOST
    const val DEFAULT_ONLINE_RELAY_PORT: Int = com.sindako.fararena.network.OnlineRelayTransport.DEFAULT_SERVER_PORT
    const val DEFAULT_MASTER_VOLUME: Int = 80
    const val DEFAULT_MUSIC_VOLUME: Int = 55
    const val DEFAULT_SFX_VOLUME: Int = 90
    const val DEFAULT_HUD_VOLUME: Int = 80
    const val DEFAULT_FOOTSTEPS_ALERTS_VOLUME: Int = 90
    const val DEFAULT_AUDIO_OUTPUT_MODE: Int = AUDIO_OUTPUT_STEREO
    const val DEFAULT_HUD_FONT_SCALE: Int = FONT_SCALE_NORMAL
    const val DEFAULT_COLORBLIND_MODE: Int = COLORBLIND_NONE
    const val DEFAULT_HAPTIC_FEEDBACK: Boolean = false
    const val DEFAULT_PRACTICE_BOT_DIFFICULTY: Int = PracticeBotAi.DEFAULT_DIFFICULTY_CODE
    const val PRACTICE_MODE_FFA: Int = 0
    const val PRACTICE_MODE_4V4_NO_RESPAWN: Int = 1
    const val PRACTICE_MODE_TDM: Int = 2
    const val DEFAULT_PRACTICE_MODE_CODE: Int = PRACTICE_MODE_FFA
    const val DEFAULT_PRACTICE_TIME_MINUTES: Int = 5
    const val BOT_RELOAD_SLOW: Int = 0
    const val BOT_RELOAD_NORMAL: Int = 1
    const val BOT_RELOAD_FAST: Int = 2
    const val DEFAULT_PRACTICE_BOT_RELOAD_MODE: Int = BOT_RELOAD_NORMAL
    const val DEFAULT_PRACTICE_BOT_FIRE_ENABLED: Boolean = true
    const val MIN_PRACTICE_BOTS: Int = 1
    const val MAX_OFFLINE_BOT_POOL: Int = PlayerState.MAX_OFFLINE_BOTS // Pool fijo pre-alocado de 20 bots (base BR)
    const val MAX_PRACTICE_BOTS_FFA: Int = 10
    const val MAX_PRACTICE_BOTS_NO_RESPAWN: Int = 7 // 1 jugador + 7 bots = 8 máximo en 4v4 Sin Respawn
    const val MAX_PRACTICE_BOTS: Int = MAX_OFFLINE_BOT_POOL
    const val DEFAULT_PRACTICE_BOT_COUNT: Int = 1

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

    fun isGyroInvertYaw(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_GYRO_INVERT_YAW, DEFAULT_GYRO_INVERT_YAW)
    }

    fun setGyroInvertYaw(context: Context, invert: Boolean) {
        prefs(context).edit().putBoolean(KEY_GYRO_INVERT_YAW, invert).apply()
    }

    fun isGyroInvertPitch(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_GYRO_INVERT_PITCH, DEFAULT_GYRO_INVERT_PITCH)
    }

    fun setGyroInvertPitch(context: Context, invert: Boolean) {
        prefs(context).edit().putBoolean(KEY_GYRO_INVERT_PITCH, invert).apply()
    }

    fun getGyroYawSign(context: Context): Float {
        return if (isGyroInvertYaw(context)) -1f else 1f
    }

    fun getGyroPitchSign(context: Context): Float {
        return if (isGyroInvertPitch(context)) -1f else 1f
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
        return when (raw) {
            30 -> 30
            90 -> 90
            else -> 60
        }
    }

    fun setTargetFps(context: Context, fps: Int) {
        val safe = when (fps) {
            30 -> 30
            90 -> 90
            else -> 60
        }
        prefs(context).edit().putInt(KEY_TARGET_FPS, safe).apply()
        GamePrefs.setTargetFps(context, safe)
    }

    fun isShowFpsEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_FPS, DEFAULT_SHOW_FPS)
    }

    fun setShowFpsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_FPS, enabled).apply()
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

    fun getMusicVolume(context: Context): Int {
        return prefs(context).getInt(KEY_MUSIC_VOLUME, DEFAULT_MUSIC_VOLUME).coerceIn(0, 100)
    }

    fun setMusicVolume(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_MUSIC_VOLUME, pct.coerceIn(0, 100)).apply()
    }

    fun getSfxVolume(context: Context): Int {
        return prefs(context).getInt(KEY_SFX_VOLUME, DEFAULT_SFX_VOLUME).coerceIn(0, 100)
    }

    fun setSfxVolume(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SFX_VOLUME, pct.coerceIn(0, 100)).apply()
    }

    // --- Bot de práctica ---
    fun getPracticeBotDifficulty(context: Context): Int {
        val raw = prefs(context).getInt(KEY_PRACTICE_BOT_DIFFICULTY, DEFAULT_PRACTICE_BOT_DIFFICULTY)
        return PracticeBotAi.BotDifficulty.fromCode(raw).code
    }

    fun setPracticeBotDifficulty(context: Context, code: Int) {
        val safe = PracticeBotAi.BotDifficulty.fromCode(code).code
        prefs(context).edit().putInt(KEY_PRACTICE_BOT_DIFFICULTY, safe).apply()
    }

    fun getPracticeModeCode(context: Context): Int {
        val raw = prefs(context).getInt(KEY_PRACTICE_MODE_CODE, DEFAULT_PRACTICE_MODE_CODE)
        return when (raw) {
            PRACTICE_MODE_4V4_NO_RESPAWN,
            PRACTICE_MODE_TDM -> PRACTICE_MODE_4V4_NO_RESPAWN
            else -> PRACTICE_MODE_FFA
        }
    }

    fun setPracticeModeCode(context: Context, code: Int) {
        val safe = if (code == PRACTICE_MODE_4V4_NO_RESPAWN) {
            PRACTICE_MODE_4V4_NO_RESPAWN
        } else {
            PRACTICE_MODE_FFA
        }
        prefs(context).edit().putInt(KEY_PRACTICE_MODE_CODE, safe).apply()
    }

    fun getPracticeTimeMinutes(context: Context): Int {
        val raw = prefs(context).getInt(KEY_PRACTICE_TIME_MINUTES, DEFAULT_PRACTICE_TIME_MINUTES)
        return when (raw) {
            0, 3, 5, 10 -> raw
            else -> DEFAULT_PRACTICE_TIME_MINUTES
        }
    }

    fun setPracticeTimeMinutes(context: Context, minutes: Int) {
        val safe = when (minutes) {
            0, 3, 5, 10 -> minutes
            else -> DEFAULT_PRACTICE_TIME_MINUTES
        }
        prefs(context).edit().putInt(KEY_PRACTICE_TIME_MINUTES, safe).apply()
    }

    fun getPracticeBotReloadMode(context: Context): Int {
        return prefs(context).getInt(KEY_PRACTICE_BOT_RELOAD_MODE, DEFAULT_PRACTICE_BOT_RELOAD_MODE)
            .coerceIn(BOT_RELOAD_SLOW, BOT_RELOAD_FAST)
    }

    fun setPracticeBotReloadMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY_PRACTICE_BOT_RELOAD_MODE, mode.coerceIn(BOT_RELOAD_SLOW, BOT_RELOAD_FAST)).apply()
    }

    fun getPracticeBotReloadScale(context: Context): Float {
        return reloadScaleForMode(getPracticeBotReloadMode(context))
    }

    fun reloadScaleForMode(mode: Int): Float = when (mode) {
        BOT_RELOAD_SLOW -> 1.50f
        BOT_RELOAD_FAST -> 0.65f
        else -> 1.00f
    }

    fun isPracticeBotFireEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_PRACTICE_BOT_FIRE_ENABLED, DEFAULT_PRACTICE_BOT_FIRE_ENABLED)
    }

    fun setPracticeBotFireEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PRACTICE_BOT_FIRE_ENABLED, enabled).apply()
    }

    fun maxBotsForPracticeMode(modeCode: Int): Int {
        return when (modeCode) {
            PRACTICE_MODE_4V4_NO_RESPAWN -> MAX_PRACTICE_BOTS_NO_RESPAWN
            PRACTICE_MODE_FFA -> MAX_PRACTICE_BOTS_FFA
            else -> MAX_OFFLINE_BOT_POOL
        }
    }

    fun getPracticeBotCount(context: Context): Int {
        return prefs(context).getInt(KEY_PRACTICE_BOT_COUNT, DEFAULT_PRACTICE_BOT_COUNT)
            .coerceIn(MIN_PRACTICE_BOTS, MAX_OFFLINE_BOT_POOL)
    }

    fun getPracticeBotCountForMode(context: Context, modeCode: Int): Int {
        return getPracticeBotCount(context).coerceIn(MIN_PRACTICE_BOTS, maxBotsForPracticeMode(modeCode))
    }

    fun setPracticeBotCount(context: Context, count: Int) {
        val safe = count.coerceIn(MIN_PRACTICE_BOTS, MAX_OFFLINE_BOT_POOL)
        prefs(context).edit().putInt(KEY_PRACTICE_BOT_COUNT, safe).apply()
    }

    // --- Disparo, ADS, curva y multiplicadores de sensibilidad por arma ---
    fun getMainFireMode(context: Context): Int {
        val raw = prefs(context).getInt(KEY_MAIN_FIRE_MODE, DEFAULT_MAIN_FIRE_MODE)
        return if (raw == FIRE_MODE_HIP_ONLY) FIRE_MODE_HIP_ONLY else FIRE_MODE_ADS_AND_FIRE
    }

    fun setMainFireMode(context: Context, mode: Int) {
        val safe = if (mode == FIRE_MODE_HIP_ONLY) FIRE_MODE_HIP_ONLY else FIRE_MODE_ADS_AND_FIRE
        prefs(context).edit().putInt(KEY_MAIN_FIRE_MODE, safe).apply()
    }

    fun getAdsMode(context: Context): Int {
        val raw = prefs(context).getInt(KEY_ADS_MODE, DEFAULT_ADS_MODE)
        return if (raw == ADS_MODE_TOGGLE) ADS_MODE_TOGGLE else ADS_MODE_HOLD
    }

    fun setAdsMode(context: Context, mode: Int) {
        val safe = if (mode == ADS_MODE_TOGGLE) ADS_MODE_TOGGLE else ADS_MODE_HOLD
        prefs(context).edit().putInt(KEY_ADS_MODE, safe).apply()
    }

    fun getJoystickCurve(context: Context): Int {
        return prefs(context).getInt(KEY_JOYSTICK_CURVE, DEFAULT_JOYSTICK_CURVE)
            .coerceIn(JOY_CURVE_LINEAR, JOY_CURVE_FAST)
    }

    fun setJoystickCurve(context: Context, curve: Int) {
        prefs(context).edit().putInt(KEY_JOYSTICK_CURVE, curve.coerceIn(JOY_CURVE_LINEAR, JOY_CURVE_FAST)).apply()
    }

    fun getSensMultSmgCarbinePct(context: Context): Int {
        return prefs(context).getInt(KEY_SENS_MULT_SMG_CARBINE, DEFAULT_SENS_MULT_PCT).coerceIn(50, 150)
    }

    fun setSensMultSmgCarbinePct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SENS_MULT_SMG_CARBINE, pct.coerceIn(50, 150)).apply()
    }

    fun getSensMultPistolPct(context: Context): Int {
        return prefs(context).getInt(KEY_SENS_MULT_PISTOL, DEFAULT_SENS_MULT_PCT).coerceIn(50, 150)
    }

    fun setSensMultPistolPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SENS_MULT_PISTOL, pct.coerceIn(50, 150)).apply()
    }

    fun getSensMultDmrSniperPct(context: Context): Int {
        return prefs(context).getInt(KEY_SENS_MULT_DMR_SNIPER, DEFAULT_SENS_MULT_PCT).coerceIn(50, 150)
    }

    fun setSensMultDmrSniperPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SENS_MULT_DMR_SNIPER, pct.coerceIn(50, 150)).apply()
    }

    fun getSensMultMeleePct(context: Context): Int {
        return prefs(context).getInt(KEY_SENS_MULT_MELEE, DEFAULT_SENS_MULT_PCT).coerceIn(50, 150)
    }

    fun setSensMultMeleePct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SENS_MULT_MELEE, pct.coerceIn(50, 150)).apply()
    }

    fun sensitivityCategoryFor(weapon: WeaponDefinition?): Int {
        if (weapon == null) return SENS_CAT_SMG_CARBINE
        if (weapon.isMelee || weapon.kind == WeaponKind.MELEE) return SENS_CAT_MELEE
        if (weapon.kind == WeaponKind.PISTOL) return SENS_CAT_PISTOL
        return when (weapon.category) {
            WeaponCategory.MARKSMAN, WeaponCategory.SNIPER -> SENS_CAT_DMR_SNIPER
            WeaponCategory.SMG, WeaponCategory.CARBINE, WeaponCategory.ASSAULT_RIFLE,
            WeaponCategory.LMG, WeaponCategory.SHOTGUN, WeaponCategory.SPECIAL, null -> SENS_CAT_SMG_CARBINE
        }
    }

    // --- FOV (1P, 3P y dinámico independientes) y escala de resolución ---
    private fun snapFov(value: Int, minDeg: Int, maxDeg: Int): Int {
        val raw = value.coerceIn(minDeg, maxDeg)
        val snapped = minDeg + (((raw - minDeg) + (FOV_STEP_DEG / 2)) / FOV_STEP_DEG) * FOV_STEP_DEG
        return snapped.coerceIn(minDeg, maxDeg)
    }

    fun getFov1pDeg(context: Context): Int {
        val p = prefs(context)
        val fallback = if (p.contains(KEY_FOV_DEG)) {
            p.getInt(KEY_FOV_DEG, DEFAULT_FOV_1P_DEG)
        } else {
            DEFAULT_FOV_1P_DEG
        }
        return snapFov(p.getInt(KEY_FOV_1P_DEG, fallback), MIN_FOV_1P_DEG, MAX_FOV_1P_DEG)
    }

    fun setFov1pDeg(context: Context, fovDeg: Int) {
        val safe = snapFov(fovDeg, MIN_FOV_1P_DEG, MAX_FOV_1P_DEG)
        prefs(context).edit().putInt(KEY_FOV_1P_DEG, safe).apply()
    }

    fun getFov3pDeg(context: Context): Int {
        val raw = prefs(context).getInt(KEY_FOV_3P_DEG, DEFAULT_FOV_3P_DEG)
        return snapFov(raw, MIN_FOV_3P_DEG, MAX_FOV_3P_DEG)
    }

    fun setFov3pDeg(context: Context, fovDeg: Int) {
        val safe = snapFov(fovDeg, MIN_FOV_3P_DEG, MAX_FOV_3P_DEG)
        prefs(context).edit().putInt(KEY_FOV_3P_DEG, safe).apply()
    }

    fun isDynamicFovEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_DYNAMIC_FOV_ENABLED, DEFAULT_DYNAMIC_FOV_ENABLED)
    }

    fun setDynamicFovEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DYNAMIC_FOV_ENABLED, enabled).apply()
    }

    fun getFovDeg(context: Context): Int = getFov1pDeg(context)

    fun setFovDeg(context: Context, fovDeg: Int) {
        setFov1pDeg(context, fovDeg)
    }

    fun getResolutionScale(context: Context): Int {
        return prefs(context).getInt(KEY_RES_SCALE, DEFAULT_RES_SCALE)
            .coerceIn(RES_SCALE_LOW, RES_SCALE_NATIVE)
    }

    fun setResolutionScale(context: Context, scaleCode: Int) {
        prefs(context).edit().putInt(KEY_RES_SCALE, scaleCode.coerceIn(RES_SCALE_LOW, RES_SCALE_NATIVE)).apply()
    }

    fun resolutionScaleFactor(scaleCode: Int): Float = when (scaleCode) {
        RES_SCALE_LOW -> 0.65f
        RES_SCALE_MEDIUM -> 0.82f
        else -> 1.0f
    }

    // --- HUD / Jugabilidad ---
    fun getKillfeedFormat(context: Context): Int {
        return prefs(context).getInt(KEY_KILLFEED_FORMAT, DEFAULT_KILLFEED_FORMAT)
            .coerceIn(KILLFEED_NARRATIVE, KILLFEED_HIDDEN)
    }

    fun setKillfeedFormat(context: Context, format: Int) {
        prefs(context).edit().putInt(KEY_KILLFEED_FORMAT, format.coerceIn(KILLFEED_NARRATIVE, KILLFEED_HIDDEN)).apply()
    }

    fun isPlateCounterShown(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_PLATE_COUNTER, DEFAULT_SHOW_PLATE_COUNTER)
    }

    fun setPlateCounterShown(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_PLATE_COUNTER, show).apply()
    }

    @Deprecated("Aviso intrusivo eliminado; recarga al plaquear se bloquea silenciosamente.")
    fun isReloadBlockedAlertShown(context: Context): Boolean = false

    @Deprecated("Aviso intrusivo eliminado; recarga al plaquear se bloquea silenciosamente.")
    fun setReloadBlockedAlertShown(context: Context, show: Boolean) {}

    fun isHeadshotHitmarkerShown(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_HEADSHOT_HITMARKER, DEFAULT_SHOW_HEADSHOT_HITMARKER)
    }

    fun setHeadshotHitmarkerShown(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_HEADSHOT_HITMARKER, show).apply()
    }

    // --- Habilidades ---
    fun isSkillCooldownHudShown(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_SKILL_COOLDOWN_HUD, DEFAULT_SHOW_SKILL_COOLDOWN_HUD)
    }

    fun setSkillCooldownHudShown(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_SKILL_COOLDOWN_HUD, show).apply()
    }

    fun isWeaponMasteryAlertShown(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_WEAPON_MASTERY_ALERT, DEFAULT_SHOW_WEAPON_MASTERY_ALERT)
    }

    fun setWeaponMasteryAlertShown(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_WEAPON_MASTERY_ALERT, show).apply()
    }

    fun isActiveSkillNoticeShown(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_SHOW_ACTIVE_SKILL_NOTICE, DEFAULT_SHOW_ACTIVE_SKILL_NOTICE)
    }

    fun setActiveSkillNoticeShown(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_ACTIVE_SKILL_NOTICE, show).apply()
    }

    // --- Red LAN / Online ---
    fun getNetworkModeReserved(context: Context): Int {
        val raw = prefs(context).getInt(KEY_NETWORK_MODE_RESERVED, DEFAULT_NETWORK_MODE_RESERVED)
        return if (raw == NET_MODE_ONLINE) NET_MODE_ONLINE else NET_MODE_LAN
    }

    fun setNetworkModeReserved(context: Context, mode: Int) {
        val safe = if (mode == NET_MODE_ONLINE) NET_MODE_ONLINE else NET_MODE_LAN
        prefs(context).edit().putInt(KEY_NETWORK_MODE_RESERVED, safe).apply()
    }

    fun isOnlineNetworkMode(context: Context): Boolean {
        return getNetworkModeReserved(context) == NET_MODE_ONLINE
    }

    fun getOnlineServerUrl(context: Context): String {
        val raw = prefs(context).getString(KEY_ONLINE_SERVER_URL, "")
        if (!raw.isNullOrBlank()) {
            return com.sindako.fararena.network.OnlineRelayTransport.normalizeServerUrl(raw)
        }
        val legacyHost = prefs(context).getString(KEY_ONLINE_RELAY_HOST, "")?.trim().orEmpty()
        if (legacyHost.isNotEmpty() && !legacyHost.equals(com.sindako.fararena.network.OnlineRelayTransport.LEGACY_UDP_RELAY_HOST, ignoreCase = true)) {
            return if (com.sindako.fararena.network.OnlineRelayTransport.isHttpOrWsEndpoint(legacyHost)) {
                com.sindako.fararena.network.OnlineRelayTransport.normalizeServerUrl(legacyHost)
            } else {
                legacyHost
            }
        }
        return DEFAULT_ONLINE_SERVER_URL
    }

    fun setOnlineServerUrl(context: Context, urlOrHost: String) {
        val clean = urlOrHost.trim()
        val stored = if (clean.isEmpty()) {
            DEFAULT_ONLINE_SERVER_URL
        } else if (com.sindako.fararena.network.OnlineRelayTransport.isHttpOrWsEndpoint(clean)) {
            com.sindako.fararena.network.OnlineRelayTransport.normalizeServerUrl(clean)
        } else {
            clean
        }
        prefs(context).edit().putString(KEY_ONLINE_SERVER_URL, stored).apply()
    }

    fun getOnlineRelayHost(context: Context): String {
        val raw = prefs(context).getString(KEY_ONLINE_RELAY_HOST, "")?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals(com.sindako.fararena.network.OnlineRelayTransport.LEGACY_UDP_RELAY_HOST, ignoreCase = true)) {
            return getOnlineServerUrl(context)
        }
        return raw
    }

    fun setOnlineRelayHost(context: Context, host: String) {
        val clean = host.trim()
        prefs(context).edit().putString(
            KEY_ONLINE_RELAY_HOST,
            if (clean.isEmpty()) DEFAULT_ONLINE_SERVER_URL else clean
        ).apply()
        setOnlineServerUrl(context, if (clean.isEmpty()) DEFAULT_ONLINE_SERVER_URL else clean)
    }

    fun getOnlineRelayPort(context: Context): Int {
        val port = prefs(context).getInt(KEY_ONLINE_RELAY_PORT, DEFAULT_ONLINE_RELAY_PORT)
        return if (port == com.sindako.fararena.network.OnlineRelayTransport.LEGACY_UDP_RELAY_PORT) {
            DEFAULT_ONLINE_RELAY_PORT
        } else {
            port.coerceIn(80, 65535)
        }
    }

    fun setOnlineRelayPort(context: Context, port: Int) {
        prefs(context).edit().putInt(KEY_ONLINE_RELAY_PORT, port.coerceIn(80, 65535)).apply()
    }

    // --- Audio extendido ---
    fun getHudVolume(context: Context): Int {
        return prefs(context).getInt(KEY_HUD_VOLUME, DEFAULT_HUD_VOLUME).coerceIn(0, 100)
    }

    fun setHudVolume(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_HUD_VOLUME, pct.coerceIn(0, 100)).apply()
    }

    fun getFootstepsAlertsVolume(context: Context): Int {
        return prefs(context).getInt(KEY_FOOTSTEPS_ALERTS_VOLUME, DEFAULT_FOOTSTEPS_ALERTS_VOLUME).coerceIn(0, 100)
    }

    fun setFootstepsAlertsVolume(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_FOOTSTEPS_ALERTS_VOLUME, pct.coerceIn(0, 100)).apply()
    }

    fun getAudioOutputMode(context: Context): Int {
        val raw = prefs(context).getInt(KEY_AUDIO_OUTPUT_MODE, DEFAULT_AUDIO_OUTPUT_MODE)
        return if (raw == AUDIO_OUTPUT_MONO) AUDIO_OUTPUT_MONO else AUDIO_OUTPUT_STEREO
    }

    fun setAudioOutputMode(context: Context, mode: Int) {
        val safe = if (mode == AUDIO_OUTPUT_MONO) AUDIO_OUTPUT_MONO else AUDIO_OUTPUT_STEREO
        prefs(context).edit().putInt(KEY_AUDIO_OUTPUT_MODE, safe).apply()
    }

    // --- Accesibilidad ---
    fun getHudFontScale(context: Context): Int {
        return prefs(context).getInt(KEY_HUD_FONT_SCALE, DEFAULT_HUD_FONT_SCALE)
            .coerceIn(FONT_SCALE_NORMAL, FONT_SCALE_XLARGE)
    }

    fun setHudFontScale(context: Context, scaleCode: Int) {
        prefs(context).edit().putInt(KEY_HUD_FONT_SCALE, scaleCode.coerceIn(FONT_SCALE_NORMAL, FONT_SCALE_XLARGE)).apply()
    }

    fun hudFontScaleFactor(scaleCode: Int): Float = when (scaleCode) {
        FONT_SCALE_LARGE -> 1.15f
        FONT_SCALE_XLARGE -> 1.30f
        else -> 1.0f
    }

    fun getColorblindMode(context: Context): Int {
        return prefs(context).getInt(KEY_COLORBLIND_MODE, DEFAULT_COLORBLIND_MODE)
            .coerceIn(COLORBLIND_NONE, COLORBLIND_TRITANOPIA)
    }

    fun setColorblindMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(KEY_COLORBLIND_MODE, mode.coerceIn(COLORBLIND_NONE, COLORBLIND_TRITANOPIA)).apply()
    }

    fun isHapticFeedbackEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_HAPTIC_FEEDBACK, DEFAULT_HAPTIC_FEEDBACK)
    }

    fun setHapticFeedbackEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC_FEEDBACK, enabled).apply()
    }

    fun resetDefaults(context: Context) {
        setGeneralSensitivityPct(context, DEFAULT_GENERAL_SENS_PCT)
        setAdsSensitivityPct(context, DEFAULT_ADS_SENS_PCT)
        setMainFireMode(context, DEFAULT_MAIN_FIRE_MODE)
        setAdsMode(context, DEFAULT_ADS_MODE)
        setJoystickCurve(context, DEFAULT_JOYSTICK_CURVE)
        setSensMultSmgCarbinePct(context, DEFAULT_SENS_MULT_PCT)
        setSensMultPistolPct(context, DEFAULT_SENS_MULT_PCT)
        setSensMultDmrSniperPct(context, DEFAULT_SENS_MULT_PCT)
        setSensMultMeleePct(context, DEFAULT_SENS_MULT_PCT)
        setGyroEnabled(context, DEFAULT_GYRO_ENABLED)
        setGyroSensitivityPct(context, DEFAULT_GYRO_SENS_PCT)
        setGyroInvertYaw(context, DEFAULT_GYRO_INVERT_YAW)
        setGyroInvertPitch(context, DEFAULT_GYRO_INVERT_PITCH)
        setJoystickDeadZone(context, DEFAULT_DEAD_ZONE)
        setTextureFilter(context, DEFAULT_TEXTURE_FILTER)
        setOverlayEnabled(context, DEFAULT_OVERLAY_ENABLED)
        setHitboxDebugWireframeEnabled(context, DEFAULT_HITBOX_DEBUG)
        setQuality(context, DEFAULT_QUALITY)
        setTargetFps(context, DEFAULT_TARGET_FPS)
        setShowFpsEnabled(context, DEFAULT_SHOW_FPS)
        setFov1pDeg(context, DEFAULT_FOV_1P_DEG)
        setFov3pDeg(context, DEFAULT_FOV_3P_DEG)
        setDynamicFovEnabled(context, DEFAULT_DYNAMIC_FOV_ENABLED)
        setResolutionScale(context, DEFAULT_RES_SCALE)
        setEffectsLevel(context, DEFAULT_EFFECTS_LEVEL)
        setFxShellsEnabled(context, DEFAULT_FX_SHELLS)
        setFxMuzzleFlashEnabled(context, DEFAULT_FX_MUZZLE_FLASH)
        setFxImpactsTracersEnabled(context, DEFAULT_FX_IMPACTS_TRACERS)
        setKillfeedFormat(context, DEFAULT_KILLFEED_FORMAT)
        setPlateCounterShown(context, DEFAULT_SHOW_PLATE_COUNTER)
        setHeadshotHitmarkerShown(context, DEFAULT_SHOW_HEADSHOT_HITMARKER)
        setSkillCooldownHudShown(context, DEFAULT_SHOW_SKILL_COOLDOWN_HUD)
        setWeaponMasteryAlertShown(context, DEFAULT_SHOW_WEAPON_MASTERY_ALERT)
        setActiveSkillNoticeShown(context, DEFAULT_SHOW_ACTIVE_SKILL_NOTICE)
        setInterpDelayMs(context, DEFAULT_INTERP_DELAY_MS)
        setNetStatsOverlayEnabled(context, DEFAULT_NET_STATS_OVERLAY)
        setNetworkModeReserved(context, DEFAULT_NETWORK_MODE_RESERVED)
        setOnlineServerUrl(context, DEFAULT_ONLINE_SERVER_URL)
        setOnlineRelayHost(context, DEFAULT_ONLINE_SERVER_URL)
        setOnlineRelayPort(context, DEFAULT_ONLINE_RELAY_PORT)
        setMasterVolume(context, DEFAULT_MASTER_VOLUME)
        setMusicVolume(context, DEFAULT_MUSIC_VOLUME)
        setSfxVolume(context, DEFAULT_SFX_VOLUME)
        setHudVolume(context, DEFAULT_HUD_VOLUME)
        setFootstepsAlertsVolume(context, DEFAULT_FOOTSTEPS_ALERTS_VOLUME)
        setAudioOutputMode(context, DEFAULT_AUDIO_OUTPUT_MODE)
        setHudFontScale(context, DEFAULT_HUD_FONT_SCALE)
        setColorblindMode(context, DEFAULT_COLORBLIND_MODE)
        setHapticFeedbackEnabled(context, DEFAULT_HAPTIC_FEEDBACK)
        setPracticeBotDifficulty(context, DEFAULT_PRACTICE_BOT_DIFFICULTY)
        setPracticeModeCode(context, DEFAULT_PRACTICE_MODE_CODE)
        setPracticeTimeMinutes(context, DEFAULT_PRACTICE_TIME_MINUTES)
        setPracticeBotReloadMode(context, DEFAULT_PRACTICE_BOT_RELOAD_MODE)
        setPracticeBotFireEnabled(context, DEFAULT_PRACTICE_BOT_FIRE_ENABLED)
        setPracticeBotCount(context, DEFAULT_PRACTICE_BOT_COUNT)
    }
}
