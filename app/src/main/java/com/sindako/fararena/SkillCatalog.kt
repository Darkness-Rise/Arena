package com.sindako.fararena

/**
 * Catálogo independiente de habilidades tácticas para FAR: Arena FPS.
 *
 * - Completamente desacoplado de las skins (`passive1Id`, `passive2Id`, `activeSemiId`).
 * - 9 categorías ([SkillCategory]) con al menos 1 pasiva y 1 activa/semipasiva por rama.
 * - `MAESTRIA_ARMA` reutiliza las categorías/tipos de [WeaponCatalog] (`SMG`, `AR`, `CARABINA`,
 *   `ESCOPETA`, `DMR`, `FRANCOTIRADOR`, `PISTOLA`, `MELEE`) mediante [SkillWeaponFilter].
 * - Compatible con Android 4.4.2 (API 19), IDs compactos (`1..255`), literales ARGB con `.toInt()`
 *   y cero asignaciones en `onDrawFrame` o loops de red LAN.
 */
object SkillCatalog {

    /** Tipo de slot funcional del loadout de habilidades. */
    enum class SkillType(val code: Int, val label: String, val badgeLabel: String) {
        PASSIVE(0, "Pasiva", "PASIVA"),
        ACTIVE_SEMI(1, "Activa / Semipasiva", "ACTIVA/SEMI");

        val isActiveOrSemi: Boolean
            get() = this == ACTIVE_SEMI
    }

    /** Las 9 ramas oficiales de habilidades (más `ALL` solo como filtro de UI). */
    enum class SkillCategory(
        val code: Int,
        val label: String,
        val shortLabel: String,
        val accentColor: Int
    ) {
        ALL(0, "Todas", "TODAS", 0xFF7A77F0.toInt()),
        ASALTO(1, "Asalto", "ASALTO", 0xFFEF6C66.toInt()),
        DEFENSA(2, "Defensa", "DEFENSA", 0xFF6AD48A.toInt()),
        RECONOCIMIENTO(3, "Reconocimiento", "RECON", 0xFFF2BE5C.toInt()),
        MOVILIDAD(4, "Movilidad", "MOVIL", 0xFF4CC8E8.toInt()),
        SIGILO(5, "Sigilo", "SIGILO", 0xFF9C8CFF.toInt()),
        DISTANCIA(6, "Distancia", "DIST", 0xFF5FA8F5.toInt()),
        SOPORTE(7, "Soporte", "SOPORTE", 0xFF5EE0B8.toInt()),
        MELEE(8, "Melee", "MELEE", 0xFFF28B50.toInt()),
        MAESTRIA_ARMA(9, "Maestría de Arma", "MAESTRÍA", 0xFFE879B8.toInt())
    }

    /**
     * Filtro de clase de arma para habilidades de `MAESTRIA_ARMA`.
     * Reutiliza directamente [WeaponCategory] y [WeaponKind] de [WeaponCatalog].
     */
    enum class SkillWeaponFilter(val code: Int, val label: String, val shortLabel: String) {
        NONE(0, "Todas", "TODAS"),
        SMG(1, "SMG", "SMG"),
        AR(2, "AR", "AR"),
        CARABINA(3, "Carabina", "CARAB"),
        ESCOPETA(4, "Escopeta", "ESCOP"),
        DMR(5, "DMR", "DMR"),
        FRANCOTIRADOR(6, "Francotirador", "SNIPER"),
        PISTOLA(7, "Pistola", "PISTOLA"),
        MELEE(8, "Melee", "MELEE");

        fun matches(weapon: WeaponDefinition?): Boolean {
            if (this == NONE) return true
            if (weapon == null) return false
            return when (this) {
                NONE -> true
                SMG -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.SMG
                AR -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.ASSAULT_RIFLE
                CARABINA -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.CARBINE
                ESCOPETA -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.SHOTGUN
                DMR -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.MARKSMAN
                FRANCOTIRADOR -> weapon.kind == WeaponKind.FIREARM && weapon.category == WeaponCategory.SNIPER
                PISTOLA -> weapon.kind == WeaponKind.PISTOL
                MELEE -> weapon.kind == WeaponKind.MELEE
            }
        }
    }

