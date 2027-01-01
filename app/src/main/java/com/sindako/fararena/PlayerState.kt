package com.sindako.fararena

class PlayerState {
    var id: Int = -1
    var active: Boolean = false

    // Foot position on arena floor (camera eye is at y + EYE_HEIGHT)
    var x: Float = 0f
    var y: Float = 0f
    var z: Float = 0f

    var yaw: Float = 0f
    var pitch: Float = 0f
    var hp: Int = MAX_HP
    var fired: Boolean = false
    var isAiming: Boolean = false
    var adsFactor: Float = 0f
    var skinId: Int = 0
    var weaponIndex: Int = 0
    var activeSlot: Int = 0
    var armModel: Int = 0 // 0 = CLASSIC, 1 = SLIM
    var posture: Int = POSTURE_STAND // 0 = STAND, 1 = CROUCH, 2 = SLIDE, 3 = KNOCKED
    var slideProgress: Float = 0f
    var isReloading: Boolean = false
    var reloadProgress: Float = 0f
    var effectiveHeight: Float = HEIGHT
    var team: Int = GameMode.TEAM_NONE
    var kills: Int = 0
    var deaths: Int = 0
    var armor: Int = 0
    var isPlating: Boolean = false
    var wantPlating: Boolean = false
    var platingProgressMs: Long = 0L
    var lastDamageMs: Long = 0L
    var hpRegenAccum: Float = 0f
    var shieldActive: Boolean = false
    var spawnShieldRemainingMs: Int = 0
    var spawnShieldUntilMs: Long = 0L
    var lifeState: Int = PlayerLifeState.ALIVE.code
    var bleedPct: Int = 0
    var revivePct: Int = 0
    var bleedRemainingMs: Long = 0L
    var knockedHp: Int = 0
    var downedHp: Float = 0f
    var reviveProgressMs: Long = 0L
    var knockedById: Int = -1
    var knockedWeaponId: Int = 0
    var knockedHeadshot: Boolean = false
    var wantRevive: Boolean = false
    var reviverId: Int = -1
    var reviveTargetId: Int = -1
    var isReviving: Boolean = false
    var isBeingRevived: Boolean = false
    var customSkinHash: String = ""
    var localSkinSlot: Int = -1 // -1 => usar fallback de skin base predefinida
    var passiveSkillId0: Int = SkillCatalog.SKILL_ID_NONE
    var passiveSkillId1: Int = SkillCatalog.SKILL_ID_NONE
    var passiveSkillLevel0: Int = SkillCatalog.DEFAULT_LEVEL
    var passiveSkillLevel1: Int = SkillCatalog.DEFAULT_LEVEL
    var activeSemiSkillId: Int = SkillCatalog.SKILL_ID_NONE
    var activeSemiSkillLevel: Int = SkillCatalog.DEFAULT_LEVEL
    var activeSkillActiveUntilMs: Long = 0L
    var activeSkillCooldownUntilMs: Long = 0L

    var lastSeenMs: Long = 0L
    var firedUntilMs: Long = 0L
    var respawnTimer: Float = 0f
    var burnTimeLeft: Float = 0f
    var burnTickAccum: Float = 0f
    var burnAttackerId: Int = -1

    fun isAlive(): Boolean = active && lifeState == PlayerLifeState.ALIVE.code && hp > 0

    fun isKnocked(): Boolean = active && lifeState == PlayerLifeState.KNOCKED.code

    val isSliding: Boolean
        get() = active && lifeState != PlayerLifeState.KNOCKED.code && posture == POSTURE_SLIDE

    fun isEliminated(): Boolean = active && lifeState == PlayerLifeState.ELIMINATED.code

    fun isActiveSkillRunning(nowMs: Long): Boolean {
        return active &&
            lifeState == PlayerLifeState.ALIVE.code &&
            activeSemiSkillId != SkillCatalog.SKILL_ID_NONE &&
            nowMs < activeSkillActiveUntilMs
    }

