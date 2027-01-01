package com.sindako.fararena

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences

/**
 * Persistencia dedicada exclusivamente al loadout completo de 3 casillas en
 * `SharedPreferences("far_arena_loadout")`:
 * - `primaryWeaponId` (por defecto `"m16"`)
 * - `secondaryWeaponId` (por defecto `"mp5k"`)
 * - `meleeOrPistolId` (por defecto `"beretta"`)
 * - `activeSlot` (`0`, `1` o `2`)
 *
 * Cualquier ID antiguo eliminado o inválido se sanea automáticamente al cargar y se persiste
 * con el valor por defecto válido de su casilla.
 */
object LoadoutPrefs {

    const val PREFS_NAME: String = "far_arena_loadout"

    // Claves persistidas en far_arena_loadout
    private const val KEY_PRIMARY_WEAPON_ID: String = "primaryWeaponId"
    private const val KEY_LEGACY_WEAPON_ID: String = "weaponId"
    private const val KEY_SECONDARY_WEAPON_ID: String = "secondaryWeaponId"
    private const val KEY_MELEE_OR_PISTOL_ID: String = "meleeOrPistolId"
    private const val KEY_ACTIVE_SLOT: String = "activeSlot"

    // Alias de compatibilidad hacia SkinPrefs
    const val SKIN_SOURCE_PRESET: String = SkinPrefs.SKIN_SOURCE_PRESET
    const val SKIN_SOURCE_CUSTOM_FILE: String = SkinPrefs.SKIN_SOURCE_CUSTOM_FILE
    const val ARM_MODEL_CLASSIC: String = SkinPrefs.ARM_MODEL_CLASSIC
    const val ARM_MODEL_SLIM: String = SkinPrefs.ARM_MODEL_SLIM

    // Claves de Intent
    const val EXTRA_LOADOUT_WEAPON_ID: String = "loadout_weapon_id"
    const val EXTRA_LOADOUT_SECONDARY_ID: String = "loadout_secondary_weapon_id"
    const val EXTRA_LOADOUT_MELEE_PISTOL_ID: String = "loadout_melee_pistol_id"
    const val EXTRA_LOADOUT_ACTIVE_SLOT: String = "loadout_active_slot"

    // Aliases legados de skin leídos todavía por SkinPrefs.fromIntent
    const val EXTRA_LOADOUT_SKIN_SOURCE: String = "loadout_skin_source"
    const val EXTRA_LOADOUT_SKIN_ID: String = "loadout_skin_id"
    const val EXTRA_LOADOUT_ARM_MODEL: String = "loadout_arm_model"
    const val EXTRA_LOADOUT_CUSTOM_HASH: String = "loadout_custom_skin_hash"
    const val EXTRA_LOADOUT_OVERLAY: String = "loadout_overlay_enabled"

