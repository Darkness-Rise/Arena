package com.sindako.fararena

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Perfil inmutable de dificultad para los bots de práctica (`0 allocs` en loop / `onDrawFrame`).
 * El índice de arma forzada se resuelve una sola vez al inicializar el perfil (con fallback seguro).
 */
class BotDifficultyProfile(
    val forcedWeaponId: String?,
    val reactionTimeSec: Float,
    val aimErrorDeg: Float,
    val fireRateScale: Float,
    val strafeSpeedMult: Float,
    val strafeSwitchSec: Float,
    val headshotChance: Float,
    val scanIntervalSec: Float,
    val turnSpeedYaw: Float,
    val turnSpeedPitch: Float,
    val burstPauseMinSec: Float,
    val burstPauseMaxSec: Float,
    val spreadSkillMult: Float
) {
    val forcedWeaponIndex: Int = resolveForcedWeaponIndexSafe(forcedWeaponId)

    companion object {
        fun resolveForcedWeaponIndexSafe(weaponId: String?): Int {
            if (weaponId.isNullOrEmpty()) return -1
            val weapons = WeaponCatalog.ALL_WEAPONS
            for (i in weapons.indices) {
                if (weapons[i].id == weaponId) return i
            }
            for (i in weapons.indices) {
                if (!weapons[i].isMelee) return i
            }
            return 0
        }
    }
}

/**
 * IA ligera por FSM para el bot del modo práctica offline (`0 allocs` en el loop / `onDrawFrame`).
 *
 * Estados (enteros primitivos):
 * - [STATE_PATROL]: patrulla el mapa evitando obstáculos y escanea LOS periódicamente.
 * - [STATE_ENGAGE]: al ver al jugador dentro de `min(weapon.effectiveRange, maxRenderHitDistance)`,
 *   gira suavemente yaw/pitch aplicando el perfil [BotDifficultyProfile] (`reactionTimeSec`,
 *   `aimErrorDeg`, `fireRateScale`, `strafeSpeedMult`, `strafeSwitchSec`, `headshotChance`) sobre
 *   los valores reales del `WeaponSpec` activo (`magSize`, `cooldown`, `reloadTime`, alcance y movilidad).
 * - [STATE_CHASE]: al perder LOS, avanza hacia la última posición conocida durante 3–4 s antes de
 *   volver a [STATE_PATROL].
 * - [STATE_RELOAD]: al vaciar el cargador, recarga respetando `reloadSec` real del arma buscando distancia.
 * - [STATE_REVIVE]: en modos por rondas en equipo, prioriza acercarse y reanimar aliados derribados.
 * - [STATE_TAKE_COVER]: busca el obstáculo `ArenaCollider` más cercano para romper LOS con la amenaza.
 * - [STATE_PLATE]: detrás de cobertura se coloca placas respetando reglas reales de disparo/recarga.
 */
class PracticeBotAi {

    enum class BotDifficulty(
        val code: Int,
        val label: String,
        val profile: BotDifficultyProfile
    ) {
        EASY(
            code = 0,
            label = "EASY",
            profile = BotDifficultyProfile(
                forcedWeaponId = "beretta",
                reactionTimeSec = 0.65f,
                aimErrorDeg = 6.5f,
                fireRateScale = 0.60f,
                strafeSpeedMult = 0.65f,
                strafeSwitchSec = 1.80f,
                headshotChance = 0.05f,
                scanIntervalSec = 0.22f,
                turnSpeedYaw = 4.2f,
                turnSpeedPitch = 3.4f,
                burstPauseMinSec = 0.80f,
                burstPauseMaxSec = 1.35f,
                spreadSkillMult = 1.45f
            )
        ),
        MEDIUM(
            code = 1,
            label = "MEDIUM",
            profile = BotDifficultyProfile(
                forcedWeaponId = null,
                reactionTimeSec = 0.38f,
                aimErrorDeg = 3.5f,
                fireRateScale = 0.85f,
                strafeSpeedMult = 0.85f,
                strafeSwitchSec = 1.10f,
                headshotChance = 0.15f,
                scanIntervalSec = 0.15f,
                turnSpeedYaw = 6.2f,
                turnSpeedPitch = 4.8f,
                burstPauseMinSec = 0.50f,
                burstPauseMaxSec = 0.85f,
                spreadSkillMult = 1.15f
            )
        ),
        HARD(
            code = 2,
            label = "HARD",
            profile = BotDifficultyProfile(
                forcedWeaponId = null,
                reactionTimeSec = 0.18f,
                aimErrorDeg = 1.2f,
                fireRateScale = 1.00f,
                strafeSpeedMult = 1.00f,
                strafeSwitchSec = 0.65f,
                headshotChance = 0.30f,
                scanIntervalSec = 0.10f,
                turnSpeedYaw = 8.8f,
                turnSpeedPitch = 7.0f,
                burstPauseMinSec = 0.28f,
                burstPauseMaxSec = 0.55f,
                spreadSkillMult = 1.00f
            )
        );

        companion object {
            fun fromCode(code: Int): BotDifficulty {
                return when (code) {
                    EASY.code -> EASY
                    HARD.code -> HARD
                    else -> MEDIUM
                }
            }
        }
    }

    var state: Int = STATE_PATROL
        private set

    var difficulty: BotDifficulty = BotDifficulty.MEDIUM
        private set

    // Salidas de disparo de este tick (leídas por GameRenderer para aplicar raycast + CombatSystem)
    var firedThisTick: Boolean = false
        private set
    var footstepThisTick: Boolean = false
        private set
    var shotDirX: Float = 0f
        private set
    var shotDirY: Float = 0f
    var shotDirZ: Float = -1f
    var activeWeaponIndex: Int = 0
        private set
    var activeWeaponDamage: Int = 23
        private set
    var activeWeaponEffectiveRange: Float = 35f
        private set
    var activeWeaponIsMelee: Boolean = false
        private set
    var activeWeaponPelletCount: Int = 1
        private set
    var activeShotSpreadDeg: Float = 0f
        private set
    var activeWeaponProjectileSpeedMps: Float = 0f
        private set
    var activeWeaponProjectileGravity: Float = 0f
        private set

    var wantRevive: Boolean = false
        private set
    var wantPlating: Boolean = false
        private set
    var personality: Int = PERSONALITY_NORMAL
        private set
    val isBotAdsNow: Boolean
        get() = isBotAds
    val remainingPlates: Int
        get() = availablePlates
    val maxPlates: Int
        get() = PlayerState.MAX_ARMOR_PLATES

    private var reviveTargetId: Int = -1
    private var lastKnownHp: Int = PlayerState.MAX_HP
    private var lastKnownArmor: Int = 0
    private var reviveDamageCooldownSec: Float = 0f

    // Supervivencia, daño reciente, cobertura y plaqueo
    private var availablePlates: Int = PlayerState.MAX_ARMOR_PLATES
    private var damageBurstAccum: Float = 0f
    private var damageBurstTimer: Float = 0f
    private var visibleEnemyCount: Int = 0
    private var retreatCooldownSec: Float = 0f
    private var plateCooldownSec: Float = 0f
    private var coverTargetX: Float = 0f
    private var coverTargetZ: Float = 0f
    private var hasCoverTarget: Boolean = false
    private var coverMoveTimer: Float = 0f
    private var coverHoldTimer: Float = 0f
    private var coverSearchCooldown: Float = 0f
    private var plateHoldTimer: Float = 0f

    // Loadout fijo por bot (3 slots idénticos al jugador; se asigna una sola vez al iniciar la partida)
    var loadoutPrimaryIndex: Int = 0
        private set
    var loadoutSecondaryIndex: Int = 0
        private set
    var loadoutMeleeOrPistolIndex: Int = BERETTA_WEAPON_INDEX
        private set
    var loadoutAssigned: Boolean = false
        private set

    // Cambio táctico de arma dentro del loadout fijo del bot (principal ↔ secundaria ↔ pistola/melee)
    private var primaryWeaponIndex: Int = 0
    private var activeSlotIndex: Int = SLOT_PRIMARY
    private var primaryAmmoInMag: Int = 0
    private var secondaryAmmoInMag: Int = 0
    private var sidearmAmmoInMag: Int = 0
    private var usingTacticalFallback: Boolean = false
    private var currentTargetHp: Int = PlayerState.MAX_HP

    // Separación entre aliados (cero allocs)
    private var sepDirX: Float = 0f
    private var sepDirZ: Float = 0f
    private var sepWeight: Float = 0f

    // Movimiento orgánico y física vertical (jump-shot / crouch-spam / slide moderado en HARD)
    private var botVelY: Float = 0f
    private var botGrounded: Boolean = true
    private var hardCrouchTimer: Float = 0f
    private var hardCrouchCooldown: Float = 1.6f
    private var hardJumpCooldown: Float = 3.2f
    private var hardSlideTimer: Float = 0f
    private var hardSlideCooldown: Float = 4.5f
    private var hardSlideDirX: Float = 1f
    private var hardSlideDirZ: Float = 0f

    // Caché del arma activa (se refresca solo cuando cambia weaponIndex)
    private var cachedWeaponIndex: Int = -1
    private var weaponCooldownSec: Float = 0.095f
    private var weaponReloadSec: Float = 1.45f
    private var activeReloadDurationSec: Float = 1.45f
    @Volatile
    var reloadTimeScale: Float = 1.0f
    @Volatile
    var fireEnabled: Boolean = true
    private var weaponMagSize: Int = 20
    private var weaponMoveSpeedMult: Float = 0.96f
    private var weaponSprintSpeedMult: Float = 0.96f
    private var weaponAdsSpeedMult: Float = 0.92f
    private var weaponSpreadHipDeg: Float = 1.45f
    private var weaponSpreadAdsDeg: Float = 0.35f
    private var weaponBloomPerShotDeg: Float = 0.40f
    private var weaponMaxBloomDeg: Float = 2.60f
    private var weaponBloomRecoverySpeed: Float = 7.2f
    private var weaponMoveSpreadMult: Float = 1.25f
    private var weaponCrouchSpreadMult: Float = 0.78f
    private var weaponZeroSpreadInAds: Boolean = false
    private var preferredMinDist: Float = 8.5f
    private var preferredMaxDist: Float = 16.5f
    private var isBurstWeapon: Boolean = true

    // Estado de cargador, recarga y combate (campos primitivos preasignados)
    var ammoInMag: Int = 20
        private set
    var reloadRemainingSec: Float = 0f
        private set
    var isReloading: Boolean = false
        private set
    internal val reloadProgress: Float
        get() = if (isReloading && activeReloadDurationSec > 0.001f) {
            (1f - reloadRemainingSec / activeReloadDurationSec).coerceIn(0f, 1f)
        } else {
            0f
        }
    private var currentBloomDeg: Float = 0f
    private var isBotMoving: Boolean = false
    private var isBotAds: Boolean = false
    private var fireCooldown: Float = 0f
    private var burstShotsRemaining: Int = 0
    private var burstPauseTimer: Float = 0f
    private var reactionTimer: Float = 0f
    private var muzzleHoldTimer: Float = 0f
    private var footstepDistAccum: Float = 0f

    // Percepción y navegación
    private var scanTimer: Float = 0f
    private var hasLosToPlayer: Boolean = false
    private var distToPlayer: Float = Float.MAX_VALUE
    private var currentTargetId: Int = -1
    private var hasLastKnownPos: Boolean = false
    private var lastKnownX: Float = 0f
    private var lastKnownY: Float = 0f
    private var lastKnownZ: Float = 0f
    private var chaseTimer: Float = 0f
    private var chaseDurationSec: Float = 3.5f

    // Strafe y patrulla
    private var strafeDir: Float = 1f
    private var strafeTimer: Float = 1.1f
    private var patrolPhase: Float = 0f
    private var wallSteerDir: Float = 1f
    private var wallSteerTimer: Float = 0f

    // PRNG xorshift32 (cero asignaciones)
    private var rngState: Int = 0x3F9A2C75

    // Scratch reutilizable para colisiones del mapa activo
    private val posScratch: FloatArray = FloatArray(3)

    fun setDifficulty(nextDifficulty: BotDifficulty) {
        if (difficulty == nextDifficulty) return
        difficulty = nextDifficulty
        val profile = nextDifficulty.profile
        if (reactionTimer > profile.reactionTimeSec) {
            reactionTimer = profile.reactionTimeSec
        }
        if (strafeTimer > profile.strafeSwitchSec) {
            strafeTimer = profile.strafeSwitchSec
        }
    }

    fun setDifficultyCode(code: Int) {
        setDifficulty(BotDifficulty.fromCode(code))
    }

    /**
     * Asigna y valida UNA SOLA VEZ el loadout fijo de 3 slots del bot al crear/iniciar la partida:
     * - EASY: únicamente Beretta en todos los slots.
     * - MEDIUM / HARD: cualquier arma válida del catálogo del jugador por slot, con variedad entre bots.
     */
    fun assignInitialLoadout(botIndex: Int = 0): Int {
        val forced = difficulty.profile.forcedWeaponIndex
        if (forced >= 0) {
            lockLoadoutToWeapon(forced)
        } else {
            val safeIdx = if (botIndex > 0) botIndex else 0
            val firearmPool = FIREARM_WEAPON_INDICES
            val primaryPoolPos = (nextRngInt() % firearmPool.size + safeIdx) % firearmPool.size
            val chosenPrimary = validateWeaponForSlot(WeaponSlot.PRIMARY, firearmPool[primaryPoolPos])
            val chosenSecondary = if (firearmPool.size > 1) {
                val offset = 1 + (nextRngInt() % (firearmPool.size - 1))
                validateWeaponForSlot(
                    WeaponSlot.SECONDARY,
                    firearmPool[(primaryPoolPos + offset) % firearmPool.size]
                )
            } else {
                chosenPrimary
            }
            val slot2Pool = MELEE_OR_PISTOL_INDICES
            val slot2Pos = (nextRngInt() % slot2Pool.size + safeIdx) % slot2Pool.size
            val chosenSlot2 = validateWeaponForSlot(WeaponSlot.MELEE_OR_PISTOL, slot2Pool[slot2Pos])

            loadoutPrimaryIndex = chosenPrimary
            loadoutSecondaryIndex = chosenSecondary
            loadoutMeleeOrPistolIndex = chosenSlot2
            loadoutAssigned = true
        }
        primaryWeaponIndex = loadoutPrimaryIndex
        activeSlotIndex = SLOT_PRIMARY
        usingTacticalFallback = false
        cachedWeaponIndex = -1
        refreshWeaponCache(loadoutPrimaryIndex)
        resetSlotAmmoCaches()
        ammoInMag = weaponMagSize
        return loadoutPrimaryIndex
    }

