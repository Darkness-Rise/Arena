package com.sindako.fararena

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

object GamePrefs {
    private const val PREFS_NAME: String = "far_arena_prefs"

    private const val KEY_WEAPON_ID: String = "weapon_id"
    private const val KEY_SKIN_ID: String = "skin_id"
    private const val KEY_SENSITIVITY_PCT: String = "sensitivity_pct"
    private const val KEY_VOLUME_PCT: String = "volume_pct"
    private const val KEY_QUALITY: String = "quality"
    private const val KEY_TARGET_FPS: String = "target_fps"
    private const val KEY_LAST_ROOM_NAME: String = "last_room_name"

    // Intent extras passed from menus into MainActivity
    const val EXTRA_ROLE: String = "extra_role"
    const val EXTRA_IS_HOST: String = "extra_is_host"
    const val EXTRA_HOST_IP: String = "extra_host_ip"
    const val EXTRA_HOST_PORT: String = "extra_host_port"
    const val EXTRA_ROOM_NAME: String = "extra_room_name"
    const val EXTRA_ROUND_MINUTES: String = "extra_round_minutes"
    const val EXTRA_HAS_PASSWORD: String = "extra_has_password"
    const val EXTRA_PASSWORD_HASH: String = "extra_password_hash"
    const val EXTRA_WEAPON_ID: String = "extra_weapon_id"
    const val EXTRA_SKIN_ID: String = "extra_skin_id"

    const val DEFAULT_HOST_PORT: Int = 45454
    const val DEFAULT_ROUND_MINUTES: Int = 5

    // Weapon definitions (indexed by weaponId)
    val WEAPON_NAMES: Array<String> = arrayOf(
        "Rifle Táctico",
        "Subfusil Compacto",
        "Escopeta Urbana"
    )
    val WEAPON_STATS: Array<String> = arrayOf(
        "Daño 25 · Cadencia media · Precisión alta",
        "Daño 16 · Cadencia rápida · Corto/medio alcance",
        "Daño 45 · Cadencia lenta · Alto impacto"
    )
    val WEAPON_DAMAGES: IntArray = intArrayOf(25, 16, 45)
    val WEAPON_COOLDOWNS: FloatArray = floatArrayOf(0.22f, 0.13f, 0.55f)

    // Skin definitions (indexed by skinId)
    val SKIN_NAMES: Array<String> = arrayOf(
        "Ghost Índigo",
        "Espectro Carbón",
        "Centinela Acero"
    )
    val SKIN_DESCS: Array<String> = arrayOf(
        "Capucha negra con acentos #2D2B8C",
        "Perfil sigiloso oscuro de alto contraste",
        "Blindaje táctico gris azulado"
    )
    val SKIN_R: FloatArray = floatArrayOf(0.32f, 0.24f, 0.44f)
    val SKIN_G: FloatArray = floatArrayOf(0.30f, 0.26f, 0.49f)
    val SKIN_B: FloatArray = floatArrayOf(0.78f, 0.30f, 0.58f)

    const val QUALITY_LOW: Int = 0
    const val QUALITY_MEDIUM: Int = 1
    const val QUALITY_HIGH: Int = 2

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getWeaponId(context: Context): Int {
        return prefs(context).getInt(KEY_WEAPON_ID, 0).coerceIn(0, WEAPON_NAMES.size - 1)
    }

    fun setWeaponId(context: Context, weaponId: Int) {
        prefs(context).edit().putInt(KEY_WEAPON_ID, weaponId.coerceIn(0, WEAPON_NAMES.size - 1)).apply()
    }

    fun getSkinId(context: Context): Int {
        return prefs(context).getInt(KEY_SKIN_ID, 0).coerceIn(0, SKIN_NAMES.size - 1)
    }

    fun setSkinId(context: Context, skinId: Int) {
        prefs(context).edit().putInt(KEY_SKIN_ID, skinId.coerceIn(0, SKIN_NAMES.size - 1)).apply()
    }

    fun getSensitivityPct(context: Context): Int {
        return prefs(context).getInt(KEY_SENSITIVITY_PCT, 50).coerceIn(10, 100)
    }

    fun setSensitivityPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SENSITIVITY_PCT, pct.coerceIn(10, 100)).apply()
    }

    fun getSensitivityRadians(context: Context): Float {
        val pct = getSensitivityPct(context)
        // Maps 10..100 -> 0.0016f..0.0088f
        return 0.0008f + (pct * 0.00008f)
    }

    fun getVolumePct(context: Context): Int {
        return prefs(context).getInt(KEY_VOLUME_PCT, 80).coerceIn(0, 100)
    }

    fun setVolumePct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_VOLUME_PCT, pct.coerceIn(0, 100)).apply()
    }

    fun getQuality(context: Context): Int {
        return prefs(context).getInt(KEY_QUALITY, QUALITY_MEDIUM).coerceIn(QUALITY_LOW, QUALITY_HIGH)
    }

    fun setQuality(context: Context, quality: Int) {
        prefs(context).edit().putInt(KEY_QUALITY, quality.coerceIn(QUALITY_LOW, QUALITY_HIGH)).apply()
    }

    fun getTargetFps(context: Context): Int {
        val v = prefs(context).getInt(KEY_TARGET_FPS, 60)
        return if (v == 30) 30 else 60
    }

    fun setTargetFps(context: Context, fps: Int) {
        prefs(context).edit().putInt(KEY_TARGET_FPS, if (fps == 30) 30 else 60).apply()
    }

    fun getLastRoomName(context: Context): String {
        val raw = prefs(context).getString(KEY_LAST_ROOM_NAME, "Sala FAR")
        return if (raw.isNullOrBlank()) "Sala FAR" else raw
    }

    fun setLastRoomName(context: Context, name: String) {
        val clean = sanitizeRoomName(name)
        prefs(context).edit().putString(KEY_LAST_ROOM_NAME, clean).apply()
    }

    fun sanitizeRoomName(input: String): String {
        val cleaned = input.replace("|", " ").trim()
        if (cleaned.isEmpty()) return "Sala FAR"
        return if (cleaned.length > 24) cleaned.substring(0, 24) else cleaned
    }

    fun sha256Bytes(password: String): ByteArray {
        if (password.isEmpty()) return ByteArray(0)
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(password.toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(password: String): String {
        if (password.isEmpty()) return ""
        return bytesToHex(sha256Bytes(password))
    }

    fun hexToBytes(hex: String): ByteArray {
        if (hex.isEmpty() || hex.length % 2 != 0) return ByteArray(0)
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return ByteArray(0)
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hexDigits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexDigits[v ushr 4]
            chars[i * 2 + 1] = hexDigits[v and 0x0F]
        }
        return String(chars)
    }
}
