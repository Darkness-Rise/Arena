package com.sindako.fararena

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.io.File

/**
 * Persistencia dedicada del equipamiento del jugador en SharedPreferences (`far_arena_loadout`).
 *
 * Compatible con Android 4.4.2 (API 19). Diseñado para leerse antes del loop OpenGL ES 2.0
 * y transferirse como [LoadoutSnapshot] vía `Intent` o `LanProtocol` sin asignaciones por frame.
 */
object LoadoutPrefs {

    const val PREFS_NAME: String = "far_arena_loadout"

    // Claves exactas en SharedPreferences
    private const val KEY_WEAPON_ID: String = "weaponId"
    private const val KEY_SECONDARY_WEAPON_ID: String = "secondaryWeaponId"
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

    // IDs estables de armas principales
    val PRIMARY_WEAPON_IDS: Array<String> = arrayOf("rifle", "smg", "shotgun")
    val SECONDARY_WEAPON_IDS: Array<String> = arrayOf("pistol", "compact_smg", "none")
    val SECONDARY_WEAPON_NAMES: Array<String> = arrayOf(
        "Pistola Táctica",
        "Micro Subfusil",
        "Ninguna"
    )
    val SECONDARY_WEAPON_STATS: Array<String> = arrayOf(
        "Respaldo rápido · Bajo retroceso",
        "Ráfaga cercana · Alta movilidad",
        "Sin arma secundaria"
    )

    // Claves de Intent para pasar LoadoutSnapshot entre Activities
    const val EXTRA_LOADOUT_WEAPON_ID: String = "loadout_weapon_id"
    const val EXTRA_LOADOUT_SECONDARY_ID: String = "loadout_secondary_weapon_id"
    const val EXTRA_LOADOUT_SKIN_SOURCE: String = "loadout_skin_source"
    const val EXTRA_LOADOUT_SKIN_ID: String = "loadout_skin_id"
    const val EXTRA_LOADOUT_ARM_MODEL: String = "loadout_arm_model"
    const val EXTRA_LOADOUT_CUSTOM_HASH: String = "loadout_custom_skin_hash"
    const val EXTRA_LOADOUT_OVERLAY: String = "loadout_overlay_enabled"

    /**
     * Foto inmutable del equipamiento lista para pasar entre pantallas por `Intent`
     * o enviar en `JOIN_REQ` al unirse a una partida LAN.
     */
    data class LoadoutSnapshot(
        val weaponId: String,
        val secondaryWeaponId: String,
        val skinSource: String,
        val skinId: String,
        val armModel: String,
        val customSkinHash: String,
        val overlayEnabled: Boolean
    ) {
        val weaponIndex: Int
            get() = weaponIndexOf(weaponId)

        val secondaryIndex: Int
            get() = secondaryIndexOf(secondaryWeaponId)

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
            // Compatibilidad si skinId ya contiene ruta completa
            val direct = File(skinId)
            return if (direct.exists() && direct.isFile) direct.absolutePath else ""
        }

        fun writeToIntent(intent: Intent) {
            intent.putExtra(EXTRA_LOADOUT_WEAPON_ID, weaponId)
            intent.putExtra(EXTRA_LOADOUT_SECONDARY_ID, secondaryWeaponId)
            intent.putExtra(EXTRA_LOADOUT_SKIN_SOURCE, skinSource)
            intent.putExtra(EXTRA_LOADOUT_SKIN_ID, skinId)
            intent.putExtra(EXTRA_LOADOUT_ARM_MODEL, armModel)
            intent.putExtra(EXTRA_LOADOUT_CUSTOM_HASH, customSkinHash)
            intent.putExtra(EXTRA_LOADOUT_OVERLAY, overlayEnabled)
            // Mantener compatibilidad con extras clásicos
            intent.putExtra(GamePrefs.EXTRA_WEAPON_ID, weaponIndex)
            intent.putExtra(GamePrefs.EXTRA_SKIN_ID, presetSkinIndex)
            intent.putExtra(GamePrefs.EXTRA_ARM_MODEL, armModelCode)
            intent.putExtra(GamePrefs.EXTRA_OVERLAY_ENABLED, overlayEnabled)
        }