    /**
     * Bloque ligero de modificadores numéricos aplicados al loadout activo (precomputados fuera del hot path).
     * Convención de signos:
     * - Valores negativos reducen tiempo/retroceso/dispersión/daño recibido/ruido.
     * - Valores positivos aumentan velocidad/cadencia/daño/alcance/slide.
     */
    class SkillModifiers(
        val reloadTimePct: Float = 0f,
        val moveSpeedPct: Float = 0f,
        val sprintSpeedPct: Float = 0f,
        val adsSpeedPct: Float = 0f,
        val plateTimePct: Float = 0f,
        val recoilPct: Float = 0f,
        val spreadPct: Float = 0f,
        val damagePct: Float = 0f,
        val damageTakenPct: Float = 0f,
        val fireRatePct: Float = 0f,
        val rangePct: Float = 0f,
        val slideSpeedPct: Float = 0f,
        val noisePct: Float = 0f,
        val scanRangeM: Float = 0f,
        val armorGainOnActivate: Int = 0,
        val reviveTimePct: Float = 0f
    )

    class SkillDef(
        val id: Int,
        val name: String,
        val shortName: String,
        val category: SkillCategory,
        val type: SkillType,
        val shortDesc: String,
        val statBadge: String,
        val cooldownSec: Float = 0f,
        val durationSec: Float = 0f,
        val weaponCategoryFilter: SkillWeaponFilter = SkillWeaponFilter.NONE,
        val modifiers: SkillModifiers = EMPTY_MODIFIERS,
        val level: Int = DEFAULT_LEVEL
    )

    val EMPTY_MODIFIERS: SkillModifiers = SkillModifiers()

    // Topes seguros de acumulación para evitar stacking roto entre P1 + P2 + Activa/Semi
    const val MAX_RELOAD_REDUCTION: Float = -0.35f
    const val MAX_PLATE_REDUCTION: Float = -0.35f
    const val MAX_SPEED_BONUS: Float = 0.25f
    const val MAX_SPRINT_BONUS: Float = 0.25f
    const val MAX_ADS_SPEED_BONUS: Float = 0.25f
    const val MAX_RECOIL_REDUCTION: Float = -0.40f
    const val MAX_SPREAD_REDUCTION: Float = -0.40f
    const val MAX_DAMAGE_BONUS: Float = 0.25f
    const val MAX_DAMAGE_MITIGATION: Float = -0.25f
    const val MAX_FIRE_RATE_BONUS: Float = 0.25f
    const val MAX_RANGE_BONUS: Float = 0.30f
    const val MAX_SLIDE_BONUS: Float = 0.30f
    const val MAX_NOISE_REDUCTION: Float = -0.60f
    const val MAX_REVIVE_REDUCTION: Float = -0.35f

    const val SKILL_ID_NONE: Int = 0
    const val DEFAULT_LEVEL: Int = 1

    // --- Pasivas (Slot 1 / Slot 2) ---
    // Asalto
    const val ID_ASSAULT_RELOAD: Int = 1
    const val ID_ASSAULT_FINISHER: Int = 2
    // Movilidad
    const val ID_MOBILITY_SPRINT: Int = 3
    const val ID_MOBILITY_SLIDE: Int = 4
    // Defensa
    const val ID_DEFENSE_FAST_PLATE: Int = 5
    const val ID_DEFENSE_BALLISTIC: Int = 6
    // Reconocimiento
    const val ID_RECON_MARK: Int = 7
    const val ID_RECON_SENSE: Int = 8
    // Sigilo
    const val ID_STEALTH_SILENT_STEP: Int = 9
    // Distancia
    const val ID_RANGE_STABLE_AIM: Int = 10
    // Soporte
    const val ID_SUPPORT_FIELD_KIT: Int = 11
    const val ID_SUPPORT_FAST_REVIVE: Int = 13
    // Melee
    const val ID_MELEE_LUNGE: Int = 12
    // Maestría de Arma (filtros por clase de arma)
    const val ID_MASTERY_SMG: Int = 20
    const val ID_MASTERY_AR: Int = 21
    const val ID_MASTERY_DMR: Int = 22
    const val ID_MASTERY_SNIPER: Int = 23
    const val ID_MASTERY_CARBINE: Int = 24
    const val ID_MASTERY_SHOTGUN: Int = 25
    const val ID_MASTERY_PISTOL: Int = 26
    const val ID_MASTERY_MELEE: Int = 27