    private fun lockLoadoutToWeapon(weaponIndex: Int) {
        val safeWeapon = sanitizeCatalogWeaponIndex(weaponIndex)
        loadoutPrimaryIndex = safeWeapon
        loadoutSecondaryIndex = safeWeapon
        loadoutMeleeOrPistolIndex = safeWeapon
        loadoutAssigned = true
    }

    private fun resetSlotAmmoCaches() {
        primaryAmmoInMag = resolveWeaponMagSize(loadoutPrimaryIndex)
        secondaryAmmoInMag = resolveWeaponMagSize(loadoutSecondaryIndex)
        sidearmAmmoInMag = resolveWeaponMagSize(loadoutMeleeOrPistolIndex)
    }

    private fun isLoadoutValidForDifficulty(): Boolean {
        if (!loadoutAssigned) return false
        val forced = difficulty.profile.forcedWeaponIndex
        if (forced >= 0) {
            return loadoutPrimaryIndex == forced &&
                loadoutSecondaryIndex == forced &&
                loadoutMeleeOrPistolIndex == forced
        }
        val weapons = WeaponCatalog.ALL_WEAPONS
        if (loadoutPrimaryIndex !in weapons.indices ||
            loadoutSecondaryIndex !in weapons.indices ||
            loadoutMeleeOrPistolIndex !in weapons.indices
        ) {
            return false
        }
        return WeaponCatalog.isAllowedInSlot(WeaponSlot.PRIMARY, weapons[loadoutPrimaryIndex].id) &&
            WeaponCatalog.isAllowedInSlot(WeaponSlot.SECONDARY, weapons[loadoutSecondaryIndex].id) &&
            WeaponCatalog.isAllowedInSlot(WeaponSlot.MELEE_OR_PISTOL, weapons[loadoutMeleeOrPistolIndex].id)
    }

    fun selectSpawnWeaponIndex(): Int {
        val forced = difficulty.profile.forcedWeaponIndex
        if (forced >= 0) {
            if (!loadoutAssigned || loadoutPrimaryIndex != forced) {
                lockLoadoutToWeapon(forced)
            }
            return forced
        }
        if (!loadoutAssigned || !isLoadoutValidForDifficulty()) {
            return assignInitialLoadout(0)
        }
        return loadoutPrimaryIndex
    }

    /**
     * Restaura exactamente el loadout fijo inicial del bot en respawn (FFA / TDM) sin re-sortear armas.
     * Solo reinicia munición de cargadores, slot activo (principal), recarga y estado de combate.
     */
    fun restoreLoadoutOnRespawn(): Int {
        val targetWeapon = selectSpawnWeaponIndex()
        reset(targetWeapon)
        return targetWeapon
    }

    fun resolveLoadoutForDifficultyChange(wasForced: Boolean, botIndex: Int = 0): Int {
        val forced = difficulty.profile.forcedWeaponIndex
        if (forced >= 0) {
            lockLoadoutToWeapon(forced)
            primaryWeaponIndex = forced
            activeSlotIndex = SLOT_PRIMARY
            usingTacticalFallback = false
            cachedWeaponIndex = -1
            refreshWeaponCache(forced)
            resetSlotAmmoCaches()
            ammoInMag = weaponMagSize
            return forced
        }
        if (wasForced || !isLoadoutValidForDifficulty()) {
            return assignInitialLoadout(botIndex)
        }
        return activeWeaponIndex
    }

    fun resolveWeaponForDifficultyChange(currentWeaponIndex: Int, wasForced: Boolean): Int {
        val forced = difficulty.profile.forcedWeaponIndex
        if (forced >= 0) return forced
        if (wasForced || !isLoadoutValidForDifficulty()) {
            return assignInitialLoadout(0)
        }
        return if (currentWeaponIndex == loadoutPrimaryIndex ||
            currentWeaponIndex == loadoutSecondaryIndex ||
            currentWeaponIndex == loadoutMeleeOrPistolIndex
        ) {
            currentWeaponIndex
        } else {
            loadoutPrimaryIndex
        }
    }

    fun setPersonality(code: Int) {
        personality = when (code) {
            PERSONALITY_BRAVE -> PERSONALITY_BRAVE
            PERSONALITY_TIMID -> PERSONALITY_TIMID
            else -> PERSONALITY_NORMAL
        }
    }

    private fun rollPersonality() {
        val r = nextUnitFloat()
        personality = when {
            r < 0.30f -> PERSONALITY_BRAVE
            r < 0.72f -> PERSONALITY_NORMAL
            else -> PERSONALITY_TIMID
        }
    }

    fun setRngSeed(seed: Int) {
        rngState = if (seed == 0) 0x3F9A2C75 else seed
        patrolPhase = nextUnitFloat() * TWO_PI
        rollPersonality()
    }

    fun equipWeapon(weaponIndex: Int) {
        val profile = difficulty.profile
        val resolvedWeapon = if (profile.forcedWeaponIndex >= 0) {
            lockLoadoutToWeapon(profile.forcedWeaponIndex)
            profile.forcedWeaponIndex
        } else {
            if (!loadoutAssigned) {
                val safePrimary = validateWeaponForSlot(WeaponSlot.PRIMARY, weaponIndex)
                loadoutPrimaryIndex = safePrimary
                loadoutSecondaryIndex = safePrimary
                loadoutMeleeOrPistolIndex = BERETTA_WEAPON_INDEX
                loadoutAssigned = true
            }
            loadoutPrimaryIndex
        }
        cachedWeaponIndex = -1
        refreshWeaponCache(resolvedWeapon)
        primaryWeaponIndex = loadoutPrimaryIndex
        activeSlotIndex = SLOT_PRIMARY
        resetSlotAmmoCaches()
        ammoInMag = weaponMagSize
        usingTacticalFallback = false
    }

    fun reset(weaponIndex: Int) {
        state = STATE_PATROL
        firedThisTick = false
        footstepThisTick = false
        footstepDistAccum = 0f
        val profile = difficulty.profile
        val resolvedWeapon = if (profile.forcedWeaponIndex >= 0) {
            if (!loadoutAssigned || loadoutPrimaryIndex != profile.forcedWeaponIndex) {
                lockLoadoutToWeapon(profile.forcedWeaponIndex)
            }
            profile.forcedWeaponIndex
        } else if (loadoutAssigned && isLoadoutValidForDifficulty()) {
            loadoutPrimaryIndex
        } else {
            val safePrimary = validateWeaponForSlot(WeaponSlot.PRIMARY, weaponIndex)
            loadoutPrimaryIndex = safePrimary
            loadoutSecondaryIndex = safePrimary
            loadoutMeleeOrPistolIndex = BERETTA_WEAPON_INDEX
            loadoutAssigned = true
            safePrimary
        }
        cachedWeaponIndex = -1
        refreshWeaponCache(resolvedWeapon)
        primaryWeaponIndex = loadoutPrimaryIndex
        activeSlotIndex = SLOT_PRIMARY
        resetSlotAmmoCaches()
        usingTacticalFallback = false
        ammoInMag = weaponMagSize
        reloadRemainingSec = 0f
        isReloading = false
        currentBloomDeg = 0f
        isBotMoving = false
        isBotAds = false
        fireCooldown = 0f
        burstShotsRemaining = 0
        burstPauseTimer = 0f
        reactionTimer = 0f
        muzzleHoldTimer = 0f
        scanTimer = 0f
        hasLosToPlayer = false
        distToPlayer = Float.MAX_VALUE
        currentTargetId = -1
        currentTargetHp = PlayerState.MAX_HP
        hasLastKnownPos = false
        chaseTimer = 0f
        strafeDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
        strafeTimer = profile.strafeSwitchSec
        wallSteerTimer = 0f
        wantRevive = false
        wantPlating = false
        reviveTargetId = -1
        lastKnownHp = PlayerState.MAX_HP
        lastKnownArmor = 0
        reviveDamageCooldownSec = 0f
        availablePlates = PlayerState.MAX_ARMOR_PLATES
        damageBurstAccum = 0f
        damageBurstTimer = 0f
        visibleEnemyCount = 0
        retreatCooldownSec = 0f
        plateCooldownSec = 0f
        hasCoverTarget = false
        coverMoveTimer = 0f
        coverHoldTimer = 0f
        coverSearchCooldown = 0f
        plateHoldTimer = 0f
        sepDirX = 0f
        sepDirZ = 0f
        sepWeight = 0f
        botVelY = 0f
        botGrounded = true
        hardCrouchTimer = 0f
        hardCrouchCooldown = nextRange(HARD_CROUCH_CD_MIN, HARD_CROUCH_CD_MAX)
        hardJumpCooldown = nextRange(HARD_JUMP_CD_MIN, HARD_JUMP_CD_MAX)
        hardSlideTimer = 0f
        hardSlideCooldown = nextRange(HARD_SLIDE_CD_MIN, HARD_SLIDE_CD_MAX)
    }

