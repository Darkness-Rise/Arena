package com.sindako.fararena

/**
 * Estado cero-alloc para efecto de muerte (pantalla negra en víctima) y cámara espectador por equipo.
 *
 * - Mantiene una cola circular fija para eventos `DEATH_FX` (Red / Offline -> Hilo GL).
 * - Controla transición rápida a negro para quien muere (nunca oscurece a los demás jugadores).
 * - En modos sin respawn, habilita automáticamente la cámara espectador filtrada estrictamente a
 *   compañeros vivos del mismo equipo con avance automático al morir el objetivo o respaldo libre.
 */
class DeathSpectatorState {

    private val queueLock: Any = Any()
    private val qVictimId: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qPosX: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qPosY: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qPosZ: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qPosture: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qSkinId: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qHeadRgb: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qTorsoRgb: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qArmRgb: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qLegRgb: IntArray = IntArray(EVENT_QUEUE_CAP)
    private var qHead: Int = 0
    private var qTail: Int = 0
    private var qCount: Int = 0

    // Transición local de muerte y cámara espectador (hilo GL)
    var localDeadLatched: Boolean = false
        private set
    var deathBlackAlpha: Float = 0f
        private set
    var spectatorActive: Boolean = false
        private set
    var spectatorFreeCam: Boolean = false
        private set
    var spectatedPlayerId: Int = -1
        private set

    private var blackHoldElapsedSec: Float = 0f
    private var spectatorHoldCleared: Boolean = false
    private var deathAnchorX: Float = 0f
    private var deathAnchorY: Float = 0f
    private var deathAnchorZ: Float = 0f
    private var freeCamYaw: Float = 0f
    private var freeCamPitch: Float = -0.35f

    // Peticiones de cambio (< / >) desde hilo UI -> hilo GL
    private val navLock: Any = Any()
    private var pendingCycleSteps: Int = 0

    // Instantánea volátil para HUD (GL thread -> UI thread, sin allocs)
    @Volatile
    var hudSpectatorVisible: Boolean = false
        private set

    @Volatile
    var hudSpectatedPlayerId: Int = -1
        private set

    @Volatile
    var hudSpectatedHp: Int = 0
        private set

    @Volatile
    var hudSpectatedKnocked: Boolean = false
        private set

    @Volatile
    var hudSpectatorFreeCam: Boolean = false
        private set

    @Volatile
    var hudHasLivingTeammates: Boolean = false
        private set

    @Volatile
    var hudBlackAlpha: Float = 0f
        private set

    fun reset() {
        synchronized(queueLock) {
            qHead = 0
            qTail = 0
            qCount = 0
        }
        synchronized(navLock) {
            pendingCycleSteps = 0
        }
        resetLocalDeathAndSpectator()
    }

    fun resetLocalDeathAndSpectator() {
        localDeadLatched = false
        deathBlackAlpha = 0f
        spectatorActive = false
        spectatorFreeCam = false
        spectatedPlayerId = -1
        blackHoldElapsedSec = 0f
        spectatorHoldCleared = false
        hudSpectatorVisible = false
        hudSpectatedPlayerId = -1
        hudSpectatedHp = 0
        hudSpectatedKnocked = false
        hudSpectatorFreeCam = false
        hudHasLivingTeammates = false
        hudBlackAlpha = 0f
        synchronized(navLock) {
            pendingCycleSteps = 0
        }
    }