    // --- Activas / Semipasivas (Slot 3) ---
    const val ID_ASSAULT_OVERDRIVE: Int = 101
    const val ID_MOBILITY_DASH: Int = 102
    const val ID_DEFENSE_NANO_PULSE: Int = 103
    const val ID_RECON_SCANNER: Int = 104
    const val ID_STEALTH_CLOAK: Int = 105
    const val ID_RANGE_FOCUS: Int = 106
    const val ID_SUPPORT_STIM_PULSE: Int = 107
    const val ID_MELEE_RAGE: Int = 108
    const val ID_MASTERY_AR_STABILIZE: Int = 109
    const val ID_MASTERY_SMG_SURGE: Int = 110
    const val ID_MASTERY_DMR_PRECISION: Int = 111
    const val ID_MASTERY_SNIPER_BREATH: Int = 112

    const val DEFAULT_PASSIVE_0: Int = ID_ASSAULT_RELOAD
    const val DEFAULT_PASSIVE_1: Int = ID_DEFENSE_FAST_PLATE
    const val DEFAULT_ACTIVE_SEMI: Int = ID_MOBILITY_DASH

    val ALL_SKILLS: Array<SkillDef> = arrayOf(
        // ==================== 1. ASALTO ====================
        SkillDef(
            id = ID_ASSAULT_RELOAD,
            name = "Recarga Táctica",
            shortName = "Recarga",
            category = SkillCategory.ASALTO,
            type = SkillType.PASSIVE,
            shortDesc = "Reduce el tiempo de recarga (respeta el bloqueo al plaquear excepto pistolas).",
            statBadge = "-12% Recarga",
            modifiers = SkillModifiers(reloadTimePct = -0.12f)
        ),
        SkillDef(
            id = ID_ASSAULT_FINISHER,
            name = "Remate Preciso",
            shortName = "Remate",
            category = SkillCategory.ASALTO,
            type = SkillType.PASSIVE,
            shortDesc = "Aumenta el daño efectivo en enfrentamientos directos y remates.",
            statBadge = "+8% Daño",
            modifiers = SkillModifiers(damagePct = 0.08f)
        ),
        SkillDef(
            id = ID_ASSAULT_OVERDRIVE,
            name = "Sobrecarga",
            shortName = "Sobrecarga",
            category = SkillCategory.ASALTO,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Ráfaga táctica temporal con mayor cadencia y menor retroceso.",
            statBadge = "4s · CD 24s",
            cooldownSec = 24f,
            durationSec = 4f,
            modifiers = SkillModifiers(fireRatePct = 0.14f, recoilPct = -0.14f)
        ),

        // ==================== 2. DEFENSA ====================
        SkillDef(
            id = ID_DEFENSE_FAST_PLATE,
            name = "Plaqueo Ágil",
            shortName = "Plaqueo",
            category = SkillCategory.DEFENSA,
            type = SkillType.PASSIVE,
            shortDesc = "Inserta placas de blindaje más rápido en cobertura.",
            statBadge = "-18% Placa",
            modifiers = SkillModifiers(plateTimePct = -0.18f)
        ),
        SkillDef(
            id = ID_DEFENSE_BALLISTIC,
            name = "Fibra Balística",
            shortName = "Fibra",
            category = SkillCategory.DEFENSA,
            type = SkillType.PASSIVE,
            shortDesc = "Mitiga parte del daño recibido en tiroteos sostenidos.",
            statBadge = "-8% Daño rec.",
            modifiers = SkillModifiers(damageTakenPct = -0.08f)
        ),
        SkillDef(
            id = ID_DEFENSE_NANO_PULSE,
            name = "Pulso Escudo",
            shortName = "Pulso",
            category = SkillCategory.DEFENSA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Restaura blindaje inmediato y reduce ligeramente el daño entrante.",
            statBadge = "+25 Esc. · CD 18s",
            cooldownSec = 18f,
            durationSec = 3f,
            modifiers = SkillModifiers(damageTakenPct = -0.10f, armorGainOnActivate = 25)
        ),

        // ==================== 3. RECONOCIMIENTO ====================
        SkillDef(
            id = ID_RECON_MARK,
            name = "Marca Táctica",
            shortName = "Marca",
            category = SkillCategory.RECONOCIMIENTO,
            type = SkillType.PASSIVE,
            shortDesc = "Aumenta la precisión inicial y prolonga la lectura de amenaza.",
            statBadge = "-8% Disp. · 10m",
            modifiers = SkillModifiers(spreadPct = -0.08f, scanRangeM = 10f)
        ),
        SkillDef(
            id = ID_RECON_SENSE,
            name = "Oído Táctico",
            shortName = "Oído",
            category = SkillCategory.RECONOCIMIENTO,
            type = SkillType.PASSIVE,
            shortDesc = "Amplía detección de pasos y mejora la movilidad al apuntar.",
            statBadge = "+6% ADS · 12m",
            modifiers = SkillModifiers(adsSpeedPct = 0.06f, scanRangeM = 12f)
        ),
        SkillDef(
            id = ID_RECON_SCANNER,
            name = "Escáner de Arena",
            shortName = "Escáner",
            category = SkillCategory.RECONOCIMIENTO,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Pulso corto que rastrea rivales cercanos y afina el control.",
            statBadge = "14m · CD 26s",
            cooldownSec = 26f,
            durationSec = 4f,
            modifiers = SkillModifiers(spreadPct = -0.12f, scanRangeM = 14f)
        ),

        // ==================== 4. MOVILIDAD ====================
        SkillDef(
            id = ID_MOBILITY_SPRINT,
            name = "Zancada Ligera",
            shortName = "Zancada",
            category = SkillCategory.MOVILIDAD,
            type = SkillType.PASSIVE,
            shortDesc = "Incrementa la velocidad de movimiento y esprint en combate.",
            statBadge = "+7% Vel.",
            modifiers = SkillModifiers(moveSpeedPct = 0.07f, sprintSpeedPct = 0.08f)
        ),
        SkillDef(
            id = ID_MOBILITY_SLIDE,
            name = "Slide Fluido",
            shortName = "Slide",
            category = SkillCategory.MOVILIDAD,
            type = SkillType.PASSIVE,
            shortDesc = "Impulso más rápido y mayor fluidez durante el deslizamiento.",
            statBadge = "+15% Slide",
            modifiers = SkillModifiers(slideSpeedPct = 0.15f, moveSpeedPct = 0.02f)
        ),
        SkillDef(
            id = ID_MOBILITY_DASH,
            name = "Impulso Rápido",
            shortName = "Impulso",
            category = SkillCategory.MOVILIDAD,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Estallido de velocidad para flanquear o salir de línea de fuego.",
            statBadge = "2.5s · CD 18s",
            cooldownSec = 18f,
            durationSec = 2.5f,
            modifiers = SkillModifiers(moveSpeedPct = 0.14f, sprintSpeedPct = 0.16f, slideSpeedPct = 0.12f)
        ),

        // ==================== 5. SIGILO ====================
        SkillDef(
            id = ID_STEALTH_SILENT_STEP,
            name = "Paso Silencioso",
            shortName = "Sigilo",
            category = SkillCategory.SIGILO,
            type = SkillType.PASSIVE,
            shortDesc = "Reduce el ruido de pasos y suaviza el retroceso en emboscadas.",
            statBadge = "-35% Ruido",
            modifiers = SkillModifiers(noisePct = -0.35f, recoilPct = -0.05f)
        ),
        SkillDef(
            id = ID_STEALTH_CLOAK,
            name = "Perfil Fantasma",
            shortName = "Fantasma",
            category = SkillCategory.SIGILO,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Atenúa drásticamente tu firma sonora y acelera el reposicionamiento.",
            statBadge = "4s · CD 28s",
            cooldownSec = 28f,
            durationSec = 4f,
            modifiers = SkillModifiers(noisePct = -0.50f, moveSpeedPct = 0.08f, adsSpeedPct = 0.08f)
        ),

        // ==================== 6. DISTANCIA ====================
        SkillDef(
            id = ID_RANGE_STABLE_AIM,
            name = "Pulso Firme",
            shortName = "Firmeza",
            category = SkillCategory.DISTANCIA,
            type = SkillType.PASSIVE,
            shortDesc = "Reduce el retroceso vertical y amplía el alcance efectivo.",
            statBadge = "-10% Retroceso",
            modifiers = SkillModifiers(recoilPct = -0.10f, rangePct = 0.10f)
        ),
        SkillDef(
            id = ID_RANGE_FOCUS,
            name = "Enfoque Balístico",
            shortName = "Enfoque",
            category = SkillCategory.DISTANCIA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Estabiliza el cañón y concentra la dispersión a media-larga distancia.",
            statBadge = "4s · CD 22s",
            cooldownSec = 22f,
            durationSec = 4f,
            modifiers = SkillModifiers(recoilPct = -0.22f, spreadPct = -0.20f, rangePct = 0.15f)
        ),

        // ==================== 7. SOPORTE ====================
        SkillDef(
            id = ID_SUPPORT_FIELD_KIT,
            name = "Botiquín Ligero",
            shortName = "Soporte",
            category = SkillCategory.SOPORTE,
            type = SkillType.PASSIVE,
            shortDesc = "Acelera ligeramente las placas y la recarga bajo presión.",
            statBadge = "-10% Placa/-6% Rec.",
            modifiers = SkillModifiers(plateTimePct = -0.10f, reloadTimePct = -0.06f)
        ),
        SkillDef(
            id = ID_SUPPORT_FAST_REVIVE,
            name = "Reanimación Rápida",
            shortName = "Reanimar",
            category = SkillCategory.SOPORTE,
            type = SkillType.PASSIVE,
            shortDesc = "Reduce un 30% el tiempo para reanimar a un aliado caído.",
            statBadge = "-30% Revivir",
            modifiers = SkillModifiers(reviveTimePct = -0.30f)
        ),
        SkillDef(
            id = ID_SUPPORT_STIM_PULSE,
            name = "Estimulante Táctico",
            shortName = "Estim.",
            category = SkillCategory.SOPORTE,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Al eliminar o rematar a un enemigo, restaura 75 puntos de placa.",
            statBadge = "+75 Placa · CD 25s",
            cooldownSec = 25f,
            durationSec = 0f,
            modifiers = SkillModifiers(armorGainOnActivate = 75)
        ),

        // ==================== 8. MELEE ====================
        SkillDef(
            id = ID_MELEE_LUNGE,
            name = "Estocada Ágil",
            shortName = "Estocada",
            category = SkillCategory.MELEE,
            type = SkillType.PASSIVE,
            shortDesc = "Aumenta el alcance cuerpo a cuerpo y la agilidad lateral.",
            statBadge = "+14% Alc. · +5% Vel.",
            weaponCategoryFilter = SkillWeaponFilter.MELEE,
            modifiers = SkillModifiers(rangePct = 0.14f, moveSpeedPct = 0.05f, damagePct = 0.10f)
        ),
        SkillDef(
            id = ID_MELEE_RAGE,
            name = "Furia Cercana",
            shortName = "Furia",
            category = SkillCategory.MELEE,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Impulso veloz de cierre y mitigación leve para combates cuerpo a cuerpo.",
            statBadge = "3.5s · CD 20s",
            cooldownSec = 20f,
            durationSec = 3.5f,
            modifiers = SkillModifiers(moveSpeedPct = 0.12f, damageTakenPct = -0.12f, slideSpeedPct = 0.15f)
        ),

        // ==================== 9. MAESTRÍA DE ARMA ====================
        SkillDef(
            id = ID_MASTERY_SMG,
            name = "Maestría SMG",
            shortName = "M. SMG",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Recarga más ágil y mejor control solo al portar subfusiles SMG.",
            statBadge = "-14% Rec. · -10% Ret.",
            weaponCategoryFilter = SkillWeaponFilter.SMG,
            modifiers = SkillModifiers(reloadTimePct = -0.14f, recoilPct = -0.10f)
        ),
        SkillDef(
            id = ID_MASTERY_AR,
            name = "Maestría AR",
            shortName = "M. AR",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Reduce retroceso y extiende alcance efectivo solo con rifles AR.",
            statBadge = "-16% Ret. · +8% Alc.",
            weaponCategoryFilter = SkillWeaponFilter.AR,
            modifiers = SkillModifiers(recoilPct = -0.16f, rangePct = 0.08f)
        ),
        SkillDef(
            id = ID_MASTERY_DMR,
            name = "Maestría DMR",
            shortName = "M. DMR",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Mayor precisión y daño controlado al usar rifles de tirador DMR.",
            statBadge = "-14% Disp. · +10% Daño",
            weaponCategoryFilter = SkillWeaponFilter.DMR,
            modifiers = SkillModifiers(spreadPct = -0.14f, damagePct = 0.10f)
        ),
        SkillDef(
            id = ID_MASTERY_SNIPER,
            name = "Maestría Francotirador",
            shortName = "M. Sniper",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Recarga más veloz y mayor movilidad ADS con francotiradores.",
            statBadge = "-18% Rec. · +12% ADS",
            weaponCategoryFilter = SkillWeaponFilter.FRANCOTIRADOR,
            modifiers = SkillModifiers(reloadTimePct = -0.18f, adsSpeedPct = 0.12f)
        ),
        SkillDef(
            id = ID_MASTERY_CARBINE,
            name = "Maestría Carabina",
            shortName = "M. Carab.",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Equilibrio táctico de recarga y velocidad con carabinas.",
            statBadge = "-12% Rec. · +6% Vel.",
            weaponCategoryFilter = SkillWeaponFilter.CARABINA,
            modifiers = SkillModifiers(reloadTimePct = -0.12f, moveSpeedPct = 0.06f)
        ),
        SkillDef(
            id = ID_MASTERY_SHOTGUN,
            name = "Maestría Escopeta",
            shortName = "M. Escop.",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Recarga rápida y dispersión más cerrada al llevar escopetas.",
            statBadge = "-15% Rec. · -12% Disp.",
            weaponCategoryFilter = SkillWeaponFilter.ESCOPETA,
            modifiers = SkillModifiers(reloadTimePct = -0.15f, spreadPct = -0.12f)
        ),
        SkillDef(
            id = ID_MASTERY_PISTOL,
            name = "Maestría Pistola",
            shortName = "M. Pistola",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Recarga ágil (incluso al plaquear) y mejor movilidad con pistolas.",
            statBadge = "-18% Rec. · +8% Vel.",
            weaponCategoryFilter = SkillWeaponFilter.PISTOLA,
            modifiers = SkillModifiers(reloadTimePct = -0.18f, moveSpeedPct = 0.08f)
        ),
        SkillDef(
            id = ID_MASTERY_MELEE,
            name = "Maestría Melee",
            shortName = "M. Melee",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.PASSIVE,
            shortDesc = "Agilidad superior y daño extra portando armas cuerpo a cuerpo.",
            statBadge = "+10% Vel. · +14% Daño",
            weaponCategoryFilter = SkillWeaponFilter.MELEE,
            modifiers = SkillModifiers(moveSpeedPct = 0.10f, sprintSpeedPct = 0.10f, damagePct = 0.14f)
        ),
        SkillDef(
            id = ID_MASTERY_AR_STABILIZE,
            name = "Estabilización AR",
            shortName = "Estab. AR",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Frena el retroceso y la dispersión durante ráfagas con rifles AR.",
            statBadge = "3.5s · CD 24s",
            cooldownSec = 24f,
            durationSec = 3.5f,
            weaponCategoryFilter = SkillWeaponFilter.AR,
            modifiers = SkillModifiers(recoilPct = -0.24f, spreadPct = -0.20f)
        ),
        SkillDef(
            id = ID_MASTERY_SMG_SURGE,
            name = "Ráfaga SMG",
            shortName = "Ráf. SMG",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Eleva cadencia y velocidad de movimiento temporalmente con SMG.",
            statBadge = "3.5s · CD 22s",
            cooldownSec = 22f,
            durationSec = 3.5f,
            weaponCategoryFilter = SkillWeaponFilter.SMG,
            modifiers = SkillModifiers(fireRatePct = 0.15f, moveSpeedPct = 0.10f)
        ),
        SkillDef(
            id = ID_MASTERY_DMR_PRECISION,
            name = "Precisión DMR",
            shortName = "Prec. DMR",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Control máximo y daño focalizado temporalmente al usar DMR.",
            statBadge = "4s · CD 26s",
            cooldownSec = 26f,
            durationSec = 4f,
            weaponCategoryFilter = SkillWeaponFilter.DMR,
            modifiers = SkillModifiers(recoilPct = -0.25f, spreadPct = -0.24f, damagePct = 0.10f)
        ),
        SkillDef(
            id = ID_MASTERY_SNIPER_BREATH,
            name = "Pulso Francotirador",
            shortName = "Pul. Sniper",
            category = SkillCategory.MAESTRIA_ARMA,
            type = SkillType.ACTIVE_SEMI,
            shortDesc = "Estabiliza por completo el disparo y acelera la recarga con Sniper.",
            statBadge = "4s · CD 28s",
            cooldownSec = 28f,
            durationSec = 4f,
            weaponCategoryFilter = SkillWeaponFilter.FRANCOTIRADOR,
            modifiers = SkillModifiers(recoilPct = -0.30f, spreadPct = -0.30f, reloadTimePct = -0.15f)
        )
    )

