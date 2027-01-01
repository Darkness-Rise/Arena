package com.sindako.fararena

/**
 * Estado de ejecución cero-alloc del loadout independiente de habilidades (2 pasivas + 1 activa/semi).
 *
 * Precalcula todos los multiplicadores efectivos únicamente al:
 * - Entrar a partida ([configure])
 * - Cambiar de arma o casilla ([recomputeForWeapon])
 * - Activar o finalizar la habilidad activa/semipasiva ([tryActivate] / [step])
 *
 * Ninguna operación dentro de `onDrawFrame` instancia objetos ni arrays.
 */
class SkillRuntime {

    var passive1Id: Int = SkillCatalog.SKILL_ID_NONE
        private set
    var passive2Id: Int = SkillCatalog.SKILL_ID_NONE
        private set
    var activeSemiId: Int = SkillCatalog.SKILL_ID_NONE
        private set

    // Multiplicadores efectivos precomputados para el arma activa actual
    var reloadTimeMult: Float = 1f
        private set
    var moveSpeedMult: Float = 1f
        private set
    var sprintSpeedMult: Float = 1f
        private set
    var adsSpeedMult: Float = 1f
        private set
    var plateTimeMult: Float = 1f
        private set
    var recoilMult: Float = 1f
        private set
    var spreadMult: Float = 1f
        private set
    var damageMult: Float = 1f
        private set
    var damageTakenMult: Float = 1f
        private set
    var fireCooldownMult: Float = 1f
        private set
    var rangeMult: Float = 1f
        private set
    var slideSpeedMult: Float = 1f
        private set
    var noiseMult: Float = 1f
        private set
    var reviveTimeMult: Float = 1f
        private set
    var hasActiveWeaponMasteryMatch: Boolean = false
        private set

    // Estado de la habilidad activa/semipasiva (FSM secuencial: READY -> ACTIVE -> COOLDOWN -> READY)
    var skillState: Int = STATE_READY
        private set
    var activeDurationLeftSec: Float = 0f
        private set
    var cooldownRemainingSec: Float = 0f
        private set
    val activeCooldownLeftSec: Float
        get() = cooldownRemainingSec
    var activeDurationMaxSec: Float = 0f
        private set
    var activeCooldownMaxSec: Float = 0f
        private set
    var lastActivatedArmorGain: Int = 0
        private set

    val isSkillActive: Boolean
        get() = skillState == STATE_ACTIVE && activeDurationLeftSec > 0f

    val canActivate: Boolean
        get() {
            val def = SkillCatalog.findById(activeSemiId) ?: return false
            return def.type == SkillCatalog.SkillType.ACTIVE_SEMI &&
                skillState == STATE_READY &&
                activeDurationLeftSec <= 0f &&
                cooldownRemainingSec <= 0f
        }

    fun configure(rawPassive1Id: Int, rawPassive2Id: Int, rawActiveSemiId: Int) {
        val p1 = SkillCatalog.sanitizePassiveId(rawPassive1Id, SkillCatalog.SKILL_ID_NONE)
        val p2San = SkillCatalog.sanitizePassiveId(rawPassive2Id, SkillCatalog.SKILL_ID_NONE)
        passive1Id = p1
        passive2Id = if (p2San != SkillCatalog.SKILL_ID_NONE && p2San == p1) {
            SkillCatalog.SKILL_ID_NONE
        } else {
            p2San
        }
        activeSemiId = SkillCatalog.sanitizeActiveSemiId(rawActiveSemiId, SkillCatalog.SKILL_ID_NONE)

        val actDef = SkillCatalog.findById(activeSemiId)
        activeDurationMaxSec = actDef?.durationSec?.coerceAtLeast(0f) ?: 0f
        activeCooldownMaxSec = actDef?.cooldownSec?.coerceAtLeast(0f) ?: 0f
        activeDurationLeftSec = 0f
        cooldownRemainingSec = 0f
        skillState = STATE_READY
        lastActivatedArmorGain = 0
        resetMultipliers()
    }

    fun resetTimers(activeWeapon: WeaponDefinition?) {
        activeDurationLeftSec = 0f
        cooldownRemainingSec = 0f
        skillState = STATE_READY
        lastActivatedArmorGain = 0
        recomputeForWeapon(activeWeapon)
    }