    fun step(
        bot: PlayerState,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerPosture: Int,
        playerAlive: Boolean,
        dt: Float,
        mapId: MapId,
        maxRenderHitDist: Float,
        nowMs: Long,
        playerTeam: Int = GameMode.TEAM_NONE,
        playerLifeState: Int = if (playerAlive) PlayerLifeState.ALIVE.code else PlayerLifeState.ELIMINATED.code,
        bots: Array<PlayerState>? = null,
        botCount: Int = 0,
        allowsTeams: Boolean = false,
        gameMode: GameMode = if (allowsTeams) GameMode.TDM else GameMode.FFA,
        playerHp: Int = PlayerState.MAX_HP
    ) {
        firedThisTick = false
        footstepThisTick = false
        isBotMoving = false
        isBotAds = false
        if (dt <= 0f) return
        if (!bot.active || bot.hp <= 0 || bot.lifeState != PlayerLifeState.ALIVE.code) {
            bot.fired = false
            isReloading = false
            muzzleHoldTimer = 0f
            hasLosToPlayer = false
            wantRevive = false
            wantPlating = false
            bot.wantRevive = false
            bot.isPlating = false
            reviveTargetId = -1
            botVelY = 0f
            botGrounded = true
            hardCrouchTimer = 0f
            hardSlideTimer = 0f
            return
        }
        val safeDt = if (dt > MAX_STEP_DT) MAX_STEP_DT else dt

        val profile = difficulty.profile
        if (profile.forcedWeaponIndex >= 0) {
            if (bot.weaponIndex != profile.forcedWeaponIndex) {
                bot.weaponIndex = profile.forcedWeaponIndex
            }
            if (!loadoutAssigned || loadoutPrimaryIndex != profile.forcedWeaponIndex) {
                lockLoadoutToWeapon(profile.forcedWeaponIndex)
            }
            primaryWeaponIndex = profile.forcedWeaponIndex
            activeSlotIndex = SLOT_PRIMARY
            usingTacticalFallback = false
        } else if (!loadoutAssigned) {
            assignInitialLoadout(0)
            bot.weaponIndex = loadoutPrimaryIndex
        } else if (!usingTacticalFallback && bot.weaponIndex != loadoutPrimaryIndex) {
            bot.weaponIndex = loadoutPrimaryIndex
            primaryWeaponIndex = loadoutPrimaryIndex
            activeSlotIndex = SLOT_PRIMARY
        }
        refreshWeaponCache(bot.weaponIndex)

        if (fireCooldown > 0f) {
            fireCooldown -= safeDt
            if (fireCooldown < 0f) fireCooldown = 0f
        }
        if (burstPauseTimer > 0f) {
            burstPauseTimer -= safeDt
            if (burstPauseTimer < 0f) burstPauseTimer = 0f
        }
        if (currentBloomDeg > 0f && weaponBloomRecoverySpeed > 0f) {
            currentBloomDeg -= weaponBloomRecoverySpeed * safeDt
            if (currentBloomDeg < 0f) currentBloomDeg = 0f
        }
        if (muzzleHoldTimer > 0f) {
            muzzleHoldTimer -= safeDt
            if (muzzleHoldTimer < 0f) muzzleHoldTimer = 0f
        }
        if (wallSteerTimer > 0f) {
            wallSteerTimer -= safeDt
            if (wallSteerTimer < 0f) wallSteerTimer = 0f
        }
        if (reviveDamageCooldownSec > 0f) {
            reviveDamageCooldownSec -= safeDt
            if (reviveDamageCooldownSec < 0f) reviveDamageCooldownSec = 0f
        }
        if (retreatCooldownSec > 0f) {
            retreatCooldownSec -= safeDt
            if (retreatCooldownSec < 0f) retreatCooldownSec = 0f
        }
        if (plateCooldownSec > 0f) {
            plateCooldownSec -= safeDt
            if (plateCooldownSec < 0f) plateCooldownSec = 0f
        }
        if (coverSearchCooldown > 0f) {
            coverSearchCooldown -= safeDt
            if (coverSearchCooldown < 0f) coverSearchCooldown = 0f
        }
        if (damageBurstTimer > 0f) {
            damageBurstTimer -= safeDt
            if (damageBurstTimer <= 0f) {
                damageBurstTimer = 0f
                damageBurstAccum = 0f
            }
        }
        if (hardCrouchCooldown > 0f) {
            hardCrouchCooldown -= safeDt
            if (hardCrouchCooldown < 0f) hardCrouchCooldown = 0f
        }
        if (hardJumpCooldown > 0f) {
            hardJumpCooldown -= safeDt
            if (hardJumpCooldown < 0f) hardJumpCooldown = 0f
        }
        if (hardSlideCooldown > 0f) {
            hardSlideCooldown -= safeDt
            if (hardSlideCooldown < 0f) hardSlideCooldown = 0f
        }

        // Seguimiento de daño recibido y placas consumidas (cero allocs)
        val hpDrop = if (bot.hp < lastKnownHp) (lastKnownHp - bot.hp) else 0
        val armorDrop = if (bot.armor < lastKnownArmor) (lastKnownArmor - bot.armor) else 0
        val shieldJustBroke = lastKnownArmor > 0 && bot.armor <= 0
        if (bot.armor > lastKnownArmor && availablePlates > 0) {
            availablePlates--
        }
        if (hpDrop > 0 || armorDrop > 0) {
            damageBurstAccum += (hpDrop + armorDrop).toFloat()
            damageBurstTimer = DAMAGE_BURST_WINDOW_SEC
            if (hpDrop > 0 && (wantRevive || state == STATE_REVIVE)) {
                reviveDamageCooldownSec = REVIVE_DAMAGE_CANCEL_SEC
            }
            wantRevive = false
            bot.wantRevive = false
            reviveTargetId = -1
        }
        lastKnownHp = bot.hp
        lastKnownArmor = bot.armor

        // Física vertical (permite jump-shot suave en HARD sin afectar al resto)
        stepBotVerticalPhysics(bot, safeDt, mapId)

        // En modos por rondas en equipo: priorizar acercarse y reanimar aliados derribados
        if (gameMode.isRoundBased && bot.team != GameMode.TEAM_NONE && reviveDamageCooldownSec <= 0f) {
            val handledRevive = stepAllyRevive(
                bot = bot,
                playerX = playerX,
                playerY = playerY,
                playerZ = playerZ,
                playerTeam = playerTeam,
                playerLifeState = playerLifeState,
                bots = bots,
                botCount = botCount,
                dt = safeDt,
                mapId = mapId
            )
            if (handledRevive) {
                wantPlating = false
                hardCrouchTimer = 0f
                hardSlideTimer = 0f
                return
            }
        }
        wantRevive = false
        bot.wantRevive = false
        reviveTargetId = -1

        // Separación ligera entre aliados en modos por equipos (FFA intacto)
        computeAllySeparation(
            bot = bot,
            playerX = playerX,
            playerZ = playerZ,
            playerTeam = playerTeam,
            playerLifeState = playerLifeState,
            bots = bots,
            botCount = botCount,
            allowsTeams = allowsTeams && gameMode.allowsTeams
        )

        val eyeX = bot.x
        val eyeY = bot.y + PlayerState.EYE_HEIGHT
        val eyeZ = bot.z
        val maxEngagementRange = CombatSystem.effectiveHitRange(activeWeaponEffectiveRange, maxRenderHitDist)
        val maxEngageRangeSq = maxEngagementRange * maxEngagementRange

        val scanInterval = profile.scanIntervalSec
        scanTimer -= safeDt
        val doFullScan = scanTimer <= 0f
        if (doFullScan) {
            scanTimer = scanInterval
            visibleEnemyCount = 0
        }

        // Regla única de combate (FFA: id != self.id; TDM: team != self.team) sin sesgo hacia el jugador
        var targetId = -1
        var targetX = playerX
        var targetY = playerY
        var targetZ = playerZ
        var targetPosture = playerPosture
        var targetHp = PlayerState.MAX_HP
        var bestScoreSq = Float.MAX_VALUE
        var bestTargetHasLos = false

        val selfTeam = bot.team
        val playerIsEnemy = playerAlive &&
            playerLifeState != PlayerLifeState.ELIMINATED.code &&
            GameMode.canAttackTarget(gameMode, bot.id, selfTeam, 0, playerTeam)
        if (playerIsEnemy) {
            val dx = playerX - eyeX
            val dy = (playerY + aimHeightForPosture(playerPosture)) - eyeY
            val dz = playerZ - eyeZ
            val dSq = dx * dx + dy * dy + dz * dz
            var candHasLos = false
            if (doFullScan && dSq <= maxEngageRangeSq && dSq > 0.0025f) {
                val d = sqrt(dSq)
                val invD = 1f / d
                val losHitDist = ArenaCollider.raycastWorld(
                    eyeX, eyeY, eyeZ,
                    dx * invD, dy * invD, dz * invD,
                    d,
                    mapId
                )
                candHasLos = losHitDist >= (d - LOS_OCCLUSION_MARGIN)
                if (candHasLos && playerLifeState == PlayerLifeState.ALIVE.code) {
                    visibleEnemyCount++
                }
            }
            var scoreSq = if (playerLifeState == PlayerLifeState.KNOCKED.code) dSq * 4.0f else dSq
            if (doFullScan) {
                if (candHasLos) scoreSq *= 0.12f
                if (currentTargetId == 0 && candHasLos) scoreSq *= 0.78f
            } else if (currentTargetId == 0 && hasLosToPlayer) {
                scoreSq *= 0.45f
            }
            bestScoreSq = scoreSq
            bestTargetHasLos = candHasLos
            targetId = 0
            targetX = playerX
            targetY = playerY
            targetZ = playerZ
            targetPosture = playerPosture
            targetHp = playerHp
        }

        if (bots != null && botCount > 0) {
            val safeCount = botCount.coerceIn(0, bots.size)
            for (i in 0 until safeCount) {
                val other = bots[i]
                if (!other.active || other.hp <= 0 || other.lifeState == PlayerLifeState.ELIMINATED.code) {
                    continue
                }
                if (!GameMode.canAttackTarget(gameMode, bot.id, selfTeam, other.id, other.team)) {
                    continue
                }

                val dx = other.x - eyeX
                val dy = (other.y + aimHeightForPosture(other.posture)) - eyeY
                val dz = other.z - eyeZ
                val dSq = dx * dx + dy * dy + dz * dz
                var candHasLos = false
                if (doFullScan && dSq <= maxEngageRangeSq && dSq > 0.0025f) {
                    val d = sqrt(dSq)
                    val invD = 1f / d
                    val losHitDist = ArenaCollider.raycastWorld(
                        eyeX, eyeY, eyeZ,
                        dx * invD, dy * invD, dz * invD,
                        d,
                        mapId
                    )
                    candHasLos = losHitDist >= (d - LOS_OCCLUSION_MARGIN)
                    if (candHasLos && other.lifeState == PlayerLifeState.ALIVE.code) {
                        visibleEnemyCount++
                    }
                }
                var scoreSq = if (other.lifeState == PlayerLifeState.KNOCKED.code) dSq * 4.0f else dSq
                if (doFullScan) {
                    if (candHasLos) scoreSq *= 0.12f
                    if (currentTargetId == other.id && candHasLos) scoreSq *= 0.78f
                } else if (currentTargetId == other.id && hasLosToPlayer) {
                    scoreSq *= 0.45f
                }
                if (scoreSq < bestScoreSq) {
                    bestScoreSq = scoreSq
                    bestTargetHasLos = candHasLos
                    targetId = other.id
                    targetX = other.x
                    targetY = other.y
                    targetZ = other.z
                    targetPosture = other.posture
                    targetHp = other.hp
                }
            }
        }

        val targetAlive = targetId >= 0
        currentTargetHp = targetHp
        val switchedTarget = targetId != currentTargetId
        if (switchedTarget) {
            currentTargetId = targetId
            hasLastKnownPos = false
            burstShotsRemaining = 0
        }

        val targetAimY = targetY + aimHeightForPosture(targetPosture)
        val targetHeadY = targetY + headAimHeightForPosture(targetPosture)

        val toPlayerX = targetX - eyeX
        val toPlayerY = targetAimY - eyeY
        val toHeadY = targetHeadY - eyeY
        val toPlayerZ = targetZ - eyeZ
        val distSq = toPlayerX * toPlayerX + toPlayerY * toPlayerY + toPlayerZ * toPlayerZ
        distToPlayer = if (targetAlive) sqrt(distSq) else Float.MAX_VALUE

        if (!targetAlive || distToPlayer > maxEngagementRange) {
            hasLosToPlayer = false
        } else if (doFullScan) {
            if (bestTargetHasLos && (!hasLosToPlayer || switchedTarget)) {
                reactionTimer = profile.reactionTimeSec
                burstShotsRemaining = 0
            }
            hasLosToPlayer = bestTargetHasLos
            if (bestTargetHasLos) {
                hasLastKnownPos = true
                lastKnownX = targetX
                lastKnownY = targetY
                lastKnownZ = targetZ
                chaseTimer = 0f
            }
        } else if (switchedTarget) {
            hasLosToPlayer = false
            scanTimer = 0f
        }

        val canPlateNow = availablePlates > 0 && bot.armor < PlayerState.MAX_ARMOR
        val shouldRetreatForSurvival = shouldEnterCoverForSurvival(bot, shieldJustBroke, canPlateNow)

        // Transiciones de estado FSM (incluye STATE_TAKE_COVER y STATE_PLATE)
        if (state == STATE_PLATE) {
            if (!WeaponCatalog.canReloadWhilePlating(bot.weaponIndex)) {
                isReloading = false
                reloadRemainingSec = 0f
            }
            if (!canPlateNow || plateHoldTimer >= PLATE_MAX_HOLD_SEC) {
                wantPlating = false
                plateCooldownSec = plateCooldownForPersonality()
                state = when {
                    isReloading && !activeWeaponIsMelee -> STATE_RELOAD
                    hasLosToPlayer && targetAlive -> STATE_ENGAGE
                    hasLastKnownPos && targetAlive -> STATE_CHASE
                    else -> STATE_PATROL
                }
                if (state != STATE_ENGAGE && state != STATE_RELOAD) {
                    tryRestorePrimaryWeapon(bot)
                }
            } else if (hasLosToPlayer && targetAlive && distToPlayer < PLATE_CANCEL_CLOSE_DIST && bot.hp <= 55) {
                // Emergencia cuerpo a cuerpo: interrumpe placa si el rival le cae encima con muy poca vida
                wantPlating = false
                plateCooldownSec = 1.6f
                state = if (isReloading && !activeWeaponIsMelee) STATE_RELOAD else STATE_ENGAGE
            }
        } else if (state == STATE_TAKE_COVER) {
            wantPlating = false
            if (canPlateNow && plateCooldownSec <= 0f && (!hasLosToPlayer || !targetAlive) && coverMoveTimer > 0.25f) {
                enterPlateState(bot)
            } else if (!hasCoverTarget) {
                if (canPlateNow && plateCooldownSec <= 0f) {
                    enterPlateState(bot)
                } else {
                    state = if (hasLosToPlayer && targetAlive) STATE_ENGAGE else STATE_PATROL
                }
            }
        } else if (state == STATE_RELOAD) {
            wantPlating = false
            isReloading = true
            reloadRemainingSec -= safeDt
            if (reloadRemainingSec <= 0f) {
                reloadRemainingSec = 0f
                isReloading = false
                ammoInMag = weaponMagSize
                saveActiveWeaponAmmo()
                burstShotsRemaining = 0
                burstPauseTimer = 0.15f
                state = when {
                    shouldRetreatForSurvival && targetAlive && retreatCooldownSec <= 0f -> {
                        enterTakeCoverState(bot, targetX, targetY, targetZ, targetPosture, mapId)
                        STATE_TAKE_COVER
                    }
                    hasLosToPlayer && targetAlive -> STATE_ENGAGE
                    hasLastKnownPos && targetAlive -> STATE_CHASE
                    else -> STATE_PATROL
                }
            } else if (profile.forcedWeaponIndex < 0 && hasLosToPlayer && targetAlive &&
                distToPlayer <= CLOSE_FINISH_DIST && currentTargetHp <= LOW_HP_FINISH_THRESHOLD &&
                !usingTacticalFallback
            ) {
                // Cancelar recarga si el enemigo herido está encima y rematar con pistola/melee
                if (tryTacticalWeaponSwitch(bot, distToPlayer, currentTargetHp)) {
                    isReloading = false
                    reloadRemainingSec = 0f
                    state = STATE_ENGAGE
                }
            }
        } else if (shouldRetreatForSurvival && targetAlive && retreatCooldownSec <= 0f && coverSearchCooldown <= 0f &&
            (state == STATE_ENGAGE || state == STATE_CHASE)
        ) {
            wantPlating = false
            enterTakeCoverState(bot, targetX, targetY, targetZ, targetPosture, mapId)
        } else if (!activeWeaponIsMelee && weaponMagSize > 0 && ammoInMag <= 0) {
            wantPlating = false
            if (!tryTacticalWeaponSwitch(bot, distToPlayer, currentTargetHp)) {
                enterReloadState(profile)
            }
        } else if (hasLosToPlayer && targetAlive) {
            wantPlating = false
            if (state != STATE_ENGAGE) {
                state = STATE_ENGAGE
                strafeTimer = profile.strafeSwitchSec
                if (reactionTimer <= 0f) {
                    reactionTimer = profile.reactionTimeSec
                }
            }
            if (usingTacticalFallback && distToPlayer > TACTICAL_RESTORE_PRIMARY_DIST && primaryAmmoInMag > 0) {
                tryRestorePrimaryWeapon(bot)
            }
        } else if (state == STATE_ENGAGE) {
            wantPlating = false
            if (canPlateNow && plateCooldownSec <= 0f && needsPlateWhenSafe(bot)) {
                enterTakeCoverState(bot, targetX, targetY, targetZ, targetPosture, mapId)
            } else if (targetAlive && hasLastKnownPos) {
                state = STATE_CHASE
                chaseTimer = 0f
                chaseDurationSec = nextRange(CHASE_MIN_SEC, CHASE_MAX_SEC)
            } else {
                state = STATE_PATROL
                hasLastKnownPos = false
                tryRestorePrimaryWeapon(bot)
            }
        } else if (state == STATE_CHASE) {
            wantPlating = false
            if (canPlateNow && plateCooldownSec <= 0f && needsPlateWhenSafe(bot) && !hasLosToPlayer) {
                enterPlateState(bot)
            } else if (!targetAlive || !hasLastKnownPos) {
                state = STATE_PATROL
                hasLastKnownPos = false
                tryRestorePrimaryWeapon(bot)
            } else {
                chaseTimer += safeDt
                val cdx = lastKnownX - bot.x
                val cdz = lastKnownZ - bot.z
                if (chaseTimer >= chaseDurationSec || (cdx * cdx + cdz * cdz) < CHASE_ARRIVE_DIST_SQ) {
                    state = STATE_PATROL
                    hasLastKnownPos = false
                    tryRestorePrimaryWeapon(bot)
                }
            }
        } else {
            // STATE_PATROL: si está seguro y con placas disponibles/escudo bajo, plaquear antes de buscar combate
            if (canPlateNow && plateCooldownSec <= 0f && needsPlateWhenSafe(bot)) {
                enterPlateState(bot)
            } else {
                wantPlating = false
                tryRestorePrimaryWeapon(bot)
            }
        }

        // Restablecer postura si ya no está en combate/cobertura/placa/revive
        if (state != STATE_ENGAGE && state != STATE_TAKE_COVER && state != STATE_PLATE && state != STATE_REVIVE) {
            hardCrouchTimer = 0f
            hardSlideTimer = 0f
            bot.posture = PlayerState.POSTURE_STAND
            bot.slideProgress = 0f
        }

        // Ejecución del estado actual
        when (state) {
            STATE_ENGAGE -> {
                if (targetAlive) {
                    stepEngage(bot, toPlayerX, toPlayerY, toHeadY, toPlayerZ, safeDt, mapId, profile)
                } else {
                    stepPatrolMove(bot, safeDt, mapId, playerX, playerZ, playerTeam, playerLifeState, allowsTeams && gameMode.allowsTeams)
                }
            }
            STATE_CHASE -> {
                stepChase(bot, safeDt, mapId, profile)
            }
            STATE_RELOAD -> {
                stepReload(bot, toPlayerX, toPlayerZ, targetAlive, safeDt, mapId, profile)
            }
            STATE_TAKE_COVER -> {
                stepTakeCover(bot, toPlayerX, toPlayerY, toPlayerZ, targetAlive, safeDt, mapId, profile)
            }
            STATE_PLATE -> {
                stepPlate(bot, toPlayerX, toPlayerY, toHeadY, toPlayerZ, targetAlive, safeDt, mapId, profile)
            }
            else -> {
                stepPatrolMove(bot, safeDt, mapId, playerX, playerZ, playerTeam, playerLifeState, allowsTeams && gameMode.allowsTeams)
            }
        }

        bot.fired = muzzleHoldTimer > 0f
        if (bot.fired) {
            SpawnManager.cancelShield(bot)
        } else {
            SpawnManager.refreshShield(bot, nowMs)
        }
    }