    fun cancelPlating() {
        isPlating = false
        wantPlating = false
        platingProgressMs = 0L
    }

    fun applyIncendiaryBurn(attackerId: Int, durationSec: Float = INCENDIARY_BURN_DURATION_SEC) {
        if (durationSec <= 0f) return
        if (burnTimeLeft <= 0f) {
            burnTickAccum = 0f
        }
        burnTimeLeft = durationSec
        burnAttackerId = attackerId
    }

    fun clearIncendiaryBurn() {
        burnTimeLeft = 0f
        burnTickAccum = 0f
        burnAttackerId = -1
    }

    /**
     * Aplica daño absorbiendo primero las placas de blindaje (0..250) y después la salud base (0..200).
     * Reinicia el retardo de regeneración pasiva en cada impacto.
     */
    fun applyDamageDepletingArmorFirst(damage: Int, nowMs: Long): Int {
        if (damage <= 0) return 0
        lastDamageMs = nowMs
        hpRegenAccum = 0f

        val safeArmor = armor.coerceIn(0, MAX_ARMOR)
        val absorbedArmor = if (damage < safeArmor) damage else safeArmor
        armor = (safeArmor - absorbedArmor).coerceIn(0, MAX_ARMOR)

        val remaining = damage - absorbedArmor
        val safeHp = hp.coerceIn(0, MAX_HP)
        val appliedHp = if (remaining < safeHp) remaining else safeHp
        hp = (safeHp - appliedHp).coerceIn(0, MAX_HP)

        return absorbedArmor + appliedHp
    }

    fun reset() {
        id = -1
        active = false
        x = 0f
        y = 0f
        z = 0f
        yaw = 0f
        pitch = 0f
        hp = MAX_HP
        fired = false
        isAiming = false
        adsFactor = 0f
        skinId = 0
        weaponIndex = 0
        activeSlot = 0
        armModel = 0
        posture = POSTURE_STAND
        slideProgress = 0f
        isReloading = false
        reloadProgress = 0f
        effectiveHeight = HEIGHT
        team = GameMode.TEAM_NONE
        kills = 0
        deaths = 0
        armor = 0
        isPlating = false
        wantPlating = false
        platingProgressMs = 0L
        lastDamageMs = 0L
        hpRegenAccum = 0f
        shieldActive = false
        spawnShieldRemainingMs = 0
        spawnShieldUntilMs = 0L
        lifeState = PlayerLifeState.ALIVE.code
        bleedPct = 0
        revivePct = 0
        bleedRemainingMs = 0L
        knockedHp = 0
        downedHp = 0f
        reviveProgressMs = 0L
        knockedById = -1
        knockedWeaponId = 0
        knockedHeadshot = false
        wantRevive = false
        reviverId = -1
        reviveTargetId = -1
        isReviving = false
        isBeingRevived = false
        customSkinHash = ""
        localSkinSlot = -1
        passiveSkillId0 = SkillCatalog.SKILL_ID_NONE
        passiveSkillId1 = SkillCatalog.SKILL_ID_NONE
        passiveSkillLevel0 = SkillCatalog.DEFAULT_LEVEL
        passiveSkillLevel1 = SkillCatalog.DEFAULT_LEVEL
        activeSemiSkillId = SkillCatalog.SKILL_ID_NONE
        activeSemiSkillLevel = SkillCatalog.DEFAULT_LEVEL
        activeSkillActiveUntilMs = 0L
        activeSkillCooldownUntilMs = 0L
        lastSeenMs = 0L
        firedUntilMs = 0L
        respawnTimer = 0f
        burnTimeLeft = 0f
        burnTickAccum = 0f
        burnAttackerId = -1
    }

