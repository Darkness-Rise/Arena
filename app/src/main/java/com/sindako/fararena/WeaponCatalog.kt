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
            damage = 23,
            cooldownSec = 0.095f,
            magSize = 20,
            reloadSec = 1.45f,
            effectiveRange = 35f,
            colorR = 0.22f,
            colorG = 0.24f,
            colorB = 0.30f,
            damageBase = 23,
            fireRateRpm = 630,
            statFireRate = 68,
            statRange = 64,
            statAccuracy = 78,
            statControl = 74,
            statMobility = 70,
            adsFovDeg = 52f,
            moveSpeedMult = 0.96f,
            sprintSpeedMult = 0.96f,
            adsSpeedMult = 0.92f
        ),
        WeaponDefinition(
            id = "ak47",
            displayName = "AK-47",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.ASSAULT_RIFLE,
            summary = "Alto impacto por disparo · Contundente a media distancia",
            damage = 30,
            cooldownSec = 0.105f,
            magSize = 30,
            reloadSec = 1.55f,
            effectiveRange = 36f,
            colorR = 0.36f,
            colorG = 0.26f,
            colorB = 0.20f,
            damageBase = 30,
            fireRateRpm = 570,
            statFireRate = 58,
            statRange = 60,
            statAccuracy = 66,
            statControl = 58,
            statMobility = 66,
            adsFovDeg = 54f,
            moveSpeedMult = 0.93f,
            sprintSpeedMult = 0.93f,
            adsSpeedMult = 0.89f
        ),

        // CARBINE
        WeaponDefinition(
            id = "scorpion_evo3",
            displayName = "CZ Scorpion EVO 3",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.CARBINE,
            summary = "Carabina táctica compacta · 820 RPM ágil a corta y media distancia",
            damage = 24,
            cooldownSec = 0.073f,
            magSize = 30,
            reloadSec = 1.85f,
            effectiveRange = 34.0f,
            colorR = 0.16f,
            colorG = 0.17f,
            colorB = 0.20f,
            damageBase = 24,
            fireRateRpm = 820,
            statFireRate = 88,
            statRange = 62,
            statAccuracy = 64,
            statControl = 76,
            statMobility = 76,
            adsFovDeg = 54f,
            moveSpeedMult = 0.98f,
            sprintSpeedMult = 0.98f,
            adsSpeedMult = 0.90f,
            pelletCount = 1,
            isAutomatic = true
        ),

        // SMG
        WeaponDefinition(
            id = "mp5k",
            displayName = "MP5K",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SMG,
            summary = "Subfusil compacto · Control ágil en combate cercano",
            damage = 17,
            cooldownSec = 0.077f,
            magSize = 30,
            reloadSec = 1.25f,
            effectiveRange = 24f,
            colorR = 0.28f,
            colorG = 0.30f,
            colorB = 0.42f,
            damageBase = 17,
            fireRateRpm = 780,
            statFireRate = 84,
            statRange = 45,
            statAccuracy = 68,
            statControl = 80,
            statMobility = 88,
            adsFovDeg = 58f,
            moveSpeedMult = 1.02f,
            sprintSpeedMult = 1.02f,
            adsSpeedMult = 0.98f
        ),
        WeaponDefinition(
            id = "uzi",
            displayName = "UZI",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SMG,
            summary = "Cadencia extrema · Alta movilidad de corto alcance",
            damage = 14,
            cooldownSec = 0.065f,
            magSize = 40,
            reloadSec = 1.35f,
            effectiveRange = 20f,
            colorR = 0.24f,
            colorG = 0.26f,
            colorB = 0.34f,
            damageBase = 14,
            fireRateRpm = 920,
            statFireRate = 95,
            statRange = 38,
            statAccuracy = 56,
            statControl = 68,
            statMobility = 94,
            adsFovDeg = 60f,
            moveSpeedMult = 1.04f,
            sprintSpeedMult = 1.05f,
            adsSpeedMult = 1.00f
        ),

        // LMG
        WeaponDefinition(
            id = "cetme_ameli",
            displayName = "CETME Ameli",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.LMG,
            summary = "Ametralladora ligera de cinta · 880 RPM y cargador de 100 disparos",
            damage = 22,
            cooldownSec = 0.068f,
            magSize = 100,
            reloadSec = 3.40f,
            effectiveRange = 38.0f,
            colorR = 0.24f,
            colorG = 0.29f,
            colorB = 0.20f,
            damageBase = 22,
            fireRateRpm = 880,
            statFireRate = 92,
            statRange = 68,
            statAccuracy = 58,
            statControl = 66,
            statMobility = 56,
            adsFovDeg = 52f,
            moveSpeedMult = 0.84f,
            sprintSpeedMult = 0.82f,
            adsSpeedMult = 0.78f,
            pelletCount = 1,
            isAutomatic = true
        ),

        // SHOTGUN
        WeaponDefinition(
            id = "m1887",
            displayName = "Escopeta M1887",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SHOTGUN,
            summary = "Palanca de alto poder · Letal a quemarropa",
            damage = 14,
            cooldownSec = 0.62f,
            magSize = 4,
            reloadSec = 1.55f,
            effectiveRange = 15f,
            colorR = 0.42f,
            colorG = 0.33f,
            colorB = 0.26f,
            damageBase = 14,
            fireRateRpm = 97,
            statFireRate = 24,
            statRange = 28,
            statAccuracy = 44,
            statControl = 48,
            statMobility = 74,
            adsFovDeg = 58f,
            moveSpeedMult = 0.97f,
            sprintSpeedMult = 0.97f,
            adsSpeedMult = 0.93f,
            pelletCount = 8
        ),
        WeaponDefinition(
            id = "benelli",
            displayName = "Escopeta Benelli",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SHOTGUN,
            summary = "Escopeta semiautomática · Seguimiento rápido",
            damage = 10,
            cooldownSec = 0.46f,
            magSize = 8,
            reloadSec = 1.80f,
            effectiveRange = 17f,
            colorR = 0.34f,
            colorG = 0.36f,
            colorB = 0.40f,
            damageBase = 10,
            fireRateRpm = 130,
            statFireRate = 34,
            statRange = 32,
            statAccuracy = 50,
            statControl = 56,
            statMobility = 72,
            adsFovDeg = 58f,
            moveSpeedMult = 0.96f,
            sprintSpeedMult = 0.96f,
            adsSpeedMult = 0.91f,
            pelletCount = 8
        ),

        // MARKSMAN
        WeaponDefinition(
            id = "kar98k",
            displayName = "Kar98k",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.MARKSMAN,
            summary = "Rifle de cerrojo clásico · Alto impacto con miras abiertas ágiles",
            damage = 110,
            cooldownSec = 1.09f,
            magSize = 5,
            reloadSec = 2.10f,
            effectiveRange = 65.0f,
            colorR = 0.42f,
            colorG = 0.25f,
            colorB = 0.14f,
            damageBase = 110,
            fireRateRpm = 55,
            statFireRate = 13,
            statRange = 90,
            statAccuracy = 92,
            statControl = 60,
            statMobility = 70,
            adsFovDeg = 32f,
            moveSpeedMult = 0.94f,
            sprintSpeedMult = 0.94f,
            adsSpeedMult = 0.86f,
            pelletCount = 1,
            isAutomatic = false
        ),

        // SNIPER
        WeaponDefinition(
            id = "m24",
            displayName = "Rifle M24",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SNIPER,
            summary = "Cerrojo ligero · Precisión quirúrgica de largo alcance",
            damage = 120,
            cooldownSec = 0.85f,
            magSize = 5,
            reloadSec = 1.95f,
            effectiveRange = 65f,
            colorR = 0.26f,
            colorG = 0.34f,
            colorB = 0.28f,
            damageBase = 120,
            fireRateRpm = 70,
            statFireRate = 18,
            statRange = 90,
            statAccuracy = 94,
            statControl = 64,
            statMobility = 70,
            adsFovDeg = 26f,
            moveSpeedMult = 0.95f,
            sprintSpeedMult = 0.95f,
            adsSpeedMult = 0.88f
        ),
        WeaponDefinition(
            id = "awp",
            displayName = "Rifle AWP",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SNIPER,
            summary = "Calibre pesado · Máximo daño por impacto",
            damage = 140,
            cooldownSec = 1.10f,
            magSize = 5,
            reloadSec = 2.15f,
            effectiveRange = 75f,
            colorR = 0.22f,
            colorG = 0.36f,
            colorB = 0.25f,
            damageBase = 140,
            fireRateRpm = 54,
            statFireRate = 12,
            statRange = 100,
            statAccuracy = 98,
            statControl = 54,
            statMobility = 60,
            adsFovDeg = 20f,
            moveSpeedMult = 0.91f,
            sprintSpeedMult = 0.90f,
            adsSpeedMult = 0.80f
        ),

        // SPECIAL
        WeaponDefinition(
            id = "crossbow",
            displayName = "Ballesta",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SPECIAL,
            summary = "Proyectil silencioso · Mira x2 con precisión láser y cero retroceso en ADS",
            damage = 100,
            cooldownSec = 1.25f,
            magSize = 5,
            reloadSec = 2.20f,
            effectiveRange = 45f,
            colorR = 0.11f,
            colorG = 0.12f,
            colorB = 0.14f,
            damageBase = 100,
            fireRateRpm = 48,
            statFireRate = 11,
            statRange = 74,
            statAccuracy = 96,
            statControl = 88,
            statMobility = 80,
            adsFovDeg = 38.5f,
            moveSpeedMult = 1.01f,
            sprintSpeedMult = 1.01f,
            adsSpeedMult = 0.97f,
            pelletCount = 1,
            projectileSpeedMps = 85f,
            projectileGravity = 4.2f,
            isAutomatic = false
        ),
        WeaponDefinition(
            id = "aa12_incendiary",
            displayName = "AA-12 Incendiaria",
            kind = WeaponKind.FIREARM,
            category = WeaponCategory.SPECIAL,
            summary = "Escopeta automática incendiaria · Quema al objetivo tras impactar",
            damage = 6,
            cooldownSec = 0.167f,
            magSize = 12,
            reloadSec = 2.60f,
            effectiveRange = 12.0f,
            colorR = 0.24f,
            colorG = 0.20f,
            colorB = 0.18f,
            damageBase = 6,
            fireRateRpm = 360,
            statFireRate = 62,
            statRange = 22,
            statAccuracy = 18,
            statControl = 38,
            statMobility = 58,
            adsFovDeg = 58f,
            moveSpeedMult = 0.90f,
            sprintSpeedMult = 0.89f,
            adsSpeedMult = 0.78f,
            pelletCount = 6,
            isAutomatic = true,
            burnDurationSec = PlayerState.INCENDIARY_BURN_DURATION_SEC,
            burnTickIntervalSec = PlayerState.INCENDIARY_TICK_SEC,
            burnTickDamage = PlayerState.INCENDIARY_TICK_DAMAGE
        )
    )

    val MELEE_OR_PISTOL_WEAPONS: List<WeaponDefinition> = listOf(
        WeaponDefinition(
            id = "beretta",
            displayName = "Beretta",
            kind = WeaponKind.PISTOL,
            category = null,
            summary = "Pistola semiautomática fiable · Desenfunde inmediato",
            damage = 22,
            cooldownSec = 0.17f,
            magSize = 15,
            reloadSec = 1.10f,
            effectiveRange = 22f,
            colorR = 0.34f,
            colorG = 0.36f,
            colorB = 0.42f,
            damageBase = 22,
            fireRateRpm = 350,
            statFireRate = 60,
            statRange = 42,
            statAccuracy = 74,
            statControl = 84,
            statMobility = 92,
            adsFovDeg = 60f,
            moveSpeedMult = 1.07f,
            sprintSpeedMult = 1.08f,
            adsSpeedMult = 1.03f
        ),
        WeaponDefinition(
            id = "glock19",
            displayName = "Glock 19 Gen 5",
            kind = WeaponKind.PISTOL,
            category = null,
            summary = "Pistola automática tipo switch · Cargador extendido de 33 balas y 1050 RPM",
            damage = 20,
            cooldownSec = 0.057f,
            magSize = 33,
            reloadSec = 1.75f,
            effectiveRange = 18.0f,
            colorR = 0.22f,
            colorG = 0.24f,
            colorB = 0.27f,
            damageBase = 20,
            fireRateRpm = 1050,
            statFireRate = 96,
            statRange = 36,
            statAccuracy = 54,
            statControl = 48,
            statMobility = 90,
            adsFovDeg = 56f,
            moveSpeedMult = 1.05f,
            sprintSpeedMult = 1.05f,
            adsSpeedMult = 0.96f,
            pelletCount = 1,
            isAutomatic = true
        ),
        WeaponDefinition(
            id = "fists",
            displayName = "Puño limpio",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Combate sin armas · Golpe rápido de emergencia",
            damage = 45,
            cooldownSec = 0.32f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.4f,
            colorR = 0.68f,
            colorG = 0.54f,
            colorB = 0.44f,
            damageBase = 45,
            fireRateRpm = 188,
            statFireRate = 76,
            statRange = 14,
            statAccuracy = 90,
            statControl = 96,
            statMobility = 100,
            adsFovDeg = 66f,
            moveSpeedMult = 1.12f,
            sprintSpeedMult = 1.14f,
            adsSpeedMult = 1.05f
        ),
        WeaponDefinition(
            id = "karambit",
            displayName = "Karambit",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Hoja curva táctica · Corte veloz cuerpo a cuerpo",
            damage = 85,
            cooldownSec = 0.38f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.6f,
            colorR = 0.36f,
            colorG = 0.34f,
            colorB = 0.68f,
            damageBase = 85,
            fireRateRpm = 158,
            statFireRate = 68,
            statRange = 18,
            statAccuracy = 92,
            statControl = 92,
            statMobility = 98,
            adsFovDeg = 66f,
            moveSpeedMult = 1.10f,
            sprintSpeedMult = 1.12f,
            adsSpeedMult = 1.04f
        ),
        WeaponDefinition(
            id = "military_knife",
            displayName = "Cuchillo militar",
            kind = WeaponKind.MELEE,
            category = null,
            summary = "Cuchillo de combate · Máximo daño cuerpo a cuerpo",
            damage = 100,
            cooldownSec = 0.44f,
            magSize = 0,
            reloadSec = 0f,
            effectiveRange = 2.8f,
            colorR = 0.48f,
            colorG = 0.52f,
            colorB = 0.56f,
            damageBase = 100,
            fireRateRpm = 136,
            statFireRate = 58,
            statRange = 22,
            statAccuracy = 90,
            statControl = 88,
            statMobility = 95,
            adsFovDeg = 66f,
            moveSpeedMult = 1.08f,
            sprintSpeedMult = 1.10f,
            adsSpeedMult = 1.03f
        )
    )

    val ALL_WEAPONS: List<WeaponDefinition> = FIREARM_WEAPONS + MELEE_OR_PISTOL_WEAPONS

    private val ASSAULT_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.ASSAULT_RIFLE }
    private val CARBINE_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.CARBINE }
    private val SMG_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SMG }
    private val LMG_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.LMG }
    private val SHOTGUN_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SHOTGUN }
    private val MARKSMAN_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.MARKSMAN }
    private val SNIPER_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SNIPER }
    private val SPECIAL_LIST: List<WeaponDefinition> = FIREARM_WEAPONS.filter { it.category == WeaponCategory.SPECIAL }

    fun entriesForCategory(category: WeaponCategory): List<WeaponDefinition> {
        return when (category) {
            WeaponCategory.ASSAULT_RIFLE -> ASSAULT_LIST
            WeaponCategory.CARBINE -> CARBINE_LIST
            WeaponCategory.SMG -> SMG_LIST
            WeaponCategory.LMG -> LMG_LIST
            WeaponCategory.SHOTGUN -> SHOTGUN_LIST
            WeaponCategory.MARKSMAN -> MARKSMAN_LIST
            WeaponCategory.SNIPER -> SNIPER_LIST
            WeaponCategory.SPECIAL -> SPECIAL_LIST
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

    /**
     * Regla centralizada de disparo/ataque mientras el jugador se coloca una placa de blindaje.
     * Permitido únicamente: SMG, CARABINAS, PISTOLAS y CUERPO A CUERPO.
     * Bloqueado: AR, LMG, DMR (MARKSMAN), ESCOPETAS, FRANCOTIRADORES y cualquier otra categoría.
     */
    fun canFireWhilePlating(weapon: WeaponDefinition): Boolean {
        return when (weapon.kind) {
            WeaponKind.PISTOL, WeaponKind.MELEE -> true
            WeaponKind.FIREARM -> weapon.category == WeaponCategory.SMG ||
                weapon.category == WeaponCategory.CARBINE
        }
    }

    /**
     * Sobrecarga cero-alloc de [canFireWhilePlating] para bucles de render y red LAN.
     */
    fun canFireWhilePlating(weaponCatalogIndex: Int): Boolean {
        if (weaponCatalogIndex !in ALL_WEAPONS.indices) return false
        return canFireWhilePlating(ALL_WEAPONS[weaponCatalogIndex])
    }

    /**
     * Regla centralizada de recarga mientras el jugador se coloca una placa de blindaje.
     * Bloqueada para todas las categorías EXCEPTO PISTOLAS ([WeaponKind.PISTOL]).
     */
    fun canReloadWhilePlating(weapon: WeaponDefinition): Boolean {
        return weapon.kind == WeaponKind.PISTOL
    }

    /**
     * Sobrecarga cero-alloc de [canReloadWhilePlating] para bucles de render y red LAN.
     */
    fun canReloadWhilePlating(weaponCatalogIndex: Int): Boolean {
        if (weaponCatalogIndex !in ALL_WEAPONS.indices) return false
        return canReloadWhilePlating(ALL_WEAPONS[weaponCatalogIndex])
    }

    /**
     * Regla centralizada de disparo/ataque mientras el jugador está reanimando a un aliado.
     * Permitido únicamente: PISTOLAS ([WeaponKind.PISTOL]) y CUERPO A CUERPO ([WeaponKind.MELEE]).
     * Bloqueado: armas principales/pesadas (SMG, CARABINAS, AR, LMG, DMR, escopetas, francotiradores).
     */
    fun canFireWhileReviving(weapon: WeaponDefinition): Boolean {
        return weapon.kind == WeaponKind.PISTOL || weapon.kind == WeaponKind.MELEE
    }

    /**
     * Sobrecarga cero-alloc de [canFireWhileReviving] para bucles de render y red LAN.
     */
    fun canFireWhileReviving(weaponCatalogIndex: Int): Boolean {
        if (weaponCatalogIndex !in ALL_WEAPONS.indices) return false
        return canFireWhileReviving(ALL_WEAPONS[weaponCatalogIndex])
    }
}
