package com.sindako.fararena

/**
 * Catálogo cerrado oficial de armas para FAR: Arena FPS.
 * Contiene únicamente el conjunto definido de armas por categoría para `PRIMARY` / `SECONDARY`
 * y las opciones exactas de `MELEE_OR_PISTOL`.
 */
object WeaponCatalog {

    const val DEFAULT_PRIMARY_ID: String = "m16"
    const val DEFAULT_SECONDARY_ID: String = "mp5k"
    const val DEFAULT_MELEE_OR_PISTOL_ID: String = "beretta"

    val FIREARM_WEAPONS: List<WeaponDefinition> = listOf(
        // ASSAULT_RIFLE
        WeaponDefinition(
            id = "m16",
            displayName = "M16",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.ASSAULT_RIFLE,
            summary = "Rifle táctico equilibrado · Alta precisión media-larga distancia",
            damage = 24,
            cooldownSec = 0.19f,
            magSize = 30,
            reloadSec = 1.45f,
            effectiveRange = 42f,
            colorR = 0.22f,
            colorG = 0.24f,
            colorB = 0.30f,
            damageBase = 24,
            fireRateRpm = 630,
            statDamage = 58,
            statFireRate = 68,
            statRange = 64,
            statAccuracy = 78,
            statControl = 74,
            statMobility = 70
        ),
        WeaponDefinition(
            id = "ak47",
            displayName = "AK-47",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.ASSAULT_RIFLE,
            summary = "Alto impacto por disparo · Contundente a media distancia",
            damage = 29,
            cooldownSec = 0.22f,
            magSize = 30,
            reloadSec = 1.55f,
            effectiveRange = 40f,
            colorR = 0.36f,
            colorG = 0.26f,
            colorB = 0.20f,
            damageBase = 29,
            fireRateRpm = 545,
            statDamage = 68,
            statFireRate = 58,
            statRange = 60,
            statAccuracy = 66,
            statControl = 58,
            statMobility = 66
        ),

        // SMG
        WeaponDefinition(
            id = "mp5k",
            displayName = "MP5K",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SMG,
            summary = "Subfusil compacto · Control ágil en combate cercano",
            damage = 16,
            cooldownSec = 0.11f,
            magSize = 30,
            reloadSec = 1.25f,
            effectiveRange = 30f,
            colorR = 0.28f,
            colorG = 0.30f,
            colorB = 0.42f,
            damageBase = 16,
            fireRateRpm = 780,
            statDamage = 44,
            statFireRate = 84,
            statRange = 45,
            statAccuracy = 68,
            statControl = 80,
            statMobility = 88
        ),
        WeaponDefinition(
            id = "uzi",
            displayName = "UZI",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SMG,
            summary = "Cadencia extrema · Alta movilidad de corto alcance",
            damage = 14,
            cooldownSec = 0.09f,
            magSize = 32,
            reloadSec = 1.20f,
            effectiveRange = 26f,
            colorR = 0.24f,
            colorG = 0.26f,
            colorB = 0.34f,
            damageBase = 14,
            fireRateRpm = 920,
            statDamage = 40,
            statFireRate = 95,
            statRange = 38,
            statAccuracy = 56,
            statControl = 68,
            statMobility = 94
        ),

        // SHOTGUN
        WeaponDefinition(
            id = "m1887",
            displayName = "Escopeta M1887",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SHOTGUN,
            summary = "Palanca de alto poder · Letal a quemarropa",
            damage = 48,
            cooldownSec = 0.62f,
            magSize = 6,
            reloadSec = 1.75f,
            effectiveRange = 20f,
            colorR = 0.42f,
            colorG = 0.33f,
            colorB = 0.26f,
            damageBase = 48,
            fireRateRpm = 97,
            statDamage = 90,
            statFireRate = 24,
            statRange = 28,
            statAccuracy = 44,
            statControl = 48,
            statMobility = 74
        ),
        WeaponDefinition(
            id = "benelli",
            displayName = "Escopeta Benelli",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SHOTGUN,
            summary = "Escopeta semiautomática · Seguimiento rápido",
            damage = 40,
            cooldownSec = 0.46f,
            magSize = 8,
            reloadSec = 1.65f,
            effectiveRange = 22f,
            colorR = 0.34f,
            colorG = 0.36f,
            colorB = 0.40f,
            damageBase = 40,
            fireRateRpm = 130,
            statDamage = 82,
            statFireRate = 34,
            statRange = 32,
            statAccuracy = 50,
            statControl = 56,
            statMobility = 72
        ),

        // SNIPER
        WeaponDefinition(
            id = "m24",
            displayName = "Rifle M24",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SNIPER,
            summary = "Cerrojo ligero · Precisión quirúrgica de largo alcance",
            damage = 68,
            cooldownSec = 0.85f,
            magSize = 5,
            reloadSec = 1.95f,
            effectiveRange = 65f,
            colorR = 0.26f,
            colorG = 0.34f,
            colorB = 0.28f,
            damageBase = 68,
            fireRateRpm = 70,
            statDamage = 92,
            statFireRate = 18,
            statRange = 90,
            statAccuracy = 94,
            statControl = 64,
            statMobility = 58
        ),
        WeaponDefinition(
            id = "awp",
            displayName = "Rifle AWP",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SNIPER,
            summary = "Calibre pesado · Máximo daño por impacto",
            damage = 85,
            cooldownSec = 1.10f,
            magSize = 5,
            reloadSec = 2.15f,
            effectiveRange = 75f,
            colorR = 0.22f,
            colorG = 0.36f,
            colorB = 0.25f,
            damageBase = 85,
            fireRateRpm = 54,
            statDamage = 100,
            statFireRate = 12,
            statRange = 100,
            statAccuracy = 98,
            statControl = 54,
            statMobility = 48
        )
    )