    fun set(
        id: Int,
        active: Boolean,
        x: Float,
        y: Float,
        z: Float,
        yaw: Float,
        pitch: Float,
        hp: Int,
        fired: Boolean,
        skinId: Int = 0,
        armModel: Int = 0,
        posture: Int = POSTURE_STAND,
        shieldActive: Boolean = this.shieldActive,
        lifeState: Int = this.lifeState,
        bleedPct: Int = this.bleedPct,
        revivePct: Int = this.revivePct,
        armor: Int = this.armor,
        isPlating: Boolean = this.isPlating,
        isAiming: Boolean = this.isAiming,
        adsFactor: Float = this.adsFactor,
        slideProgress: Float = this.slideProgress,
        isReloading: Boolean = this.isReloading,
        reloadProgress: Float = this.reloadProgress,
        burnTimeLeft: Float = this.burnTimeLeft,
        isReviving: Boolean = this.isReviving,
        isBeingRevived: Boolean = this.isBeingRevived
    ) {
        this.id = id
        this.active = active
        this.x = x
        this.y = y
        this.z = z
        this.yaw = yaw
        this.pitch = pitch
        this.hp = hp
        this.fired = fired
        this.isAiming = isAiming
        this.adsFactor = if (isAiming) adsFactor.coerceIn(0f, 1f) else 0f
        this.skinId = skinId
        this.armModel = armModel
        val finalPosture = if (lifeState == PlayerLifeState.KNOCKED.code) POSTURE_KNOCKED else posture
        this.posture = finalPosture
        this.slideProgress = if (finalPosture == POSTURE_SLIDE) slideProgress.coerceIn(0f, 1f) else 0f
        val canReload = finalPosture != POSTURE_KNOCKED && lifeState == PlayerLifeState.ALIVE.code && hp > 0
        this.isReloading = canReload && isReloading
        this.reloadProgress = if (this.isReloading) reloadProgress.coerceIn(0f, 1f) else 0f
        this.effectiveHeight = hitboxHeightForPosture(finalPosture, this.slideProgress)
        this.shieldActive = shieldActive
        this.lifeState = lifeState
        this.bleedPct = bleedPct
        this.revivePct = revivePct
        this.armor = armor.coerceIn(0, MAX_ARMOR)
        this.isPlating = isPlating
        this.burnTimeLeft = if (burnTimeLeft.isNaN() || burnTimeLeft.isInfinite()) 0f else burnTimeLeft.coerceAtLeast(0f)
        this.isReviving = isReviving
        this.isBeingRevived = isBeingRevived
    }

    fun copyFrom(other: PlayerState) {
        id = other.id
        active = other.active
        x = other.x
        y = other.y
        z = other.z
        yaw = other.yaw
        pitch = other.pitch
        hp = other.hp
        fired = other.fired
        isAiming = other.isAiming
        adsFactor = other.adsFactor
        skinId = other.skinId
        weaponIndex = other.weaponIndex
        activeSlot = other.activeSlot
        armModel = other.armModel
        posture = other.posture
        slideProgress = other.slideProgress
        isReloading = other.isReloading
        reloadProgress = other.reloadProgress
        effectiveHeight = other.effectiveHeight
        team = other.team
        kills = other.kills
        deaths = other.deaths
        armor = other.armor
        isPlating = other.isPlating
        wantPlating = other.wantPlating
        platingProgressMs = other.platingProgressMs
        lastDamageMs = other.lastDamageMs
        hpRegenAccum = other.hpRegenAccum
        shieldActive = other.shieldActive
        spawnShieldRemainingMs = other.spawnShieldRemainingMs
        spawnShieldUntilMs = other.spawnShieldUntilMs
        lifeState = other.lifeState
        bleedPct = other.bleedPct
        revivePct = other.revivePct
        bleedRemainingMs = other.bleedRemainingMs
        knockedHp = other.knockedHp
        downedHp = other.downedHp
        reviveProgressMs = other.reviveProgressMs
        knockedById = other.knockedById
        knockedWeaponId = other.knockedWeaponId
        knockedHeadshot = other.knockedHeadshot
        wantRevive = other.wantRevive
        reviverId = other.reviverId
        reviveTargetId = other.reviveTargetId
        isReviving = other.isReviving
        isBeingRevived = other.isBeingRevived
        customSkinHash = other.customSkinHash
        localSkinSlot = other.localSkinSlot
        passiveSkillId0 = other.passiveSkillId0
        passiveSkillId1 = other.passiveSkillId1
        passiveSkillLevel0 = other.passiveSkillLevel0
        passiveSkillLevel1 = other.passiveSkillLevel1
        activeSemiSkillId = other.activeSemiSkillId
        activeSemiSkillLevel = other.activeSemiSkillLevel
        activeSkillActiveUntilMs = other.activeSkillActiveUntilMs
        activeSkillCooldownUntilMs = other.activeSkillCooldownUntilMs
        lastSeenMs = other.lastSeenMs
        firedUntilMs = other.firedUntilMs
        respawnTimer = other.respawnTimer
        burnTimeLeft = other.burnTimeLeft
        burnTickAccum = other.burnTickAccum
        burnAttackerId = other.burnAttackerId
    }