        companion object {
            fun fromIntent(intent: Intent?, context: Context): LoadoutSnapshot {
                val fallback = loadSnapshot(context)
                if (intent == null) return fallback

                val weaponId = intent.getStringExtra(EXTRA_LOADOUT_WEAPON_ID)
                    ?.takeIf { it in PRIMARY_WEAPON_IDS }
                    ?: fallback.weaponId
                val secondaryId = intent.getStringExtra(EXTRA_LOADOUT_SECONDARY_ID)
                    ?.takeIf { it in SECONDARY_WEAPON_IDS }
                    ?: fallback.secondaryWeaponId
                val skinSource = intent.getStringExtra(EXTRA_LOADOUT_SKIN_SOURCE)
                    ?.takeIf { it == SKIN_SOURCE_PRESET || it == SKIN_SOURCE_CUSTOM_FILE }
                    ?: fallback.skinSource
                val skinId = intent.getStringExtra(EXTRA_LOADOUT_SKIN_ID)
                    ?.takeIf { it.isNotEmpty() }
                    ?: fallback.skinId
                val armModel = intent.getStringExtra(EXTRA_LOADOUT_ARM_MODEL)
                    ?.takeIf { it == ARM_MODEL_CLASSIC || it == ARM_MODEL_SLIM }
                    ?: fallback.armModel
                val customHash = intent.getStringExtra(EXTRA_LOADOUT_CUSTOM_HASH)
                    ?: fallback.customSkinHash
                val overlay = if (intent.hasExtra(EXTRA_LOADOUT_OVERLAY)) {
                    intent.getBooleanExtra(EXTRA_LOADOUT_OVERLAY, fallback.overlayEnabled)
                } else {
                    fallback.overlayEnabled
                }

                return LoadoutSnapshot(
                    weaponId = weaponId,
                    secondaryWeaponId = secondaryId,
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

    fun getWeaponId(context: Context): String {
        val raw = prefs(context).getString(KEY_WEAPON_ID, null)
        if (raw != null && raw in PRIMARY_WEAPON_IDS) return raw
        return PRIMARY_WEAPON_IDS[GamePrefs.getWeaponId(context)]
    }

    fun setWeaponId(context: Context, weaponId: String) {
        val clean = if (weaponId in PRIMARY_WEAPON_IDS) weaponId else PRIMARY_WEAPON_IDS[0]
        prefs(context).edit().putString(KEY_WEAPON_ID, clean).apply()
        GamePrefs.setWeaponId(context, weaponIndexOf(clean))
    }

    fun getSecondaryWeaponId(context: Context): String {
        val raw = prefs(context).getString(KEY_SECONDARY_WEAPON_ID, SECONDARY_WEAPON_IDS[0])
        return if (raw != null && raw in SECONDARY_WEAPON_IDS) raw else SECONDARY_WEAPON_IDS[0]
    }

    fun setSecondaryWeaponId(context: Context, secondaryWeaponId: String) {
        val clean = if (secondaryWeaponId in SECONDARY_WEAPON_IDS) {
            secondaryWeaponId
        } else {
            SECONDARY_WEAPON_IDS[0]
        }
        prefs(context).edit().putString(KEY_SECONDARY_WEAPON_ID, clean).apply()
    }

    fun getSkinSource(context: Context): String {
        val raw = prefs(context).getString(KEY_SKIN_SOURCE, null)
        if (raw == SKIN_SOURCE_PRESET || raw == SKIN_SOURCE_CUSTOM_FILE) return raw
        return if (GamePrefs.getCustomSkinPath(context).isNotEmpty()) {
            SKIN_SOURCE_CUSTOM_FILE
        } else {
            SKIN_SOURCE_PRESET
        }
    }

    fun getSkinId(context: Context): String {
        val raw = prefs(context).getString(KEY_SKIN_ID, null)
        if (!raw.isNullOrEmpty()) return raw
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
        return prefs(context).getString(KEY_CUSTOM_SKIN_HASH, "") ?: ""
    }

    fun isOverlayEnabled(context: Context): Boolean {
        val p = prefs(context)
        return if (p.contains(KEY_OVERLAY_ENABLED)) {
            p.getBoolean(KEY_OVERLAY_ENABLED, true)
        } else {
            GamePrefs.isOverlayEnabled(context)
        }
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
        val shortOrFull = sha256Hex.lowercase()
        prefs(context).edit()
            .putString(KEY_SKIN_SOURCE, SKIN_SOURCE_CUSTOM_FILE)
            .putString(KEY_SKIN_ID, skinFile.name)
            .putString(KEY_CUSTOM_SKIN_HASH, shortOrFull)
            .apply()
        GamePrefs.setCustomSkinPath(context, skinFile.absolutePath)
    }

    fun loadSnapshot(context: Context): LoadoutSnapshot {
        val source = getSkinSource(context)
        var skinId = getSkinId(context)
        var customHash = getCustomSkinHash(context)
        var resolvedSource = source

        // Fallback seguro si el archivo personalizado ya no existe en files/skins/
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

        return LoadoutSnapshot(
            weaponId = getWeaponId(context),
            secondaryWeaponId = getSecondaryWeaponId(context),
            skinSource = resolvedSource,
            skinId = skinId,
            armModel = getArmModel(context),
            customSkinHash = customHash,
            overlayEnabled = isOverlayEnabled(context)
        )
    }

    fun weaponIndexOf(weaponId: String): Int {
        for (i in PRIMARY_WEAPON_IDS.indices) {
            if (PRIMARY_WEAPON_IDS[i] == weaponId) return i
        }
        return 0
    }

    fun secondaryIndexOf(secondaryId: String): Int {
        for (i in SECONDARY_WEAPON_IDS.indices) {
            if (SECONDARY_WEAPON_IDS[i] == secondaryId) return i
        }
        return 0
    }

    fun shortHash(fullHashHex: String): String {
        val clean = fullHashHex.trim()
        return if (clean.length > 16) clean.substring(0, 16) else clean
    }
}