    /**
     * Foto inmutable del arsenal completo de 3 casillas.
     */
    data class WeaponsSnapshot(
        val primaryWeaponId: String,
        val secondaryWeaponId: String,
        val meleeOrPistolId: String = WeaponCatalog.DEFAULT_MELEE_OR_PISTOL_ID,
        val activeSlot: Int = 0
    ) {
        val weaponIndex: Int
            get() = WeaponCatalog.legacyPrimaryIndex(primaryWeaponId)

        val secondaryIndex: Int
            get() {
                val list = WeaponCatalog.entriesForSlot(WeaponSlot.SECONDARY)
                for (i in list.indices) {
                    if (list[i].id == secondaryWeaponId) return i
                }
                return 0
            }

        fun weaponForSlot(slotIndex: Int): WeaponDefinition {
            return when (slotIndex.coerceIn(0, 2)) {
                1 -> WeaponCatalog.resolveForSlot(WeaponSlot.SECONDARY, secondaryWeaponId)
                2 -> WeaponCatalog.resolveForSlot(WeaponSlot.MELEE_OR_PISTOL, meleeOrPistolId)
                else -> WeaponCatalog.resolveForSlot(WeaponSlot.PRIMARY, primaryWeaponId)
            }
        }

        fun activeWeapon(): WeaponDefinition = weaponForSlot(activeSlot)

        fun activeWeaponId(): String = activeWeapon().id

        fun writeToIntent(intent: Intent) {
            intent.putExtra(EXTRA_LOADOUT_WEAPON_ID, primaryWeaponId)
            intent.putExtra(EXTRA_LOADOUT_SECONDARY_ID, secondaryWeaponId)
            intent.putExtra(EXTRA_LOADOUT_MELEE_PISTOL_ID, meleeOrPistolId)
            intent.putExtra(EXTRA_LOADOUT_ACTIVE_SLOT, activeSlot.coerceIn(0, 2))
            intent.putExtra(GamePrefs.EXTRA_WEAPON_ID, weaponIndex)
        }

        companion object {
            fun fromIntent(intent: Intent?, context: Context): WeaponsSnapshot {
                val fallback = loadWeaponsSnapshot(context)
                if (intent == null) return fallback

                val rawPrimary = intent.getStringExtra(EXTRA_LOADOUT_WEAPON_ID)
                val primary = if (WeaponCatalog.isAllowedInSlot(WeaponSlot.PRIMARY, rawPrimary)) {
                    rawPrimary!!
                } else {
                    fallback.primaryWeaponId
                }

                val rawSecondary = intent.getStringExtra(EXTRA_LOADOUT_SECONDARY_ID)
                val secondary = if (WeaponCatalog.isAllowedInSlot(WeaponSlot.SECONDARY, rawSecondary)) {
                    rawSecondary!!
                } else {
                    fallback.secondaryWeaponId
                }

                val rawSlot3 = intent.getStringExtra(EXTRA_LOADOUT_MELEE_PISTOL_ID)
                val meleeOrPistol = if (WeaponCatalog.isAllowedInSlot(WeaponSlot.MELEE_OR_PISTOL, rawSlot3)) {
                    rawSlot3!!
                } else {
                    fallback.meleeOrPistolId
                }

                val slot = if (intent.hasExtra(EXTRA_LOADOUT_ACTIVE_SLOT)) {
                    intent.getIntExtra(EXTRA_LOADOUT_ACTIVE_SLOT, fallback.activeSlot).coerceIn(0, 2)
                } else {
                    fallback.activeSlot
                }

                return WeaponsSnapshot(
                    primaryWeaponId = primary,
                    secondaryWeaponId = secondary,
                    meleeOrPistolId = meleeOrPistol,
                    activeSlot = slot
                )
            }
        }
    }

    /**
     * Perfil compuesto de partida que combina [LoadoutPrefs] (3 casillas) y [SkinPrefs] (skin/rig).
     */
    data class LoadoutSnapshot(
        val weaponId: String,
        val secondaryWeaponId: String,
        val meleeOrPistolId: String = WeaponCatalog.DEFAULT_MELEE_OR_PISTOL_ID,
        val activeSlot: Int = 0,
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
        val weaponIndex: Int
            get() = WeaponCatalog.legacyPrimaryIndex(weaponId)

        val secondaryIndex: Int
            get() = toWeaponsSnapshot().secondaryIndex

        val isCustomSkin: Boolean
            get() = skinSource == SkinPrefs.SKIN_SOURCE_CUSTOM_FILE && skinId.isNotEmpty()

        val presetSkinIndex: Int
            get() = if (isCustomSkin) 0 else skinId.toIntOrNull()?.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1) ?: 0

        val armModelCode: Int
            get() = if (armModel == SkinPrefs.ARM_MODEL_SLIM) GamePrefs.ARM_SLIM else GamePrefs.ARM_CLASSIC

        fun toWeaponsSnapshot(): WeaponsSnapshot = WeaponsSnapshot(
            primaryWeaponId = weaponId,
            secondaryWeaponId = secondaryWeaponId,
            meleeOrPistolId = meleeOrPistolId,
            activeSlot = activeSlot.coerceIn(0, 2)
        )

        fun toSkinSnapshot(): SkinPrefs.SkinSnapshot = SkinPrefs.SkinSnapshot(
            skinSource = skinSource,
            skinId = skinId,
            armModel = armModel,
            customSkinHash = customSkinHash,
            overlayEnabled = overlayEnabled,
            passiveSkillId0 = passiveSkillId0,
            passiveSkillId1 = passiveSkillId1,
            passiveSkillLevel0 = passiveSkillLevel0,
            passiveSkillLevel1 = passiveSkillLevel1,
            activeSemiSkillId = activeSemiSkillId,
            activeSemiSkillLevel = activeSemiSkillLevel
        )