    val MELEE_OR_PISTOL_WEAPONS: List<WeaponDefinition> = listOf(
        WeaponDefinition(
            id = "beretta",
            displayName = "Beretta",
            kind = WeaponKind.PISTOL,
            category = null,
            summary = "Pistola semiautomática fiable · Desenfunde inmediato",
            damage = 20,
            cooldownSec = 0.17f,
            magSize = 15,
            reloadSec = 1.10f,
            effectiveRange = 28f,
            colorR = 0.34f,
            colorG = 0.36f,
            colorB = 0.42f,
            damageBase = 20,
            fireRateRpm = 350,
            statDamage = 48,
            statFireRate = 60,
            statRange = 42,
            statAccuracy = 74,
            statControl = 84,
            statMobility = 92
        ),
        WeaponDefinition(
            id = "fists",
            displayName = "Puño limpio",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Combate sin armas · Golpe rápido de emergencia",
            damage = 35,
            cooldownSec = 0.32f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.4f,
            colorR = 0.68f,
            colorG = 0.54f,
            colorB = 0.44f,
            damageBase = 35,
            fireRateRpm = 188,
            statDamage = 55,
            statFireRate = 76,
            statRange = 14,
            statAccuracy = 90,
            statControl = 96,
            statMobility = 100
        ),
        WeaponDefinition(
            id = "karambit",
            displayName = "Karambit",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Hoja curva táctica · Corte veloz cuerpo a cuerpo",
            damage = 55,
            cooldownSec = 0.38f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.6f,
            colorR = 0.36f,
            colorG = 0.34f,
            colorB = 0.68f,
            damageBase = 55,
            fireRateRpm = 158,
            statDamage = 76,
            statFireRate = 68,
            statRange = 18,
            statAccuracy = 92,
            statControl = 92,
            statMobility = 98
        ),
        WeaponDefinition(
            id = "military_knife",
            displayName = "Cuchillo militar",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Cuchillo de combate · Máximo daño cuerpo a cuerpo",
            damage = 60,
            cooldownSec = 0.44f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.8f,
            colorR = 0.48f,
            colorG = 0.52f,
            colorB = 0.56f,
            damageBase = 60,
            fireRateRpm = 136,
            statDamage = 84,
            statFireRate = 58,
            statRange = 22,
            statAccuracy = 90,
            statControl = 88,
            statMobility = 95
        )
    )

