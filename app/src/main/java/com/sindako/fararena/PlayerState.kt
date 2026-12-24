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
    var skinId: Int = 0
    var weaponIndex: Int = 0
    var activeSlot: Int = 0
    var armModel: Int = 0 // 0 = CLASSIC, 1 = SLIM
    var posture: Int = POSTURE_STAND // 0 = STAND, 1 = CROUCH, 2 = SLIDE, 3 = KNOCKED
    var team: Int = GameMode.TEAM_NONE
    var kills: Int = 0
    var deaths: Int = 0
    var shieldActive: Boolean = false
    var spawnShieldRemainingMs: Int = 0
    var spawnShieldUntilMs: Long = 0L
    var lifeState: Int = PlayerLifeState.ALIVE.code
    var bleedPct: Int = 0
    var revivePct: Int = 0
    var bleedRemainingMs: Long = 0L
    var knockedHp: Int = 0
    var reviveProgressMs: Long = 0L
    var knockedById: Int = -1
    var knockedWeaponId: Int = 0
    var knockedHeadshot: Boolean = false
    var wantRevive: Boolean = false
    var reviverId: Int = -1
    var reviveTargetId: Int = -1
    var customSkinHash: String = ""
    var localSkinSlot: Int = -1 // -1 => usar fallback de skin base predefinida

    var lastSeenMs: Long = 0L
    var firedUntilMs: Long = 0L
    var respawnTimer: Float = 0f

    fun isAlive(): Boolean = active && lifeState == PlayerLifeState.ALIVE.code && hp > 0

    fun isKnocked(): Boolean = active && lifeState == PlayerLifeState.KNOCKED.code

    fun isEliminated(): Boolean = active && lifeState == PlayerLifeState.ELIMINATED.code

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
        skinId = 0
        weaponIndex = 0
        activeSlot = 0
        armModel = 0
        posture = POSTURE_STAND
        team = GameMode.TEAM_NONE
        kills = 0
        deaths = 0
        shieldActive = false
        spawnShieldRemainingMs = 0
        spawnShieldUntilMs = 0L
        lifeState = PlayerLifeState.ALIVE.code
        bleedPct = 0
        revivePct = 0
        bleedRemainingMs = 0L
        knockedHp = 0
        reviveProgressMs = 0L
        knockedById = -1
        knockedWeaponId = 0
        knockedHeadshot = false
        wantRevive = false
        reviverId = -1
        reviveTargetId = -1
        customSkinHash = ""
        localSkinSlot = -1
        lastSeenMs = 0L
        firedUntilMs = 0L
        respawnTimer = 0f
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
        revivePct: Int = this.revivePct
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
        this.skinId = skinId
        this.armModel = armModel
        this.posture = posture
        this.shieldActive = shieldActive
        this.lifeState = lifeState
        this.bleedPct = bleedPct
        this.revivePct = revivePct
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
        skinId = other.skinId
        weaponIndex = other.weaponIndex
        activeSlot = other.activeSlot
        armModel = other.armModel
        posture = other.posture
        team = other.team
        kills = other.kills
        deaths = other.deaths
        shieldActive = other.shieldActive
        spawnShieldRemainingMs = other.spawnShieldRemainingMs
        spawnShieldUntilMs = other.spawnShieldUntilMs
        lifeState = other.lifeState
        bleedPct = other.bleedPct
        revivePct = other.revivePct
        bleedRemainingMs = other.bleedRemainingMs
        knockedHp = other.knockedHp
        reviveProgressMs = other.reviveProgressMs
        knockedById = other.knockedById
        knockedWeaponId = other.knockedWeaponId
        knockedHeadshot = other.knockedHeadshot
        wantRevive = other.wantRevive
        reviverId = other.reviverId
        reviveTargetId = other.reviveTargetId
        customSkinHash = other.customSkinHash
        localSkinSlot = other.localSkinSlot
        lastSeenMs = other.lastSeenMs
        firedUntilMs = other.firedUntilMs
        respawnTimer = other.respawnTimer
    }

    companion object {
        const val MAX_PLAYERS: Int = 8
        const val MAX_HP: Int = 100
        const val DAMAGE_PER_SHOT: Int = 25
        const val RESPAWN_SECONDS: Float = 1.5f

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
    }
}
