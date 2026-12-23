package com.sindako.fararena

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.io.File

/**
 * Persistencia dedicada a la skin y geometría del personaje en `SharedPreferences("far_arena_skin")`.
 *
 * Compatible con Android 4.4.2 (API 19). Se lee únicamente fuera del render loop OpenGL ES 2.0
 * y se transfiere como [SkinSnapshot] vía `Intent` o `JOIN_REQ` sin asignaciones por frame.
 */
object SkinPrefs {

    const val PREFS_NAME: String = "far_arena_skin"

    // Claves exactas en SharedPreferences
    private const val KEY_SKIN_SOURCE: String = "skinSource"
    private const val KEY_SKIN_ID: String = "skinId"
    private const val KEY_ARM_MODEL: String = "armModel"
    private const val KEY_CUSTOM_SKIN_HASH: String = "customSkinHash"
    private const val KEY_OVERLAY_ENABLED: String = "overlayEnabled"

    // Valores válidos de dominio
    const val SKIN_SOURCE_PRESET: String = "PRESET"
    const val SKIN_SOURCE_CUSTOM_FILE: String = "CUSTOM_FILE"

    const val ARM_MODEL_CLASSIC: String = "CLASSIC"
    const val ARM_MODEL_SLIM: String = "SLIM"

    // Claves de Intent independientes
    const val EXTRA_SKIN_SOURCE: String = "skin_source"
    const val EXTRA_SKIN_ID: String = "skin_id_ref"
    const val EXTRA_SKIN_ARM_MODEL: String = "skin_arm_model"
    const val EXTRA_SKIN_CUSTOM_HASH: String = "skin_custom_hash"
    const val EXTRA_SKIN_OVERLAY: String = "skin_overlay_enabled"

    /**
     * Foto inmutable de la configuración de skin lista para `Intent` y `JOIN_REQ`.
     */
    data class SkinSnapshot(
        val skinSource: String,
        val skinId: String,
        val armModel: String,
        val customSkinHash: String,
        val overlayEnabled: Boolean
    ) {
        val isCustomSkin: Boolean
            get() = skinSource == SKIN_SOURCE_CUSTOM_FILE && skinId.isNotEmpty()

        val presetSkinIndex: Int
            get() = if (isCustomSkin) 0 else skinId.toIntOrNull()?.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1) ?: 0

        val armModelCode: Int
            get() = if (armModel == ARM_MODEL_SLIM) GamePrefs.ARM_SLIM else GamePrefs.ARM_CLASSIC

        fun resolveCustomSkinPath(context: Context): String {
            if (!isCustomSkin) return ""
            val f = File(SkinRepository.getSkinsDir(context), skinId)
            if (f.exists() && f.isFile) return f.absolutePath
            val direct = File(skinId)
            return if (direct.exists() && direct.isFile) direct.absolutePath else ""
        }