    companion object {
        const val MAX_PLAYERS: Int = 8
        const val MAX_OFFLINE_BOTS: Int = 20
        const val MAX_ROSTER_SLOTS: Int = 1 + MAX_OFFLINE_BOTS // 21: 1 jugador local + pool fijo de hasta 20 bots
        const val MAX_HP: Int = 200
        const val MAX_ARMOR: Int = 250
        const val ARMOR_PLATE_VALUE: Int = 50
        const val MAX_ARMOR_PLATES: Int = 5
        const val PLATE_DURATION_MS: Long = 1_000L
        const val HP_REGEN_DELAY_MS: Long = 4_500L
        const val HP_REGEN_RATE_PER_SEC: Float = 28.0f
        const val DAMAGE_PER_SHOT: Int = 25
        const val RESPAWN_SECONDS: Float = 1.5f
        const val INCENDIARY_BURN_DURATION_SEC: Float = 2.0f
        const val INCENDIARY_TICK_SEC: Float = 0.5f
        const val INCENDIARY_TICK_DAMAGE: Int = 8

        const val POSTURE_STAND: Int = 0
        const val POSTURE_CROUCH: Int = 1
        const val POSTURE_SLIDE: Int = 2
        const val POSTURE_KNOCKED: Int = 3

        const val EYE_HEIGHT: Float = 1.65f
        const val HALF_WIDTH: Float = 0.45f
        const val HEIGHT: Float = 1.85f
        const val CROUCH_HEIGHT: Float = 1.32f
        const val SLIDE_HEIGHT: Float = 1.02f
        const val KNOCKED_HEIGHT: Float = 0.68f

        fun hitboxHeightForPosture(posture: Int): Float {
            return when (posture) {
                POSTURE_KNOCKED -> KNOCKED_HEIGHT
                POSTURE_SLIDE -> SLIDE_HEIGHT
                POSTURE_CROUCH -> CROUCH_HEIGHT
                else -> HEIGHT
            }
        }

        fun hitboxHeightForPosture(posture: Int, slideProgress: Float): Float {
            if (posture != POSTURE_SLIDE) return hitboxHeightForPosture(posture)
            val p = if (slideProgress.isNaN() || slideProgress.isInfinite()) 0f else slideProgress.coerceIn(0f, 1f)
            val curve = when {
                p < 0.14f -> {
                    val u = p / 0.14f
                    val inv = 1f - u
                    1f - inv * inv * inv
                }
                p < 0.64f -> 1f
                else -> {
                    val u = (p - 0.64f) / 0.36f
                    val inv = 1f - u
                    1f - 0.80f * (1f - inv * inv)
                }
            }
            return HEIGHT + (SLIDE_HEIGHT - HEIGHT) * curve
        }
    }
}
