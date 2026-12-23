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
            colorB = 0.30f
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
            colorB = 0.20f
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
            colorB = 0.42f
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
            colorB = 0.34f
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
            colorB = 0.26f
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
            colorB = 0.40f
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
            colorB = 0.28f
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
            colorB = 0.25f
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
            colorB = 0.42f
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
            colorB = 0.44f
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
            colorB = 0.68f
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
            colorB = 0.56f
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
}