        fun resolveCustomSkinPath(context: Context): String {
            return toSkinSnapshot().resolveCustomSkinPath(context)
        }

        fun writeToIntent(intent: Intent) {
            toWeaponsSnapshot().writeToIntent(intent)
            toSkinSnapshot().writeToIntent(intent)
        }

        companion object {
            fun compose(weapons: WeaponsSnapshot, skin: SkinPrefs.SkinSnapshot): LoadoutSnapshot {
                return LoadoutSnapshot(
                    weaponId = weapons.primaryWeaponId,
                    secondaryWeaponId = weapons.secondaryWeaponId,
                    meleeOrPistolId = weapons.meleeOrPistolId,
                    activeSlot = weapons.activeSlot,
                    skinSource = skin.skinSource,
                    skinId = skin.skinId,
                    armModel = skin.armModel,
                    customSkinHash = skin.customSkinHash,
                    overlayEnabled = skin.overlayEnabled,
                    passiveSkillId0 = skin.passiveSkillId0,
                    passiveSkillId1 = skin.passiveSkillId1,
                    passiveSkillLevel0 = skin.passiveSkillLevel0,
                    passiveSkillLevel1 = skin.passiveSkillLevel1,
                    activeSemiSkillId = skin.activeSemiSkillId,
                    activeSemiSkillLevel = skin.activeSemiSkillLevel
                )
            }

            fun fromIntent(intent: Intent?, context: Context): LoadoutSnapshot {
                return compose(
                    WeaponsSnapshot.fromIntent(intent, context),
                    SkinPrefs.SkinSnapshot.fromIntent(intent, context)
                )
            }
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getPrimaryWeaponId(context: Context): String {
        val p = prefs(context)
        val raw = p.getString(KEY_PRIMARY_WEAPON_ID, null)
            ?: p.getString(KEY_LEGACY_WEAPON_ID, null)
        val resolved = WeaponCatalog.resolveForSlot(WeaponSlot.PRIMARY, raw).id
        if (raw == null || raw != resolved || p.contains(KEY_LEGACY_WEAPON_ID)) {
            p.edit()
                .putString(KEY_PRIMARY_WEAPON_ID, resolved)
                .remove(KEY_LEGACY_WEAPON_ID)
                .apply()
            GamePrefs.setWeaponId(context, WeaponCatalog.legacyPrimaryIndex(resolved))
        }
        return resolved
    }

    fun setPrimaryWeaponId(context: Context, weaponId: String) {
        val clean = WeaponCatalog.resolveForSlot(WeaponSlot.PRIMARY, weaponId).id
        prefs(context).edit()
            .putString(KEY_PRIMARY_WEAPON_ID, clean)
            .remove(KEY_LEGACY_WEAPON_ID)
            .apply()
        GamePrefs.setWeaponId(context, WeaponCatalog.legacyPrimaryIndex(clean))
    }

    fun getWeaponId(context: Context): String = getPrimaryWeaponId(context)

    fun setWeaponId(context: Context, weaponId: String) = setPrimaryWeaponId(context, weaponId)

    fun getSecondaryWeaponId(context: Context): String {
        val p = prefs(context)
        val raw = p.getString(KEY_SECONDARY_WEAPON_ID, null)
        val resolved = WeaponCatalog.resolveForSlot(WeaponSlot.SECONDARY, raw).id
        if (raw == null || raw != resolved) {
            p.edit().putString(KEY_SECONDARY_WEAPON_ID, resolved).apply()
        }
        return resolved
    }

    fun setSecondaryWeaponId(context: Context, secondaryWeaponId: String) {
        val clean = WeaponCatalog.resolveForSlot(WeaponSlot.SECONDARY, secondaryWeaponId).id
        prefs(context).edit().putString(KEY_SECONDARY_WEAPON_ID, clean).apply()
    }

    fun getMeleeOrPistolId(context: Context): String {
        val p = prefs(context)
        val raw = p.getString(KEY_MELEE_OR_PISTOL_ID, null)
        val resolved = WeaponCatalog.resolveForSlot(WeaponSlot.MELEE_OR_PISTOL, raw).id
        if (raw == null || raw != resolved) {
            p.edit().putString(KEY_MELEE_OR_PISTOL_ID, resolved).apply()
        }
        return resolved
    }

    fun setMeleeOrPistolId(context: Context, weaponId: String) {
        val clean = WeaponCatalog.resolveForSlot(WeaponSlot.MELEE_OR_PISTOL, weaponId).id
        prefs(context).edit().putString(KEY_MELEE_OR_PISTOL_ID, clean).apply()
    }

    fun setWeaponForSlot(context: Context, slot: WeaponSlot, weaponId: String) {
        when (slot) {
            WeaponSlot.PRIMARY -> setPrimaryWeaponId(context, weaponId)
            WeaponSlot.SECONDARY -> setSecondaryWeaponId(context, weaponId)
            WeaponSlot.MELEE_OR_PISTOL -> setMeleeOrPistolId(context, weaponId)
        }
    }

    fun getActiveSlot(context: Context): Int {
        val p = prefs(context)
        val raw = p.getInt(KEY_ACTIVE_SLOT, 0)
        val clean = raw.coerceIn(0, 2)
        if (raw != clean || !p.contains(KEY_ACTIVE_SLOT)) {
            p.edit().putInt(KEY_ACTIVE_SLOT, clean).apply()
        }
        return clean
    }

    fun setActiveSlot(context: Context, slot: Int) {
        prefs(context).edit().putInt(KEY_ACTIVE_SLOT, slot.coerceIn(0, 2)).apply()
    }

    fun resetDefaults(context: Context) {
        prefs(context).edit()
            .putString(KEY_PRIMARY_WEAPON_ID, WeaponCatalog.DEFAULT_PRIMARY_ID)
            .putString(KEY_SECONDARY_WEAPON_ID, WeaponCatalog.DEFAULT_SECONDARY_ID)
            .putString(KEY_MELEE_OR_PISTOL_ID, WeaponCatalog.DEFAULT_MELEE_OR_PISTOL_ID)
            .putInt(KEY_ACTIVE_SLOT, 0)
            .remove(KEY_LEGACY_WEAPON_ID)
            .apply()
        GamePrefs.setWeaponId(context, WeaponCatalog.legacyPrimaryIndex(WeaponCatalog.DEFAULT_PRIMARY_ID))
    }

    fun loadWeaponsSnapshot(context: Context): WeaponsSnapshot {
        return WeaponsSnapshot(
            primaryWeaponId = getPrimaryWeaponId(context),
            secondaryWeaponId = getSecondaryWeaponId(context),
            meleeOrPistolId = getMeleeOrPistolId(context),
            activeSlot = getActiveSlot(context)
        )
    }

    fun loadSnapshot(context: Context): LoadoutSnapshot {
        return LoadoutSnapshot.compose(loadWeaponsSnapshot(context), SkinPrefs.loadSnapshot(context))
    }

    // Delegaciones hacia SkinPrefs para no romper llamadas legadas
    fun getSkinSource(context: Context): String = SkinPrefs.getSkinSource(context)
    fun getSkinId(context: Context): String = SkinPrefs.getSkinId(context)
    fun getArmModel(context: Context): String = SkinPrefs.getArmModel(context)
    fun setArmModel(context: Context, armModel: String) = SkinPrefs.setArmModel(context, armModel)
    fun getCustomSkinHash(context: Context): String = SkinPrefs.getCustomSkinHash(context)
    fun isOverlayEnabled(context: Context): Boolean = SkinPrefs.isOverlayEnabled(context)
    fun setOverlayEnabled(context: Context, enabled: Boolean) = SkinPrefs.setOverlayEnabled(context, enabled)
    fun shortHash(fullHashHex: String): String = SkinPrefs.shortHash(fullHashHex)

    fun weaponIndexOf(weaponId: String): Int = WeaponCatalog.legacyPrimaryIndex(weaponId)
}