        fun writeToIntent(intent: Intent) {
            intent.putExtra(EXTRA_SKIN_SOURCE, skinSource)
            intent.putExtra(EXTRA_SKIN_ID, skinId)
            intent.putExtra(EXTRA_SKIN_ARM_MODEL, armModel)
            intent.putExtra(EXTRA_SKIN_CUSTOM_HASH, customSkinHash)
            intent.putExtra(EXTRA_SKIN_OVERLAY, overlayEnabled)
            // Extras legados para compatibilidad
            intent.putExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_SOURCE, skinSource)
            intent.putExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_ID, skinId)
            intent.putExtra(LoadoutPrefs.EXTRA_LOADOUT_ARM_MODEL, armModel)
            intent.putExtra(LoadoutPrefs.EXTRA_LOADOUT_CUSTOM_HASH, customSkinHash)
            intent.putExtra(LoadoutPrefs.EXTRA_LOADOUT_OVERLAY, overlayEnabled)
            intent.putExtra(GamePrefs.EXTRA_SKIN_ID, presetSkinIndex)
            intent.putExtra(GamePrefs.EXTRA_ARM_MODEL, armModelCode)
            intent.putExtra(GamePrefs.EXTRA_OVERLAY_ENABLED, overlayEnabled)
        }

        companion object {
            fun fromIntent(intent: Intent?, context: Context): SkinSnapshot {
                val fallback = loadSnapshot(context)
                if (intent == null) return fallback

                val skinSource = (intent.getStringExtra(EXTRA_SKIN_SOURCE)
                    ?: intent.getStringExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_SOURCE))
                    ?.takeIf { it == SKIN_SOURCE_PRESET || it == SKIN_SOURCE_CUSTOM_FILE }
                    ?: fallback.skinSource
                val skinId = (intent.getStringExtra(EXTRA_SKIN_ID)
                    ?: intent.getStringExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_ID))
                    ?.takeIf { it.isNotEmpty() }
                    ?: fallback.skinId
                val armModel = (intent.getStringExtra(EXTRA_SKIN_ARM_MODEL)
                    ?: intent.getStringExtra(LoadoutPrefs.EXTRA_LOADOUT_ARM_MODEL))
                    ?.takeIf { it == ARM_MODEL_CLASSIC || it == ARM_MODEL_SLIM }
                    ?: fallback.armModel
                val customHash = intent.getStringExtra(EXTRA_SKIN_CUSTOM_HASH)
                    ?: intent.getStringExtra(LoadoutPrefs.EXTRA_LOADOUT_CUSTOM_HASH)
                    ?: fallback.customSkinHash
                val overlay = when {
                    intent.hasExtra(EXTRA_SKIN_OVERLAY) -> intent.getBooleanExtra(EXTRA_SKIN_OVERLAY, fallback.overlayEnabled)
                    intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_OVERLAY) -> intent.getBooleanExtra(LoadoutPrefs.EXTRA_LOADOUT_OVERLAY, fallback.overlayEnabled)
                    else -> fallback.overlayEnabled
                }

                return SkinSnapshot(
                    skinSource = skinSource,
                    skinId = skinId,
                    armModel = armModel,
                    customSkinHash = customHash,
                    overlayEnabled = overlay
                )
            }
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun legacyLoadoutPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(LoadoutPrefs.PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getSkinSource(context: Context): String {
        val raw = prefs(context).getString(KEY_SKIN_SOURCE, null)
        if (raw == SKIN_SOURCE_PRESET || raw == SKIN_SOURCE_CUSTOM_FILE) return raw
        val legacy = legacyLoadoutPrefs(context).getString(KEY_SKIN_SOURCE, null)
        if (legacy == SKIN_SOURCE_PRESET || legacy == SKIN_SOURCE_CUSTOM_FILE) return legacy
        return if (GamePrefs.getCustomSkinPath(context).isNotEmpty()) {
            SKIN_SOURCE_CUSTOM_FILE
        } else {
            SKIN_SOURCE_PRESET
        }
    }

    fun getSkinId(context: Context): String {
        val raw = prefs(context).getString(KEY_SKIN_ID, null)
        if (!raw.isNullOrEmpty()) return raw
        val legacy = legacyLoadoutPrefs(context).getString(KEY_SKIN_ID, null)
        if (!legacy.isNullOrEmpty()) return legacy
        val legacyPath = GamePrefs.getCustomSkinPath(context)
        return if (legacyPath.isNotEmpty()) {
            File(legacyPath).name
        } else {
            GamePrefs.getSkinId(context).toString()
        }
    }

    fun getArmModel(context: Context): String {
        val raw = prefs(context).getString(KEY_ARM_MODEL, null)
        if (raw == ARM_MODEL_CLASSIC || raw == ARM_MODEL_SLIM) return raw
        val legacy = legacyLoadoutPrefs(context).getString(KEY_ARM_MODEL, null)
        if (legacy == ARM_MODEL_CLASSIC || legacy == ARM_MODEL_SLIM) return legacy
        return if (GamePrefs.getArmModel(context) == GamePrefs.ARM_SLIM) {
            ARM_MODEL_SLIM
        } else {
            ARM_MODEL_CLASSIC
        }
    }

    fun setArmModel(context: Context, armModel: String) {
        val clean = if (armModel == ARM_MODEL_SLIM) ARM_MODEL_SLIM else ARM_MODEL_CLASSIC
        prefs(context).edit().putString(KEY_ARM_MODEL, clean).apply()
        GamePrefs.setArmModel(
            context,
            if (clean == ARM_MODEL_SLIM) GamePrefs.ARM_SLIM else GamePrefs.ARM_CLASSIC
        )
    }

    fun getCustomSkinHash(context: Context): String {
        val raw = prefs(context).getString(KEY_CUSTOM_SKIN_HASH, null)
        if (raw != null) return raw
        return legacyLoadoutPrefs(context).getString(KEY_CUSTOM_SKIN_HASH, "") ?: ""
    }

    fun isOverlayEnabled(context: Context): Boolean {
        val p = prefs(context)
        if (p.contains(KEY_OVERLAY_ENABLED)) {
            return p.getBoolean(KEY_OVERLAY_ENABLED, true)
        }
        val legacy = legacyLoadoutPrefs(context)
        if (legacy.contains(KEY_OVERLAY_ENABLED)) {
            return legacy.getBoolean(KEY_OVERLAY_ENABLED, true)
        }
        return GamePrefs.isOverlayEnabled(context)
    }

    fun setOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
        GamePrefs.setOverlayEnabled(context, enabled)
    }

    fun selectPresetSkin(context: Context, presetIndex: Int) {
        val safeIdx = presetIndex.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        prefs(context).edit()
            .putString(KEY_SKIN_SOURCE, SKIN_SOURCE_PRESET)
            .putString(KEY_SKIN_ID, safeIdx.toString())
            .putString(KEY_CUSTOM_SKIN_HASH, "")
            .apply()
        GamePrefs.setCustomSkinPath(context, "")
        GamePrefs.setSkinId(context, safeIdx)
    }

    fun selectCustomSkin(context: Context, skinFile: File, sha256Hex: String) {
        val normalized = sha256Hex.lowercase()
        prefs(context).edit()
            .putString(KEY_SKIN_SOURCE, SKIN_SOURCE_CUSTOM_FILE)
            .putString(KEY_SKIN_ID, skinFile.name)
            .putString(KEY_CUSTOM_SKIN_HASH, normalized)
            .apply()
        GamePrefs.setCustomSkinPath(context, skinFile.absolutePath)
    }

    fun loadSnapshot(context: Context): SkinSnapshot {
        var resolvedSource = getSkinSource(context)
        var skinId = getSkinId(context)
        var customHash = getCustomSkinHash(context)

        // Fallback seguro si el archivo PNG ya no existe en files/skins/
        if (resolvedSource == SKIN_SOURCE_CUSTOM_FILE) {
            val file = File(SkinRepository.getSkinsDir(context), skinId)
            val exists = (file.exists() && file.isFile) || File(skinId).exists()
            if (!exists) {
                resolvedSource = SKIN_SOURCE_PRESET
                skinId = GamePrefs.getSkinId(context).toString()
                customHash = ""
            } else if (customHash.isEmpty() && file.exists()) {
                customHash = SkinRepository.computeFileSha256Hex(file)
                prefs(context).edit().putString(KEY_CUSTOM_SKIN_HASH, customHash).apply()
            }
        }

        return SkinSnapshot(
            skinSource = resolvedSource,
            skinId = skinId,
            armModel = getArmModel(context),
            customSkinHash = customHash,
            overlayEnabled = isOverlayEnabled(context)
        )
    }

    fun shortHash(fullHashHex: String): String {
        val clean = fullHashHex.trim()
        return if (clean.length > 16) clean.substring(0, 16) else clean
    }
}