    private fun enterReloadState(profile: BotDifficultyProfile) {
        state = STATE_RELOAD
        wantPlating = false
        isReloading = true
        val scale = if (reloadTimeScale > 0.1f) reloadTimeScale.coerceAtMost(3.0f) else 1.0f
        val scaledReload = if (weaponReloadSec > 0f) weaponReloadSec * scale else 0f
        activeReloadDurationSec = scaledReload
        reloadRemainingSec = scaledReload
        isBotAds = false
        burstShotsRemaining = 0
        muzzleHoldTimer = 0f
        strafeTimer = profile.strafeSwitchSec
    }

    private fun enterTakeCoverState(
        bot: PlayerState,
        threatX: Float,
        threatY: Float,
        threatZ: Float,
        threatPosture: Int,
        mapId: MapId
    ) {
        state = STATE_TAKE_COVER
        wantPlating = false
        isReloading = false
        isBotAds = false
        hardCrouchTimer = 0f
        hardSlideTimer = 0f
        coverMoveTimer = 0f
        coverHoldTimer = 0f
        coverSearchCooldown = 0.75f
        hasCoverTarget = findNearestCoverSpot(bot, threatX, threatY, threatZ, threatPosture, mapId)
        if (!hasCoverTarget) {
            // Retroceso táctico si no hay bloque AABB cercano que corte LOS
            val awayX = bot.x - threatX
            val awayZ = bot.z - threatZ
            val dist = sqrt((awayX * awayX + awayZ * awayZ).coerceAtLeast(0.01f))
            val spec = ArenaMapData.specFor(mapId)
            val limX = (spec.halfX - 1.2f).coerceAtLeast(1f)
            val limZ = (spec.halfZ - 1.2f).coerceAtLeast(1f)
            coverTargetX = (bot.x + (awayX / dist) * 6.5f).coerceIn(-limX, limX)
            coverTargetZ = (bot.z + (awayZ / dist) * 6.5f).coerceIn(-limZ, limZ)
            hasCoverTarget = true
        }
    }

    private fun enterPlateState(bot: PlayerState) {
        state = STATE_PLATE
        wantPlating = bot.armor < PlayerState.MAX_ARMOR && availablePlates > 0
        plateHoldTimer = 0f
        isBotAds = false
        hardCrouchTimer = 0f
        hardSlideTimer = 0f
        bot.posture = PlayerState.POSTURE_CROUCH
        bot.slideProgress = 0f
        // Respetar regla de recarga al plaquear: solo pistolas pueden recargar mientras plaquean
        if (isReloading && !WeaponCatalog.canReloadWhilePlating(bot.weaponIndex)) {
            isReloading = false
            reloadRemainingSec = 0f
        }
    }

    private fun shouldEnterCoverForSurvival(
        bot: PlayerState,
        shieldJustBroke: Boolean,
        canPlateNow: Boolean
    ): Boolean {
        val hpRetreat = retreatHpThreshold()
        val burstThreshold = burstRetreatThreshold()
        val outnumberedThreshold = if (personality == PERSONALITY_BRAVE) 3 else 2
        if (bot.hp <= hpRetreat) return true
        if (damageBurstAccum >= burstThreshold) return true
        if (shieldJustBroke && canPlateNow && personality != PERSONALITY_BRAVE) return true
        if (visibleEnemyCount >= outnumberedThreshold && bot.armor < (PlayerState.MAX_ARMOR / 2)) return true
        return false
    }

    private fun needsPlateWhenSafe(bot: PlayerState): Boolean {
        if (availablePlates <= 0 || bot.armor >= PlayerState.MAX_ARMOR) return false
        return when (personality) {
            PERSONALITY_BRAVE -> bot.armor <= 0 && bot.hp < 165
            PERSONALITY_TIMID -> bot.armor < 160
            else -> bot.armor < 75
        }
    }

    private fun retreatHpThreshold(): Int = when (personality) {
        PERSONALITY_BRAVE -> 50
        PERSONALITY_TIMID -> 125
        else -> 80
    }

    private fun burstRetreatThreshold(): Float = when (personality) {
        PERSONALITY_BRAVE -> 95f
        PERSONALITY_TIMID -> 38f
        else -> 62f
    }

    private fun preferredDistScale(): Float = when (personality) {
        PERSONALITY_BRAVE -> 0.82f
        PERSONALITY_TIMID -> 1.26f
        else -> 1.0f
    }

    private fun coverHoldDuration(): Float = when (personality) {
        PERSONALITY_BRAVE -> 0.45f
        PERSONALITY_TIMID -> 1.35f
        else -> 0.85f
    }

    private fun plateCooldownForPersonality(): Float = when (personality) {
        PERSONALITY_BRAVE -> 5.0f
        PERSONALITY_TIMID -> 2.0f
        else -> 3.4f
    }

    private fun saveActiveWeaponAmmo() {
        when (activeSlotIndex) {
            SLOT_PRIMARY -> if (!activeWeaponIsMelee) primaryAmmoInMag = ammoInMag
            SLOT_SECONDARY -> if (!activeWeaponIsMelee) secondaryAmmoInMag = ammoInMag
            SLOT_MELEE_OR_PISTOL -> if (!activeWeaponIsMelee) sidearmAmmoInMag = ammoInMag
        }
    }

    private fun switchBotWeapon(bot: PlayerState, nextSlotIndex: Int, nextWeaponIndex: Int, savedAmmo: Int) {
        saveActiveWeaponAmmo()
        activeSlotIndex = nextSlotIndex
        bot.weaponIndex = nextWeaponIndex
        cachedWeaponIndex = -1
        refreshWeaponCache(nextWeaponIndex)
        if (!activeWeaponIsMelee && weaponMagSize > 0) {
            ammoInMag = savedAmmo.coerceIn(0, weaponMagSize)
        } else {
            ammoInMag = 0
        }
        isReloading = false
        reloadRemainingSec = 0f
        burstShotsRemaining = 0
        burstPauseTimer = 0f
        reactionTimer = 0.08f
    }

    private fun tryTacticalWeaponSwitch(bot: PlayerState, distToTarget: Float, targetHp: Int): Boolean {
        if (difficulty.profile.forcedWeaponIndex >= 0 || !loadoutAssigned) return false
        if (!hasLosToPlayer || distToTarget > CLOSE_FINISH_DIST || targetHp > LOW_HP_FINISH_THRESHOLD) {
            return false
        }
        val slot2IsMelee = isWeaponMelee(loadoutMeleeOrPistolIndex)
        if (distToTarget <= MELEE_FINISH_DIST && slot2IsMelee && activeSlotIndex != SLOT_MELEE_OR_PISTOL) {
            switchBotWeapon(bot, SLOT_MELEE_OR_PISTOL, loadoutMeleeOrPistolIndex, 0)
            usingTacticalFallback = true
            return true
        }
        if (activeSlotIndex == SLOT_PRIMARY &&
            loadoutSecondaryIndex != loadoutPrimaryIndex &&
            secondaryAmmoInMag > 0
        ) {
            switchBotWeapon(bot, SLOT_SECONDARY, loadoutSecondaryIndex, secondaryAmmoInMag)
            usingTacticalFallback = true
            return true
        }
        if (!slot2IsMelee && activeSlotIndex != SLOT_MELEE_OR_PISTOL && sidearmAmmoInMag > 0) {
            switchBotWeapon(bot, SLOT_MELEE_OR_PISTOL, loadoutMeleeOrPistolIndex, sidearmAmmoInMag)
            usingTacticalFallback = true
            return true
        }
        if (distToTarget <= MELEE_FALLBACK_DIST && slot2IsMelee && activeSlotIndex != SLOT_MELEE_OR_PISTOL) {
            switchBotWeapon(bot, SLOT_MELEE_OR_PISTOL, loadoutMeleeOrPistolIndex, 0)
            usingTacticalFallback = true
            return true
        }
        return false
    }

    private fun tryRestorePrimaryWeapon(bot: PlayerState) {
        if (!usingTacticalFallback || difficulty.profile.forcedWeaponIndex >= 0) return
        if (loadoutPrimaryIndex < 0 || (activeSlotIndex == SLOT_PRIMARY && bot.weaponIndex == loadoutPrimaryIndex)) {
            usingTacticalFallback = false
            return
        }
        switchBotWeapon(bot, SLOT_PRIMARY, loadoutPrimaryIndex, primaryAmmoInMag)
        usingTacticalFallback = false
    }