    private fun resetMultipliers() {
        reloadTimeMult = 1f
        moveSpeedMult = 1f
        sprintSpeedMult = 1f
        adsSpeedMult = 1f
        plateTimeMult = 1f
        recoilMult = 1f
        spreadMult = 1f
        damageMult = 1f
        damageTakenMult = 1f
        fireCooldownMult = 1f
        rangeMult = 1f
        slideSpeedMult = 1f
        noiseMult = 1f
        reviveTimeMult = 1f
    }

    /**
     * Precalcula los modificadores efectivos combinando P1 + P2 (+ Activa/Semi si está activa)
     * con respeto estricto al `weaponCategoryFilter` del arma actual y a los topes seguros.
     */
    fun recomputeForWeapon(weapon: WeaponDefinition?) {
        var reloadPct = 0f
        var movePct = 0f
        var sprintPct = 0f
        var adsPct = 0f
        var platePct = 0f
        var recoilPct = 0f
        var spreadPct = 0f
        var dmgPct = 0f
        var dmgTakenPct = 0f
        var fireRatePct = 0f
        var rangePct = 0f
        var slidePct = 0f
        var noisePct = 0f
        var revivePct = 0f

        var masteryMatched = false
        for (slot in 0 until 3) {
            val def = when (slot) {
                0 -> {
                    val d = SkillCatalog.findById(passive1Id)
                    if (d != null && d.type == SkillCatalog.SkillType.PASSIVE) d else null
                }
                1 -> {
                    val d = SkillCatalog.findById(passive2Id)
                    if (d != null && d.type == SkillCatalog.SkillType.PASSIVE && d.id != passive1Id) d else null
                }
                else -> {
                    if (isSkillActive) {
                        val d = SkillCatalog.findById(activeSemiId)
                        if (d != null && d.type == SkillCatalog.SkillType.ACTIVE_SEMI) d else null
                    } else {
                        null
                    }
                }
            }
            if (def != null && def.weaponCategoryFilter.matches(weapon)) {
                if (def.weaponCategoryFilter != SkillCatalog.SkillWeaponFilter.NONE) {
                    masteryMatched = true
                }
                val m = def.modifiers
                reloadPct += m.reloadTimePct
                movePct += m.moveSpeedPct
                sprintPct += m.sprintSpeedPct
                adsPct += m.adsSpeedPct
                platePct += m.plateTimePct
                recoilPct += m.recoilPct
                spreadPct += m.spreadPct
                dmgPct += m.damagePct
                dmgTakenPct += m.damageTakenPct
                fireRatePct += m.fireRatePct
                rangePct += m.rangePct
                slidePct += m.slideSpeedPct
                noisePct += m.noisePct
                revivePct += m.reviveTimePct
            }
        }
        hasActiveWeaponMasteryMatch = masteryMatched

        reloadTimeMult = (1f + reloadPct.coerceIn(SkillCatalog.MAX_RELOAD_REDUCTION, 0.25f)).coerceIn(0.65f, 1.25f)
        moveSpeedMult = (1f + movePct.coerceIn(-0.15f, SkillCatalog.MAX_SPEED_BONUS)).coerceIn(0.85f, 1.25f)
        sprintSpeedMult = (1f + sprintPct.coerceIn(-0.15f, SkillCatalog.MAX_SPRINT_BONUS)).coerceIn(0.85f, 1.25f)
        adsSpeedMult = (1f + adsPct.coerceIn(-0.15f, SkillCatalog.MAX_ADS_SPEED_BONUS)).coerceIn(0.85f, 1.25f)
        plateTimeMult = (1f + platePct.coerceIn(SkillCatalog.MAX_PLATE_REDUCTION, 0.25f)).coerceIn(0.65f, 1.25f)
        recoilMult = (1f + recoilPct.coerceIn(SkillCatalog.MAX_RECOIL_REDUCTION, 0.25f)).coerceIn(0.60f, 1.25f)
        spreadMult = (1f + spreadPct.coerceIn(SkillCatalog.MAX_SPREAD_REDUCTION, 0.25f)).coerceIn(0.60f, 1.25f)
        damageMult = (1f + dmgPct.coerceIn(-0.15f, SkillCatalog.MAX_DAMAGE_BONUS)).coerceIn(0.85f, 1.25f)
        damageTakenMult = (1f + dmgTakenPct.coerceIn(SkillCatalog.MAX_DAMAGE_MITIGATION, 0.20f)).coerceIn(0.75f, 1.20f)
        val clampedFireRate = fireRatePct.coerceIn(-0.15f, SkillCatalog.MAX_FIRE_RATE_BONUS)
        fireCooldownMult = (1f / (1f + clampedFireRate)).coerceIn(0.78f, 1.18f)
        rangeMult = (1f + rangePct.coerceIn(-0.15f, SkillCatalog.MAX_RANGE_BONUS)).coerceIn(0.85f, 1.30f)
        slideSpeedMult = (1f + slidePct.coerceIn(-0.15f, SkillCatalog.MAX_SLIDE_BONUS)).coerceIn(0.85f, 1.30f)
        noiseMult = (1f + noisePct.coerceIn(SkillCatalog.MAX_NOISE_REDUCTION, 0.20f)).coerceIn(0.40f, 1.20f)
        reviveTimeMult = (1f + revivePct.coerceIn(SkillCatalog.MAX_REVIVE_REDUCTION, 0.25f)).coerceIn(0.65f, 1.25f)
    }