    val ALL_WEAPONS: List<WeaponDefinition> = FIREARM_WEAPONS + MELEE_OR_PISTOL_WEAPONS

    private val ASSAULT_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.ASSAULT_RIFLE }
    private val SMG_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SMG }
    private val SHOTGUN_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SHOTGUN }
    private val SNIPER_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SNIPER }

    fun entriesForCategory(category: WeaponCategory): List<WeaponDefinition> {
        return when (category) {
            WeaponCategory.ASSAULT_RIFLE -> ASSAULT_LIST
            WeaponCategory.SMG -> SMG_LIST
            WeaponCategory.SHOTGUN -> SHOTGUN_LIST
            WeaponCategory.SNIPER -> SNIPER_LIST
        }
    }

    fun entriesForSlot(slot: WeaponSlot): List<WeaponDefinition> {
        return when (slot) {
            WeaponSlot.PRIMARY, WeaponSlot.SECONDARY -> FIREARM_WEAPONS
            WeaponSlot.MELEE_OR_PISTOL -> MELEE_OR_PISTOL_WEAPONS
        }
    }

    fun defaultIdForSlot(slot: WeaponSlot): String {
        return when (slot) {
            WeaponSlot.PRIMARY -> DEFAULT_PRIMARY_ID
            WeaponSlot.SECONDARY -> DEFAULT_SECONDARY_ID
            WeaponSlot.MELEE_OR_PISTOL -> DEFAULT_MELEE_OR_PISTOL_ID
        }
    }

    fun defaultForSlot(slot: WeaponSlot): WeaponDefinition {
        val list = entriesForSlot(slot)
        val defId = defaultIdForSlot(slot)
        for (i in list.indices) {
            if (list[i].id == defId) return list[i]
        }
        return list[0]
    }

    fun findById(id: String?): WeaponDefinition? {
        if (id.isNullOrEmpty()) return null
        for (i in ALL_WEAPONS.indices) {
            val w = ALL_WEAPONS[i]
            if (w.id == id) return w
        }
        return null
    }

    fun isAllowedInSlot(slot: WeaponSlot, weaponId: String?): Boolean {
        val def = findById(weaponId) ?: return false
        return when (slot) {
            WeaponSlot.PRIMARY, WeaponSlot.SECONDARY -> def.isFirearm
            WeaponSlot.MELEE_OR_PISTOL -> !def.isFirearm
        }
    }

    fun resolveForSlot(slot: WeaponSlot, rawId: String?): WeaponDefinition {
        val direct = findById(rawId)
        if (direct != null) {
            val valid = when (slot) {
                WeaponSlot.PRIMARY, WeaponSlot.SECONDARY -> direct.isFirearm
                WeaponSlot.MELEE_OR_PISTOL -> !direct.isFirearm
            }
            if (valid) return direct
        }
        return defaultForSlot(slot)
    }

    fun legacyPrimaryIndex(weaponId: String?): Int {
        val def = findById(weaponId) ?: return 0
        return when (def.category) {
            WeaponCategory.SMG -> 1
            WeaponCategory.SHOTGUN -> 2
            else -> 0
        }
    }

    fun indexOfId(weaponId: String?): Int {
        if (weaponId.isNullOrEmpty()) return 0
        for (i in ALL_WEAPONS.indices) {
            if (ALL_WEAPONS[i].id == weaponId) return i
        }
        return 0
    }

    fun idForIndex(index: Int): String {
        return if (index in ALL_WEAPONS.indices) ALL_WEAPONS[index].id else DEFAULT_PRIMARY_ID
    }

    fun displayNameForIndex(index: Int): String {
        return if (index in ALL_WEAPONS.indices) ALL_WEAPONS[index].displayName else "Arma"
    }
}