    fun enqueueDeathEvent(
        victimId: Int,
        x: Float,
        y: Float,
        z: Float,
        posture: Int,
        skinId: Int,
        headRgb: Int,
        torsoRgb: Int,
        armRgb: Int,
        legRgb: Int
    ) {
        if (victimId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        val sx = if (x.isNaN() || x.isInfinite()) 0f else x
        val sy = if (y.isNaN() || y.isInfinite()) 0f else y
        val sz = if (z.isNaN() || z.isInfinite()) 0f else z
        synchronized(queueLock) {
            val slot: Int
            if (qCount >= EVENT_QUEUE_CAP) {
                slot = qHead
                qHead = (qHead + 1) and EVENT_QUEUE_MASK
                qTail = (qTail + 1) and EVENT_QUEUE_MASK
            } else {
                slot = qTail
                qTail = (qTail + 1) and EVENT_QUEUE_MASK
                qCount++
            }
            qVictimId[slot] = victimId
            qPosX[slot] = sx
            qPosY[slot] = sy
            qPosZ[slot] = sz
            qPosture[slot] = posture
            qSkinId[slot] = skinId
            qHeadRgb[slot] = headRgb
            qTorsoRgb[slot] = torsoRgb
            qArmRgb[slot] = armRgb
            qLegRgb[slot] = legRgb
        }
    }

    fun pollDeathEvent(outInts: IntArray, outFloats: FloatArray): Boolean {
        synchronized(queueLock) {
            if (qCount <= 0) return false
            val slot = qHead
            qHead = (qHead + 1) and EVENT_QUEUE_MASK
            qCount--
            outInts[0] = qVictimId[slot]
            outInts[1] = qPosture[slot]
            outInts[2] = qSkinId[slot]
            outInts[3] = qHeadRgb[slot]
            outInts[4] = qTorsoRgb[slot]
            outInts[5] = qArmRgb[slot]
            outInts[6] = qLegRgb[slot]
            outFloats[0] = qPosX[slot]
            outFloats[1] = qPosY[slot]
            outFloats[2] = qPosZ[slot]
            return true
        }
    }

    fun requestCycleSpectator(direction: Int) {
        if (direction == 0) return
        val step = if (direction > 0) 1 else -1
        synchronized(navLock) {
            pendingCycleSteps = (pendingCycleSteps + step).coerceIn(-8, 8)
        }
    }

    fun addFreeCamLook(deltaYaw: Float, deltaPitch: Float) {
        freeCamYaw += deltaYaw
        freeCamPitch = (freeCamPitch - deltaPitch).coerceIn(-1.15f, 0.35f)
    }

    fun getFreeCamYaw(): Float = freeCamYaw
    fun getFreeCamPitch(): Float = freeCamPitch
    fun getDeathAnchorX(): Float = deathAnchorX
    fun getDeathAnchorY(): Float = deathAnchorY
    fun getDeathAnchorZ(): Float = deathAnchorZ

    /**
     * Actualiza transición de pantalla negra y selección automática de espectador (hilo GL, cero allocs).
     */
    fun stepLocalDeathAndSpectator(
        dt: Float,
        isLocalDead: Boolean,
        isNoRespawnMode: Boolean,
        matchPhase: Int,
        localId: Int,
        localTeam: Int,
        allowsTeams: Boolean,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        cameraYaw: Float,
        isOffline: Boolean,
        renderPlayers: Array<PlayerState>,
        networkManager: NetworkManager,
        offlineTargets: Array<PlayerState>? = null,
        offlineBotCount: Int = 0
    ) {
        if (matchPhase == MatchState.PHASE_ENDED) {
            resetLocalDeathAndSpectator()
            return
        }

        if (!isLocalDead) {
            if (localDeadLatched || spectatorActive || deathBlackAlpha > 0f) {
                resetLocalDeathAndSpectator()
            }
            return
        }

        if (!localDeadLatched) {
            localDeadLatched = true
            blackHoldElapsedSec = 0f
            spectatorHoldCleared = false
            spectatorActive = false
            spectatorFreeCam = false
            spectatedPlayerId = -1
            deathAnchorX = playerX
            deathAnchorY = playerY
            deathAnchorZ = playerZ
            freeCamYaw = cameraYaw
            freeCamPitch = -0.35f
        }

        if (!isNoRespawnMode) {
            // En modos con respawn, mantiene corte rápido a negro hasta renacer
            spectatorActive = false
            spectatorFreeCam = false
            spectatedPlayerId = -1
            deathBlackAlpha = (deathBlackAlpha + dt * BLACK_FADE_IN_RATE).coerceIn(0f, 1f)
            hudSpectatorVisible = false
            hudSpectatedPlayerId = -1
            hudSpectatedHp = 0
            hudSpectatedKnocked = false
            hudSpectatorFreeCam = false
            hudHasLivingTeammates = false
            hudBlackAlpha = deathBlackAlpha
            return
        }

        // Modo sin respawn (4v4): breve pantalla negra al morir, luego cámara espectador por equipo
        blackHoldElapsedSec += dt
        if (!spectatorHoldCleared) {
            deathBlackAlpha = (deathBlackAlpha + dt * BLACK_FADE_IN_RATE).coerceIn(0f, 1f)
            if (blackHoldElapsedSec >= BLACK_HOLD_SPECTATOR_SEC) {
                spectatorHoldCleared = true
                spectatorActive = true
            }
        } else {
            spectatorActive = true
            deathBlackAlpha = (deathBlackAlpha - dt * BLACK_FADE_OUT_RATE).coerceIn(0f, 1f)
        }

        var cycleDir = 0
        synchronized(navLock) {
            if (pendingCycleSteps != 0) {
                cycleDir = if (pendingCycleSteps > 0) 1 else -1
                pendingCycleSteps -= cycleDir
            }
        }

        if (spectatorActive) {
            updateSpectatorTarget(
                cycleDir = cycleDir,
                localId = localId,
                localTeam = localTeam,
                allowsTeams = allowsTeams,
                isOffline = isOffline,
                renderPlayers = renderPlayers,
                networkManager = networkManager,
                offlineTargets = offlineTargets,
                offlineBotCount = offlineBotCount
            )
        }

        hudSpectatorVisible = spectatorActive
        hudSpectatedPlayerId = spectatedPlayerId
        hudSpectatorFreeCam = spectatorFreeCam
        hudBlackAlpha = deathBlackAlpha
    }

    private fun updateSpectatorTarget(
        cycleDir: Int,
        localId: Int,
        localTeam: Int,
        allowsTeams: Boolean,
        isOffline: Boolean,
        renderPlayers: Array<PlayerState>,
        networkManager: NetworkManager,
        offlineTargets: Array<PlayerState>?,
        offlineBotCount: Int
    ) {
        val pool: Array<PlayerState>
        val scanCount: Int
        if (isOffline) {
            if (!allowsTeams || localTeam == GameMode.TEAM_NONE || offlineTargets == null || offlineBotCount <= 0) {
                spectatedPlayerId = -1
                spectatorFreeCam = true
                hudHasLivingTeammates = false
                hudSpectatedHp = 0
                hudSpectatedKnocked = false
                return
            }
            pool = offlineTargets
            scanCount = offlineBotCount.coerceIn(0, offlineTargets.size)
        } else {
            if (!allowsTeams || localTeam == GameMode.TEAM_NONE) {
                spectatedPlayerId = -1
                spectatorFreeCam = true
                hudHasLivingTeammates = false
                hudSpectatedHp = 0
                hudSpectatedKnocked = false
                return
            }
            pool = renderPlayers
            scanCount = PlayerState.MAX_PLAYERS.coerceAtMost(renderPlayers.size)
        }

        var livingCount = 0
        for (i in 0 until scanCount) {
            if (isValidTeammateEntry(pool[i], localId, localTeam, isOffline, networkManager)) {
                livingCount++
            }
        }
        hudHasLivingTeammates = livingCount > 0

        if (livingCount <= 0) {
            spectatedPlayerId = -1
            spectatorFreeCam = true
            hudSpectatedHp = 0
            hudSpectatedKnocked = false
            return
        }

        spectatorFreeCam = false
        var currentEntry = findEntryById(pool, scanCount, spectatedPlayerId)
        val currentValid = currentEntry != null &&
            isValidTeammateEntry(currentEntry, localId, localTeam, isOffline, networkManager)

        if (!currentValid) {
            spectatedPlayerId = findFirstValidTeammate(pool, scanCount, localId, localTeam, isOffline, networkManager)
        } else if (cycleDir != 0 && livingCount > 1) {
            spectatedPlayerId = cycleValidTeammate(
                currentId = spectatedPlayerId,
                stepDir = cycleDir,
                pool = pool,
                scanCount = scanCount,
                localId = localId,
                localTeam = localTeam,
                isOffline = isOffline,
                networkManager = networkManager
            )
        }

        val target = findEntryById(pool, scanCount, spectatedPlayerId)
        if (target != null && isValidTeammateEntry(target, localId, localTeam, isOffline, networkManager)) {
            hudSpectatedHp = target.hp.coerceIn(0, PlayerState.MAX_HP)
            hudSpectatedKnocked = target.lifeState == PlayerLifeState.KNOCKED.code
        } else {
            hudSpectatedHp = 0
            hudSpectatedKnocked = false
        }
    }

    private fun findEntryById(pool: Array<PlayerState>, scanCount: Int, playerId: Int): PlayerState? {
        if (playerId < 0) return null
        for (i in 0 until scanCount) {
            val rp = pool[i]
            if (rp.id == playerId) return rp
        }
        return null
    }

    private fun isValidTeammateEntry(
        rp: PlayerState,
        localId: Int,
        localTeam: Int,
        isOffline: Boolean,
        networkManager: NetworkManager
    ): Boolean {
        val pid = rp.id
        if (pid !in 0 until PlayerState.MAX_ROSTER_SLOTS || pid == localId) return false
        if (!rp.active || rp.hp <= 0 || rp.lifeState == PlayerLifeState.ELIMINATED.code) return false
        val team = if (rp.team != GameMode.TEAM_NONE) {
            rp.team
        } else if (!isOffline || pid < PlayerState.MAX_ROSTER_SLOTS) {
            networkManager.getPlayerTeam(pid)
        } else {
            GameMode.TEAM_NONE
        }
        return team == localTeam
    }

    private fun findFirstValidTeammate(
        pool: Array<PlayerState>,
        scanCount: Int,
        localId: Int,
        localTeam: Int,
        isOffline: Boolean,
        networkManager: NetworkManager
    ): Int {
        // Priorizar aliados ALIVE sobre KNOCKED
        for (i in 0 until scanCount) {
            val rp = pool[i]
            if (isValidTeammateEntry(rp, localId, localTeam, isOffline, networkManager) &&
                rp.lifeState == PlayerLifeState.ALIVE.code
            ) {
                return rp.id
            }
        }
        for (i in 0 until scanCount) {
            val rp = pool[i]
            if (isValidTeammateEntry(rp, localId, localTeam, isOffline, networkManager)) {
                return rp.id
            }
        }
        return -1
    }

    private fun cycleValidTeammate(
        currentId: Int,
        stepDir: Int,
        pool: Array<PlayerState>,
        scanCount: Int,
        localId: Int,
        localTeam: Int,
        isOffline: Boolean,
        networkManager: NetworkManager
    ): Int {
        if (scanCount <= 0) return currentId
        var currentIndex = -1
        for (i in 0 until scanCount) {
            if (pool[i].id == currentId) {
                currentIndex = i
                break
            }
        }
        if (currentIndex < 0) {
            return findFirstValidTeammate(pool, scanCount, localId, localTeam, isOffline, networkManager)
        }
        val dir = if (stepDir > 0) 1 else -1
        for (offset in 1..scanCount) {
            val nextIdx = ((currentIndex + dir * offset) % scanCount + scanCount) % scanCount
            val cand = pool[nextIdx]
            if (isValidTeammateEntry(cand, localId, localTeam, isOffline, networkManager)) {
                return cand.id
            }
        }
        return currentId
    }

    companion object {
        private const val EVENT_QUEUE_CAP: Int = 16
        private const val EVENT_QUEUE_MASK: Int = EVENT_QUEUE_CAP - 1
        private const val BLACK_FADE_IN_RATE: Float = 9.0f
        private const val BLACK_FADE_OUT_RATE: Float = 7.0f
        private const val BLACK_HOLD_SPECTATOR_SEC: Float = 0.72f
    }
}