    /**
     * Intenta activar la habilidad activa/semipasiva del Slot 3.
     * Entra en [STATE_ACTIVE] durante `durationSec` y al terminar inicia `cooldownSec`.
     */
    fun tryActivate(activeWeapon: WeaponDefinition?): Boolean {
        val def = SkillCatalog.findById(activeSemiId) ?: return false
        if (def.type != SkillCatalog.SkillType.ACTIVE_SEMI) return false
        if (skillState != STATE_READY || activeDurationLeftSec > 0f || cooldownRemainingSec > 0f) return false

        activeDurationMaxSec = def.durationSec.coerceAtLeast(0f)
        activeCooldownMaxSec = def.cooldownSec.coerceAtLeast(0f)
        lastActivatedArmorGain = def.modifiers.armorGainOnActivate.coerceIn(0, PlayerState.MAX_ARMOR)

        if (activeDurationMaxSec > 0f) {
            activeDurationLeftSec = activeDurationMaxSec
            cooldownRemainingSec = 0f
            skillState = STATE_ACTIVE
        } else {
            activeDurationLeftSec = 0f
            cooldownRemainingSec = activeCooldownMaxSec
            skillState = if (cooldownRemainingSec > 0f) STATE_COOLDOWN else STATE_READY
        }
        recomputeForWeapon(activeWeapon)
        return true
    }

    /**
     * Avanza la FSM secuencial sin asignaciones:
     * ACTIVE (`activeDurationLeftSec`) -> al expirar inicia COOLDOWN (`cooldownRemainingSec`) -> READY.
     * Devuelve `true` únicamente en el frame en que termina el efecto activo.
     */
    fun step(dtSec: Float, activeWeapon: WeaponDefinition?): Boolean {
        val safeDt = if (dtSec > 0.05f) 0.05f else if (dtSec < 0f) 0f else dtSec
        var effectEnded = false
        when (skillState) {
            STATE_ACTIVE -> {
                activeDurationLeftSec -= safeDt
                if (activeDurationLeftSec <= 0f) {
                    activeDurationLeftSec = 0f
                    lastActivatedArmorGain = 0
                    effectEnded = true
                    cooldownRemainingSec = activeCooldownMaxSec
                    skillState = if (cooldownRemainingSec > 0f) STATE_COOLDOWN else STATE_READY
                    recomputeForWeapon(activeWeapon)
                }
            }
            STATE_COOLDOWN -> {
                cooldownRemainingSec -= safeDt
                if (cooldownRemainingSec <= 0f) {
                    cooldownRemainingSec = 0f
                    skillState = STATE_READY
                }
            }
            else -> {
                activeDurationLeftSec = 0f
                cooldownRemainingSec = 0f
                skillState = STATE_READY
            }
        }
        return effectEnded
    }

    companion object {
        const val STATE_READY: Int = 0
        const val STATE_ACTIVE: Int = 1
        const val STATE_COOLDOWN: Int = 2
    }
}