    val FILTER_CATEGORIES: Array<SkillCategory> = arrayOf(
        SkillCategory.ALL,
        SkillCategory.ASALTO,
        SkillCategory.DEFENSA,
        SkillCategory.RECONOCIMIENTO,
        SkillCategory.MOVILIDAD,
        SkillCategory.SIGILO,
        SkillCategory.DISTANCIA,
        SkillCategory.SOPORTE,
        SkillCategory.MELEE,
        SkillCategory.MAESTRIA_ARMA
    )

    val WEAPON_FILTERS: Array<SkillWeaponFilter> = arrayOf(
        SkillWeaponFilter.NONE,
        SkillWeaponFilter.SMG,
        SkillWeaponFilter.AR,
        SkillWeaponFilter.CARABINA,
        SkillWeaponFilter.ESCOPETA,
        SkillWeaponFilter.DMR,
        SkillWeaponFilter.FRANCOTIRADOR,
        SkillWeaponFilter.PISTOLA,
        SkillWeaponFilter.MELEE
    )

    fun findById(skillId: Int): SkillDef? {
        if (skillId == SKILL_ID_NONE) return null
        for (i in ALL_SKILLS.indices) {
            val s = ALL_SKILLS[i]
            if (s.id == skillId) return s
        }
        return null
    }

