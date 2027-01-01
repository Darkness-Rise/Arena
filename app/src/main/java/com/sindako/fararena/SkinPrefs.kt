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
    private const val KEY_ACTIVE_SKIN_ID: String = "activeSkinId"
    private const val KEY_SKIN_ID: String = "skinId"
    private const val KEY_ARM_MODEL: String = "armModel"
    private const val KEY_CUSTOM_SKIN_HASH: String = "customSkinHash"
    private const val KEY_OVERLAY_ENABLED: String = "overlayEnabled"
    private const val KEY_PASSIVE_1_ID: String = "passive1Id"
    private const val KEY_PASSIVE_2_ID: String = "passive2Id"
    private const val KEY_ACTIVE_SEMI_ID: String = "activeSemiId"
    private const val KEY_PASSIVE_SKILL_IDS: String = "passiveSkillIds"
    private const val KEY_PASSIVE_SKILL_LVL_0: String = "passiveSkillLevel0"
    private const val KEY_PASSIVE_SKILL_LVL_1: String = "passiveSkillLevel1"
    private const val KEY_ACTIVE_SEMI_SKILL_ID: String = "activeSemiSkillId"
    private const val KEY_ACTIVE_SEMI_SKILL_LVL: String = "activeSemiSkillLevel"

    // Valores válidos de dominio
    const val SKIN_SOURCE_PRESET: String = "PRESET"
    const val SKIN_SOURCE_CUSTOM_FILE: String = "CUSTOM_FILE"

    const val ARM_MODEL_CLASSIC: String = "CLASSIC"
    const val ARM_MODEL_SLIM: String = "SLIM"

    // Desbloqueo y catálogo de skin Artem (preservada al final del catálogo tras las 8 skins base)
    const val SKIN_INDEX_ARTEM: Int = 8
    const val ARTEM_SKIN_NAME: String = "Artem"

    /**
     * Digest SHA-256 precomputado del código secreto "azanov".
     * sha256("azanov") = 658dbb2130a965aa2c43656bf38ab5ef999b60ef4855cceb89239c72c46789b5
     * Evita guardar el código en texto plano o emitirlo en logs.
     */
    const val ARTEM_UNLOCK_CODE_SHA256: String =
        "658dbb2130a965aa2c43656bf38ab5ef999b60ef4855cceb89239c72c46789b5"

    /**
     * Flags de catálogo para Artem:
     * - `isUnlockedByDefault = false` / `requiresCodeUnlock = true`: bloqueada por defecto hasta canjear el código.
     */
    var isUnlockedByDefault: Boolean = false
    var requiresCodeUnlock: Boolean = true

    private const val KEY_ARTEM_CODE_UNLOCKED: String = "artem_code_unlocked"

    @Volatile
    private var cachedArtemUnlocked: Boolean = false

    // Claves de Intent independientes
    const val EXTRA_SKIN_SOURCE: String = "skin_source"
    const val EXTRA_SKIN_ID: String = "skin_id_ref"
    const val EXTRA_SKIN_ARM_MODEL: String = "skin_arm_model"
    const val EXTRA_SKIN_CUSTOM_HASH: String = "skin_custom_hash"
    const val EXTRA_SKIN_OVERLAY: String = "skin_overlay_enabled"
    const val EXTRA_PASSIVE_SKILL_0: String = "skill_passive_0_id"
    const val EXTRA_PASSIVE_SKILL_1: String = "skill_passive_1_id"
    const val EXTRA_PASSIVE_LVL_0: String = "skill_passive_0_lvl"
    const val EXTRA_PASSIVE_LVL_1: String = "skill_passive_1_lvl"
    const val EXTRA_ACTIVE_SEMI_SKILL: String = "skill_active_semi_id"
    const val EXTRA_ACTIVE_SEMI_LVL: String = "skill_active_semi_lvl"

    /**
     * Foto inmutable de la configuración de skin + habilidades lista para `Intent` y `JOIN_REQ`.
     * Mantiene `activeSkinId`, `passiveSkillIds[2]` y `activeSemiSkillId` desacoplados.
     */
    data class SkinSnapshot(
        val skinSource: String,
        val skinId: String,
        val armModel: String,
        val customSkinHash: String,
        val overlayEnabled: Boolean,
        val passiveSkillId0: Int = SkillCatalog.SKILL_ID_NONE,
        val passiveSkillId1: Int = SkillCatalog.SKILL_ID_NONE,
        val passiveSkillLevel0: Int = SkillCatalog.DEFAULT_LEVEL,
        val passiveSkillLevel1: Int = SkillCatalog.DEFAULT_LEVEL,
        val activeSemiSkillId: Int = SkillCatalog.SKILL_ID_NONE,
        val activeSemiSkillLevel: Int = SkillCatalog.DEFAULT_LEVEL
    ) {
        val activeSkinId: String
            get() = skinId

        fun writePassiveSkillIds(out: IntArray) {
            if (out.size >= 2) {
                out[0] = passiveSkillId0
                out[1] = passiveSkillId1
            }
        }
        val isCustomSkin: Boolean
            get() = skinSource == SKIN_SOURCE_CUSTOM_FILE && skinId.isNotEmpty()

        val presetSkinIndex: Int
            get() {
                if (isCustomSkin) return 0
                val parsed = skinId.toIntOrNull() ?: return 0
                val raw = if (parsed in 0 until GamePrefs.SKIN_NAMES.size) parsed else 0
                return if (SkinPrefs.isSkinUnlockedFast(raw)) raw else 0
            }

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
            intent.putExtra(EXTRA_PASSIVE_SKILL_0, passiveSkillId0)
            intent.putExtra(EXTRA_PASSIVE_SKILL_1, passiveSkillId1)
            intent.putExtra(EXTRA_PASSIVE_LVL_0, passiveSkillLevel0)
            intent.putExtra(EXTRA_PASSIVE_LVL_1, passiveSkillLevel1)
            intent.putExtra(EXTRA_ACTIVE_SEMI_SKILL, activeSemiSkillId)
            intent.putExtra(EXTRA_ACTIVE_SEMI_LVL, activeSemiSkillLevel)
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
                // Los IDs persistidos en SharedPreferences (far_arena_skin) son la fuente única de verdad
                // para S1, S2 y S3; así nunca se cuela un extra obsoleto o por defecto desde otro menú.
                val p0 = fallback.passiveSkillId0
                val p1 = fallback.passiveSkillId1
                val l0 = fallback.passiveSkillLevel0
                val l1 = fallback.passiveSkillLevel1
                val actId = fallback.activeSemiSkillId
                val actLvl = fallback.activeSemiSkillLevel

                return SkinSnapshot(
                    skinSource = skinSource,
                    skinId = skinId,
                    armModel = armModel,
                    customSkinHash = customHash,
                    overlayEnabled = overlay,
                    passiveSkillId0 = p0,
                    passiveSkillId1 = p1,
                    passiveSkillLevel0 = l0,
                    passiveSkillLevel1 = l1,
                    activeSemiSkillId = actId,
                    activeSemiSkillLevel = actLvl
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

    fun getActiveSkinId(context: Context): String {
        val p = prefs(context)
        val active = p.getString(KEY_ACTIVE_SKIN_ID, null)
        if (!active.isNullOrEmpty()) return active
        val raw = p.getString(KEY_SKIN_ID, null)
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

    fun getSkinId(context: Context): String = getActiveSkinId(context)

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

    fun isSkinUnlocked(context: Context, skinIndex: Int): Boolean {
        if (skinIndex != SKIN_INDEX_ARTEM) return true
        if (isUnlockedByDefault && !requiresCodeUnlock) {
            cachedArtemUnlocked = true
            return true
        }
        val unlocked = prefs(context).getBoolean(KEY_ARTEM_CODE_UNLOCKED, false)
        cachedArtemUnlocked = unlocked
        return unlocked
    }

    /**
     * Consulta rápida en caliente (zero-alloc / sin Context ni I/O) para onDrawFrame y snapshots.
     */
    fun isSkinUnlockedFast(skinIndex: Int): Boolean {
        if (skinIndex != SKIN_INDEX_ARTEM) return true
        if (isUnlockedByDefault && !requiresCodeUnlock) return true
        return cachedArtemUnlocked
    }

    /**
     * Valida el código de desbloqueo ingresado por el usuario comparando su digest SHA-256.
     * Solo se invoca desde la UI de configuración, nunca en el render loop.
     */
    fun unlockSkinWithCode(context: Context, inputCode: String): Boolean {
        val clean = inputCode.trim().lowercase()
        if (clean.isEmpty()) return false
        val hash = GamePrefs.sha256Hex(clean)
        if (hash.equals(ARTEM_UNLOCK_CODE_SHA256, ignoreCase = true)) {
            prefs(context).edit().putBoolean(KEY_ARTEM_CODE_UNLOCKED, true).apply()
            cachedArtemUnlocked = true
            return true
        }
        return false
    }

    fun setArtemCodeUnlocked(context: Context, unlocked: Boolean) {
        prefs(context).edit().putBoolean(KEY_ARTEM_CODE_UNLOCKED, unlocked).apply()
        cachedArtemUnlocked = unlocked
    }

    fun getPassiveSkillIds(context: Context, outIds: IntArray) {
        if (outIds.size < 2) return
        val p = prefs(context)
        var id0: Int
        var id1: Int
        if (p.contains(KEY_PASSIVE_1_ID) || p.contains(KEY_PASSIVE_2_ID)) {
            val raw0 = p.getInt(KEY_PASSIVE_1_ID, SkillCatalog.SKILL_ID_NONE)
            val raw1 = p.getInt(KEY_PASSIVE_2_ID, SkillCatalog.SKILL_ID_NONE)
            id0 = SkillCatalog.sanitizePassiveId(raw0, SkillCatalog.SKILL_ID_NONE)
            id1 = SkillCatalog.sanitizePassiveId(raw1, SkillCatalog.SKILL_ID_NONE)
        } else {
            val raw = p.getString(KEY_PASSIVE_SKILL_IDS, null)
            id0 = SkillCatalog.SKILL_ID_NONE
            id1 = SkillCatalog.SKILL_ID_NONE
            if (!raw.isNullOrEmpty()) {
                val comma = raw.indexOf(',')
                if (comma > 0) {
                    val p0 = raw.substring(0, comma).trim().toIntOrNull()
                    val p1 = raw.substring(comma + 1).trim().toIntOrNull()
                    if (p0 != null) id0 = SkillCatalog.sanitizePassiveId(p0, SkillCatalog.SKILL_ID_NONE)
                    if (p1 != null) id1 = SkillCatalog.sanitizePassiveId(p1, SkillCatalog.SKILL_ID_NONE)
                }
                if (id0 != SkillCatalog.SKILL_ID_NONE && id1 == id0) {
                    id1 = SkillCatalog.SKILL_ID_NONE
                }
                p.edit()
                    .putInt(KEY_PASSIVE_1_ID, id0)
                    .putInt(KEY_PASSIVE_2_ID, id1)
                    .apply()
            }
        }
        if (id0 != SkillCatalog.SKILL_ID_NONE && id1 == id0) {
            id1 = SkillCatalog.SKILL_ID_NONE
        }
        outIds[0] = id0
        outIds[1] = id1
    }

    fun getPassiveSkillLevel(context: Context, slotIndex: Int): Int {
        val key = if (slotIndex == 0) KEY_PASSIVE_SKILL_LVL_0 else KEY_PASSIVE_SKILL_LVL_1
        val raw = prefs(context).getInt(key, SkillCatalog.DEFAULT_LEVEL)
        return SkillCatalog.sanitizeLevel(raw)
    }

    /**
     * Equipa una habilidad pasiva (o `SKILL_ID_NONE` para desequipar) en Slot 0 o Slot 1
     * de forma independiente a la skin. Si la misma pasiva estaba en el otro slot, los intercambia.
     */
    fun setPassiveSkillId(context: Context, slotIndex: Int, skillId: Int) {
        val targetSlot = if (slotIndex == 0) 0 else 1
        if (skillId == SkillCatalog.SKILL_ID_NONE) {
            unequipPassiveSlot(context, targetSlot)
            return
        }
        val def = SkillCatalog.findById(skillId) ?: return
        if (def.type != SkillCatalog.SkillType.PASSIVE) return
        val ids = IntArray(2)
        getPassiveSkillIds(context, ids)
        val lvl0 = getPassiveSkillLevel(context, 0)
        val lvl1 = getPassiveSkillLevel(context, 1)
        val otherSlot = 1 - targetSlot
        var nextLvl0 = lvl0
        var nextLvl1 = lvl1
        if (ids[otherSlot] == def.id) {
            val prevTarget = ids[targetSlot]
            ids[targetSlot] = def.id
            ids[otherSlot] = prevTarget
            nextLvl0 = lvl1
            nextLvl1 = lvl0
        } else {
            ids[targetSlot] = def.id
            if (targetSlot == 0) nextLvl0 = def.level else nextLvl1 = def.level
        }
        prefs(context).edit()
            .putInt(KEY_PASSIVE_1_ID, ids[0])
            .putInt(KEY_PASSIVE_2_ID, ids[1])
            .putString(KEY_PASSIVE_SKILL_IDS, "${ids[0]},${ids[1]}")
            .putInt(KEY_PASSIVE_SKILL_LVL_0, SkillCatalog.sanitizeLevel(nextLvl0))
            .putInt(KEY_PASSIVE_SKILL_LVL_1, SkillCatalog.sanitizeLevel(nextLvl1))
            .apply()
    }

    fun unequipPassiveSlot(context: Context, slotIndex: Int) {
        val targetSlot = if (slotIndex == 0) 0 else 1
        val ids = IntArray(2)
        getPassiveSkillIds(context, ids)
        ids[targetSlot] = SkillCatalog.SKILL_ID_NONE
        val lvl0 = if (targetSlot == 0) SkillCatalog.DEFAULT_LEVEL else getPassiveSkillLevel(context, 0)
        val lvl1 = if (targetSlot == 1) SkillCatalog.DEFAULT_LEVEL else getPassiveSkillLevel(context, 1)
        prefs(context).edit()
            .putInt(KEY_PASSIVE_1_ID, ids[0])
            .putInt(KEY_PASSIVE_2_ID, ids[1])
            .putString(KEY_PASSIVE_SKILL_IDS, "${ids[0]},${ids[1]}")
            .putInt(KEY_PASSIVE_SKILL_LVL_0, SkillCatalog.sanitizeLevel(lvl0))
            .putInt(KEY_PASSIVE_SKILL_LVL_1, SkillCatalog.sanitizeLevel(lvl1))
            .apply()
    }

    fun getActiveSemiSkillId(context: Context): Int {
        val p = prefs(context)
        val raw = when {
            p.contains(KEY_ACTIVE_SEMI_ID) -> p.getInt(KEY_ACTIVE_SEMI_ID, SkillCatalog.SKILL_ID_NONE)
            p.contains(KEY_ACTIVE_SEMI_SKILL_ID) -> {
                val migrated = SkillCatalog.sanitizeActiveSemiId(
                    p.getInt(KEY_ACTIVE_SEMI_SKILL_ID, SkillCatalog.SKILL_ID_NONE),
                    SkillCatalog.SKILL_ID_NONE
                )
                p.edit().putInt(KEY_ACTIVE_SEMI_ID, migrated).apply()
                migrated
            }
            else -> SkillCatalog.SKILL_ID_NONE
        }
        return SkillCatalog.sanitizeActiveSemiId(raw, SkillCatalog.SKILL_ID_NONE)
    }

    fun getActiveSemiSkillLevel(context: Context): Int {
        val raw = prefs(context).getInt(KEY_ACTIVE_SEMI_SKILL_LVL, SkillCatalog.DEFAULT_LEVEL)
        return SkillCatalog.sanitizeLevel(raw)
    }

    fun setActiveSemiSkillId(context: Context, skillId: Int) {
        if (skillId == SkillCatalog.SKILL_ID_NONE) {
            unequipActiveSemiSkill(context)
            return
        }
        val def = SkillCatalog.findById(skillId) ?: return
        if (!def.type.isActiveOrSemi) return
        prefs(context).edit()
            .putInt(KEY_ACTIVE_SEMI_ID, def.id)
            .putInt(KEY_ACTIVE_SEMI_SKILL_ID, def.id)
            .putInt(KEY_ACTIVE_SEMI_SKILL_LVL, SkillCatalog.sanitizeLevel(def.level))
            .apply()
    }

    fun unequipActiveSemiSkill(context: Context) {
        prefs(context).edit()
            .putInt(KEY_ACTIVE_SEMI_ID, SkillCatalog.SKILL_ID_NONE)
            .putInt(KEY_ACTIVE_SEMI_SKILL_ID, SkillCatalog.SKILL_ID_NONE)
            .putInt(KEY_ACTIVE_SEMI_SKILL_LVL, SkillCatalog.DEFAULT_LEVEL)
            .apply()
    }

    fun selectPresetSkin(context: Context, presetIndex: Int) {
        val safeIdx = presetIndex.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        val finalIdx = if (isSkinUnlocked(context, safeIdx)) safeIdx else 0
        val idStr = finalIdx.toString()
        prefs(context).edit()
            .putString(KEY_SKIN_SOURCE, SKIN_SOURCE_PRESET)
            .putString(KEY_ACTIVE_SKIN_ID, idStr)
            .putString(KEY_SKIN_ID, idStr)
            .putString(KEY_CUSTOM_SKIN_HASH, "")
            .apply()
        GamePrefs.setCustomSkinPath(context, "")
        GamePrefs.setSkinId(context, finalIdx)
    }

    fun selectCustomSkin(context: Context, skinFile: File, sha256Hex: String) {
        val normalized = sha256Hex.lowercase()
        prefs(context).edit()
            .putString(KEY_SKIN_SOURCE, SKIN_SOURCE_CUSTOM_FILE)
            .putString(KEY_ACTIVE_SKIN_ID, skinFile.name)
            .putString(KEY_SKIN_ID, skinFile.name)
            .putString(KEY_CUSTOM_SKIN_HASH, normalized)
            .apply()
        GamePrefs.setCustomSkinPath(context, skinFile.absolutePath)
    }

    fun loadSnapshot(context: Context): SkinSnapshot {
        var resolvedSource = getSkinSource(context)
        var skinId = getActiveSkinId(context)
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

        // Precarga estado persistido de desbloqueo de Artem antes de consultar isSkinUnlockedFast
        val artemUnlocked = isSkinUnlocked(context, SKIN_INDEX_ARTEM)

        // Fallback seguro si la skin predeterminada ya no existe o está bloqueada (preserva habilidades equipadas)
        if (resolvedSource == SKIN_SOURCE_PRESET) {
            val candidate = skinId.toIntOrNull()
            val outOfRange = candidate == null || candidate !in 0 until GamePrefs.SKIN_NAMES.size
            val lockedArtem = candidate == SKIN_INDEX_ARTEM && !artemUnlocked
            if (outOfRange || lockedArtem) {
                skinId = "0"
                GamePrefs.setSkinId(context, 0)
                prefs(context).edit()
                    .putString(KEY_ACTIVE_SKIN_ID, "0")
                    .putString(KEY_SKIN_ID, "0")
                    .apply()
            }
        }

        val passiveIds = IntArray(2)
        getPassiveSkillIds(context, passiveIds)

        return SkinSnapshot(
            skinSource = resolvedSource,
            skinId = skinId,
            armModel = getArmModel(context),
            customSkinHash = customHash,
            overlayEnabled = isOverlayEnabled(context),
            passiveSkillId0 = passiveIds[0],
            passiveSkillId1 = passiveIds[1],
            passiveSkillLevel0 = getPassiveSkillLevel(context, 0),
            passiveSkillLevel1 = getPassiveSkillLevel(context, 1),
            activeSemiSkillId = getActiveSemiSkillId(context),
            activeSemiSkillLevel = getActiveSemiSkillLevel(context)
        )
    }

    fun shortHash(fullHashHex: String): String {
        val clean = fullHashHex.trim()
        return if (clean.length > 16) clean.substring(0, 16) else clean
    }
}