    private fun stepEngage(
        bot: PlayerState,
        toPlayerX: Float,
        toPlayerY: Float,
        toHeadY: Float,
        toPlayerZ: Float,
        dt: Float,
        mapId: MapId,
        profile: BotDifficultyProfile
    ) {
        val horizDistSq = toPlayerX * toPlayerX + toPlayerZ * toPlayerZ
        val horizDist = if (horizDistSq > 1e-6f) sqrt(horizDistSq) else 0.001f
        val targetYaw = atan2(toPlayerX.toDouble(), (-toPlayerZ).toDouble()).toFloat()
        val targetPitch = atan2(toPlayerY.toDouble(), horizDist.toDouble()).toFloat()
            .coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)
        val targetHeadPitch = atan2(toHeadY.toDouble(), horizDist.toDouble()).toFloat()
            .coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)

        bot.yaw = moveTowardAngle(bot.yaw, targetYaw, profile.turnSpeedYaw * dt)
        bot.pitch = moveToward(bot.pitch, targetPitch, profile.turnSpeedPitch * dt)

        // Strafe alternado según strafeSwitchSec del perfil activo
        strafeTimer -= dt
        if (strafeTimer <= 0f) {
            strafeDir = -strafeDir
            strafeTimer = profile.strafeSwitchSec
        }

        // Mantener distancia preferida del arma modulada por personalidad
        val fwdX = toPlayerX / horizDist
        val fwdZ = toPlayerZ / horizDist
        val rightX = -fwdZ
        val rightZ = fwdX

        val distScale = if (activeWeaponIsMelee) 1.0f else preferredDistScale()
        val effMinDist = preferredMinDist * distScale
        val effMaxDist = preferredMaxDist * distScale

        var radialMove = 0f
        if (horizDist > effMaxDist) {
            radialMove = 0.85f
        } else if (horizDist < effMinDist) {
            radialMove = -0.78f
        }

        // Movimiento orgánico moderado en HARD (jump-shot / crouch-spam / deslizamiento puntual)
        if (difficulty == BotDifficulty.HARD && hasLosToPlayer && !activeWeaponIsMelee) {
            stepHardCombatMovement(bot, rightX, rightZ, dt)
        } else {
            hardCrouchTimer = 0f
            hardSlideTimer = 0f
            bot.posture = PlayerState.POSTURE_STAND
            bot.slideProgress = 0f
        }

        // Evitar forzar ADS a rango muy corto
        val tooCloseForAds = activeWeaponIsMelee || horizDist < CLOSE_HIPFIRE_DIST
        isBotAds = !tooCloseForAds && reactionTimer <= 0f && hasLosToPlayer && !isReloading && !wantPlating

        var moveX: Float
        var moveZ: Float
        val moveSpeed: Float
        if (hardSlideTimer > 0f) {
            moveX = hardSlideDirX
            moveZ = hardSlideDirZ
            moveSpeed = MovementController.SPRINT_SPEED * weaponSprintSpeedMult * 1.38f
        } else {
            moveX = fwdX * radialMove + rightX * (strafeDir * 0.90f) + sepDirX * (sepWeight * 0.65f)
            moveZ = fwdZ * radialMove + rightZ * (strafeDir * 0.90f) + sepDirZ * (sepWeight * 0.65f)
            val baseWeaponSpeed = when {
                bot.posture == PlayerState.POSTURE_CROUCH -> MovementController.CROUCH_SPEED * weaponMoveSpeedMult
                isBotAds -> MovementController.ADS_MOVE_SPEED * weaponAdsSpeedMult
                else -> MovementController.WALK_SPEED * weaponMoveSpeedMult
            }
            moveSpeed = baseWeaponSpeed * profile.strafeSpeedMult
        }

        val moveLenSq = moveX * moveX + moveZ * moveZ
        if (moveLenSq > 1.0e-4f) {
            val invLen = 1f / sqrt(moveLenSq)
            moveX *= invLen
            moveZ *= invLen
            val blocked = moveBotWithCollision(bot, moveX * moveSpeed * dt, moveZ * moveSpeed * dt, mapId)
            if (blocked) {
                strafeDir = -strafeDir
                strafeTimer = profile.strafeSwitchSec
                hardSlideTimer = 0f
            }
        }

        // Reacción antes del primer disparo
        if (reactionTimer > 0f) {
            reactionTimer -= dt
            return
        }

        val yawErr = abs(normalizeAngleRad(targetYaw - bot.yaw))
        val pitchErr = abs(targetPitch - bot.pitch)
        val maxAimErr = 0.24f + profile.aimErrorDeg * DEG_TO_RAD
        if (yawErr > maxAimErr || pitchErr > maxAimErr) return

        if (!fireEnabled) return

        // Disparo en ráfagas controladas respetando cadencia (escalada por fireRateScale) y cargador real
        if (!isReloading && fireCooldown <= 0f && burstPauseTimer <= 0f) {
            if (burstShotsRemaining <= 0) {
                burstShotsRemaining = when {
                    !isBurstWeapon -> if (difficulty == BotDifficulty.EASY) 1 else nextIntRange(1, 2)
                    difficulty == BotDifficulty.HARD -> nextIntRange(4, 6)
                    difficulty == BotDifficulty.MEDIUM -> nextIntRange(3, 5)
                    else -> nextIntRange(2, 3)
                }
            }
            if (!activeWeaponIsMelee && weaponMagSize > 0 && ammoInMag <= 0) {
                if (!tryTacticalWeaponSwitch(bot, horizDist, currentTargetHp)) {
                    enterReloadState(profile)
                }
                return
            }
            fireShot(bot, profile, targetHeadPitch)
            burstShotsRemaining--
            val safeRateScale = if (profile.fireRateScale > 0.05f) profile.fireRateScale else 1.0f
            fireCooldown = if (weaponCooldownSec > 0f) (weaponCooldownSec / safeRateScale) else 0f
            if (!activeWeaponIsMelee && weaponMagSize > 0) {
                ammoInMag--
                saveActiveWeaponAmmo()
                if (ammoInMag <= 0) {
                    if (!tryTacticalWeaponSwitch(bot, horizDist, currentTargetHp)) {
                        enterReloadState(profile)
                    }
                    return
                }
            }
            if (burstShotsRemaining <= 0) {
                burstPauseTimer = nextRange(profile.burstPauseMinSec, profile.burstPauseMaxSec)
            }
        }
    }

    private fun stepHardCombatMovement(bot: PlayerState, rightX: Float, rightZ: Float, dt: Float) {
        if (hardSlideTimer > 0f) {
            hardSlideTimer -= dt
            val prog = (1f - hardSlideTimer / HARD_SLIDE_DURATION_SEC).coerceIn(0f, 1f)
            bot.posture = PlayerState.POSTURE_SLIDE
            bot.slideProgress = prog
            if (hardSlideTimer <= 0f) {
                hardSlideTimer = 0f
                bot.posture = PlayerState.POSTURE_STAND
                bot.slideProgress = 0f
            }
            return
        }
        if (hardCrouchTimer > 0f) {
            hardCrouchTimer -= dt
            bot.posture = PlayerState.POSTURE_CROUCH
            bot.slideProgress = 0f
            if (hardCrouchTimer <= 0f) {
                hardCrouchTimer = 0f
                bot.posture = PlayerState.POSTURE_STAND
            }
            return
        }

        bot.posture = PlayerState.POSTURE_STAND
        bot.slideProgress = 0f

        if (botGrounded && hardSlideCooldown <= 0f && nextUnitFloat() < 0.14f) {
            hardSlideDirX = rightX * strafeDir
            hardSlideDirZ = rightZ * strafeDir
            hardSlideTimer = HARD_SLIDE_DURATION_SEC
            hardSlideCooldown = nextRange(HARD_SLIDE_CD_MIN, HARD_SLIDE_CD_MAX)
            bot.posture = PlayerState.POSTURE_SLIDE
            bot.slideProgress = 0f
            return
        }
        if (botGrounded && hardJumpCooldown <= 0f && nextUnitFloat() < 0.18f) {
            botVelY = BOT_JUMP_VELOCITY
            botGrounded = false
            hardJumpCooldown = nextRange(HARD_JUMP_CD_MIN, HARD_JUMP_CD_MAX)
            return
        }
        if (botGrounded && hardCrouchCooldown <= 0f && nextUnitFloat() < 0.28f) {
            hardCrouchTimer = nextRange(HARD_CROUCH_HOLD_MIN, HARD_CROUCH_HOLD_MAX)
            hardCrouchCooldown = nextRange(HARD_CROUCH_CD_MIN, HARD_CROUCH_CD_MAX)
            bot.posture = PlayerState.POSTURE_CROUCH
        }
    }

    private fun stepBotVerticalPhysics(bot: PlayerState, dt: Float, mapId: MapId) {
        if (botGrounded && botVelY <= 0f) return
        botVelY -= BOT_GRAVITY * dt
        val nextY = bot.y + botVelY * dt
        val floorY = ArenaCollider.sampleSurfaceFloorY(bot.x, bot.y, bot.z, mapId)
        if (nextY <= floorY) {
            bot.y = floorY
            botVelY = 0f
            botGrounded = true
        } else {
            bot.y = nextY
            botGrounded = false
        }
    }

    private fun fireShot(bot: PlayerState, profile: BotDifficultyProfile, targetHeadPitch: Float) {
        val weaponSpreadDeg = when {
            activeWeaponIsMelee -> 0f
            weaponZeroSpreadInAds && isBotAds -> 0f
            else -> {
                var cone = (if (isBotAds) weaponSpreadAdsDeg else weaponSpreadHipDeg) + currentBloomDeg
                if (isBotMoving) {
                    cone *= weaponMoveSpreadMult
                }
                if (bot.posture == PlayerState.POSTURE_CROUCH) {
                    cone *= weaponCrouchSpreadMult
                }
                cone * profile.spreadSkillMult
            }
        }
        activeShotSpreadDeg = weaponSpreadDeg
        val aimAtHead = !activeWeaponIsMelee && nextUnitFloat() < profile.headshotChance
        val basePitch = if (aimAtHead) targetHeadPitch else bot.pitch
        val aimYaw: Float
        val aimPitch: Float
        if (activeWeaponPelletCount > 1 && !activeWeaponIsMelee) {
            val aimErrRad = profile.aimErrorDeg * DEG_TO_RAD
            val yawNoise = nextSignedFloat() * aimErrRad
            val pitchNoise = nextSignedFloat() * aimErrRad * 0.72f
            aimYaw = bot.yaw + yawNoise
            aimPitch = (basePitch + pitchNoise).coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)
        } else {
            val totalSpreadRad = (profile.aimErrorDeg + weaponSpreadDeg) * DEG_TO_RAD
            val yawNoise = nextSignedFloat() * totalSpreadRad
            val pitchNoise = nextSignedFloat() * totalSpreadRad * 0.72f
            aimYaw = bot.yaw + yawNoise
            aimPitch = (basePitch + pitchNoise).coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)
        }
        val sinY = sin(aimYaw.toDouble()).toFloat()
        val cosY = cos(aimYaw.toDouble()).toFloat()
        val cosP = cos(aimPitch.toDouble()).toFloat()
        val sinP = sin(aimPitch.toDouble()).toFloat()
        shotDirX = sinY * cosP
        shotDirY = sinP
        shotDirZ = -cosY * cosP
        firedThisTick = true
        muzzleHoldTimer = BOT_MUZZLE_HOLD_SEC
        if (!activeWeaponIsMelee && weaponBloomPerShotDeg > 0f && weaponMaxBloomDeg > 0f &&
            !(weaponZeroSpreadInAds && isBotAds)
        ) {
            val nextBloom = currentBloomDeg + weaponBloomPerShotDeg
            currentBloomDeg = if (nextBloom > weaponMaxBloomDeg) weaponMaxBloomDeg else nextBloom
        }
        SpawnManager.cancelShield(bot)
    }

    private fun stepTakeCover(
        bot: PlayerState,
        toPlayerX: Float,
        toPlayerY: Float,
        toPlayerZ: Float,
        targetAlive: Boolean,
        dt: Float,
        mapId: MapId,
        profile: BotDifficultyProfile
    ) {
        coverMoveTimer += dt
        val dx = coverTargetX - bot.x
        val dz = coverTargetZ - bot.z
        val distSq = dx * dx + dz * dz
        val arrived = distSq <= COVER_ARRIVE_DIST_SQ || coverMoveTimer >= COVER_MAX_RUN_SEC

        if (!arrived) {
            bot.posture = PlayerState.POSTURE_STAND
            bot.slideProgress = 0f
            val dist = sqrt(distSq.coerceAtLeast(0.0001f))
            var dirX = dx / dist + sepDirX * (sepWeight * 0.45f)
            var dirZ = dz / dist + sepDirZ * (sepWeight * 0.45f)
            if (wallSteerTimer > 0f) {
                val rx = -dirZ * wallSteerDir
                val rz = dirX * wallSteerDir
                dirX = dirX * 0.35f + rx * 0.90f
                dirZ = dirZ * 0.35f + rz * 0.90f
            }
            val nLen = sqrt(dirX * dirX + dirZ * dirZ)
            if (nLen > 1e-4f) {
                dirX /= nLen
                dirZ /= nLen
            }
            val targetYaw = atan2(dirX.toDouble(), (-dirZ).toDouble()).toFloat()
            bot.yaw = moveTowardAngle(bot.yaw, targetYaw, TURN_SPEED_YAW_CHASE * dt)
            bot.pitch = moveToward(bot.pitch, 0f, profile.turnSpeedPitch * dt)
            val moveSpeed = MovementController.SPRINT_SPEED * weaponSprintSpeedMult
            val blocked = moveBotWithCollision(bot, dirX * moveSpeed * dt, dirZ * moveSpeed * dt, mapId)
            if (blocked && wallSteerTimer <= 0f) {
                wallSteerDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
                wallSteerTimer = 0.50f
            }
            return
        }

        // Llegó a cobertura: agacharse y mirar hacia la amenaza para reaccionar / plaquear
        bot.posture = PlayerState.POSTURE_CROUCH
        bot.slideProgress = 0f
        if (targetAlive) {
            val hDist = sqrt((toPlayerX * toPlayerX + toPlayerZ * toPlayerZ).coerceAtLeast(0.001f))
            val targetYaw = atan2(toPlayerX.toDouble(), (-toPlayerZ).toDouble()).toFloat()
            val targetPitch = atan2(toPlayerY.toDouble(), hDist.toDouble()).toFloat()
                .coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)
            bot.yaw = moveTowardAngle(bot.yaw, targetYaw, profile.turnSpeedYaw * 0.85f * dt)
            bot.pitch = moveToward(bot.pitch, targetPitch, profile.turnSpeedPitch * 0.8f * dt)
        }

        if (bot.armor < PlayerState.MAX_ARMOR && availablePlates > 0 && plateCooldownSec <= 0f) {
            enterPlateState(bot)
            return
        }

        coverHoldTimer += dt
        if (coverHoldTimer >= coverHoldDuration()) {
            retreatCooldownSec = plateCooldownForPersonality()
            hasCoverTarget = false
            state = if (hasLosToPlayer && targetAlive) STATE_ENGAGE else STATE_PATROL
        }
    }

    private fun stepPlate(
        bot: PlayerState,
        toPlayerX: Float,
        toPlayerY: Float,
        toHeadY: Float,
        toPlayerZ: Float,
        targetAlive: Boolean,
        dt: Float,
        mapId: MapId,
        profile: BotDifficultyProfile
    ) {
        plateHoldTimer += dt
        wantPlating = bot.armor < PlayerState.MAX_ARMOR && availablePlates > 0
        isBotAds = false
        bot.posture = PlayerState.POSTURE_CROUCH
        bot.slideProgress = 0f

        // Pequeña separación entre aliados si se amontonan detrás de la misma cobertura
        if (sepWeight > 0.05f) {
            val sepSpeed = MovementController.CROUCH_SPEED * 0.65f
            moveBotWithCollision(bot, sepDirX * sepSpeed * dt, sepDirZ * sepSpeed * dt, mapId)
        }

        // Regla estricta de recarga mientras plaquea: SOLO pistolas
        val canReloadNow = WeaponCatalog.canReloadWhilePlating(bot.weaponIndex)
        if (isReloading) {
            if (!canReloadNow) {
                isReloading = false
                reloadRemainingSec = 0f
            } else {
                reloadRemainingSec -= dt
                if (reloadRemainingSec <= 0f) {
                    reloadRemainingSec = 0f
                    isReloading = false
                    ammoInMag = weaponMagSize
                    saveActiveWeaponAmmo()
                }
            }
        } else if (!activeWeaponIsMelee && weaponMagSize > 0 && ammoInMag <= 0 && canReloadNow) {
            isReloading = true
            val scale = if (reloadTimeScale > 0.1f) reloadTimeScale.coerceAtMost(3.0f) else 1.0f
            val scaledReload = if (weaponReloadSec > 0f) weaponReloadSec * scale else 0f
            activeReloadDurationSec = scaledReload
            reloadRemainingSec = scaledReload
        }

        // Regla estricta de disparo mientras plaquea: SOLO SMG, Carabinas, Pistolas y Melee
        if (!targetAlive || !hasLosToPlayer) return
        val horizDist = sqrt((toPlayerX * toPlayerX + toPlayerZ * toPlayerZ).coerceAtLeast(0.001f))
        val targetYaw = atan2(toPlayerX.toDouble(), (-toPlayerZ).toDouble()).toFloat()
        val targetPitch = atan2(toPlayerY.toDouble(), horizDist.toDouble()).toFloat()
            .coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)
        val targetHeadPitch = atan2(toHeadY.toDouble(), horizDist.toDouble()).toFloat()
            .coerceIn(-MAX_BOT_PITCH_RAD, MAX_BOT_PITCH_RAD)

        bot.yaw = moveTowardAngle(bot.yaw, targetYaw, profile.turnSpeedYaw * 0.85f * dt)
        bot.pitch = moveToward(bot.pitch, targetPitch, profile.turnSpeedPitch * 0.85f * dt)

        if (!fireEnabled || !WeaponCatalog.canFireWhilePlating(bot.weaponIndex)) return
        if (isReloading || fireCooldown > 0f || burstPauseTimer > 0f) return
        val yawErr = abs(normalizeAngleRad(targetYaw - bot.yaw))
        val pitchErr = abs(targetPitch - bot.pitch)
        val maxAimErr = 0.28f + profile.aimErrorDeg * DEG_TO_RAD
        if (yawErr > maxAimErr || pitchErr > maxAimErr) return

        if (!activeWeaponIsMelee && weaponMagSize > 0 && ammoInMag <= 0) return
        fireShot(bot, profile, targetHeadPitch)
        val safeRateScale = if (profile.fireRateScale > 0.05f) profile.fireRateScale else 1.0f
        fireCooldown = if (weaponCooldownSec > 0f) (weaponCooldownSec / safeRateScale) else 0f
        if (!activeWeaponIsMelee && weaponMagSize > 0) {
            ammoInMag--
            saveActiveWeaponAmmo()
        }
    }

    private fun findNearestCoverSpot(
        bot: PlayerState,
        threatX: Float,
        threatY: Float,
        threatZ: Float,
        threatPosture: Int,
        mapId: MapId
    ): Boolean {
        val spec = ArenaMapData.specFor(mapId)
        val aabbMinX = spec.aabbMinX
        val aabbMaxX = spec.aabbMaxX
        val aabbMinY = spec.aabbMinY
        val aabbMaxY = spec.aabbMaxY
        val aabbMinZ = spec.aabbMinZ
        val aabbMaxZ = spec.aabbMaxZ
        val count = spec.obstacleCount
        val limX = (spec.halfX - 1.1f).coerceAtLeast(1.0f)
        val limZ = (spec.halfZ - 1.1f).coerceAtLeast(1.0f)
        val threatEyeY = threatY + aimHeightForPosture(threatPosture)
        val pad = ArenaCollider.PLAYER_RADIUS + 0.58f

        var bestScore = Float.MAX_VALUE
        var found = false
        var bestX = 0f
        var bestZ = 0f

        for (i in 0 until count) {
            if (aabbMaxY[i] < 1.15f || aabbMinY[i] > 1.05f) continue
            val cx = (aabbMinX[i] + aabbMaxX[i]) * 0.5f
            val cz = (aabbMinZ[i] + aabbMaxZ[i]) * 0.5f
            val bcx = cx - bot.x
            val bcz = cz - bot.z
            val distFromBotSq = bcx * bcx + bcz * bcz
            if (distFromBotSq > COVER_SEARCH_MAX_DIST_SQ) continue

            // Dirección desde la amenaza hacia el obstáculo para elegir la cara oculta
            val tdx = cx - threatX
            val tdz = cz - threatZ
            val tLen = sqrt((tdx * tdx + tdz * tdz).coerceAtLeast(0.01f))
            val dirX = tdx / tLen
            val dirZ = tdz / tLen
            val halfW = (aabbMaxX[i] - aabbMinX[i]) * 0.5f
            val halfD = (aabbMaxZ[i] - aabbMinZ[i]) * 0.5f

            val candX: Float
            val candZ: Float
            if (abs(dirX) * halfD > abs(dirZ) * halfW) {
                candX = (if (dirX >= 0f) aabbMaxX[i] + pad else aabbMinX[i] - pad).coerceIn(-limX, limX)
                candZ = cz.coerceIn(-limZ, limZ)
            } else {
                candX = cx.coerceIn(-limX, limX)
                candZ = (if (dirZ >= 0f) aabbMaxZ[i] + pad else aabbMinZ[i] - pad).coerceIn(-limZ, limZ)
            }

            val toCandX = candX - bot.x
            val toCandZ = candZ - bot.z
            val moveDistSq = toCandX * toCandX + toCandZ * toCandZ
            if (moveDistSq > COVER_SEARCH_MAX_DIST_SQ) continue

            // Comprobar que el punto realmente rompa línea de visión con la amenaza
            val checkY = bot.y + 1.05f
            val rdx = threatX - candX
            val rdy = threatEyeY - checkY
            val rdz = threatZ - candZ
            val rDistSq = rdx * rdx + rdy * rdy + rdz * rdz
            if (rDistSq < 1.5f) continue
            val rDist = sqrt(rDistSq)
            val invR = 1f / rDist
            val hitDist = ArenaCollider.raycastWorld(
                candX, checkY, candZ,
                rdx * invR, rdy * invR, rdz * invR,
                rDist,
                mapId
            )
            if (hitDist >= rDist - LOS_OCCLUSION_MARGIN) continue

            val score = moveDistSq - (rDist * 0.5f)
            if (score < bestScore) {
                bestScore = score
                bestX = candX
                bestZ = candZ
                found = true
            }
        }

        if (found) {
            coverTargetX = bestX
            coverTargetZ = bestZ
        }
        return found
    }

    private fun computeAllySeparation(
        bot: PlayerState,
        playerX: Float,
        playerZ: Float,
        playerTeam: Int,
        playerLifeState: Int,
        bots: Array<PlayerState>?,
        botCount: Int,
        allowsTeams: Boolean
    ) {
        sepDirX = 0f
        sepDirZ = 0f
        sepWeight = 0f
        if (!allowsTeams || bot.team == GameMode.TEAM_NONE) return
        val selfTeam = bot.team
        var accumX = 0f
        var accumZ = 0f
        val radSq = ALLY_SEPARATION_RADIUS * ALLY_SEPARATION_RADIUS

        // Mantener espacio respecto al jugador aliado para no bloquearle la línea de tiro
        if (playerTeam == selfTeam && playerLifeState == PlayerLifeState.ALIVE.code) {
            val pdx = bot.x - playerX
            val pdz = bot.z - playerZ
            val pdSq = pdx * pdx + pdz * pdz
            if (pdSq > 0.0004f && pdSq < PLAYER_AVOID_RADIUS_SQ) {
                val pd = sqrt(pdSq)
                val push = (1f - pd / PLAYER_AVOID_RADIUS) * 1.35f
                accumX += (pdx / pd) * push
                accumZ += (pdz / pd) * push
            }
        }

        if (bots != null && botCount > 0) {
            val safeCount = if (botCount < bots.size) botCount else bots.size
            for (i in 0 until safeCount) {
                val mate = bots[i]
                if (!mate.active || mate.id == bot.id || mate.team != selfTeam) continue
                if (mate.lifeState != PlayerLifeState.ALIVE.code || mate.hp <= 0) continue
                val dx = bot.x - mate.x
                val dz = bot.z - mate.z
                val dSq = dx * dx + dz * dz
                if (dSq > 0.0004f && dSq < radSq) {
                    val d = sqrt(dSq)
                    val push = 1f - d / ALLY_SEPARATION_RADIUS
                    accumX += (dx / d) * push
                    accumZ += (dz / d) * push
                }
            }
        }

        val lenSq = accumX * accumX + accumZ * accumZ
        if (lenSq > 0.0004f) {
            val len = sqrt(lenSq)
            sepDirX = accumX / len
            sepDirZ = accumZ / len
            sepWeight = if (len > 1f) 1f else len
        }
    }

    private fun stepChase(bot: PlayerState, dt: Float, mapId: MapId, profile: BotDifficultyProfile) {
        val dx = lastKnownX - bot.x
        val dz = lastKnownZ - bot.z
        val distSq = dx * dx + dz * dz
        if (distSq < 1e-4f) return
        val dist = sqrt(distSq)
        var dirX = dx / dist + sepDirX * (sepWeight * 0.45f)
        var dirZ = dz / dist + sepDirZ * (sepWeight * 0.45f)

        if (wallSteerTimer > 0f) {
            val rightX = -dirZ * wallSteerDir
            val rightZ = dirX * wallSteerDir
            val blendX = dirX * 0.35f + rightX * 0.94f
            val blendZ = dirZ * 0.35f + rightZ * 0.94f
            val bLen = sqrt(blendX * blendX + blendZ * blendZ)
            if (bLen > 1e-4f) {
                dirX = blendX / bLen
                dirZ = blendZ / bLen
            }
        } else {
            val nLen = sqrt(dirX * dirX + dirZ * dirZ)
            if (nLen > 1e-4f) {
                dirX /= nLen
                dirZ /= nLen
            }
        }

        val targetYaw = atan2(dirX.toDouble(), (-dirZ).toDouble()).toFloat()
        bot.yaw = moveTowardAngle(bot.yaw, targetYaw, TURN_SPEED_YAW_CHASE * dt)
        bot.pitch = moveToward(bot.pitch, 0f, profile.turnSpeedPitch * dt)

        val moveSpeed = MovementController.SPRINT_SPEED * weaponSprintSpeedMult
        val blocked = moveBotWithCollision(bot, dirX * moveSpeed * dt, dirZ * moveSpeed * dt, mapId)
        if (blocked && wallSteerTimer <= 0f) {
            wallSteerDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
            wallSteerTimer = 0.55f
        }
    }

    private fun stepReload(
        bot: PlayerState,
        toPlayerX: Float,
        toPlayerZ: Float,
        playerAlive: Boolean,
        dt: Float,
        mapId: MapId,
        profile: BotDifficultyProfile
    ) {
        strafeTimer -= dt
        if (strafeTimer <= 0f) {
            strafeDir = -strafeDir
            strafeTimer = profile.strafeSwitchSec
        }
        val refX = if (playerAlive && hasLastKnownPos) (lastKnownX - bot.x) else toPlayerX
        val refZ = if (playerAlive && hasLastKnownPos) (lastKnownZ - bot.z) else toPlayerZ
        val horizDistSq = refX * refX + refZ * refZ
        if (horizDistSq > 1e-4f) {
            val horizDist = sqrt(horizDistSq)
            val fwdX = refX / horizDist
            val fwdZ = refZ / horizDist
            val targetYaw = atan2(fwdX.toDouble(), (-fwdZ).toDouble()).toFloat()
            bot.yaw = moveTowardAngle(bot.yaw, targetYaw, profile.turnSpeedYaw * 0.7f * dt)
            bot.pitch = moveToward(bot.pitch, -0.06f, profile.turnSpeedPitch * dt)

            // Busca distancia mientras recarga
            val rightX = -fwdZ
            val rightZ = fwdX
            var mx = -fwdX * 0.78f + rightX * (strafeDir * 0.65f) + sepDirX * (sepWeight * 0.40f)
            var mz = -fwdZ * 0.78f + rightZ * (strafeDir * 0.65f) + sepDirZ * (sepWeight * 0.40f)
            val len = sqrt(mx * mx + mz * mz)
            if (len > 1e-4f) {
                mx /= len
                mz /= len
                val moveSpeed = MovementController.WALK_SPEED * weaponMoveSpeedMult * RELOAD_SPEED_MULT
                val blocked = moveBotWithCollision(bot, mx * moveSpeed * dt, mz * moveSpeed * dt, mapId)
                if (blocked) {
                    strafeDir = -strafeDir
                    strafeTimer = profile.strafeSwitchSec * 0.65f
                }
            }
        }
    }

    private fun stepPatrolMove(
        bot: PlayerState,
        dt: Float,
        mapId: MapId,
        playerX: Float = 0f,
        playerZ: Float = 0f,
        playerTeam: Int = GameMode.TEAM_NONE,
        playerLifeState: Int = PlayerLifeState.ELIMINATED.code,
        allowsTeams: Boolean = false
    ) {
        val spec = ArenaMapData.specFor(mapId)
        val goalX: Float
        val goalZ: Float

        // Seguimiento suave al jugador aliado en modos por equipos (4v4)
        val followAllyPlayer = allowsTeams &&
            bot.team != GameMode.TEAM_NONE &&
            bot.team == playerTeam &&
            playerLifeState == PlayerLifeState.ALIVE.code

        if (followAllyPlayer) {
            patrolPhase += dt * 0.42f
            if (patrolPhase > TWO_PI) patrolPhase -= TWO_PI
            val slotAngle = (bot.id.toFloat() * 1.9f + patrolPhase * 0.35f).toDouble()
            val orbitRadius = (FOLLOW_MIN_DIST + FOLLOW_MAX_DIST) * 0.5f
            val limX = (spec.halfX - 1.5f).coerceAtLeast(2.0f)
            val limZ = (spec.halfZ - 1.5f).coerceAtLeast(2.0f)
            goalX = (playerX + cos(slotAngle).toFloat() * orbitRadius).coerceIn(-limX, limX)
            goalZ = (playerZ + sin(slotAngle).toFloat() * orbitRadius).coerceIn(-limZ, limZ)
        } else {
            val patrolRadiusX = (spec.halfX * 0.42f).coerceIn(3.2f, 24.0f)
            val patrolRadiusZ = (spec.halfZ * 0.24f).coerceIn(2.6f, 20.0f)
            patrolPhase += dt * 0.68f
            if (patrolPhase > TWO_PI) patrolPhase -= TWO_PI
            val pd = patrolPhase.toDouble()
            goalX = patrolRadiusX * sin(pd).toFloat()
            goalZ = -2.2f + patrolRadiusZ * cos(pd * 2.0).toFloat()
        }

        val dx = goalX - bot.x
        val dz = goalZ - bot.z
        val distSq = dx * dx + dz * dz
        if (distSq < (if (followAllyPlayer) 2.25f else 0.04f) && sepWeight <= 0.1f) return
        val dist = sqrt(distSq.coerceAtLeast(0.0001f))
        var dirX = (if (distSq >= 0.04f) dx / dist else 0f) + sepDirX * (sepWeight * 0.70f)
        var dirZ = (if (distSq >= 0.04f) dz / dist else 0f) + sepDirZ * (sepWeight * 0.70f)

        val preLen = sqrt(dirX * dirX + dirZ * dirZ)
        if (preLen < 1e-4f) return
        dirX /= preLen
        dirZ /= preLen

        if (wallSteerTimer > 0f) {
            val rightX = -dirZ * wallSteerDir
            val rightZ = dirX * wallSteerDir
            dirX = dirX * 0.3f + rightX * 0.95f
            dirZ = dirZ * 0.3f + rightZ * 0.95f
            val l = sqrt(dirX * dirX + dirZ * dirZ)
            if (l > 1e-4f) {
                dirX /= l
                dirZ /= l
            }
        }

        val targetYaw = atan2(dirX.toDouble(), (-dirZ).toDouble()).toFloat()
        bot.yaw = moveTowardAngle(bot.yaw, targetYaw, TURN_SPEED_YAW_PATROL * dt)
        bot.pitch = moveToward(bot.pitch, 0f, TURN_SPEED_PITCH_NORM * dt)

        val speedMult = if (followAllyPlayer && distSq > FOLLOW_MAX_DIST * FOLLOW_MAX_DIST) 0.95f else PATROL_SPEED_MULT
        val moveSpeed = MovementController.WALK_SPEED * weaponMoveSpeedMult * speedMult
        val blocked = moveBotWithCollision(bot, dirX * moveSpeed * dt, dirZ * moveSpeed * dt, mapId)
        if (blocked && wallSteerTimer <= 0f) {
            wallSteerDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
            wallSteerTimer = 0.6f
        }
    }

    private fun moveBotWithCollision(
        bot: PlayerState,
        wantDx: Float,
        wantDz: Float,
        mapId: MapId
    ): Boolean {
        val prevX = bot.x
        val prevY = bot.y
        val prevZ = bot.z
        val keepAirY = !botGrounded
        posScratch[0] = prevX + wantDx
        posScratch[1] = prevY
        posScratch[2] = prevZ + wantDz
        val floorY = ArenaCollider.resolvePlayerMovement(
            posScratch,
            ArenaCollider.PLAYER_RADIUS,
            PlayerState.HEIGHT,
            prevY,
            mapId
        )
        bot.x = posScratch[0]
        if (keepAirY && prevY > floorY) {
            bot.y = prevY
        } else {
            bot.y = floorY
            if (prevY <= floorY + 0.02f) {
                botGrounded = true
                botVelY = 0f
            }
        }
        bot.z = posScratch[2]

        val actualDx = bot.x - prevX
        val actualDz = bot.z - prevZ
        val wantLenSq = wantDx * wantDx + wantDz * wantDz
        val actualLenSq = actualDx * actualDx + actualDz * actualDz
        isBotMoving = actualLenSq > 1e-6f
        if (isBotMoving && botGrounded && bot.posture != PlayerState.POSTURE_SLIDE) {
            footstepDistAccum += sqrt(actualLenSq)
            if (footstepDistAccum >= 1.95f) {
                footstepDistAccum -= 1.95f
                footstepThisTick = true
            }
        }
        return wantLenSq > 1e-6f && actualLenSq < wantLenSq * 0.25f
    }

    private fun stepAllyRevive(
        bot: PlayerState,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerTeam: Int,
        playerLifeState: Int,
        bots: Array<PlayerState>?,
        botCount: Int,
        dt: Float,
        mapId: MapId
    ): Boolean {
        val selfTeam = bot.team
        val seekMaxSq = REVIVE_SEEK_RANGE * REVIVE_SEEK_RANGE
        var bestId = -1
        var bestX = 0f
        var bestY = 0f
        var bestZ = 0f
        var bestScoreSq = seekMaxSq

        if (playerTeam == selfTeam && playerLifeState == PlayerLifeState.KNOCKED.code) {
            val dx = playerX - bot.x
            val dz = playerZ - bot.z
            val dSq = dx * dx + dz * dz
            val scoreSq = if (reviveTargetId == 0) dSq * 0.5f else dSq
            if (dSq <= seekMaxSq && scoreSq < bestScoreSq) {
                bestScoreSq = scoreSq
                bestId = 0
                bestX = playerX
                bestY = playerY
                bestZ = playerZ
            }
        }

        if (bots != null && botCount > 0) {
            val safeCount = if (botCount < bots.size) botCount else bots.size
            for (i in 0 until safeCount) {
                val mate = bots[i]
                if (!mate.active || mate.id == bot.id || mate.team != selfTeam) continue
                if (mate.lifeState != PlayerLifeState.KNOCKED.code) continue
                if (mate.isBeingRevived && mate.reviverId >= 0 && mate.reviverId != bot.id) continue
                val dx = mate.x - bot.x
                val dz = mate.z - bot.z
                val dSq = dx * dx + dz * dz
                val scoreSq = if (reviveTargetId == mate.id) dSq * 0.5f else dSq
                if (dSq <= seekMaxSq && scoreSq < bestScoreSq) {
                    bestScoreSq = scoreSq
                    bestId = mate.id
                    bestX = mate.x
                    bestY = mate.y
                    bestZ = mate.z
                }
            }
        }

        if (bestId < 0) {
            return false
        }

        reviveTargetId = bestId
        state = STATE_REVIVE
        bot.fired = false
        bot.isPlating = false
        isReloading = false
        isBotAds = false

        val dx = bestX - bot.x
        val dz = bestZ - bot.z
        val distSq = dx * dx + dz * dz
        val holdDist = PlayerLifeState.REVIVE_RADIUS * (if (wantRevive) 0.92f else 0.78f)
        val dy = bestY - bot.y

        if (distSq > 0.0004f) {
            val targetYaw = kotlin.math.atan2(dx.toDouble(), (-dz).toDouble()).toFloat()
            bot.yaw = moveTowardAngle(bot.yaw, targetYaw, TURN_SPEED_YAW_CHASE * dt)
        }
        bot.pitch = moveToward(bot.pitch, -0.35f, TURN_SPEED_PITCH_NORM * dt)

        if (distSq <= holdDist * holdDist && kotlin.math.abs(dy) <= 1.5f) {
            bot.posture = PlayerState.POSTURE_CROUCH
            bot.slideProgress = 0f
            isBotMoving = false
            wantRevive = true
            bot.wantRevive = true
            return true
        }

        wantRevive = false
        bot.wantRevive = false
        bot.posture = PlayerState.POSTURE_STAND
        val dist = sqrt(distSq.coerceAtLeast(0.0001f))
        var dirX = dx / dist
        var dirZ = dz / dist
        if (wallSteerTimer > 0f) {
            val rx = -dirZ * wallSteerDir
            val rz = dirX * wallSteerDir
            dirX = dirX * 0.35f + rx * 0.65f
            dirZ = dirZ * 0.35f + rz * 0.65f
            val nLen = sqrt(dirX * dirX + dirZ * dirZ).coerceAtLeast(0.001f)
            dirX /= nLen
            dirZ /= nLen
        }
        val moveSpeed = MovementController.WALK_SPEED * weaponMoveSpeedMult
        val blocked = moveBotWithCollision(bot, dirX * moveSpeed * dt, dirZ * moveSpeed * dt, mapId)
        if (blocked && wallSteerTimer <= 0f) {
            wallSteerDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
            wallSteerTimer = 0.55f
        }
        return true
    }

    /**
     * Desplazamiento lento de un bot derribado intentando acercarse a un aliado vivo para facilitar ser reanimado.
     * Si ya está siendo reanimado, se mantiene inmóvil para no salir de rango.
     */
    fun stepKnockedCrawl(
        bot: PlayerState,
        playerX: Float,
        playerZ: Float,
        playerTeam: Int,
        playerLifeState: Int,
        bots: Array<PlayerState>?,
        botCount: Int,
        dt: Float,
        mapId: MapId
    ) {
        firedThisTick = false
        footstepThisTick = false
        wantRevive = false
        bot.wantRevive = false
        bot.fired = false
        bot.posture = PlayerState.POSTURE_KNOCKED
        bot.slideProgress = 0f
        if (dt <= 0f || !bot.active || bot.lifeState != PlayerLifeState.KNOCKED.code) return
        if (bot.isBeingRevived) {
            isBotMoving = false
            return
        }
        val safeDt = if (dt > MAX_STEP_DT) MAX_STEP_DT else dt
        if (wallSteerTimer > 0f) {
            wallSteerTimer -= safeDt
            if (wallSteerTimer < 0f) wallSteerTimer = 0f
        }

        val selfTeam = bot.team
        if (selfTeam == GameMode.TEAM_NONE) return
        var bestX = 0f
        var bestZ = 0f
        var bestDistSq = Float.MAX_VALUE
        var found = false

        if (playerTeam == selfTeam && playerLifeState == PlayerLifeState.ALIVE.code) {
            val dx = playerX - bot.x
            val dz = playerZ - bot.z
            val dSq = dx * dx + dz * dz
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestX = playerX
                bestZ = playerZ
                found = true
            }
        }

        if (bots != null && botCount > 0) {
            val safeCount = if (botCount < bots.size) botCount else bots.size
            for (i in 0 until safeCount) {
                val mate = bots[i]
                if (!mate.active || mate.id == bot.id || mate.team != selfTeam) continue
                if (mate.lifeState != PlayerLifeState.ALIVE.code || mate.hp <= 0) continue
                val dx = mate.x - bot.x
                val dz = mate.z - bot.z
                val dSq = dx * dx + dz * dz
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestX = mate.x
                    bestZ = mate.z
                    found = true
                }
            }
        }

        if (!found) {
            isBotMoving = false
            return
        }

        val stopDist = PlayerLifeState.REVIVE_RADIUS * 0.65f
        if (bestDistSq <= stopDist * stopDist) {
            isBotMoving = false
            return
        }

        val dx = bestX - bot.x
        val dz = bestZ - bot.z
        val dist = sqrt(bestDistSq.coerceAtLeast(0.0001f))
        var dirX = dx / dist
        var dirZ = dz / dist
        if (wallSteerTimer > 0f) {
            val rx = -dirZ * wallSteerDir
            val rz = dirX * wallSteerDir
            dirX = dirX * 0.35f + rx * 0.65f
            dirZ = dirZ * 0.35f + rz * 0.65f
            val nLen = sqrt(dirX * dirX + dirZ * dirZ).coerceAtLeast(0.001f)
            dirX /= nLen
            dirZ /= nLen
        }

        val targetYaw = kotlin.math.atan2(dirX.toDouble(), (-dirZ).toDouble()).toFloat()
        bot.yaw = moveTowardAngle(bot.yaw, targetYaw, 3.0f * safeDt)

        val prevX = bot.x
        val prevY = bot.y
        val prevZ = bot.z
        val moveStep = MovementController.KNOCKED_SPEED * safeDt
        posScratch[0] = prevX + dirX * moveStep
        posScratch[1] = prevY
        posScratch[2] = prevZ + dirZ * moveStep
        val floorY = ArenaCollider.resolvePlayerMovement(
            posScratch,
            ArenaCollider.PLAYER_RADIUS,
            PlayerState.KNOCKED_HEIGHT,
            prevY,
            mapId
        )
        bot.x = posScratch[0]
        bot.y = floorY
        bot.z = posScratch[2]

        val actualDx = bot.x - prevX
        val actualDz = bot.z - prevZ
        val actualLenSq = actualDx * actualDx + actualDz * actualDz
        isBotMoving = actualLenSq > 1e-6f
        val wantLenSq = moveStep * moveStep
        if (wantLenSq > 1e-6f && actualLenSq < wantLenSq * 0.25f && wallSteerTimer <= 0f) {
            wallSteerDir = if (nextUnitFloat() >= 0.5f) 1f else -1f
            wallSteerTimer = 0.65f
        }
    }

    private fun refreshWeaponCache(weaponIndex: Int) {
        val weapons = WeaponCatalog.ALL_WEAPONS
        val safeIdx = if (weaponIndex in weapons.indices) weaponIndex else 0
        if (safeIdx == cachedWeaponIndex) return
        cachedWeaponIndex = safeIdx
        activeWeaponIndex = safeIdx
        val def = weapons[safeIdx]
        val recoil = WeaponRecoilProfile.forWeaponId(def.id)
        activeWeaponDamage = def.damageBase
        activeWeaponEffectiveRange = def.effectiveRange
        activeWeaponIsMelee = def.isMelee
        activeWeaponPelletCount = def.pelletCount.coerceIn(1, CombatSystem.MAX_PELLETS_PER_SHOT)
        activeWeaponProjectileSpeedMps = def.projectileSpeedMps.coerceAtLeast(0f)
        activeWeaponProjectileGravity = def.projectileGravity.coerceAtLeast(0f)
        activeShotSpreadDeg = 0f
        weaponCooldownSec = if (def.cooldownSec > 0f) def.cooldownSec else 0f
        weaponReloadSec = if (def.reloadSec > 0f) def.reloadSec else 0f
        activeReloadDurationSec = weaponReloadSec
        weaponMagSize = if (def.magSize > 0) def.magSize else 0
        weaponMoveSpeedMult = sanitizeSpeedMult(def.moveSpeedMult)
        weaponSprintSpeedMult = sanitizeSpeedMult(def.sprintSpeedMult)
        weaponAdsSpeedMult = sanitizeSpeedMult(def.adsSpeedMult)
        weaponSpreadHipDeg = recoil.spreadHip.coerceAtLeast(0f)
        weaponSpreadAdsDeg = recoil.spreadAds.coerceAtLeast(0f)
        weaponBloomPerShotDeg = recoil.bloomPerShotDeg.coerceAtLeast(0f)
        weaponMaxBloomDeg = recoil.maxBloomDeg.coerceAtLeast(0f)
        weaponBloomRecoverySpeed = recoil.bloomRecoverySpeed.coerceAtLeast(0f)
        weaponMoveSpreadMult = recoil.moveSpreadMult.coerceAtLeast(0.5f)
        weaponCrouchSpreadMult = recoil.crouchSpreadMult.coerceAtLeast(0.25f)
        weaponZeroSpreadInAds = recoil.zeroSpreadInAds
        ammoInMag = weaponMagSize
        reloadRemainingSec = 0f
        isReloading = false
        currentBloomDeg = 0f
        fireCooldown = 0f
        burstShotsRemaining = 0
        burstPauseTimer = 0f

        when {
            def.isMelee -> {
                preferredMinDist = 1.1f
                preferredMaxDist = 2.0f
                isBurstWeapon = false
            }
            def.category == WeaponCategory.SHOTGUN -> {
                preferredMinDist = 3.0f
                preferredMaxDist = 7.5f
                isBurstWeapon = false
            }
            def.category == WeaponCategory.LMG -> {
                preferredMinDist = 9.0f
                preferredMaxDist = 18.0f
                isBurstWeapon = true
            }
            def.category == WeaponCategory.MARKSMAN -> {
                preferredMinDist = 12.5f
                preferredMaxDist = (def.effectiveRange * 0.70f).coerceAtLeast(18.0f)
                isBurstWeapon = false
            }
            def.category == WeaponCategory.SNIPER -> {
                preferredMinDist = 14.0f
                preferredMaxDist = (def.effectiveRange * 0.72f).coerceAtLeast(18.0f)
                isBurstWeapon = false
            }
            def.category == WeaponCategory.SMG -> {
                preferredMinDist = 5.5f
                preferredMaxDist = 11.5f
                isBurstWeapon = true
            }
            def.category == WeaponCategory.CARBINE -> {
                preferredMinDist = 7.0f
                preferredMaxDist = 13.5f
                isBurstWeapon = true
            }
            def.category == WeaponCategory.SPECIAL -> {
                val safeRange = def.effectiveRange.coerceAtLeast(4.0f)
                preferredMinDist = (safeRange * 0.28f).coerceIn(3.5f, 10.0f)
                preferredMaxDist = (safeRange * 0.65f).coerceAtLeast(preferredMinDist + 3.0f)
                isBurstWeapon = def.isAutomatic
            }
            def.kind == WeaponKind.PISTOL -> {
                preferredMinDist = 5.5f
                preferredMaxDist = 11.0f
                isBurstWeapon = true
            }
            else -> {
                // Rifle de asalto (M16 / AK-47): mantiene distancia media
                preferredMinDist = 8.5f
                preferredMaxDist = 16.5f
                isBurstWeapon = true
            }
        }
    }

    private fun aimHeightForPosture(posture: Int): Float {
        return when (posture) {
            PlayerState.POSTURE_SLIDE -> 0.72f
            PlayerState.POSTURE_CROUCH -> 0.96f
            PlayerState.POSTURE_KNOCKED -> 0.42f
            else -> 1.24f
        }
    }

    private fun headAimHeightForPosture(posture: Int): Float {
        return when (posture) {
            PlayerState.POSTURE_SLIDE -> 0.96f
            PlayerState.POSTURE_CROUCH -> 1.28f
            PlayerState.POSTURE_KNOCKED -> 0.56f
            else -> 1.58f
        }
    }

    private fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return when {
            diff > maxDelta -> current + maxDelta
            diff < -maxDelta -> current - maxDelta
            else -> target
        }
    }

    private fun moveTowardAngle(current: Float, target: Float, maxDelta: Float): Float {
        val diff = normalizeAngleRad(target - current)
        return when {
            diff > maxDelta -> current + maxDelta
            diff < -maxDelta -> current - maxDelta
            else -> target
        }
    }

    private fun normalizeAngleRad(angle: Float): Float {
        var a = angle
        while (a > PI_F) a -= TWO_PI
        while (a < -PI_F) a += TWO_PI
        return a
    }

    private fun nextRngInt(): Int {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return x and 0x7FFFFFFF
    }

    private fun nextUnitFloat(): Float {
        return (nextRngInt() and 0xFFFFFF).toFloat() / 16777215.0f
    }

    private fun nextSignedFloat(): Float {
        return nextUnitFloat() * 2.0f - 1.0f
    }

    private fun nextRange(minVal: Float, maxVal: Float): Float {
        return minVal + (maxVal - minVal) * nextUnitFloat()
    }

    private fun nextIntRange(minVal: Int, maxVal: Int): Int {
        val span = maxVal - minVal + 1
        return if (span <= 1) minVal else minVal + (nextRngInt() % span)
    }

    private fun sanitizeSpeedMult(value: Float): Float {
        if (value.isNaN() || value.isInfinite()) return 1.0f
        return value.coerceIn(0.25f, 1.50f)
    }

    companion object {
        const val STATE_PATROL: Int = 0
        const val STATE_ENGAGE: Int = 1
        const val STATE_CHASE: Int = 2
        const val STATE_RELOAD: Int = 3
        const val STATE_REVIVE: Int = 4
        const val STATE_TAKE_COVER: Int = 5
        const val STATE_PLATE: Int = 6

        const val PERSONALITY_BRAVE: Int = 0
        const val PERSONALITY_NORMAL: Int = 1
        const val PERSONALITY_TIMID: Int = 2

        fun personalityLabel(code: Int): String {
            return when (code) {
                PERSONALITY_BRAVE -> "VALIENTE"
                PERSONALITY_TIMID -> "MIEDOSO"
                else -> "NORMAL"
            }
        }

        private const val REVIVE_SEEK_RANGE: Float = 18.0f
        private const val REVIVE_DAMAGE_CANCEL_SEC: Float = 1.6f

        private const val DAMAGE_BURST_WINDOW_SEC: Float = 1.5f
        private const val COVER_SEARCH_MAX_DIST: Float = 22.0f
        private const val COVER_SEARCH_MAX_DIST_SQ: Float = COVER_SEARCH_MAX_DIST * COVER_SEARCH_MAX_DIST
        private const val COVER_ARRIVE_DIST_SQ: Float = 1.15f * 1.15f
        private const val COVER_MAX_RUN_SEC: Float = 3.2f
        private const val PLATE_MAX_HOLD_SEC: Float = 3.6f
        private const val PLATE_CANCEL_CLOSE_DIST: Float = 4.2f

        private const val CLOSE_FINISH_DIST: Float = 8.0f
        private const val MELEE_FINISH_DIST: Float = 2.6f
        private const val MELEE_FALLBACK_DIST: Float = 3.2f
        private const val TACTICAL_RESTORE_PRIMARY_DIST: Float = 10.5f
        private const val LOW_HP_FINISH_THRESHOLD: Int = 90
        private const val CLOSE_HIPFIRE_DIST: Float = 4.8f

        private const val ALLY_SEPARATION_RADIUS: Float = 3.2f
        private const val PLAYER_AVOID_RADIUS: Float = 2.6f
        private const val PLAYER_AVOID_RADIUS_SQ: Float = PLAYER_AVOID_RADIUS * PLAYER_AVOID_RADIUS
        private const val FOLLOW_MIN_DIST: Float = 6.5f
        private const val FOLLOW_MAX_DIST: Float = 12.5f

        private const val HARD_CROUCH_HOLD_MIN: Float = 0.25f
        private const val HARD_CROUCH_HOLD_MAX: Float = 0.45f
        private const val HARD_CROUCH_CD_MIN: Float = 1.4f
        private const val HARD_CROUCH_CD_MAX: Float = 3.0f
        private const val HARD_JUMP_CD_MIN: Float = 3.4f
        private const val HARD_JUMP_CD_MAX: Float = 6.2f
        private const val HARD_SLIDE_DURATION_SEC: Float = 0.52f
        private const val HARD_SLIDE_CD_MIN: Float = 4.5f
        private const val HARD_SLIDE_CD_MAX: Float = 7.5f
        private const val BOT_JUMP_VELOCITY: Float = 6.2f
        private const val BOT_GRAVITY: Float = 16.5f

        val DEFAULT_DIFFICULTY: BotDifficulty = BotDifficulty.MEDIUM
        const val DEFAULT_DIFFICULTY_CODE: Int = 1

        private const val SLOT_PRIMARY: Int = 0
        private const val SLOT_SECONDARY: Int = 1
        private const val SLOT_MELEE_OR_PISTOL: Int = 2

        private val BERETTA_WEAPON_INDEX: Int = resolveForcedWeaponIndexSafe(WeaponCatalog.DEFAULT_MELEE_OR_PISTOL_ID)
            .let { if (it >= 0) it else 0 }
        private val FIREARM_WEAPON_INDICES: IntArray = buildSlotWeaponIndices(WeaponSlot.PRIMARY)
        private val MELEE_OR_PISTOL_INDICES: IntArray = buildSlotWeaponIndices(WeaponSlot.MELEE_OR_PISTOL)

        private fun sanitizeCatalogWeaponIndex(weaponIndex: Int): Int {
            val weapons = WeaponCatalog.ALL_WEAPONS
            return if (weaponIndex in weapons.indices) weaponIndex else 0
        }

        private fun validateWeaponForSlot(slot: WeaponSlot, candidateIndex: Int): Int {
            val weapons = WeaponCatalog.ALL_WEAPONS
            if (candidateIndex in weapons.indices && WeaponCatalog.isAllowedInSlot(slot, weapons[candidateIndex].id)) {
                return candidateIndex
            }
            return WeaponCatalog.indexOfId(WeaponCatalog.defaultIdForSlot(slot))
        }

        private fun isWeaponMelee(weaponIndex: Int): Boolean {
            val weapons = WeaponCatalog.ALL_WEAPONS
            return weaponIndex in weapons.indices && weapons[weaponIndex].isMelee
        }

        private fun resolveWeaponMagSize(weaponIndex: Int): Int {
            val weapons = WeaponCatalog.ALL_WEAPONS
            if (weaponIndex !in weapons.indices) return 0
            val m = weapons[weaponIndex].magSize
            return if (m > 0) m else 0
        }

        private fun buildSlotWeaponIndices(slot: WeaponSlot): IntArray {
            val weapons = WeaponCatalog.ALL_WEAPONS
            var count = 0
            for (i in weapons.indices) {
                if (WeaponCatalog.isAllowedInSlot(slot, weapons[i].id)) count++
            }
            if (count == 0) {
                return intArrayOf(WeaponCatalog.indexOfId(WeaponCatalog.defaultIdForSlot(slot)))
            }
            val result = IntArray(count)
            var writeIdx = 0
            for (i in weapons.indices) {
                if (WeaponCatalog.isAllowedInSlot(slot, weapons[i].id)) {
                    result[writeIdx++] = i
                }
            }
            return result
        }

        fun resolveForcedWeaponIndexSafe(weaponId: String?): Int {
            return BotDifficultyProfile.resolveForcedWeaponIndexSafe(weaponId)
        }

        private const val MAX_STEP_DT: Float = 0.05f
        private const val LOS_OCCLUSION_MARGIN: Float = 0.40f

        private const val CHASE_MIN_SEC: Float = 3.0f
        private const val CHASE_MAX_SEC: Float = 4.0f
        private const val CHASE_ARRIVE_DIST_SQ: Float = 1.2f * 1.2f

        private const val TURN_SPEED_YAW_PATROL: Float = 4.2f
        private const val TURN_SPEED_YAW_CHASE: Float = 5.4f
        private const val TURN_SPEED_PITCH_NORM: Float = 4.6f

        private const val PATROL_SPEED_MULT: Float = 0.72f
        private const val RELOAD_SPEED_MULT: Float = 0.68f

        private const val BOT_MUZZLE_HOLD_SEC: Float = 0.12f
        private const val MAX_BOT_PITCH_RAD: Float = 1.15f
        private const val DEG_TO_RAD: Float = 0.017453292f
        private const val PI_F: Float = 3.1415927f
        private const val TWO_PI: Float = 6.2831855f
    }
}