    /** Permite `SKILL_ID_NONE` (desequipado) o cualquier pasiva válida; rechaza activas/semipasivas. */
    fun sanitizePassiveId(skillId: Int, fallback: Int = SKILL_ID_NONE): Int {
        if (skillId == SKILL_ID_NONE) return SKILL_ID_NONE
        val def = findById(skillId)
        if (def != null && def.type == SkillType.PASSIVE) return def.id
        return fallback
    }

    /** Permite `SKILL_ID_NONE` (desequipado) o cualquier activa/semipasiva válida; rechaza pasivas. */
    fun sanitizeActiveSemiId(skillId: Int, fallback: Int = SKILL_ID_NONE): Int {
        if (skillId == SKILL_ID_NONE) return SKILL_ID_NONE
        val def = findById(skillId)
        if (def != null && def.type == SkillType.ACTIVE_SEMI) return def.id
        return fallback
    }

    fun sanitizeLevel(level: Int): Int {
        return level.coerceIn(1, 10)
    }

    fun defaultLevelForId(skillId: Int): Int {
        return findById(skillId)?.level ?: DEFAULT_LEVEL
    }

    fun shortNameForId(skillId: Int): String {
        if (skillId == SKILL_ID_NONE) return "Vacío"
        return findById(skillId)?.shortName ?: "Vacío"
    }

    fun nameForId(skillId: Int): String {
        if (skillId == SKILL_ID_NONE) return "Sin equipar"
        return findById(skillId)?.name ?: "Sin equipar"
    }

    /**
     * Calcula la duración efectiva de colocación de placa respetando topes seguros (cero allocs).
     */
    fun computePlateDurationMs(
        baseDurationMs: Long,
        passive1Id: Int,
        passive2Id: Int,
        activeSemiId: Int,
        activeSkillActive: Boolean
    ): Long {
        var platePct = 0f
        val p1 = findById(passive1Id)
        if (p1 != null && p1.type == SkillType.PASSIVE) {
            platePct += p1.modifiers.plateTimePct
        }
        val p2 = findById(passive2Id)
        if (p2 != null && p2.type == SkillType.PASSIVE && p2.id != passive1Id) {
            platePct += p2.modifiers.plateTimePct
        }
        if (activeSkillActive) {
            val act = findById(activeSemiId)
            if (act != null && act.type == SkillType.ACTIVE_SEMI) {
                platePct += act.modifiers.plateTimePct
            }
        }
        val clamped = platePct.coerceIn(MAX_PLATE_REDUCTION, 0.25f)
        val mult = (1f + clamped).coerceIn(0.65f, 1.25f)
        return (baseDurationMs.toFloat() * mult).toLong().coerceAtLeast(300L)
    }

    /**
     * Calcula la duración efectiva de reanimación de aliado respetando topes seguros (cero allocs).
     */
    fun computeReviveDurationMs(
        baseDurationMs: Long,
        passive1Id: Int,
        passive2Id: Int,
        activeSemiId: Int = SKILL_ID_NONE,
        activeSkillActive: Boolean = false
    ): Long {
        var revivePct = 0f
        val p1 = findById(passive1Id)
        if (p1 != null && p1.type == SkillType.PASSIVE) {
            revivePct += p1.modifiers.reviveTimePct
        }
        val p2 = findById(passive2Id)
        if (p2 != null && p2.type == SkillType.PASSIVE && p2.id != passive1Id) {
            revivePct += p2.modifiers.reviveTimePct
        }
        if (activeSkillActive) {
            val act = findById(activeSemiId)
            if (act != null && act.type == SkillType.ACTIVE_SEMI) {
                revivePct += act.modifiers.reviveTimePct
            }
        }
        val clamped = revivePct.coerceIn(MAX_REVIVE_REDUCTION, 0.25f)
        val mult = (1f + clamped).coerceIn(0.65f, 1.25f)
        return (baseDurationMs.toFloat() * mult).toLong().coerceAtLeast(500L)
    }
}
