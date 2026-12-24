package com.sindako.fararena

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import com.sindako.fararena.network.LanProtocol
import com.sindako.fararena.network.UdpLanManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class NetworkManager(context: Context) {

    enum class Role {
        OFFLINE,
        HOST,
        CLIENT
    }

    private val appContext: Context = context.applicationContext
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var running: Boolean = false

    @Volatile
    var role: Role = Role.OFFLINE
        private set

    @Volatile
    var localPlayerId: Int = 0
        private set

    @Volatile
    var connectedCount: Int = 1
        private set

    @Volatile
    var hostIpText: String = "-"
        private set

    @Volatile
    var statusText: String = "Offline"
        private set

    @Volatile
    var localHp: Int = PlayerState.MAX_HP
        private set

    @Volatile
    var remainingRoundSeconds: Int = GamePrefs.DEFAULT_ROUND_MINUTES * 60
        private set

    @Volatile
    var joinDeniedMessage: String? = null
        private set

    @Volatile
    var sessionEndedMessage: String? = null
        private set

    @Volatile
    var gameMode: GameMode = GameMode.FFA_SKIRMISH
        private set

    @Volatile
    var mapId: MapId = MapId.ARENA_CORE
        private set

    @Volatile
    var matchPhase: Int = MatchState.PHASE_ACTIVE
        private set

    @Volatile
    var killLimit: Int = GameMode.FFA_SKIRMISH.defaultKillLimit
        private set

    @Volatile
    var alphaScore: Int = 0
        private set

    @Volatile
    var bravoScore: Int = 0
        private set

    @Volatile
    var winnerTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var winnerPlayerId: Int = -1
        private set

    @Volatile
    var roundEndReason: Int = MatchState.END_REASON_KILL_LIMIT
        private set

    @Volatile
    var localTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var localKills: Int = 0
        private set

    @Volatile
    var localDeaths: Int = 0
        private set

    @Volatile
    var localShieldActive: Boolean = false
        private set

    @Volatile
    var localShieldRemainingMs: Int = 0
        private set

    @Volatile
    var scoreboardVersion: Int = 0
        private set

    @Volatile
    var killFeedVersion: Int = 0
        private set

    @Volatile
    var localLifeState: Int = PlayerLifeState.ALIVE.code
        private set

    @Volatile
    var localBleedPct: Int = 0
        private set

    @Volatile
    var localRevivePct: Int = 0
        private set

    @Volatile
    var currentRoundNumber: Int = 1
        private set

    @Volatile
    var roundsToWin: Int = TeamMatchController.TARGET_ROUND_WINS
        private set

    @Volatile
    var phaseRemainingMs: Int = 0
        private set

    val roundPhase: Int get() = matchPhase
    val roundNumber: Int get() = currentRoundNumber
    val alphaWins: Int get() = alphaScore
    val bravoWins: Int get() = bravoScore

    @Volatile
    var roundBannerTeam: Int = GameMode.TEAM_NONE
        private set

    @Volatile
    var roundBannerCompletedRound: Int = 1
        private set

    @Volatile
    var canReviveTeammate: Boolean = false
        private set

    @Volatile
    var reviveTargetPlayerId: Int = -1
        private set

    @Volatile
    var nearbyTeammateRevivePct: Int = 0
        private set

    @Volatile
    private var localReviveHeld: Boolean = false

    // Room configuration
    @Volatile
    private var roomName: String = "Sala FAR"

    @Volatile
    private var hostListenPort: Int = HOST_PORT

    @Volatile
    private var roundMinutes: Int = GamePrefs.DEFAULT_ROUND_MINUTES

    @Volatile
    private var roomHasPassword: Boolean = false

    private var roomPasswordHash: ByteArray = ByteArray(0)
    private var clientPasswordHash: ByteArray = ByteArray(0)
    private var localSkinId: Int = 0
    private var localWeaponDamage: Int = PlayerState.DAMAGE_PER_SHOT
    private var localWeaponIndex: Int = 0
    private var localArmModel: Int = LanProtocol.ARM_CLASSIC
    private val localWeaponIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localWeaponIdLen: Int = 0
    private val localSecondaryIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localSecondaryIdLen: Int = 0
    private val localMeleeIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localMeleeIdLen: Int = 0
    private var localActiveSlot: Int = 0
    private val localSkinIdBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    private var localSkinIdLen: Int = 0
    private val localCustomHashBytes: ByteArray = ByteArray(LanProtocol.MAX_SKIN_HASH_BYTES)
    private var localCustomHashLen: Int = 0
    private val profileScratchBytes: ByteArray = ByteArray(LanProtocol.MAX_PROFILE_ID_BYTES)
    // Índice en memoria de hashes cortos locales (se llena al iniciar sala para no bloquear UDP)
    @Volatile
    private var knownLocalSkinHashes: HashSet<String> = HashSet()

    private fun refreshLocalSkinHashIndex() {
        val set = HashSet<String>()
        val saved = SkinRepository.listSavedSkins(appContext)
        for (i in 0 until saved.size) {
            val h = SkinPrefs.shortHash(SkinRepository.computeFileSha256Hex(saved[i].file))
            if (h.length >= 8) {
                set.add(h.lowercase())
            }
        }
        knownLocalSkinHashes = set
    }

    fun setLocalProfile(
        weapons: LoadoutPrefs.WeaponsSnapshot,
        skin: SkinPrefs.SkinSnapshot
    ) {
        localSkinId = skin.presetSkinIndex
        localWeaponIndex = WeaponCatalog.indexOfId(weapons.activeWeapon().id)
        localActiveSlot = weapons.activeSlot.coerceIn(0, 2)
        localArmModel = if (skin.armModel == SkinPrefs.ARM_MODEL_SLIM) {
            LanProtocol.ARM_SLIM
        } else {
            LanProtocol.ARM_CLASSIC
        }
        localWeaponIdLen = encodeBoundedUtf8(weapons.primaryWeaponId, localWeaponIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localSecondaryIdLen = encodeBoundedUtf8(weapons.secondaryWeaponId, localSecondaryIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localMeleeIdLen = encodeBoundedUtf8(weapons.meleeOrPistolId, localMeleeIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        localSkinIdLen = encodeBoundedUtf8(skin.skinId, localSkinIdBytes, LanProtocol.MAX_PROFILE_ID_BYTES)
        val shortHash = SkinPrefs.shortHash(skin.customSkinHash)
        localCustomHashLen = encodeBoundedUtf8(shortHash, localCustomHashBytes, LanProtocol.MAX_SKIN_HASH_BYTES)
    }

    fun updateLocalWeaponSlot(slot: Int, weaponCatalogIndex: Int) {
        val safeSlot = slot.coerceIn(0, 2)
        val safeWeapon = weaponCatalogIndex.coerceIn(0, 255)
        synchronized(stateLock) {
            localActiveSlot = safeSlot
            localWeaponIndex = safeWeapon
            if (role == Role.HOST || role == Role.OFFLINE) {
                fastPlayerWeapons[0] = safeWeapon
                val p0 = players[0]
                if (p0.active) {
                    p0.activeSlot = safeSlot
                    p0.weaponIndex = safeWeapon
                }
            }
        }
    }

    fun setLocalLoadout(snapshot: LoadoutPrefs.LoadoutSnapshot) {
        setLocalProfile(snapshot.toWeaponsSnapshot(), snapshot.toSkinSnapshot())
    }

    private fun encodeBoundedUtf8(value: String, dst: ByteArray, maxLen: Int): Int {
        val raw = value.toByteArray(Charsets.UTF_8)
        val len = raw.size.coerceAtMost(maxLen)
        if (len > 0) {
            System.arraycopy(raw, 0, dst, 0, len)
        }
        return len
    }

    // Respawn handoff from network thread to GL thread (primitive fields only)
    private var pendingRespawn: Boolean = false
    private var respawnX: Float = 0f
    private var respawnZ: Float = 0f
    private var respawnYaw: Float = 0f

    // Shared mutable player roster guarded by stateLock (zero allocations)
    private val stateLock: Any = Any()
    private val players: Array<PlayerState> = Array(PlayerState.MAX_PLAYERS) { PlayerState() }
    private val clientAddresses: Array<InetAddress?> = arrayOfNulls(PlayerState.MAX_PLAYERS)
    private val clientPorts: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val matchState: MatchState = MatchState()
    private val teamMatchController: TeamMatchController = TeamMatchController()
    private val fastPlayerTeams: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val fastPlayerWeapons: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val hostRespawnScratch: FloatArray = FloatArray(3)
    private val clientClampScratch: FloatArray = FloatArray(3)
    private val parsedIdsScratch: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private var respawnSeedCounter: Int = 0
    private var offlineTimerAccumSec: Float = 0f
    private var localSpawnShieldUntilMs: Long = 0L

    // Estado del marcador autoritativo / cacheado y killfeed preasignado (cero allocations)
    private val latestScoreboard: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val recvScoreboardSnap: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val recvKillEvent: LanProtocol.KillEventMessage = LanProtocol.KillEventMessage()
    private val recvRoundEnd: LanProtocol.RoundEndMessage = LanProtocol.RoundEndMessage()
    private val killFeedEvents: Array<LanProtocol.KillEventMessage> =
        Array(MAX_KILL_FEED) { LanProtocol.KillEventMessage() }
    private var killFeedCount: Int = 0
    private var killFeedHead: Int = 0
    private var lastScoreboardSeq: Int = 0
    private var hasScoreboardSeq: Boolean = false
    private var lastKillEventSeq: Int = 0
    private var hasKillEventSeq: Boolean = false
    private var lastRoundEndSeq: Int = 0
    private var hasRoundEndSeq: Boolean = false

    @Volatile
    private var scoreboardDirty: Boolean = false
    @Volatile
    private var roundEndBurstPending: Boolean = false
    private var roundEndBurstIsFinal: Boolean = true
    private var roundEndBurstWinnerTeam: Int = GameMode.TEAM_NONE
    private var roundEndBurstReason: Int = MatchState.END_REASON_KILL_LIMIT
    private var roundEndBurstRoundNumber: Int = 1
    private var pendingKillValid: Boolean = false
    private var pendingKillKillerId: Int = -1
    private var pendingKillVictimId: Int = -1
    private var pendingKillWeaponId: Int = 0
    private var pendingKillHeadshot: Boolean = false
    private var pendingKillIsFinish: Boolean = false
    private var pendingKillIsKnock: Boolean = false

    // Local player state written by GL thread and read by network thread
    private var localX: Float = SPAWN_X[0]
    private var localY: Float = 0f
    private var localZ: Float = SPAWN_Z[0]
    private var localYaw: Float = SPAWN_YAW[0]
    private var localPitch: Float = 0f
    private var localPosture: Int = PlayerState.POSTURE_STAND
    private var pendingLocalShot: Boolean = false
    private var pendingHitTargetId: Int = NO_TARGET
    private var pendingDamage: Int = PlayerState.DAMAGE_PER_SHOT

    // Active sockets
    @Volatile
    private var gameSocket: DatagramSocket? = null

    @Volatile
    private var discoverySocket: DatagramSocket? = null

    // Worker threads
    private var recvThread: Thread? = null
    private var tickThread: Thread? = null
    private var discThread: Thread? = null

    // Pre-allocated buffers and DatagramPackets reused on every tick
    private val recvBytes: ByteArray = ByteArray(RECV_BUFFER_SIZE)
    private val recvBuffer: ByteBuffer = ByteBuffer.wrap(recvBytes).order(ByteOrder.BIG_ENDIAN)
    private val recvPacket: DatagramPacket = DatagramPacket(recvBytes, recvBytes.size)

    private val sendBytes: ByteArray = ByteArray(SEND_BUFFER_SIZE)
    private val sendBuffer: ByteBuffer = ByteBuffer.wrap(sendBytes).order(ByteOrder.BIG_ENDIAN)
    private val sendPacket: DatagramPacket = DatagramPacket(sendBytes, 0)

    // Separate tiny packets so recvThread never races with tickThread's sendBuffer
    private val ctrlRespBytes: ByteArray = ByteArray(96)
    private val ctrlRespBuffer: ByteBuffer = ByteBuffer.wrap(ctrlRespBytes).order(ByteOrder.BIG_ENDIAN)
    private val ctrlRespPacket: DatagramPacket = DatagramPacket(ctrlRespBytes, 0)

    // Buffers dedicados para eventos de sesión (LEAVE_REQ / PLAYER_LEFT / ROOM_CLOSED), cero allocs
    private val recvEventMsg: LanProtocol.SessionEventMessage = LanProtocol.SessionEventMessage()
    private val sessionEventBytes: ByteArray = ByteArray(LanProtocol.SESSION_EVENT_BYTES)
    private val sessionEventBuffer: ByteBuffer = ByteBuffer.wrap(sessionEventBytes).order(ByteOrder.BIG_ENDIAN)
    private val sessionEventPacket: DatagramPacket = DatagramPacket(sessionEventBytes, LanProtocol.SESSION_EVENT_BYTES)
    private val closeBurstBytes: ByteArray = ByteArray(LanProtocol.SESSION_EVENT_BYTES)
    private val closeBurstBuffer: ByteBuffer = ByteBuffer.wrap(closeBurstBytes).order(ByteOrder.BIG_ENDIAN)
    private val closeBurstPacket: DatagramPacket = DatagramPacket(closeBurstBytes, LanProtocol.SESSION_EVENT_BYTES)
    private val pongBytes: ByteArray = ByteArray(LanProtocol.NET_PONG_BYTES)
    private val pongBuffer: ByteBuffer = ByteBuffer.wrap(pongBytes).order(ByteOrder.BIG_ENDIAN)
    private val pongPacket: DatagramPacket = DatagramPacket(pongBytes, LanProtocol.NET_PONG_BYTES)

    private val scoreboardBytes: ByteArray = ByteArray(LanProtocol.SCOREBOARD_MAX_BYTES)
    private val scoreboardBuffer: ByteBuffer = ByteBuffer.wrap(scoreboardBytes).order(ByteOrder.BIG_ENDIAN)
    private val scoreboardPacket: DatagramPacket = DatagramPacket(scoreboardBytes, 0)

    private val killEventBytes: ByteArray = ByteArray(LanProtocol.KILL_EVENT_BYTES)
    private val killEventBuffer: ByteBuffer = ByteBuffer.wrap(killEventBytes).order(ByteOrder.BIG_ENDIAN)
    private val killEventPacket: DatagramPacket = DatagramPacket(killEventBytes, LanProtocol.KILL_EVENT_BYTES)

    private val roundEndBytes: ByteArray = ByteArray(LanProtocol.ROUND_END_BYTES)
    private val roundEndBuffer: ByteBuffer = ByteBuffer.wrap(roundEndBytes).order(ByteOrder.BIG_ENDIAN)
    private val roundEndPacket: DatagramPacket = DatagramPacket(roundEndBytes, LanProtocol.ROUND_END_BYTES)

    private val hitReportBytes: ByteArray = ByteArray(LanProtocol.HIT_REPORT_BYTES)
    private val hitReportBuffer: ByteBuffer = ByteBuffer.wrap(hitReportBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitReportPacket: DatagramPacket = DatagramPacket(hitReportBytes, LanProtocol.HIT_REPORT_BYTES)

    private val hitConfirmBytes: ByteArray = ByteArray(LanProtocol.HIT_CONFIRM_BYTES)
    private val hitConfirmBuffer: ByteBuffer = ByteBuffer.wrap(hitConfirmBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitConfirmPacket: DatagramPacket = DatagramPacket(hitConfirmBytes, LanProtocol.HIT_CONFIRM_BYTES)

    private val lastHitSeqs: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val hasHitSeq: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private var localHitSeq: Int = 0
    private val hostHitValidationScratch: CombatSystem.HostHitValidation = CombatSystem.HostHitValidation()
    private var hasConfirmedClientHitSeq: Boolean = false
    private var lastConfirmedClientHitSeq: Int = 0

    // Estado unificado de hitmarkers (fuente única para offline, host y confirmaciones UDP)
    private val hitMarkerLock: Any = Any()
    private val _hitEventSeq: AtomicInteger = AtomicInteger(0)
    val hitEventSeq: Int get() = _hitEventSeq.get()

    @Volatile
    var lastHitKind: HitKind = HitKind.NONE
        private set

    @Volatile
    var hitExpireAtMs: Long = 0L
        private set

    private val candidateHashBytes: ByteArray = ByteArray(LanProtocol.SHA256_BYTES)

    // Gestor de secuenciación, interpolación, RTT/jitter y cierre idempotente (cero allocations por frame)
    private val udpLan: UdpLanManager = UdpLanManager()

    val isSessionClosed: Boolean get() = udpLan.isClosed
    val rttMs: Int get() = udpLan.rttMs
    val jitterMs: Float get() = udpLan.jitterMs
    val droppedPackets: Int get() = udpLan.droppedPackets
    val outOfOrderPackets: Int get() = udpLan.outOfOrderPackets

    fun setInterpDelayMs(delayMs: Long) {
        udpLan.interpDelayMs = delayMs.coerceIn(0L, 400L)
    }

    fun getInterpDelayMs(): Long = udpLan.interpDelayMs

    fun sampleInterpolatedPlayers(dst: Array<PlayerState>, nowMs: Long): Int {
        if (udpLan.isClosed) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                dst[i].active = false
            }
            return 0
        }
        return udpLan.sampleAll(dst, localPlayerId, nowMs)
    }

    fun consumeLocalCorrection(outDelta: FloatArray): Boolean {
        if (udpLan.isClosed) return false
        return udpLan.consumeLocalCorrection(outDelta)
    }

    private fun stopWorkersAndClearEndpoints() {
        running = false
        gameSocket = null
        discoverySocket = null
        hostAddress = null
        val rThread = recvThread
        val tThread = tickThread
        val dThread = discThread
        recvThread = null
        tickThread = null
        discThread = null
        rThread?.interrupt()
        tThread?.interrupt()
        dThread?.interrupt()
    }

    private fun broadcastRoomClosedBurst(sock: DatagramSocket, seq: Int, reason: Int) {
        val len = LanProtocol.writeRoomClosed(closeBurstBuffer, 0, seq, reason)
        closeBurstPacket.length = len
        for (i in 1 until PlayerState.MAX_PLAYERS) {
            val addr: InetAddress?
            val port: Int
            synchronized(stateLock) {
                addr = clientAddresses[i]
                port = clientPorts[i]
            }
            if (addr != null && port > 0) {
                try {
                    closeBurstPacket.address = addr
                    closeBurstPacket.port = port
                    sock.send(closeBurstPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private val eventSendLock: Any = Any()

    private fun broadcastPlayerLeft(sock: DatagramSocket, leftPlayerId: Int, reason: Int) {
        val seq = udpLan.nextOutgoingSeq()
        synchronized(eventSendLock) {
            val len = LanProtocol.writePlayerLeft(sessionEventBuffer, leftPlayerId, seq, reason)
            sessionEventPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (i == leftPlayerId) continue
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        sessionEventPacket.address = addr
                        sessionEventPacket.port = port
                        sock.send(sessionEventPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private val discRecvBytes: ByteArray = ByteArray(160)
    private val discRecvPacket: DatagramPacket = DatagramPacket(discRecvBytes, discRecvBytes.size)

    private val beaconBytes: ByteArray = ByteArray(128)
    private val beaconPacket: DatagramPacket = DatagramPacket(beaconBytes, 0)
    private var beaconLength: Int = 0

    private val broadcastTargets: Array<InetAddress?> = arrayOfNulls(MAX_BROADCAST_TARGETS)
    private var broadcastTargetCount: Int = 0

    // Client endpoint pointing to host
    @Volatile
    private var hostAddress: InetAddress? = null

    @Volatile
    private var targetHostPort: Int = HOST_PORT
    private var lastHostPacketMs: Long = 0L

    init {
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi != null) {
            multicastLock = wifi.createMulticastLock("FARArenaFPS:LanDiscovery").apply {
                setReferenceCounted(false)
            }
        }
        resetRosterLocked()
    }

    fun getPlayerTeam(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_PLAYERS) fastPlayerTeams[playerId] else GameMode.TEAM_NONE
    }

    fun getPlayerWeaponIndex(playerId: Int): Int {
        return if (playerId in 0 until PlayerState.MAX_PLAYERS) fastPlayerWeapons[playerId] else 0
    }

    fun isTeammate(playerId: Int): Boolean {
        if (!gameMode.allowsTeams || playerId !in 0 until PlayerState.MAX_PLAYERS) return false
        val myTeam = localTeam
        if (myTeam == GameMode.TEAM_NONE) return false
        return fastPlayerTeams[playerId] == myTeam
    }

    fun snapshotMatchState(out: MatchState) {
        synchronized(stateLock) {
            out.copyFrom(matchState)
        }
    }

    /**
     * Copia el último snapshot de marcador sin asignar memoria.
     */
    fun snapshotScoreboard(dst: LanProtocol.ScoreboardSnapMessage) {
        synchronized(stateLock) {
            if (role == Role.CLIENT && latestScoreboard.entryCount > 0) {
                dst.seq = latestScoreboard.seq
                dst.gameModeCode = latestScoreboard.gameModeCode
                dst.phase = matchState.phase
                dst.killLimit = matchState.killLimit
                dst.alphaScore = matchState.alphaScore
                dst.bravoScore = matchState.bravoScore
                dst.remainingSeconds = remainingRoundSeconds.coerceAtLeast(0)
                dst.currentRound = matchState.currentRound
                dst.roundsToWin = matchState.roundsToWin
                dst.phaseRemainingMs = matchState.phaseRemainingMs
                dst.entryCount = latestScoreboard.entryCount
                for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                    val src = latestScoreboard.entries[i]
                    val d = dst.entries[i]
                    if (i < dst.entryCount && src.active) {
                        d.active = true
                        d.playerId = src.playerId
                        d.team = src.team
                        d.kills = src.kills
                        d.deaths = src.deaths
                        d.alive = src.alive
                        d.shieldActive = src.shieldActive
                        d.activeSlot = src.activeSlot
                        d.weaponIndex = src.weaponIndex
                        d.lifeState = src.lifeState
                        d.bleedPct = src.bleedPct
                        d.revivePct = src.revivePct
                    } else {
                        d.reset()
                    }
                }
            } else {
                dst.seq = 0
                dst.gameModeCode = matchState.gameMode.wireCode
                dst.phase = matchState.phase
                dst.killLimit = matchState.killLimit
                dst.alphaScore = matchState.alphaScore
                dst.bravoScore = matchState.bravoScore
                dst.remainingSeconds = remainingRoundSeconds.coerceAtLeast(0)
                dst.currentRound = matchState.currentRound
                dst.roundsToWin = matchState.roundsToWin
                dst.phaseRemainingMs = matchState.phaseRemainingMs
                var count = 0
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[i]
                    if (!p.active) continue
                    val d = dst.entries[count++]
                    d.active = true
                    d.playerId = p.id
                    d.team = p.team
                    d.kills = matchState.playerKills[p.id]
                    d.deaths = matchState.playerDeaths[p.id]
                    d.alive = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code
                    d.shieldActive = p.shieldActive
                    d.activeSlot = p.activeSlot
                    d.weaponIndex = p.weaponIndex
                    d.lifeState = p.lifeState
                    d.bleedPct = p.bleedPct
                    d.revivePct = p.revivePct
                }
                dst.entryCount = count
                for (i in count until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                    dst.entries[i].reset()
                }
            }
        }
    }

    /**
     * Copia los 4 indicadores de estado del equipo local sin asignar memoria.
     */
    fun copySquadStatus(
        outIds: IntArray,
        outHps: IntArray,
        outLifeStates: IntArray,
        outBleedPcts: IntArray,
        outRevivePcts: IntArray
    ): Int {
        synchronized(stateLock) {
            val myTeam = localTeam
            if (!matchState.gameMode.allowsTeams || myTeam == GameMode.TEAM_NONE) return 0
            val maxOut = minOf(TeamMatchController.MAX_TEAM_SIZE, outIds.size)
            var count = 0
            val myId = localPlayerId
            if (myId in 0 until PlayerState.MAX_PLAYERS && players[myId].active && count < maxOut) {
                val me = players[myId]
                outIds[count] = me.id
                outHps[count] = me.hp
                outLifeStates[count] = me.lifeState
                outBleedPcts[count] = me.bleedPct
                outRevivePcts[count] = me.revivePct
                count++
            }
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                if (count >= maxOut) break
                if (i == myId) continue
                val p = players[i]
                if (!p.active || p.team != myTeam) continue
                outIds[count] = p.id
                outHps[count] = p.hp
                outLifeStates[count] = p.lifeState
                outBleedPcts[count] = p.bleedPct
                outRevivePcts[count] = p.revivePct
                count++
            }
            return count
        }
    }

    fun setLocalReviveHeld(held: Boolean) {
        localReviveHeld = held
        if (role == Role.HOST) {
            synchronized(stateLock) {
                val p0 = players[0]
                p0.wantRevive = held && p0.isAlive()
            }
        }
    }

    /**
     * Copia los eventos recientes de baja del más nuevo al más antiguo sin asignar memoria.
     */
    fun copyKillFeed(outEvents: Array<LanProtocol.KillEventMessage>): Int {
        synchronized(stateLock) {
            val count = killFeedCount.coerceAtMost(outEvents.size)
            for (i in 0 until count) {
                val idx = (killFeedHead - 1 - i + MAX_KILL_FEED * 2) % MAX_KILL_FEED
                val src = killFeedEvents[idx]
                val d = outEvents[i]
                d.seq = src.seq
                d.killerId = src.killerId
                d.victimId = src.victimId
                d.weaponId = src.weaponId
                d.isHeadshot = src.isHeadshot
                d.isFinish = src.isFinish
                d.isKnock = src.isKnock
            }
            return count
        }
    }

    private fun pushKillFeedLocked(
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        seq: Int,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ) {
        val slot = killFeedEvents[killFeedHead]
        slot.seq = seq
        slot.killerId = killerId
        slot.victimId = victimId
        slot.weaponId = weaponId
        slot.isHeadshot = isHeadshot
        slot.isFinish = isFinish
        slot.isKnock = isKnock
        killFeedHead = (killFeedHead + 1) % MAX_KILL_FEED
        if (killFeedCount < MAX_KILL_FEED) {
            killFeedCount++
        }
        killFeedVersion++
    }

    fun clearLocalSpawnShield() {
        synchronized(stateLock) {
            localSpawnShieldUntilMs = 0L
            localShieldActive = false
            localShieldRemainingMs = 0
            if (role == Role.HOST || role == Role.OFFLINE) {
                SpawnManager.cancelShield(players[0])
                scoreboardDirty = true
            }
        }
    }

    fun refreshLocalSpawnShield(nowMs: Long) {
        val rem = SpawnManager.computeRemainingMs(localSpawnShieldUntilMs, nowMs)
        if (rem <= 0 && localSpawnShieldUntilMs > 0L) {
            localSpawnShieldUntilMs = 0L
        }
        localShieldRemainingMs = rem
        localShieldActive = rem > 0
        if (role == Role.OFFLINE) {
            synchronized(stateLock) {
                if (rem > 0) {
                    players[0].spawnShieldRemainingMs = rem
                    players[0].shieldActive = true
                } else {
                    SpawnManager.cancelShield(players[0])
                }
            }
        }
    }

    private fun syncPublishedMatchStatsLocked() {
        gameMode = matchState.gameMode
        matchPhase = matchState.phase
        killLimit = matchState.killLimit
        alphaScore = matchState.alphaScore
        bravoScore = matchState.bravoScore
        currentRoundNumber = matchState.currentRound
        roundsToWin = matchState.roundsToWin
        phaseRemainingMs = matchState.phaseRemainingMs
        winnerTeam = matchState.winnerTeam
        winnerPlayerId = matchState.winnerPlayerId
        roundEndReason = matchState.endReason
        roundBannerTeam = matchState.lastRoundWinnerTeam
        val myId = localPlayerId
        if (myId in 0 until PlayerState.MAX_PLAYERS) {
            localTeam = matchState.playerTeams[myId]
            localKills = matchState.playerKills[myId]
            localDeaths = matchState.playerDeaths[myId]
            localLifeState = players[myId].lifeState
            localBleedPct = players[myId].bleedPct
            localRevivePct = players[myId].revivePct
        }
    }

    private fun updateLocalRevivePromptLocked() {
        if (!matchState.gameMode.isRoundBased || matchState.phase != MatchState.PHASE_ACTIVE) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        val myId = localPlayerId
        if (myId !in 0 until PlayerState.MAX_PLAYERS) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        val me = players[myId]
        if (!me.active || me.lifeState != PlayerLifeState.ALIVE.code || me.hp <= 0 || me.team == GameMode.TEAM_NONE) {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
            return
        }
        var bestId = -1
        var bestRevPct = 0
        var bestDistSq = PlayerLifeState.REVIVE_RADIUS_SQ
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            if (i == myId) continue
            val mate = players[i]
            if (!mate.active || mate.team != me.team) continue
            if (mate.lifeState != PlayerLifeState.KNOCKED.code) continue
            val dx = mate.x - me.x
            val dy = mate.y - me.y
            val dz = mate.z - me.z
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq <= bestDistSq) {
                bestDistSq = distSq
                bestId = mate.id
                bestRevPct = mate.revivePct
            }
        }
        if (bestId >= 0) {
            canReviveTeammate = true
            reviveTargetPlayerId = bestId
            nearbyTeammateRevivePct = bestRevPct
        } else {
            canReviveTeammate = false
            reviveTargetPlayerId = -1
            nearbyTeammateRevivePct = 0
        }
    }

    fun stepOfflineTimer(dtSec: Float) {
        if (role != Role.OFFLINE || matchPhase == MatchState.PHASE_ENDED) return
        val now = System.currentTimeMillis()
        refreshLocalSpawnShield(now)
        val dtMs = (dtSec * 1000f).toLong().coerceIn(0L, 100L)
        if (matchState.gameMode.isRoundBased) {
            synchronized(stateLock) {
                if (matchState.phase == MatchState.PHASE_ACTIVE) {
                    offlineTimerAccumSec += dtSec
                    if (offlineTimerAccumSec >= 1.0f) {
                        offlineTimerAccumSec -= 1.0f
                        remainingRoundSeconds = (remainingRoundSeconds - 1).coerceAtLeast(0)
                    }
                }
                val tEvent = teamMatchController.stepTick(dtMs, remainingRoundSeconds, players, matchState)
                for (k in 0 until tEvent.bleedElimCount) {
                    pushKillFeedLocked(
                        tEvent.bleedKillerIds[k],
                        tEvent.bleedVictimIds[k],
                        tEvent.bleedWeaponIds[k],
                        tEvent.bleedHeadshots[k],
                        killFeedVersion + 1,
                        isFinish = true
                    )
                    scoreboardVersion++
                }
                if (tEvent.prepEnded) {
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        if (players[i].active) {
                            SpawnManager.cancelShield(players[i])
                        }
                    }
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                    scoreboardVersion++
                }
                if (tEvent.roundEnded) {
                    roundBannerCompletedRound = tEvent.completedRoundNumber
                    roundBannerTeam = tEvent.roundWinnerTeam
                    scoreboardVersion++
                }
                if (tEvent.startNextRound) {
                    remainingRoundSeconds = roundMinutes * 60
                    offlineTimerAccumSec = 0f
                    respawnSeedCounter++
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        SpawnManager.selectSafeSpawn(i, matchState.gameMode, p.team, players, respawnSeedCounter + i, hostRespawnScratch, mapId)
                        p.x = hostRespawnScratch[0]
                        p.y = 0f
                        p.z = hostRespawnScratch[1]
                        p.yaw = hostRespawnScratch[2]
                        p.pitch = 0f
                        SpawnManager.cancelShield(p)
                        if (i == 0) {
                            localHp = p.hp
                            localLifeState = p.lifeState
                            localBleedPct = 0
                            localRevivePct = 0
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                            pendingRespawn = true
                            respawnX = p.x
                            respawnZ = p.z
                            respawnYaw = p.yaw
                        }
                    }
                    scoreboardVersion++
                }
                updateLocalRevivePromptLocked()
                syncPublishedMatchStatsLocked()
            }
            return
        }

        offlineTimerAccumSec += dtSec
        if (offlineTimerAccumSec >= 1.0f) {
            offlineTimerAccumSec -= 1.0f
            val rem = (remainingRoundSeconds - 1).coerceAtLeast(0)
            remainingRoundSeconds = rem
            if (rem <= 0) {
                synchronized(stateLock) {
                    matchState.evaluateTimeExpired(0)
                    syncPublishedMatchStatsLocked()
                    scoreboardVersion++
                }
            }
        }
    }

    fun applyOfflineBotHit(
        damage: Int,
        weaponIndex: Int = localWeaponIndex,
        isHeadshot: Boolean = false,
        isMelee: Boolean = false
    ): Int {
        if (role != Role.OFFLINE) return 0
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return 0
            val bot = players[1]
            if (!bot.active) return 0
            if (matchState.gameMode.isRoundBased) {
                val outcome = teamMatchController.applyAuthoritativeDamage(
                    attackerId = 0,
                    target = bot,
                    damage = damage,
                    weaponIndex = weaponIndex,
                    isHeadshot = isHeadshot,
                    isMelee = isMelee,
                    matchState = matchState
                )
                if (outcome.knocked) {
                    pushKillFeedLocked(0, 1, weaponIndex, isHeadshot, killFeedVersion + 1, isFinish = false, isKnock = true)
                    scoreboardVersion++
                }
                if (outcome.finished) {
                    players[0].kills = matchState.playerKills[0]
                    bot.deaths = matchState.playerDeaths[1]
                    pushKillFeedLocked(0, 1, weaponIndex, isHeadshot, killFeedVersion + 1, isFinish = true, isKnock = false)
                    scoreboardVersion++
                }
                syncPublishedMatchStatsLocked()
                return outcome.appliedDamage
            } else {
                val applied = damage.coerceAtMost(bot.hp.coerceAtLeast(0))
                bot.hp = (bot.hp - applied).coerceAtLeast(0)
                if (bot.hp <= 0) {
                    matchState.recordKill(0, 1)
                    players[0].kills = matchState.playerKills[0]
                    bot.deaths = matchState.playerDeaths[1]
                    pushKillFeedLocked(0, 1, weaponIndex, isHeadshot, killFeedVersion + 1)
                    scoreboardVersion++
                    syncPublishedMatchStatsLocked()
                }
                return applied
            }
        }
    }

    fun recordOfflineKill(
        killerId: Int,
        victimId: Int,
        weaponIndex: Int = localWeaponIndex,
        isHeadshot: Boolean = false
    ) {
        if (role != Role.OFFLINE) return
        synchronized(stateLock) {
            if (matchState.isEnded()) return
            matchState.recordKill(killerId, victimId)
            if (killerId in 0 until PlayerState.MAX_PLAYERS) {
                players[killerId].kills = matchState.playerKills[killerId]
            }
            if (victimId in 0 until PlayerState.MAX_PLAYERS) {
                players[victimId].deaths = matchState.playerDeaths[victimId]
            }
            pushKillFeedLocked(killerId, victimId, weaponIndex, isHeadshot, killFeedVersion + 1)
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    fun updateOfflineBotStatus(hp: Int, shieldActive: Boolean, lifeState: Int = PlayerLifeState.ALIVE.code, posture: Int = PlayerState.POSTURE_STAND) {
        if (role != Role.OFFLINE) return
        synchronized(stateLock) {
            players[1].hp = hp
            players[1].shieldActive = shieldActive
            players[1].lifeState = lifeState
            players[1].posture = posture
            if (lifeState == PlayerLifeState.ALIVE.code) {
                players[1].knockedHp = 0
                players[1].bleedPct = 0
                players[1].revivePct = 0
            }
        }
    }

    fun syncOfflineBotVital(dst: PlayerState) {
        if (role != Role.OFFLINE) return
        synchronized(stateLock) {
            val bot = players[1]
            dst.hp = bot.hp
            dst.lifeState = bot.lifeState
            dst.posture = bot.posture
            dst.shieldActive = bot.shieldActive
            dst.bleedPct = bot.bleedPct
            dst.revivePct = bot.revivePct
        }
    }

    fun startOffline(
        skinId: Int = 0,
        weaponDamage: Int = PlayerState.DAMAGE_PER_SHOT,
        roundMins: Int = 5,
        mode: GameMode = GameMode.FFA_SKIRMISH,
        customKillLimit: Int = mode.defaultKillLimit,
        selectedMap: MapId = MapId.ARENA_CORE
    ) {
        stop()
        udpLan.beginSession(isHost = false, isClient = false)
        role = Role.OFFLINE
        localPlayerId = 0
        localSkinId = skinId
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        connectedCount = 2
        roundMinutes = roundMins.coerceIn(1, 30)
        remainingRoundSeconds = roundMinutes * 60
        offlineTimerAccumSec = 0f
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        hostIpText = "Local"
        statusText = "Práctica ${mode.shortLabel} · ${selectedMap.shortLabel}"
        joinDeniedMessage = null
        sessionEndedMessage = null

        val myTeam = if (mode.allowsTeams) GameMode.TEAM_ALPHA else GameMode.TEAM_NONE
        val botTeam = if (mode.allowsTeams) GameMode.TEAM_BRAVO else GameMode.TEAM_NONE
        val spawn = ArenaMapData.initialSpawnFor(0, mode, myTeam, selectedMap)
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            resetRosterLocked()
            matchState.reset(mode, customKillLimit)
            if (mode.isRoundBased) {
                teamMatchController.resetMatch(matchState, customKillLimit)
            }
            matchState.setPlayerTeam(0, myTeam)
            matchState.setPlayerTeam(1, botTeam)
            fastPlayerTeams[0] = myTeam
            fastPlayerTeams[1] = botTeam

            val p0 = players[0]
            p0.set(0, true, spawn.x, 0f, spawn.z, spawn.yaw, 0f, PlayerState.MAX_HP, false, skinId, localArmModel)
            p0.team = myTeam
            p0.activeSlot = localActiveSlot
            p0.weaponIndex = localWeaponIndex
            fastPlayerWeapons[0] = localWeaponIndex
            SpawnManager.activateShield(p0, now)
            localSpawnShieldUntilMs = p0.spawnShieldUntilMs
            localShieldActive = true
            localShieldRemainingMs = p0.spawnShieldRemainingMs

            val p1 = players[1]
            p1.set(1, true, 0f, 0f, -2.6f, 0f, 0f, PlayerState.MAX_HP, false)
            p1.team = botTeam
            p1.weaponIndex = 0
            fastPlayerWeapons[1] = 0
            p1.shieldActive = true

            scoreboardVersion++
            syncPublishedMatchStatsLocked()
            localX = spawn.x
            localY = 0f
            localZ = spawn.z
            localYaw = spawn.yaw
            localPitch = 0f
            pendingRespawn = true
            respawnX = spawn.x
            respawnZ = spawn.z
            respawnYaw = spawn.yaw
        }
    }

    fun startHost(
        name: String,
        roundMins: Int,
        passwordHashHex: String,
        skinId: Int,
        weaponDamage: Int,
        port: Int = HOST_PORT,
        mode: GameMode = GameMode.FFA_SKIRMISH,
        customKillLimit: Int = mode.defaultKillLimit,
        selectedMap: MapId = MapId.ARENA_CORE
    ) {
        stop()
        acquireMulticastLock()
        udpLan.beginSession(isHost = true, isClient = false)
        running = true
        role = Role.HOST
        localPlayerId = 0
        localSkinId = skinId
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        connectedCount = 1
        roomName = GamePrefs.sanitizeRoomName(name)
        hostListenPort = port
        roundMinutes = roundMins.coerceIn(1, 30)
        remainingRoundSeconds = roundMinutes * 60
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        roomPasswordHash = GamePrefs.hexToBytes(passwordHashHex)
        roomHasPassword = roomPasswordHash.size == SHA256_BYTES
        hostIpText = resolveLocalIpv4()
        statusText = if (roomHasPassword) {
            "${mode.shortLabel} · ${selectedMap.shortLabel} Privada $hostIpText"
        } else {
            "${mode.shortLabel} · ${selectedMap.shortLabel} $hostIpText"
        }
        joinDeniedMessage = null
        sessionEndedMessage = null

        udpLan.attachTransport(
            gameSocket = null,
            discoverySocket = null,
            multicastLock = multicastLock,
            localPlayerId = 0,
            hostAddr = null,
            hostPort = port,
            onStopSession = { stopWorkersAndClearEndpoints() },
            onBroadcastRoomClosed = { sock, seq, reason -> broadcastRoomClosedBurst(sock, seq, reason) }
        )

        val hostTeam = if (mode.allowsTeams) GameMode.TEAM_ALPHA else GameMode.TEAM_NONE
        val hostSpawn = ArenaMapData.initialSpawnFor(0, mode, hostTeam, selectedMap)
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            resetRosterLocked()
            matchState.reset(mode, customKillLimit)
            if (mode.isRoundBased) {
                teamMatchController.resetMatch(matchState, customKillLimit)
            }
            matchState.setPlayerTeam(0, hostTeam)
            fastPlayerTeams[0] = hostTeam
            val p0 = players[0]
            p0.set(0, true, hostSpawn.x, 0f, hostSpawn.z, hostSpawn.yaw, 0f, PlayerState.MAX_HP, false, skinId, localArmModel)
            p0.team = hostTeam
            p0.activeSlot = localActiveSlot
            p0.weaponIndex = localWeaponIndex
            fastPlayerWeapons[0] = localWeaponIndex
            p0.lastSeenMs = now
            SpawnManager.activateShield(p0, now)
            localSpawnShieldUntilMs = p0.spawnShieldUntilMs
            localShieldActive = true
            localShieldRemainingMs = p0.spawnShieldRemainingMs
            scoreboardDirty = true
            roundEndBurstPending = false
            pendingKillValid = false
            syncPublishedMatchStatsLocked()
            localX = hostSpawn.x
            localY = 0f
            localZ = hostSpawn.z
            localYaw = hostSpawn.yaw
            localPitch = 0f
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
            pendingRespawn = true
            respawnX = hostSpawn.x
            respawnZ = hostSpawn.z
            respawnYaw = hostSpawn.yaw
        }

        refreshLocalSkinHashIndex()
        recvThread = Thread({ runHostReceiveLoop() }, "FarArena-HostRecv").apply {
            isDaemon = true
            start()
        }
        tickThread = Thread({ runHostTickLoop() }, "FarArena-HostTick").apply {
            isDaemon = true
            start()
        }
    }

    fun startClient(
        manualHostIp: String?,
        hostPort: Int,
        passwordHashHex: String,
        skinId: Int,
        weaponDamage: Int,
        mode: GameMode = GameMode.FFA_SKIRMISH,
        selectedMap: MapId = MapId.ARENA_CORE
    ) {
        stop()
        acquireMulticastLock()
        udpLan.beginSession(isHost = false, isClient = true)
        running = true
        role = Role.CLIENT
        localPlayerId = -1
        localSkinId = skinId
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        connectedCount = 0
        targetHostPort = hostPort
        gameMode = mode
        mapId = selectedMap
        ArenaCollider.setActiveMap(selectedMap)
        clientPasswordHash = GamePrefs.hexToBytes(passwordHashHex)
        joinDeniedMessage = null
        sessionEndedMessage = null
        lastHostPacketMs = 0L

        udpLan.attachTransport(
            gameSocket = null,
            discoverySocket = null,
            multicastLock = multicastLock,
            localPlayerId = -1,
            hostAddr = null,
            hostPort = hostPort,
            onStopSession = { stopWorkersAndClearEndpoints() },
            onBroadcastRoomClosed = null
        )

        val cleanIp = manualHostIp?.trim().orEmpty()
        if (cleanIp.isNotEmpty()) {
            hostAddress = null
            hostIpText = cleanIp
            statusText = "Conectando a $cleanIp:$hostPort..."
        } else {
            hostAddress = null
            hostIpText = "Buscando..."
            statusText = "Buscando sala..."
        }

        synchronized(stateLock) {
            resetRosterLocked()
            matchState.reset(mode, mode.defaultKillLimit)
            syncPublishedMatchStatsLocked()
            val defaultSpawn = ArenaMapData.initialSpawnFor(0, mode, GameMode.TEAM_NONE, selectedMap)
            localX = defaultSpawn.x
            localY = 0f
            localZ = defaultSpawn.z
            localYaw = defaultSpawn.yaw
            localPitch = 0f
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
        }

        if (cleanIp.isEmpty()) {
            discThread = Thread({ runClientDiscoveryLoop() }, "FarArena-ClientDisc").apply {
                isDaemon = true
                start()
            }
        }
        tickThread = Thread({ runClientNetworkLoop(cleanIp) }, "FarArena-ClientNet").apply {
            isDaemon = true
            start()
        }
    }

    fun closeSession(reason: Int = if (role == Role.HOST) LanProtocol.REASON_HOST_LEFT else LanProtocol.REASON_VOLUNTARY) {
        if (udpLan.isClosed) {
            stopWorkersAndClearEndpoints()
            releaseMulticastLock()
            return
        }
        udpLan.closeSession(reason)
    }

    fun stop(reason: Int = if (role == Role.HOST) LanProtocol.REASON_HOST_LEFT else LanProtocol.REASON_VOLUNTARY) {
        closeSession(reason)
    }

    fun updateLocalState(
        x: Float,
        y: Float,
        z: Float,
        yaw: Float,
        pitch: Float,
        posture: Int = PlayerState.POSTURE_STAND
    ) {
        val safePosture = posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
        synchronized(stateLock) {
            localX = x
            localY = y
            localZ = z
            localYaw = yaw
            localPitch = pitch
            localPosture = if (localLifeState == PlayerLifeState.KNOCKED.code) {
                PlayerState.POSTURE_KNOCKED
            } else {
                safePosture
            }
            if (role == Role.HOST) {
                val p0 = players[0]
                if (p0.active && p0.hp > 0 && p0.lifeState != PlayerLifeState.ELIMINATED.code) {
                    p0.x = x
                    p0.y = y
                    p0.z = z
                    p0.yaw = yaw
                    p0.pitch = pitch
                    p0.posture = localPosture
                }
            }
        }
    }

    fun recordLocalShot(
        hitTargetId: Int,
        baseDamage: Int = localWeaponDamage,
        hitZone: HitboxZone = HitboxZone.TORSO,
        weaponIndex: Int = localWeaponIndex
    ) {
        if (matchPhase != MatchState.PHASE_ACTIVE) return
        if (localLifeState != PlayerLifeState.ALIVE.code || localHp <= 0) return
        val now = System.currentTimeMillis()
        val safeWeaponIdx = weaponIndex.coerceIn(0, 127)
        val isMelee = safeWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices &&
            WeaponCatalog.ALL_WEAPONS[safeWeaponIdx].isMelee
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return
            // Cancelar escudo de respawn inmediatamente al disparar o atacar
            localSpawnShieldUntilMs = 0L
            localShieldActive = false
            localShieldRemainingMs = 0
            localWeaponIndex = safeWeaponIdx
            if (role == Role.HOST) {
                val p0 = players[0]
                if (!p0.isAlive()) return
                SpawnManager.cancelShield(p0)
                p0.weaponIndex = safeWeaponIdx
                fastPlayerWeapons[0] = safeWeaponIdx
                p0.fired = true
                p0.firedUntilMs = now + MUZZLE_HOLD_MS
                if (hitTargetId in 1 until PlayerState.MAX_PLAYERS && hitZone.isValidHit) {
                    CombatSystem.validateHostHitDetailed(
                        shooter = p0,
                        target = players[hitTargetId],
                        zone = hitZone,
                        reportedBaseDamage = baseDamage,
                        gameMode = matchState.gameMode,
                        nowMs = now,
                        outValidation = hostHitValidationScratch
                    )
                    val kind = hostHitValidationScratch.hitKind
                    val finalDmg = hostHitValidationScratch.appliedDamage
                    if (kind == HitKind.SHIELD) {
                        triggerLocalHitMarker(HitKind.SHIELD)
                    } else if (finalDmg > 0 && kind != HitKind.NONE) {
                        applyHitLocked(hitTargetId, finalDmg, 0, now, safeWeaponIdx, hitZone.isHead, isMelee)
                        triggerLocalHitMarker(kind)
                    }
                }
            } else if (role == Role.CLIENT) {
                pendingLocalShot = true
                pendingHitTargetId = hitTargetId
                val finalClientDmg = DamageConfig.computeDamage(baseDamage, hitZone)
                pendingDamage = if (finalClientDmg > 0) finalClientDmg else baseDamage.coerceIn(1, 100)
            }
        }
        if (role == Role.CLIENT && hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitZone.isValidHit) {
            val wireWeapon = if (isMelee) (safeWeaponIdx or 0x80) else safeWeaponIdx
            sendHitReportPacket(hitTargetId, hitZone, baseDamage, wireWeapon)
        }
    }

    fun triggerLocalHitMarker(kind: HitKind, durationMs: Long = defaultHitMarkerDurationMs(kind)) {
        if (kind == HitKind.NONE) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val safeDur = durationMs.coerceAtLeast(80L)
        synchronized(hitMarkerLock) {
            lastHitKind = kind
            hitExpireAtMs = nowElapsed + safeDur
            _hitEventSeq.incrementAndGet()
        }
    }

    private fun clearLocalHitMarker() {
        synchronized(hitMarkerLock) {
            lastHitKind = HitKind.NONE
            hitExpireAtMs = 0L
            _hitEventSeq.incrementAndGet()
        }
    }

    private fun sendHitReportPacket(targetId: Int, zone: HitboxZone, baseDamage: Int, weaponIndex: Int) {
        val sock = gameSocket ?: return
        val targetHost = hostAddress ?: return
        val myId = localPlayerId
        if (myId !in 1 until PlayerState.MAX_PLAYERS || sock.isClosed) return

        val seq: Int
        synchronized(stateLock) {
            localHitSeq++
            seq = localHitSeq
        }
        try {
            val len = LanProtocol.writeHitReport(
                hitReportBuffer,
                attackerId = myId,
                targetId = targetId,
                zoneCode = zone.code,
                baseDamage = baseDamage.coerceIn(1, DamageConfig.MAX_ALLOWED_BASE_DAMAGE),
                seq = seq,
                weaponIndex = weaponIndex
            )
            hitReportPacket.address = targetHost
            hitReportPacket.port = targetHostPort
            hitReportPacket.length = len
            sock.send(hitReportPacket)
        } catch (_: IOException) {
        }
    }

    fun consumePendingRespawn(outPosYaw: FloatArray): Boolean {
        synchronized(stateLock) {
            if (!pendingRespawn) return false
            outPosYaw[0] = respawnX
            outPosYaw[1] = respawnZ
            outPosYaw[2] = respawnYaw
            pendingRespawn = false
            return true
        }
    }

    fun snapshotPlayers(dst: Array<PlayerState>): Int {
        var count = 0
        synchronized(stateLock) {
            val myId = localPlayerId
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                val src = players[i]
                dst[i].copyFrom(src)
                if (src.active && i != myId) {
                    count++
                }
            }
        }
        return count
    }

    private fun runHostReceiveLoop() {
        val sock: DatagramSocket
        try {
            sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = SOCKET_TIMEOUT_MS
                bind(InetSocketAddress(hostListenPort))
            }
            gameSocket = sock
            udpLan.updateActiveSockets(sock, null)
        } catch (_: SocketException) {
            statusText = "Error puerto UDP $hostListenPort"
            udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
            return
        }

        while (running) {
            try {
                recvPacket.length = recvBytes.size
                sock.receive(recvPacket)
                val len = recvPacket.length
                if (len <= 0) continue

                recvBuffer.position(0)
                recvBuffer.limit(len)
                val pktType = recvBuffer.get().toInt() and 0xFF
                val senderAddr = recvPacket.address
                val senderPort = recvPacket.port
                val now = System.currentTimeMillis()

                when (pktType) {
                    PKT_ROOM_INFO_REQ -> handleRoomInfoRequest(sock, senderAddr, senderPort)
                    PKT_AUTH_CHECK_REQ -> handleAuthCheckRequest(sock, senderAddr, senderPort, len)
                    PKT_JOIN_REQUEST -> handleJoinRequest(sock, senderAddr, senderPort, len, now)
                    PKT_CLIENT_STATE -> {
                        if (len >= LanProtocol.CLIENT_STATE_SEQ_BYTES) {
                            handleClientStatePacket(senderAddr, senderPort, now, true)
                        } else if (len >= CLIENT_STATE_PACKET_BYTES) {
                            handleClientStatePacket(senderAddr, senderPort, now, false)
                        }
                    }
                    PKT_HIT_REPORT -> {
                        if (len >= LanProtocol.HIT_REPORT_BYTES) {
                            handleHitReportPacket(senderAddr, senderPort, now)
                        }
                    }
                    PKT_LEAVE_REQ -> {
                        if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            handleClientLeave(sock, recvEventMsg.playerId, senderAddr, senderPort, recvEventMsg.reason)
                        }
                    }
                }
            } catch (_: SocketTimeoutException) {
                // Periodic wakeup to check running flag
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun handleRoomInfoRequest(sock: DatagramSocket, addr: InetAddress, port: Int) {
        val nameBytes = roomName.toByteArray(Charsets.UTF_8)
        val clampedLen = nameBytes.size.coerceAtMost(48)
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_ROOM_INFO_RESP.toByte())
            ctrlRespBuffer.put(if (roomHasPassword) 1.toByte() else 0.toByte())
            ctrlRespBuffer.put(connectedCount.coerceIn(0, PlayerState.MAX_PLAYERS).toByte())
            ctrlRespBuffer.put(PlayerState.MAX_PLAYERS.toByte())
            ctrlRespBuffer.put(roundMinutes.coerceIn(1, 30).toByte())
            ctrlRespBuffer.put(clampedLen.toByte())
            ctrlRespBuffer.put(nameBytes, 0, clampedLen)
            ctrlRespBuffer.put(gameMode.wireCode.toByte())
            ctrlRespBuffer.put(mapId.wireCode.toByte())

            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = ctrlRespBuffer.position()
            sock.send(ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleAuthCheckRequest(sock: DatagramSocket, addr: InetAddress, port: Int, len: Int) {
        val ok = checkPasswordFromRecvBuffer(len)
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_AUTH_CHECK_RESP.toByte())
            ctrlRespBuffer.put(if (ok) 1.toByte() else 0.toByte())
            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = 2
            sock.send(ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleJoinRequest(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        len: Int,
        now: Long
    ) {
        val hashLen = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
        val passwordOk = verifyPasswordBytes(hashLen, len)
        if (!passwordOk) {
            sendJoinDenied(sock, addr, port, DENY_WRONG_PASSWORD)
            return
        }

        val skinId = if (recvBuffer.remaining() >= 1) {
            (recvBuffer.get().toInt() and 0xFF).coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        } else {
            0
        }

        // Perfil extendido opcional: armModel, weaponId, skinId, customSkinHash
        var remoteArmModel = LanProtocol.ARM_CLASSIC
        var remoteWeaponIdx = 0
        var remoteActiveSlot = 0
        var remoteSkinHash = ""
        if (recvBuffer.remaining() >= 4) {
            remoteArmModel = if ((recvBuffer.get().toInt() and 0xFF) == LanProtocol.ARM_SLIM) {
                LanProtocol.ARM_SLIM
            } else {
                LanProtocol.ARM_CLASSIC
            }
            val wLen = recvBuffer.get().toInt() and 0xFF
            if (wLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= wLen) {
                if (wLen > 0) {
                    recvBuffer.get(profileScratchBytes, 0, wLen)
                    val wId = String(profileScratchBytes, 0, wLen, Charsets.UTF_8)
                    remoteWeaponIdx = WeaponCatalog.indexOfId(wId)
                }
            }
            if (recvBuffer.remaining() >= 1) {
                val sLen = recvBuffer.get().toInt() and 0xFF
                if (sLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= sLen) {
                    if (sLen > 0) {
                        recvBuffer.position(recvBuffer.position() + sLen)
                    }
                }
            }
            if (recvBuffer.remaining() >= 1) {
                val hLen = recvBuffer.get().toInt() and 0xFF
                if (hLen <= LanProtocol.MAX_SKIN_HASH_BYTES && recvBuffer.remaining() >= hLen) {
                    if (hLen > 0) {
                        recvBuffer.get(profileScratchBytes, 0, hLen)
                        remoteSkinHash = String(profileScratchBytes, 0, hLen, Charsets.UTF_8)
                    }
                }
            }
            // Extensión de 3 casillas opcional (secondaryWeaponId, meleeOrPistolId, activeSlot)
            if (recvBuffer.remaining() >= 3) {
                val secLen = recvBuffer.get().toInt() and 0xFF
                if (secLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= secLen) {
                    if (secLen > 0) {
                        recvBuffer.position(recvBuffer.position() + secLen)
                    }
                    if (recvBuffer.remaining() >= 1) {
                        val meleeLen = recvBuffer.get().toInt() and 0xFF
                        if (meleeLen <= LanProtocol.MAX_PROFILE_ID_BYTES && recvBuffer.remaining() >= meleeLen) {
                            if (meleeLen > 0) {
                                recvBuffer.position(recvBuffer.position() + meleeLen)
                            }
                            if (recvBuffer.remaining() >= 1) {
                                remoteActiveSlot = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 2)
                                if (recvBuffer.remaining() >= 1) {
                                    recvBuffer.get() // requestedModeCode opcional
                                    if (recvBuffer.remaining() >= 1) {
                                        recvBuffer.get() // requestedMapId opcional
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Verificación local O(1) no bloqueante de skin remota por hash (fallback seguro a skinId base)
        val hasLocalRemoteSkin = remoteSkinHash.length >= 8 &&
            knownLocalSkinHashes.contains(remoteSkinHash.lowercase())
        val safeFallbackSlot = if (hasLocalRemoteSkin) 0 else -1

        var assignedId = -1
        var assignedTeam = GameMode.TEAM_NONE
        var currentKillLimit = matchState.killLimit
        synchronized(stateLock) {
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (players[i].active &&
                    clientPorts[i] == port &&
                    clientAddresses[i] == addr
                ) {
                    assignedId = i
                    assignedTeam = players[i].team
                    players[i].lastSeenMs = now
                    players[i].skinId = skinId
                    players[i].armModel = remoteArmModel
                    players[i].weaponIndex = remoteWeaponIdx
                    players[i].activeSlot = remoteActiveSlot
                    fastPlayerWeapons[i] = remoteWeaponIdx
                    players[i].customSkinHash = remoteSkinHash
                    players[i].localSkinSlot = safeFallbackSlot
                    break
                }
            }
            if (assignedId == -1) {
                for (i in 1 until PlayerState.MAX_PLAYERS) {
                    if (!players[i].active) {
                        val candidateTeam = if (matchState.gameMode.isRoundBased) {
                            teamMatchController.assignBalancedTeam(players, i)
                        } else if (matchState.gameMode.allowsTeams) {
                            GameMode.balanceTeam(players, i)
                        } else {
                            GameMode.TEAM_NONE
                        }
                        if (matchState.gameMode.allowsTeams && candidateTeam == GameMode.TEAM_NONE) {
                            break
                        }
                        assignedId = i
                        assignedTeam = candidateTeam
                        clientAddresses[i] = addr
                        clientPorts[i] = port
                        respawnSeedCounter++
                        SpawnManager.selectSafeSpawn(
                            playerId = i,
                            mode = matchState.gameMode,
                            playerTeam = assignedTeam,
                            players = players,
                            seedCounter = respawnSeedCounter,
                            outSpawn = hostRespawnScratch,
                            mapId = mapId
                        )
                        players[i].set(
                            id = i,
                            active = true,
                            x = hostRespawnScratch[0],
                            y = 0f,
                            z = hostRespawnScratch[1],
                            yaw = hostRespawnScratch[2],
                            pitch = 0f,
                            hp = PlayerState.MAX_HP,
                            fired = false,
                            skinId = skinId,
                            armModel = remoteArmModel
                        )
                        players[i].team = assignedTeam
                        players[i].kills = 0
                        players[i].deaths = 0
                        players[i].weaponIndex = remoteWeaponIdx
                        players[i].activeSlot = remoteActiveSlot
                        fastPlayerWeapons[i] = remoteWeaponIdx
                        players[i].customSkinHash = remoteSkinHash
                        players[i].localSkinSlot = safeFallbackSlot
                        players[i].lastSeenMs = now
                        players[i].respawnTimer = 0f
                        players[i].firedUntilMs = 0L
                        if (matchState.gameMode.isRoundBased) {
                            teamMatchController.initializeJoinedPlayer(players[i], players, matchState)
                        } else {
                            teamMatchController.resetPlayerForRound(players[i])
                        }
                        if (players[i].lifeState == PlayerLifeState.ALIVE.code) {
                            SpawnManager.activateShield(players[i], now)
                        } else {
                            SpawnManager.cancelShield(players[i])
                        }
                        matchState.clearPlayerSlot(i)
                        matchState.setPlayerTeam(i, assignedTeam)
                        fastPlayerTeams[i] = assignedTeam
                        scoreboardDirty = true
                        scoreboardVersion++
                        break
                    }
                }
            }
            currentKillLimit = matchState.killLimit
            connectedCount = countActiveLocked()
        }

        if (assignedId >= 1) {
            try {
                ctrlRespBuffer.clear()
                ctrlRespBuffer.put(PKT_JOIN_ACK.toByte())
                ctrlRespBuffer.put(assignedId.toByte())
                ctrlRespBuffer.put(roundMinutes.toByte())
                ctrlRespBuffer.put(gameMode.wireCode.toByte())
                ctrlRespBuffer.put(assignedTeam.toByte())
                ctrlRespBuffer.put(currentKillLimit.coerceIn(1, 100).toByte())
                ctrlRespBuffer.put(mapId.wireCode.toByte())
                ctrlRespPacket.address = addr
                ctrlRespPacket.port = port
                ctrlRespPacket.length = ctrlRespBuffer.position()
                sock.send(ctrlRespPacket)
            } catch (_: IOException) {
            }
        } else {
            sendJoinDenied(sock, addr, port, DENY_ROOM_FULL)
        }
    }

    private fun checkPasswordFromRecvBuffer(len: Int): Boolean {
        val hashLen = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
        return verifyPasswordBytes(hashLen, len)
    }

    private fun verifyPasswordBytes(hashLen: Int, packetLen: Int): Boolean {
        if (!roomHasPassword) {
            if (hashLen > 0 && recvBuffer.remaining() >= hashLen) {
                recvBuffer.position(recvBuffer.position() + hashLen)
            }
            return true
        }
        if (hashLen != SHA256_BYTES || packetLen < 2 + SHA256_BYTES || recvBuffer.remaining() < SHA256_BYTES) {
            return false
        }
        recvBuffer.get(candidateHashBytes, 0, SHA256_BYTES)
        return LanProtocol.constantTimeEquals(roomPasswordHash, candidateHashBytes, SHA256_BYTES)
    }

    private fun sendJoinDenied(sock: DatagramSocket, addr: InetAddress, port: Int, reason: Int) {
        try {
            ctrlRespBuffer.clear()
            ctrlRespBuffer.put(PKT_JOIN_DENIED.toByte())
            ctrlRespBuffer.put(reason.toByte())
            ctrlRespPacket.address = addr
            ctrlRespPacket.port = port
            ctrlRespPacket.length = 2
            sock.send(ctrlRespPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleClientStatePacket(addr: InetAddress, port: Int, now: Long, hasSeqHeader: Boolean) {
        val playerId = recvBuffer.get().toInt() and 0xFF
        val seq = if (hasSeqHeader) recvBuffer.int else 0
        val clientTsMs = if (hasSeqHeader) recvBuffer.long else 0L
        val x = recvBuffer.float
        val y = recvBuffer.float
        val z = recvBuffer.float
        val yaw = recvBuffer.float
        val pitch = recvBuffer.float
        val clientHpIgnored = recvBuffer.get().toInt() and 0xFF
        val firedAndTarget = recvBuffer.get().toInt() and 0xFF
        val damage = if (recvBuffer.remaining() >= 1) {
            (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 100)
        } else {
            PlayerState.DAMAGE_PER_SHOT
        }
        val rawPostureByte = if (recvBuffer.remaining() >= 1) (recvBuffer.get().toInt() and 0xFF) else 0
        val posture = (rawPostureByte and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
        val wantRevive = (rawPostureByte and 0x04) != 0
        if (playerId !in 1 until PlayerState.MAX_PLAYERS || clientHpIgnored < 0) return

        // Descartar paquetes duplicados o fuera de orden (seq <= lastSeq)
        if (hasSeqHeader && !udpLan.acceptClientSeq(playerId, seq)) {
            return
        }

        val didFire = (firedAndTarget and 0x80) != 0
        val hitTargetId = firedAndTarget and 0x7F
        val snapHp: Int
        val snapFired: Boolean
        val snapSkinId: Int
        val snapArmModel: Int
        val snapShield: Boolean
        val snapPosture: Int
        val snapLifeState: Int
        val snapBleedPct: Int
        val snapRevivePct: Int

        synchronized(stateLock) {
            val p = players[playerId]
            if (!p.active) return
            if (clientPorts[playerId] != port || clientAddresses[playerId] != addr) return

            p.lastSeenMs = now
            if (p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code) {
                var cleanX = x
                var cleanZ = z
                if (matchState.gameMode.isRoundBased && matchState.phase == MatchState.PHASE_ROUND_PREP) {
                    clientClampScratch[0] = cleanX
                    clientClampScratch[1] = y
                    clientClampScratch[2] = cleanZ
                    ArenaCollider.clampToSpawnZone(clientClampScratch, ArenaCollider.PLAYER_RADIUS, p.team, mapId)
                    cleanX = clientClampScratch[0]
                    cleanZ = clientClampScratch[2]
                }
                p.x = cleanX
                p.y = y
                p.z = cleanZ
                p.yaw = yaw
                p.pitch = pitch
                if (p.lifeState == PlayerLifeState.KNOCKED.code) {
                    p.posture = PlayerState.POSTURE_KNOCKED
                    p.wantRevive = false
                } else {
                    p.posture = posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_SLIDE)
                    p.wantRevive = wantRevive && matchState.phase == MatchState.PHASE_ACTIVE
                }
            } else {
                p.wantRevive = false
            }
            if (didFire && p.isAlive() && matchState.phase == MatchState.PHASE_ACTIVE) {
                // Cancelar escudo inmediatamente si el jugador dispara o ataca
                SpawnManager.cancelShield(p)
                p.fired = true
                p.firedUntilMs = now + MUZZLE_HOLD_MS
                // Si el cliente envió un paquete heredado sin MSG_HIT_REPORT, mantiene compatibilidad
                if (!hasSeqHeader && hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitTargetId != playerId) {
                    val legacyDmg = CombatSystem.validateHostHit(p, players[hitTargetId], HitboxZone.TORSO, damage, matchState.gameMode, now)
                    if (legacyDmg > 0) {
                        applyHitLocked(hitTargetId, legacyDmg, playerId, now, p.weaponIndex, false, false)
                    }
                }
            }
            snapHp = p.hp
            snapFired = p.fired
            snapSkinId = p.skinId
            snapArmModel = p.armModel
            snapShield = p.shieldActive
            snapPosture = p.posture
            snapLifeState = p.lifeState
            snapBleedPct = p.bleedPct
            snapRevivePct = p.revivePct
        }

        val pushSeq = if (hasSeqHeader) seq else udpLan.nextOutgoingSeq()
        udpLan.pushRemoteSnapshot(
            id = playerId,
            seq = pushSeq,
            timestampMs = now,
            x = players[playerId].x,
            y = y,
            z = players[playerId].z,
            yaw = yaw,
            pitch = pitch,
            hp = snapHp,
            fired = snapFired,
            skinId = snapSkinId,
            armModel = snapArmModel,
            posture = snapPosture,
            shieldActive = snapShield,
            lifeState = snapLifeState,
            bleedPct = snapBleedPct,
            revivePct = snapRevivePct
        )

        if (hasSeqHeader && clientTsMs > 0L) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                try {
                    val pongLen = LanProtocol.writeNetPong(pongBuffer, clientTsMs)
                    pongPacket.address = addr
                    pongPacket.port = port
                    pongPacket.length = pongLen
                    sock.send(pongPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun handleHitReportPacket(addr: InetAddress, port: Int, now: Long) {
        val attackerId = recvBuffer.get().toInt() and 0xFF
        val targetId = recvBuffer.get().toInt() and 0xFF
        val zoneCode = recvBuffer.get().toInt() and 0xFF
        val baseDamage = recvBuffer.get().toInt() and 0xFF
        val hitSeq = recvBuffer.int
        val reportedWeaponRaw = if (recvBuffer.remaining() >= 1) (recvBuffer.get().toInt() and 0xFF) else 0
        val reportedWeaponIdx = reportedWeaponRaw and 0x7F
        val isMeleeReport = (reportedWeaponRaw and 0x80) != 0 ||
            (reportedWeaponIdx in WeaponCatalog.ALL_WEAPONS.indices && WeaponCatalog.ALL_WEAPONS[reportedWeaponIdx].isMelee)
        if (attackerId !in 1 until PlayerState.MAX_PLAYERS) return
        if (targetId !in 0 until PlayerState.MAX_PLAYERS || targetId == attackerId) return

        val zone = HitboxZone.fromCode(zoneCode)
        if (!zone.isValidHit) return

        var appliedDamage = 0
        var killed = false
        var confirmedHitKind = HitKind.NONE
        synchronized(stateLock) {
            if (matchState.phase != MatchState.PHASE_ACTIVE) return
            val shooter = players[attackerId]
            val target = players[targetId]
            if (!shooter.active || !shooter.isAlive()) return
            if (clientPorts[attackerId] != port || clientAddresses[attackerId] != addr) return

            if (hasHitSeq[attackerId] && (hitSeq - lastHitSeqs[attackerId]) <= 0) {
                return
            }
            hasHitSeq[attackerId] = true
            lastHitSeqs[attackerId] = hitSeq

            // Cancelar escudo de quien ataca inmediatamente
            SpawnManager.cancelShield(shooter)
            shooter.weaponIndex = reportedWeaponIdx
            fastPlayerWeapons[attackerId] = reportedWeaponIdx

            CombatSystem.validateHostHitDetailed(
                shooter = shooter,
                target = target,
                zone = zone,
                reportedBaseDamage = baseDamage,
                gameMode = matchState.gameMode,
                nowMs = now,
                outValidation = hostHitValidationScratch
            )
            confirmedHitKind = hostHitValidationScratch.hitKind
            appliedDamage = hostHitValidationScratch.appliedDamage
            if (confirmedHitKind == HitKind.SHIELD) {
                shooter.fired = true
                shooter.firedUntilMs = now + MUZZLE_HOLD_MS
            } else if (appliedDamage > 0 && confirmedHitKind != HitKind.NONE) {
                val beforeLife = target.lifeState
                val beforeHp = target.hp
                applyHitLocked(targetId, appliedDamage, attackerId, now, reportedWeaponIdx, zone.isHead, isMeleeReport)
                killed = (target.lifeState == PlayerLifeState.ELIMINATED.code && beforeLife != PlayerLifeState.ELIMINATED.code) ||
                    (beforeHp > 0 && target.hp <= 0)
                shooter.fired = true
                shooter.firedUntilMs = now + MUZZLE_HOLD_MS
            }
        }

        if (confirmedHitKind != HitKind.NONE) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                try {
                    val len = LanProtocol.writeHitConfirm(
                        hitConfirmBuffer,
                        targetId = targetId,
                        zoneCode = zone.code,
                        appliedDamage = appliedDamage,
                        killed = killed,
                        hitKindCode = confirmedHitKind.code,
                        hitSeq = hitSeq
                    )
                    hitConfirmPacket.address = addr
                    hitConfirmPacket.port = port
                    hitConfirmPacket.length = len
                    sock.send(hitConfirmPacket)
                } catch (_: IOException) {
                }
            }
        }
    }

    private fun handleClientLeave(
        sock: DatagramSocket,
        playerId: Int,
        addr: InetAddress,
        port: Int,
        reason: Int
    ) {
        if (playerId !in 1 until PlayerState.MAX_PLAYERS) return
        var evicted = false
        synchronized(stateLock) {
            if (players[playerId].active && clientPorts[playerId] == port && clientAddresses[playerId] == addr) {
                players[playerId].reset()
                matchState.clearPlayerSlot(playerId)
                fastPlayerTeams[playerId] = GameMode.TEAM_NONE
                fastPlayerWeapons[playerId] = 0
                clientAddresses[playerId] = null
                clientPorts[playerId] = 0
                hasHitSeq[playerId] = false
                lastHitSeqs[playerId] = 0
                connectedCount = countActiveLocked()
                scoreboardDirty = true
                scoreboardVersion++
                syncPublishedMatchStatsLocked()
                evicted = true
            }
        }
        if (evicted) {
            udpLan.evictRemotePlayer(playerId)
            broadcastPlayerLeft(sock, playerId, reason)
            broadcastScoreboardSnap(sock)
        }
    }

    private fun applyHitLocked(
        targetId: Int,
        damage: Int,
        killerId: Int,
        now: Long,
        weaponIndex: Int,
        isHeadshot: Boolean,
        isMelee: Boolean = false
    ) {
        if (matchState.phase != MatchState.PHASE_ACTIVE) return
        val target = players[targetId]
        if (!target.active || target.hp <= 0 || target.lifeState == PlayerLifeState.ELIMINATED.code) return
        if (SpawnManager.hasActiveShield(target, now)) return

        if (matchState.gameMode.isRoundBased) {
            val outcome = teamMatchController.applyAuthoritativeDamage(
                attackerId = killerId,
                target = target,
                damage = damage,
                weaponIndex = weaponIndex,
                isHeadshot = isHeadshot,
                isMelee = isMelee,
                matchState = matchState
            )
            if (outcome.knocked || outcome.finished) {
                SpawnManager.cancelShield(target)
                scoreboardDirty = true
                scoreboardVersion++
            }
            if (outcome.finished) {
                if (killerId in 0 until PlayerState.MAX_PLAYERS) {
                    players[killerId].kills = matchState.playerKills[killerId]
                }
                target.deaths = matchState.playerDeaths[targetId]
                pendingKillValid = true
                pendingKillKillerId = killerId
                pendingKillVictimId = targetId
                pendingKillWeaponId = weaponIndex.coerceIn(0, 255)
                pendingKillHeadshot = isHeadshot
                pendingKillIsFinish = true
                pendingKillIsKnock = false
            } else if (outcome.knocked) {
                pendingKillValid = true
                pendingKillKillerId = killerId
                pendingKillVictimId = targetId
                pendingKillWeaponId = weaponIndex.coerceIn(0, 255)
                pendingKillHeadshot = isHeadshot
                pendingKillIsFinish = false
                pendingKillIsKnock = true
            }
            target.lastSeenMs = if (targetId == 0) now else target.lastSeenMs
            if (targetId == 0) {
                localHp = target.hp
                localLifeState = target.lifeState
                localBleedPct = target.bleedPct
                localRevivePct = target.revivePct
                if (target.lifeState != PlayerLifeState.ALIVE.code) {
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                }
            }
            syncPublishedMatchStatsLocked()
            return
        }

        val nextHp = target.hp - damage
        if (nextHp <= 0) {
            val wasEnded = matchState.isEnded()
            target.hp = 0
            target.respawnTimer = PlayerState.RESPAWN_SECONDS
            SpawnManager.cancelShield(target)
            matchState.recordKill(killerId, targetId)
            if (killerId in 0 until PlayerState.MAX_PLAYERS) {
                players[killerId].kills = matchState.playerKills[killerId]
            }
            target.deaths = matchState.playerDeaths[targetId]
            pendingKillValid = true
            pendingKillKillerId = killerId
            pendingKillVictimId = targetId
            pendingKillWeaponId = weaponIndex.coerceIn(0, 255)
            pendingKillHeadshot = isHeadshot
            pendingKillIsFinish = false
            pendingKillIsKnock = false
            scoreboardDirty = true
            scoreboardVersion++
            if (!wasEnded && matchState.isEnded()) {
                roundEndBurstPending = true
                roundEndBurstIsFinal = true
                roundEndBurstWinnerTeam = matchState.winnerTeam
                roundEndBurstReason = matchState.endReason
                roundEndBurstRoundNumber = matchState.currentRound
            }
            syncPublishedMatchStatsLocked()
        } else {
            target.hp = nextHp
        }
        target.lastSeenMs = if (targetId == 0) now else target.lastSeenMs
        if (targetId == 0) {
            localHp = target.hp
            if (target.hp <= 0) {
                localSpawnShieldUntilMs = 0L
                localShieldActive = false
                localShieldRemainingMs = 0
            }
        }
    }

    private fun runHostTickLoop() {
        populateBroadcastTargets()
        var lastTickMs = System.currentTimeMillis()
        var lastBroadcastMs = 0L
        var lastScoreboardMs = 0L
        var roundAccumSec = 0f

        while (running) {
            val now = System.currentTimeMillis()
            val dtMs = (now - lastTickMs).coerceIn(0L, 100L)
            val dtSec = dtMs * 0.001f
            lastTickMs = now

            if (matchPhase == MatchState.PHASE_ACTIVE) {
                roundAccumSec += dtSec
                if (roundAccumSec >= 1.0f) {
                    roundAccumSec -= 1.0f
                    val rem = (remainingRoundSeconds - 1).coerceAtLeast(0)
                    remainingRoundSeconds = rem
                    if (rem <= 0 && !matchState.gameMode.isRoundBased) {
                        synchronized(stateLock) {
                            val wasEnded = matchState.isEnded()
                            matchState.evaluateTimeExpired(0)
                            if (!wasEnded && matchState.isEnded()) {
                                roundEndBurstPending = true
                                roundEndBurstIsFinal = true
                                roundEndBurstWinnerTeam = matchState.winnerTeam
                                roundEndBurstReason = matchState.endReason
                                roundEndBurstRoundNumber = matchState.currentRound
                                scoreboardDirty = true
                                scoreboardVersion++
                            }
                            syncPublishedMatchStatsLocked()
                        }
                    }
                }
            }

            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                if (udpLan.isAnnounceEnabled && now - lastBroadcastMs >= DISCOVERY_INTERVAL_MS) {
                    lastBroadcastMs = now
                    updateBeaconPayload()
                    sendDiscoveryBeacon(sock)
                }

                var payloadLen = 0
                var activeCount = 0
                var timedOutMask = 0
                var emitKill = false
                var killKId = -1
                var killVId = -1
                var killWId = 0
                var killHs = false
                var killFinish = false
                var killKnock = false
                var emitRoundEnd = false
                var endModeCode = 0
                var endReasonCode = 0
                var endWinnerTeam = GameMode.TEAM_NONE
                var endWinnerPid = -1
                var endAlpha = 0
                var endBravo = 0
                var endRoundNum = 1
                var endIsFinal = true
                var emitScoreboardNow = false

                synchronized(stateLock) {
                    val isRoundMode = matchState.gameMode.isRoundBased
                    val ended = matchState.isEnded()
                    if (isRoundMode) {
                        players[0].wantRevive = localReviveHeld && players[0].isAlive()
                    }
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue

                        if (i != 0 && now - p.lastSeenMs > CLIENT_TIMEOUT_MS) {
                            p.reset()
                            matchState.clearPlayerSlot(i)
                            fastPlayerTeams[i] = GameMode.TEAM_NONE
                            fastPlayerWeapons[i] = 0
                            clientAddresses[i] = null
                            clientPorts[i] = 0
                            hasHitSeq[i] = false
                            lastHitSeqs[i] = 0
                            timedOutMask = timedOutMask or (1 shl i)
                            scoreboardDirty = true
                            scoreboardVersion++
                            continue
                        }

                        if (p.fired && now >= p.firedUntilMs) {
                            p.fired = false
                        }

                        if (p.hp > 0 && p.lifeState == PlayerLifeState.ALIVE.code) {
                            SpawnManager.refreshShield(p, now)
                        } else {
                            SpawnManager.cancelShield(p)
                        }

                        if (!isRoundMode && !ended && p.hp <= 0) {
                            p.respawnTimer -= dtSec
                            if (p.respawnTimer <= 0f) {
                                p.hp = PlayerState.MAX_HP
                                p.respawnTimer = 0f
                                respawnSeedCounter++
                                SpawnManager.selectSafeSpawn(
                                    playerId = i,
                                    mode = matchState.gameMode,
                                    playerTeam = p.team,
                                    players = players,
                                    seedCounter = respawnSeedCounter,
                                    outSpawn = hostRespawnScratch,
                                    mapId = mapId
                                )
                                p.x = hostRespawnScratch[0]
                                p.y = 0f
                                p.z = hostRespawnScratch[1]
                                p.yaw = hostRespawnScratch[2]
                                p.pitch = 0f
                                SpawnManager.activateShield(p, now)
                                scoreboardDirty = true
                                if (i == 0) {
                                    localHp = PlayerState.MAX_HP
                                    localSpawnShieldUntilMs = p.spawnShieldUntilMs
                                    localShieldActive = true
                                    localShieldRemainingMs = p.spawnShieldRemainingMs
                                    pendingRespawn = true
                                    respawnX = p.x
                                    respawnZ = p.z
                                    respawnYaw = p.yaw
                                }
                            }
                        }

                        activeCount++
                    }

                    if (isRoundMode && !ended) {
                        val tEvent = teamMatchController.stepTick(dtMs, remainingRoundSeconds, players, matchState)
                        if (tEvent.bleedElimCount > 0) {
                            for (k in 0 until tEvent.bleedElimCount) {
                                val vk = tEvent.bleedVictimIds[k]
                                val kk = tEvent.bleedKillerIds[k]
                                val wk = tEvent.bleedWeaponIds[k]
                                val hk = tEvent.bleedHeadshots[k]
                                if (!pendingKillValid) {
                                    pendingKillValid = true
                                    pendingKillKillerId = kk
                                    pendingKillVictimId = vk
                                    pendingKillWeaponId = wk
                                    pendingKillHeadshot = hk
                                    pendingKillIsFinish = true
                                    pendingKillIsKnock = false
                                } else {
                                    pushKillFeedLocked(kk, vk, wk, hk, udpLan.nextOutgoingSeq(), isFinish = true, isKnock = false)
                                }
                            }
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.prepEnded) {
                            for (i in 0 until PlayerState.MAX_PLAYERS) {
                                if (players[i].active) {
                                    SpawnManager.cancelShield(players[i])
                                }
                            }
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.roundEnded || tEvent.matchEnded) {
                            roundEndBurstPending = true
                            roundEndBurstIsFinal = tEvent.matchEnded
                            roundEndBurstWinnerTeam = tEvent.roundWinnerTeam
                            roundEndBurstReason = tEvent.roundEndReason
                            roundEndBurstRoundNumber = tEvent.completedRoundNumber
                            roundBannerCompletedRound = tEvent.completedRoundNumber
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                        if (tEvent.startNextRound) {
                            remainingRoundSeconds = roundMinutes * 60
                            roundAccumSec = 0f
                            respawnSeedCounter++
                            for (i in 0 until PlayerState.MAX_PLAYERS) {
                                val p = players[i]
                                if (!p.active) continue
                                SpawnManager.selectSafeSpawn(
                                    playerId = i,
                                    mode = matchState.gameMode,
                                    playerTeam = p.team,
                                    players = players,
                                    seedCounter = respawnSeedCounter + i,
                                    outSpawn = hostRespawnScratch,
                                    mapId = mapId
                                )
                                p.x = hostRespawnScratch[0]
                                p.y = 0f
                                p.z = hostRespawnScratch[1]
                                p.yaw = hostRespawnScratch[2]
                                p.pitch = 0f
                                SpawnManager.cancelShield(p)
                                if (i == 0) {
                                    localHp = PlayerState.MAX_HP
                                    localLifeState = PlayerLifeState.ALIVE.code
                                    localBleedPct = 0
                                    localRevivePct = 0
                                    localSpawnShieldUntilMs = 0L
                                    localShieldActive = false
                                    localShieldRemainingMs = 0
                                    pendingRespawn = true
                                    respawnX = p.x
                                    respawnZ = p.z
                                    respawnYaw = p.yaw
                                }
                            }
                            scoreboardDirty = true
                            scoreboardVersion++
                        }
                    }

                    connectedCount = activeCount
                    localHp = players[0].hp
                    localLifeState = players[0].lifeState
                    localBleedPct = players[0].bleedPct
                    localRevivePct = players[0].revivePct
                    localShieldActive = players[0].shieldActive
                    localShieldRemainingMs = players[0].spawnShieldRemainingMs
                    localSpawnShieldUntilMs = players[0].spawnShieldUntilMs
                    updateLocalRevivePromptLocked()
                    syncPublishedMatchStatsLocked()

                    if (pendingKillValid) {
                        emitKill = true
                        killKId = pendingKillKillerId
                        killVId = pendingKillVictimId
                        killWId = pendingKillWeaponId
                        killHs = pendingKillHeadshot
                        killFinish = pendingKillIsFinish
                        killKnock = pendingKillIsKnock
                        pendingKillValid = false
                    }

                    if (roundEndBurstPending) {
                        emitRoundEnd = true
                        roundEndBurstPending = false
                        endModeCode = matchState.gameMode.wireCode
                        endReasonCode = roundEndBurstReason
                        endWinnerTeam = roundEndBurstWinnerTeam
                        endWinnerPid = matchState.winnerPlayerId
                        endAlpha = matchState.alphaScore
                        endBravo = matchState.bravoScore
                        endRoundNum = roundEndBurstRoundNumber
                        endIsFinal = roundEndBurstIsFinal
                    }

                    if (scoreboardDirty || (now - lastScoreboardMs >= SCOREBOARD_INTERVAL_MS)) {
                        emitScoreboardNow = true
                        scoreboardDirty = false
                        lastScoreboardMs = now
                    }

                    val worldSeq = udpLan.nextOutgoingSeq()
                    val hostTsMs = now
                    sendBuffer.clear()
                    sendBuffer.put(PKT_WORLD_STATE.toByte())
                    sendBuffer.put(activeCount.toByte())
                    sendBuffer.putShort(remainingRoundSeconds.coerceIn(0, 32000).toShort())
                    sendBuffer.putInt(worldSeq)
                    sendBuffer.putLong(hostTsMs)
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        sendBuffer.put(p.id.toByte())
                        sendBuffer.putFloat(p.x)
                        sendBuffer.putFloat(p.y)
                        sendBuffer.putFloat(p.z)
                        sendBuffer.putFloat(p.yaw)
                        sendBuffer.putFloat(p.pitch)
                        sendBuffer.put(p.hp.coerceIn(0, PlayerState.MAX_HP).toByte())
                        val flags = (if (p.fired) 0x80 else 0) or
                            (if (p.armModel == LanProtocol.ARM_SLIM) 0x40 else 0) or
                            ((p.posture and 0x03) shl 4) or
                            (p.skinId and 0x0F)
                        sendBuffer.put(flags.toByte())
                    }
                    // Bloque compacto de estado de partida, equipos, escudo y supervivencia 4v4 (cero allocations)
                    sendBuffer.put(matchState.gameMode.wireCode.toByte())
                    sendBuffer.put(matchState.phase.toByte())
                    sendBuffer.put(matchState.killLimit.coerceIn(1, 100).toByte())
                    sendBuffer.putShort(matchState.alphaScore.coerceIn(0, 32000).toShort())
                    sendBuffer.putShort(matchState.bravoScore.coerceIn(0, 32000).toShort())
                    sendBuffer.put(matchState.winnerTeam.toByte())
                    sendBuffer.put((if (matchState.winnerPlayerId >= 0) matchState.winnerPlayerId else 0xFF).toByte())
                    sendBuffer.put(matchState.currentRound.coerceIn(1, 99).toByte())
                    sendBuffer.put(matchState.roundsToWin.coerceIn(1, 20).toByte())
                    sendBuffer.put(matchState.lastRoundWinnerTeam.coerceIn(0, 2).toByte())
                    sendBuffer.putInt(matchState.phaseRemainingMs.coerceAtLeast(0))
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue
                        val teamAndShield = (p.team and 0x03) or (if (p.shieldActive) 0x80 else 0)
                        sendBuffer.put(teamAndShield.toByte())
                        sendBuffer.put(matchState.playerKills[p.id].coerceIn(0, 255).toByte())
                        sendBuffer.put(matchState.playerDeaths[p.id].coerceIn(0, 255).toByte())
                        sendBuffer.put(p.lifeState.coerceIn(0, 2).toByte())
                        sendBuffer.put(p.bleedPct.coerceIn(0, 100).toByte())
                        sendBuffer.put(p.revivePct.coerceIn(0, 100).toByte())
                    }
                    payloadLen = sendBuffer.position()
                }

                if (timedOutMask != 0) {
                    for (i in 1 until PlayerState.MAX_PLAYERS) {
                        if ((timedOutMask and (1 shl i)) != 0) {
                            udpLan.evictRemotePlayer(i)
                            broadcastPlayerLeft(sock, i, LanProtocol.REASON_TIMEOUT)
                        }
                    }
                }

                if (payloadLen > 0) {
                    sendPacket.length = payloadLen
                    for (i in 1 until PlayerState.MAX_PLAYERS) {
                        val addr = clientAddresses[i]
                        val port = clientPorts[i]
                        if (addr != null && port > 0) {
                            try {
                                sendPacket.address = addr
                                sendPacket.port = port
                                sock.send(sendPacket)
                            } catch (_: IOException) {
                            }
                        }
                    }
                }

                if (emitKill) {
                    val killSeq = udpLan.nextOutgoingSeq()
                    synchronized(stateLock) {
                        pushKillFeedLocked(killKId, killVId, killWId, killHs, killSeq, killFinish, killKnock)
                    }
                    broadcastKillEvent(sock, killSeq, killKId, killVId, killWId, killHs, killFinish, killKnock)
                }

                if (emitScoreboardNow) {
                    broadcastScoreboardSnap(sock)
                }

                if (emitRoundEnd) {
                    val endSeq = udpLan.nextOutgoingSeq()
                    for (attempt in 0 until ROUND_END_BURST_COUNT) {
                        broadcastRoundEnd(
                            sock,
                            endSeq + attempt,
                            endModeCode,
                            endReasonCode,
                            endWinnerTeam,
                            endWinnerPid,
                            endAlpha,
                            endBravo,
                            endRoundNum,
                            endIsFinal
                        )
                    }
                }
            }

            sleepRemainingTick(lastTickMs)
        }
    }

    private fun broadcastScoreboardSnap(sock: DatagramSocket) {
        if (sock.isClosed) return
        val seq = udpLan.nextOutgoingSeq()
        synchronized(eventSendLock) {
            val len: Int
            synchronized(stateLock) {
                var activeCount = 0
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    if (players[i].active) activeCount++
                }
                LanProtocol.writeScoreboardHeader(
                    scoreboardBuffer,
                    seq = seq,
                    gameModeCode = matchState.gameMode.wireCode,
                    phase = matchState.phase,
                    killLimit = matchState.killLimit,
                    alphaScore = matchState.alphaScore,
                    bravoScore = matchState.bravoScore,
                    remainingSeconds = remainingRoundSeconds,
                    entryCount = activeCount,
                    currentRound = matchState.currentRound,
                    roundsToWin = matchState.roundsToWin,
                    phaseRemainingMs = matchState.phaseRemainingMs
                )
                for (i in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[i]
                    if (!p.active) continue
                    LanProtocol.writeScoreboardEntry(
                        scoreboardBuffer,
                        playerId = p.id,
                        team = p.team,
                        kills = matchState.playerKills[p.id],
                        deaths = matchState.playerDeaths[p.id],
                        alive = p.hp > 0 && p.lifeState != PlayerLifeState.ELIMINATED.code,
                        shieldActive = p.shieldActive,
                        activeSlot = p.activeSlot,
                        weaponIndex = p.weaponIndex,
                        lifeState = p.lifeState,
                        bleedPct = p.bleedPct,
                        revivePct = p.revivePct
                    )
                }
                len = scoreboardBuffer.position()
            }
            scoreboardPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        scoreboardPacket.address = addr
                        scoreboardPacket.port = port
                        sock.send(scoreboardPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastKillEvent(
        sock: DatagramSocket,
        seq: Int,
        killerId: Int,
        victimId: Int,
        weaponId: Int,
        isHeadshot: Boolean,
        isFinish: Boolean = false,
        isKnock: Boolean = false
    ) {
        if (sock.isClosed) return
        synchronized(eventSendLock) {
            val len = LanProtocol.writeKillEvent(
                killEventBuffer,
                seq = seq,
                killerId = killerId,
                victimId = victimId,
                weaponId = weaponId,
                isHeadshot = isHeadshot,
                isFinish = isFinish,
                isKnock = isKnock
            )
            killEventPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        killEventPacket.address = addr
                        killEventPacket.port = port
                        sock.send(killEventPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun broadcastRoundEnd(
        sock: DatagramSocket,
        seq: Int,
        gameModeCode: Int,
        endReason: Int,
        winnerTeam: Int,
        winnerPlayerId: Int,
        alphaScore: Int,
        bravoScore: Int,
        roundNumber: Int = 1,
        isFinalMatch: Boolean = true
    ) {
        if (sock.isClosed) return
        synchronized(eventSendLock) {
            val len = LanProtocol.writeRoundEnd(
                roundEndBuffer,
                seq = seq,
                gameModeCode = gameModeCode,
                endReason = endReason,
                winnerTeam = winnerTeam,
                winnerPlayerId = winnerPlayerId,
                alphaScore = alphaScore,
                bravoScore = bravoScore,
                roundNumber = roundNumber,
                isFinalMatch = isFinalMatch
            )
            roundEndPacket.length = len
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                val addr: InetAddress?
                val port: Int
                synchronized(stateLock) {
                    addr = clientAddresses[i]
                    port = clientPorts[i]
                }
                if (addr != null && port > 0) {
                    try {
                        roundEndPacket.address = addr
                        roundEndPacket.port = port
                        sock.send(roundEndPacket)
                    } catch (_: IOException) {
                    }
                }
            }
        }
    }

    private fun updateBeaconPayload() {
        val flag = if (roomHasPassword) "1" else "0"
        val text = "$BEACON_PREFIX|$roomName|$hostListenPort|$connectedCount|${PlayerState.MAX_PLAYERS}|$flag|$roundMinutes|${gameMode.wireCode}|${mapId.wireCode}"
        val encoded = text.toByteArray(Charsets.UTF_8)
        val len = encoded.size.coerceAtMost(beaconBytes.size)
        System.arraycopy(encoded, 0, beaconBytes, 0, len)
        beaconLength = len
    }

    private fun runClientDiscoveryLoop() {
        val discSock: DatagramSocket
        try {
            discSock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = SOCKET_TIMEOUT_MS
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
            discoverySocket = discSock
            udpLan.updateActiveSockets(null, discSock)
        } catch (_: SocketException) {
            statusText = "Error puerto discovery $DISCOVERY_PORT"
            return
        }

        while (running) {
            try {
                discRecvPacket.length = discRecvBytes.size
                discSock.receive(discRecvPacket)
                if (matchesBeaconPrefix(discRecvBytes, discRecvPacket.length)) {
                    val discovered = discRecvPacket.address
                    if (hostAddress == null) {
                        hostAddress = discovered
                        hostIpText = discovered.hostAddress ?: "Host LAN"
                        statusText = "Sala hallada ($hostIpText)..."
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun runClientNetworkLoop(manualIp: String) {
        val sock: DatagramSocket
        try {
            sock = DatagramSocket().apply {
                reuseAddress = true
                soTimeout = SOCKET_TIMEOUT_MS
            }
            gameSocket = sock
            udpLan.updateActiveSockets(sock, null)
        } catch (_: SocketException) {
            statusText = "Error socket cliente"
            udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
            return
        }

        if (manualIp.isNotEmpty()) {
            try {
                val resolved = InetAddress.getByName(manualIp)
                hostAddress = resolved
                hostIpText = resolved.hostAddress ?: manualIp
            } catch (_: Exception) {
                joinDeniedMessage = "No se pudo resolver la IP: $manualIp"
                statusText = "IP inválida"
                running = false
                return
            }
        }

        var lastJoinAttemptMs = 0L
        var lastSendTickMs = 0L

        while (running) {
            val now = System.currentTimeMillis()
            val targetHost = hostAddress

            if (targetHost != null) {
                if (localPlayerId == -1) {
                    if (now - lastJoinAttemptMs >= JOIN_RETRY_MS) {
                        lastJoinAttemptMs = now
                        sendJoinRequestPacket(sock, targetHost, targetHostPort)
                    }
                } else {
                    if (lastHostPacketMs > 0L && now - lastHostPacketMs > CLIENT_TIMEOUT_MS) {
                        synchronized(stateLock) {
                            resetRosterLocked()
                        }
                        localPlayerId = -1
                        connectedCount = 0
                        sessionEndedMessage = "Se perdió la conexión con el host"
                        statusText = sessionEndedMessage ?: "Conexión perdida"
                        udpLan.closeSession(LanProtocol.REASON_TIMEOUT)
                        return
                    }

                    if (now - lastSendTickMs >= TICK_INTERVAL_MS) {
                        lastSendTickMs = now
                        sendClientState(sock, targetHost, targetHostPort)
                    }
                }
            }

            try {
                recvPacket.length = recvBytes.size
                sock.receive(recvPacket)
                val len = recvPacket.length
                if (len <= 0) continue

                recvBuffer.position(0)
                recvBuffer.limit(len)
                val pktType = recvBuffer.get().toInt() and 0xFF
                when (pktType) {
                    PKT_JOIN_ACK -> {
                        if (len >= 2) {
                            val assigned = recvBuffer.get().toInt() and 0xFF
                            val mins = if (len >= 3) (recvBuffer.get().toInt() and 0xFF) else roundMinutes
                            val modeCode = if (len >= 4) (recvBuffer.get().toInt() and 0xFF) else gameMode.wireCode
                            val assignedTeam = if (len >= 5) (recvBuffer.get().toInt() and 0xFF) else GameMode.TEAM_NONE
                            val hostKillLimit = if (len >= 6) (recvBuffer.get().toInt() and 0xFF) else GameMode.fromCode(modeCode).defaultKillLimit
                            val hostMapCode = if (len >= 7) (recvBuffer.get().toInt() and 0xFF) else mapId.wireCode
                            if (assigned in 1 until PlayerState.MAX_PLAYERS) {
                                val resolvedMode = GameMode.fromCode(modeCode)
                                val resolvedMap = MapId.fromCode(hostMapCode)
                                val resolvedTeam = if (resolvedMode.allowsTeams) {
                                    if (assignedTeam == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
                                } else {
                                    GameMode.TEAM_NONE
                                }
                                mapId = resolvedMap
                                ArenaCollider.setActiveMap(resolvedMap)
                                val initialSpawn = ArenaMapData.initialSpawnFor(assigned, resolvedMode, resolvedTeam, resolvedMap)
                                localPlayerId = assigned
                                roundMinutes = mins
                                remainingRoundSeconds = mins * 60
                                lastHostPacketMs = System.currentTimeMillis()
                                udpLan.updateClientEndpoint(assigned, targetHost, targetHostPort)
                                statusText = "${resolvedMode.shortLabel} · ${resolvedMap.shortLabel} #$assigned"
                                synchronized(stateLock) {
                                    matchState.reset(resolvedMode, hostKillLimit)
                                    matchState.setPlayerTeam(assigned, resolvedTeam)
                                    fastPlayerTeams[assigned] = resolvedTeam
                                    localSpawnShieldUntilMs = System.currentTimeMillis() + SpawnManager.DEFAULT_SPAWN_SHIELD_MS
                                    localShieldActive = true
                                    localShieldRemainingMs = SpawnManager.DEFAULT_SPAWN_SHIELD_MS.toInt()
                                    syncPublishedMatchStatsLocked()
                                    localX = initialSpawn.x
                                    localY = 0f
                                    localZ = initialSpawn.z
                                    localYaw = initialSpawn.yaw
                                    localPitch = 0f
                                    pendingRespawn = true
                                    respawnX = initialSpawn.x
                                    respawnZ = initialSpawn.z
                                    respawnYaw = initialSpawn.yaw
                                }
                            }
                        }
                    }
                    PKT_JOIN_DENIED -> {
                        val reason = if (len >= 2) (recvBuffer.get().toInt() and 0xFF) else 0
                        joinDeniedMessage = when (reason) {
                            DENY_WRONG_PASSWORD -> "Contraseña incorrecta"
                            DENY_ROOM_FULL -> "La sala está llena (8/8)"
                            else -> "Acceso denegado por el host"
                        }
                        statusText = joinDeniedMessage ?: "Acceso denegado"
                        running = false
                    }
                    PKT_WORLD_STATE -> {
                        if (len >= LanProtocol.WORLD_STATE_HEADER_SEQ_BYTES) {
                            val nowMs = System.currentTimeMillis()
                            lastHostPacketMs = nowMs
                            handleWorldStatePacket(len, nowMs, true)
                        } else if (len >= 4) {
                            val nowMs = System.currentTimeMillis()
                            lastHostPacketMs = nowMs
                            handleWorldStatePacket(len, nowMs, false)
                        }
                    }
                    PKT_SCOREBOARD_SNAP -> {
                        handleScoreboardSnapPacket(len)
                    }
                    PKT_KILL_EVENT -> {
                        handleKillEventPacket(len)
                    }
                    PKT_ROUND_END -> {
                        handleRoundEndPacket(len)
                    }
                    PKT_NET_PONG -> {
                        if (len >= LanProtocol.NET_PONG_BYTES) {
                            val echoTs = recvBuffer.long
                            udpLan.recordPong(echoTs, System.currentTimeMillis())
                        }
                    }
                    PKT_HIT_CONFIRM -> {
                        if (len >= 6) {
                            recvBuffer.get() // targetId
                            val zoneCode = recvBuffer.get().toInt() and 0xFF
                            val appliedDmg = recvBuffer.get().toInt() and 0xFF
                            recvBuffer.get() // killed
                            val kindCode = recvBuffer.get().toInt() and 0xFF
                            val hasSeq = len >= LanProtocol.HIT_CONFIRM_BYTES
                            val confirmSeq = if (hasSeq) recvBuffer.int else 0
                            val isNewSeq = !hasSeq || !hasConfirmedClientHitSeq || (confirmSeq - lastConfirmedClientHitSeq) > 0
                            if (isNewSeq) {
                                if (hasSeq) {
                                    hasConfirmedClientHitSeq = true
                                    lastConfirmedClientHitSeq = confirmSeq
                                }
                                val parsedKind = HitKind.fromCode(kindCode)
                                val resolvedKind = when {
                                    parsedKind != HitKind.NONE -> parsedKind
                                    appliedDmg > 0 && zoneCode in 0 until HitboxZone.ZONE_COUNT -> {
                                        if (HitboxZone.fromCode(zoneCode).isHead) HitKind.HEAD else HitKind.BODY
                                    }
                                    else -> HitKind.NONE
                                }
                                if (resolvedKind != HitKind.NONE) {
                                    triggerLocalHitMarker(resolvedKind)
                                }
                            }
                        }
                    }
                    PKT_PLAYER_LEFT -> {
                        if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            val leftId = recvEventMsg.playerId
                            if (leftId == localPlayerId) {
                                sessionEndedMessage = if (recvEventMsg.reason == LanProtocol.REASON_TIMEOUT) {
                                    "Desconectado por inactividad"
                                } else {
                                    "Has salido de la sala"
                                }
                                statusText = sessionEndedMessage ?: "Desconectado"
                                udpLan.closeSession(recvEventMsg.reason)
                                return
                            } else if (leftId in 0 until PlayerState.MAX_PLAYERS) {
                                synchronized(stateLock) {
                                    players[leftId].reset()
                                    matchState.clearPlayerSlot(leftId)
                                    connectedCount = countActiveLocked()
                                    scoreboardVersion++
                                }
                                udpLan.evictRemotePlayer(leftId)
                            }
                        }
                    }
                    PKT_ROOM_CLOSED -> {
                        val closeReason = if (LanProtocol.readSessionEvent(recvBuffer, len, recvEventMsg)) {
                            recvEventMsg.reason
                        } else {
                            LanProtocol.REASON_HOST_LEFT
                        }
                        sessionEndedMessage = "El host cerró la sala"
                        statusText = sessionEndedMessage ?: "Sala cerrada"
                        udpLan.closeSession(closeReason)
                        return
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun handleScoreboardSnapPacket(len: Int) {
        if (!LanProtocol.readScoreboardSnap(recvBuffer, len, recvScoreboardSnap)) return
        if (hasScoreboardSeq && (recvScoreboardSnap.seq - lastScoreboardSeq) <= 0) return
        hasScoreboardSeq = true
        lastScoreboardSeq = recvScoreboardSnap.seq

        synchronized(stateLock) {
            latestScoreboard.seq = recvScoreboardSnap.seq
            latestScoreboard.gameModeCode = recvScoreboardSnap.gameModeCode
            latestScoreboard.phase = recvScoreboardSnap.phase
            latestScoreboard.killLimit = recvScoreboardSnap.killLimit
            latestScoreboard.alphaScore = recvScoreboardSnap.alphaScore
            latestScoreboard.bravoScore = recvScoreboardSnap.bravoScore
            latestScoreboard.remainingSeconds = recvScoreboardSnap.remainingSeconds
            latestScoreboard.currentRound = recvScoreboardSnap.currentRound
            latestScoreboard.roundsToWin = recvScoreboardSnap.roundsToWin
            latestScoreboard.phaseRemainingMs = recvScoreboardSnap.phaseRemainingMs
            latestScoreboard.entryCount = recvScoreboardSnap.entryCount

            matchState.gameMode = GameMode.fromCode(recvScoreboardSnap.gameModeCode)
            matchState.phase = when (recvScoreboardSnap.phase) {
                MatchState.PHASE_ENDED -> MatchState.PHASE_ENDED
                MatchState.PHASE_ROUND_INTERMISSION -> MatchState.PHASE_ROUND_INTERMISSION
                MatchState.PHASE_ROUND_PREP -> MatchState.PHASE_ROUND_PREP
                else -> MatchState.PHASE_ACTIVE
            }
            matchState.killLimit = recvScoreboardSnap.killLimit
            matchState.roundsToWin = recvScoreboardSnap.roundsToWin
            matchState.currentRound = recvScoreboardSnap.currentRound
            matchState.phaseRemainingMs = recvScoreboardSnap.phaseRemainingMs
            matchState.alphaScore = recvScoreboardSnap.alphaScore
            matchState.bravoScore = recvScoreboardSnap.bravoScore
            remainingRoundSeconds = recvScoreboardSnap.remainingSeconds

            for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
                val src = recvScoreboardSnap.entries[i]
                val dst = latestScoreboard.entries[i]
                if (i < recvScoreboardSnap.entryCount && src.active) {
                    dst.active = true
                    dst.playerId = src.playerId
                    dst.team = src.team
                    dst.kills = src.kills
                    dst.deaths = src.deaths
                    dst.alive = src.alive
                    dst.shieldActive = src.shieldActive
                    dst.activeSlot = src.activeSlot
                    dst.weaponIndex = src.weaponIndex
                    dst.lifeState = src.lifeState
                    dst.bleedPct = src.bleedPct
                    dst.revivePct = src.revivePct
                    val pid = src.playerId
                    if (pid in 0 until PlayerState.MAX_PLAYERS) {
                        matchState.playerTeams[pid] = src.team
                        matchState.playerKills[pid] = src.kills
                        matchState.playerDeaths[pid] = src.deaths
                        fastPlayerTeams[pid] = src.team
                        players[pid].team = src.team
                        players[pid].kills = src.kills
                        players[pid].deaths = src.deaths
                        players[pid].shieldActive = src.shieldActive
                        players[pid].activeSlot = src.activeSlot
                        players[pid].weaponIndex = src.weaponIndex
                        fastPlayerWeapons[pid] = src.weaponIndex
                        players[pid].lifeState = src.lifeState
                        players[pid].bleedPct = src.bleedPct
                        players[pid].revivePct = src.revivePct
                    }
                } else {
                    dst.reset()
                }
            }
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    private fun handleKillEventPacket(len: Int) {
        if (!LanProtocol.readKillEvent(recvBuffer, len, recvKillEvent)) return
        if (hasKillEventSeq && (recvKillEvent.seq - lastKillEventSeq) <= 0) return
        hasKillEventSeq = true
        lastKillEventSeq = recvKillEvent.seq
        synchronized(stateLock) {
            pushKillFeedLocked(
                recvKillEvent.killerId,
                recvKillEvent.victimId,
                recvKillEvent.weaponId,
                recvKillEvent.isHeadshot,
                recvKillEvent.seq,
                recvKillEvent.isFinish,
                recvKillEvent.isKnock
            )
        }
    }

    private fun handleRoundEndPacket(len: Int) {
        if (!LanProtocol.readRoundEnd(recvBuffer, len, recvRoundEnd)) return
        if (hasRoundEndSeq && (recvRoundEnd.seq - lastRoundEndSeq) <= 0) return
        hasRoundEndSeq = true
        lastRoundEndSeq = recvRoundEnd.seq
        synchronized(stateLock) {
            matchState.gameMode = GameMode.fromCode(recvRoundEnd.gameModeCode)
            matchState.phase = if (recvRoundEnd.isFinalMatch) {
                MatchState.PHASE_ENDED
            } else {
                MatchState.PHASE_ROUND_INTERMISSION
            }
            matchState.endReason = recvRoundEnd.endReason
            if (recvRoundEnd.isFinalMatch) {
                matchState.winnerTeam = recvRoundEnd.winnerTeam
            }
            matchState.lastRoundWinnerTeam = recvRoundEnd.winnerTeam
            matchState.lastRoundEndReason = recvRoundEnd.endReason
            roundBannerCompletedRound = recvRoundEnd.roundNumber
            matchState.winnerPlayerId = recvRoundEnd.winnerPlayerId
            matchState.alphaScore = recvRoundEnd.alphaScore
            matchState.bravoScore = recvRoundEnd.bravoScore
            scoreboardVersion++
            syncPublishedMatchStatsLocked()
        }
    }

    private fun sendJoinRequestPacket(sock: DatagramSocket, addr: InetAddress, port: Int) {
        try {
            sendBuffer.clear()
            sendBuffer.put(PKT_JOIN_REQUEST.toByte())
            val hashLen = if (clientPasswordHash.size == SHA256_BYTES) SHA256_BYTES else 0
            sendBuffer.put(hashLen.toByte())
            if (hashLen == SHA256_BYTES) {
                sendBuffer.put(clientPasswordHash, 0, SHA256_BYTES)
            }
            sendBuffer.put(localSkinId.toByte())
            // Bloque de perfil de equipamiento: armModel, weaponId, skinId, customSkinHash
            sendBuffer.put(if (localArmModel == LanProtocol.ARM_SLIM) 1.toByte() else 0.toByte())
            sendBuffer.put(localWeaponIdLen.toByte())
            if (localWeaponIdLen > 0) {
                sendBuffer.put(localWeaponIdBytes, 0, localWeaponIdLen)
            }
            sendBuffer.put(localSkinIdLen.toByte())
            if (localSkinIdLen > 0) {
                sendBuffer.put(localSkinIdBytes, 0, localSkinIdLen)
            }
            sendBuffer.put(localCustomHashLen.toByte())
            if (localCustomHashLen > 0) {
                sendBuffer.put(localCustomHashBytes, 0, localCustomHashLen)
            }
            // Extensión de 3 casillas en perfil inicial de JOIN_REQ
            sendBuffer.put(localSecondaryIdLen.toByte())
            if (localSecondaryIdLen > 0) {
                sendBuffer.put(localSecondaryIdBytes, 0, localSecondaryIdLen)
            }
            sendBuffer.put(localMeleeIdLen.toByte())
            if (localMeleeIdLen > 0) {
                sendBuffer.put(localMeleeIdBytes, 0, localMeleeIdLen)
            }
            sendBuffer.put(localActiveSlot.coerceIn(0, 2).toByte())
            sendBuffer.put(gameMode.wireCode.toByte())
            sendBuffer.put(mapId.wireCode.toByte())
            sendPacket.address = addr
            sendPacket.port = port
            sendPacket.length = sendBuffer.position()
            sock.send(sendPacket)
        } catch (_: IOException) {
        }
    }

    private fun sendClientState(sock: DatagramSocket, targetHost: InetAddress, targetPort: Int) {
        val x: Float
        val y: Float
        val z: Float
        val yaw: Float
        val pitch: Float
        val hp: Int
        val postureByte: Int
        val firedByte: Int
        val dmg: Int
        val myId = localPlayerId

        synchronized(stateLock) {
            x = localX
            y = localY
            z = localZ
            yaw = localYaw
            pitch = localPitch
            hp = localHp
            postureByte = (localPosture and 0x03) or (if (localReviveHeld && localLifeState == PlayerLifeState.ALIVE.code) 0x04 else 0)
            val targetId = if (pendingLocalShot) {
                pendingHitTargetId.coerceIn(0, NO_TARGET)
            } else {
                NO_TARGET
            }
            firedByte = if (pendingLocalShot) (0x80 or targetId) else 0
            dmg = pendingDamage
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
        }

        try {
            val seq = udpLan.nextOutgoingSeq()
            val tsMs = System.currentTimeMillis()
            sendBuffer.clear()
            sendBuffer.put(PKT_CLIENT_STATE.toByte())
            sendBuffer.put(myId.toByte())
            sendBuffer.putInt(seq)
            sendBuffer.putLong(tsMs)
            sendBuffer.putFloat(x)
            sendBuffer.putFloat(y)
            sendBuffer.putFloat(z)
            sendBuffer.putFloat(yaw)
            sendBuffer.putFloat(pitch)
            sendBuffer.put(hp.coerceIn(0, PlayerState.MAX_HP).toByte())
            sendBuffer.put(firedByte.toByte())
            sendBuffer.put(dmg.toByte())
            sendBuffer.put(postureByte.toByte())

            sendPacket.address = targetHost
            sendPacket.port = targetPort
            sendPacket.length = LanProtocol.CLIENT_STATE_SEQ_POSTURE_BYTES
            sock.send(sendPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleWorldStatePacket(len: Int, localNowMs: Long, hasSeqHeader: Boolean) {
        val entryCount = recvBuffer.get().toInt() and 0xFF
        val remSec = recvBuffer.short.toInt() and 0xFFFF
        val worldSeq = if (hasSeqHeader) recvBuffer.int else udpLan.nextOutgoingSeq()
        val hostTsMs = if (hasSeqHeader) recvBuffer.long else localNowMs
        val headerSize = if (hasSeqHeader) LanProtocol.WORLD_STATE_HEADER_SEQ_BYTES else 4
        val expectedBytes = headerSize + entryCount * WORLD_ENTRY_BYTES
        if (entryCount > PlayerState.MAX_PLAYERS || len < expectedBytes) return

        // Descartar snapshots de mundo duplicados o fuera de orden
        if (hasSeqHeader && !udpLan.acceptWorldSeq(worldSeq, hostTsMs, localNowMs)) {
            return
        }

        remainingRoundSeconds = remSec
        val myId = localPlayerId
        val prevHp = localHp
        val prevRound = matchState.currentRound
        val prevPhase = matchState.phase
        var mySpawnX = localX
        var mySpawnZ = localZ
        var mySpawnYaw = localYaw
        var myEntryHp = prevHp
        var activeMask = 0

        synchronized(stateLock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                players[i].active = false
            }

            var active = 0
            for (i in 0 until entryCount) {
                val id = recvBuffer.get().toInt() and 0xFF
                parsedIdsScratch[i] = id
                val x = recvBuffer.float
                val y = recvBuffer.float
                val z = recvBuffer.float
                val yaw = recvBuffer.float
                val pitch = recvBuffer.float
                val hp = recvBuffer.get().toInt() and 0xFF
                val flags = recvBuffer.get().toInt() and 0xFF
                val fired = (flags and 0x80) != 0
                val armModel = if ((flags and 0x40) != 0) LanProtocol.ARM_SLIM else LanProtocol.ARM_CLASSIC
                val posture = ((flags ushr 4) and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_KNOCKED)
                val skinId = (flags and 0x0F).coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)

                if (id in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[id]
                    p.set(id, true, x, y, z, yaw, pitch, hp, fired, skinId, armModel, posture)
                    activeMask = activeMask or (1 shl id)
                    active++
                    if (id == myId) {
                        localHp = hp
                        myEntryHp = hp
                        mySpawnX = x
                        mySpawnZ = z
                        mySpawnYaw = yaw
                        if (hp <= 0) {
                            localSpawnShieldUntilMs = 0L
                            localShieldActive = false
                            localShieldRemainingMs = 0
                        } else if (prevHp <= 0 && hp > 0) {
                            localSpawnShieldUntilMs = System.currentTimeMillis() + SpawnManager.DEFAULT_SPAWN_SHIELD_MS
                            localShieldActive = true
                            localShieldRemainingMs = SpawnManager.DEFAULT_SPAWN_SHIELD_MS.toInt()
                            pendingRespawn = true
                            respawnX = x
                            respawnZ = z
                            respawnYaw = yaw
                        } else if (hp > 0) {
                            // Reconciliación suave si el host corrige la posición del cliente
                            val dx = x - localX
                            val dy = y - localY
                            val dz = z - localZ
                            val distSq = dx * dx + dy * dy + dz * dz
                            if (distSq > RECONCILE_MIN_DIST_SQ) {
                                udpLan.submitLocalCorrection(dx, dy, dz)
                            }
                        }
                    } else {
                        udpLan.pushRemoteSnapshot(
                            id = id,
                            seq = worldSeq,
                            timestampMs = hostTsMs,
                            x = x,
                            y = y,
                            z = z,
                            yaw = yaw,
                            pitch = pitch,
                            hp = hp,
                            fired = fired,
                            skinId = skinId,
                            armModel = armModel,
                            posture = posture,
                            shieldActive = players[id].shieldActive,
                            lifeState = players[id].lifeState,
                            bleedPct = players[id].bleedPct,
                            revivePct = players[id].revivePct
                        )
                    }
                }
            }

            // Leer bloque opcional de modo, marcador, fase, equipos y supervivencia 4v4
            if (recvBuffer.remaining() >= 16) {
                val modeCode = recvBuffer.get().toInt() and 0xFF
                val phase = recvBuffer.get().toInt() and 0xFF
                val kLimit = recvBuffer.get().toInt() and 0xFF
                val aScore = recvBuffer.short.toInt() and 0xFFFF
                val bScore = recvBuffer.short.toInt() and 0xFFFF
                val winTeam = recvBuffer.get().toInt() and 0xFF
                val winPidRaw = recvBuffer.get().toInt() and 0xFF
                val curRound = (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 99)
                val reqRoundsToWin = (recvBuffer.get().toInt() and 0xFF).coerceIn(1, 20)
                val lastRndWinner = recvBuffer.get().toInt() and 0xFF
                val phaseRemMs = recvBuffer.int.coerceAtLeast(0)

                matchState.gameMode = GameMode.fromCode(modeCode)
                matchState.phase = when (phase) {
                    MatchState.PHASE_ENDED -> MatchState.PHASE_ENDED
                    MatchState.PHASE_ROUND_INTERMISSION -> MatchState.PHASE_ROUND_INTERMISSION
                    MatchState.PHASE_ROUND_PREP -> MatchState.PHASE_ROUND_PREP
                    else -> MatchState.PHASE_ACTIVE
                }
                matchState.killLimit = kLimit.coerceIn(1, 100)
                matchState.roundsToWin = reqRoundsToWin
                matchState.currentRound = curRound
                matchState.phaseRemainingMs = phaseRemMs
                matchState.alphaScore = aScore
                matchState.bravoScore = bScore
                matchState.winnerTeam = winTeam
                matchState.winnerPlayerId = if (winPidRaw in 0 until PlayerState.MAX_PLAYERS) winPidRaw else -1
                matchState.lastRoundWinnerTeam = lastRndWinner

                val enteredNewPrep = prevPhase == MatchState.PHASE_ROUND_INTERMISSION &&
                    matchState.phase != MatchState.PHASE_ROUND_INTERMISSION &&
                    matchState.phase != MatchState.PHASE_ENDED
                if ((curRound != prevRound || enteredNewPrep) && myEntryHp > 0) {
                    localSpawnShieldUntilMs = 0L
                    localShieldActive = false
                    localShieldRemainingMs = 0
                    pendingRespawn = true
                    respawnX = mySpawnX
                    respawnZ = mySpawnZ
                    respawnYaw = mySpawnYaw
                }

                for (i in 0 until entryCount) {
                    if (recvBuffer.remaining() < 6) break
                    val pTeamRaw = recvBuffer.get().toInt() and 0xFF
                    val pTeam = pTeamRaw and 0x03
                    val pShield = (pTeamRaw and 0x80) != 0
                    val pKills = recvBuffer.get().toInt() and 0xFF
                    val pDeaths = recvBuffer.get().toInt() and 0xFF
                    val pLife = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 2)
                    val pBleed = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 100)
                    val pRevive = (recvBuffer.get().toInt() and 0xFF).coerceIn(0, 100)
                    val pid = parsedIdsScratch[i]
                    if (pid in 0 until PlayerState.MAX_PLAYERS) {
                        players[pid].team = pTeam
                        players[pid].shieldActive = pShield
                        players[pid].kills = pKills
                        players[pid].deaths = pDeaths
                        players[pid].lifeState = pLife
                        players[pid].bleedPct = pBleed
                        players[pid].revivePct = pRevive
                        matchState.playerTeams[pid] = pTeam
                        matchState.playerKills[pid] = pKills
                        matchState.playerDeaths[pid] = pDeaths
                        fastPlayerTeams[pid] = pTeam
                        if (pid == myId) {
                            localShieldActive = pShield
                            localLifeState = pLife
                            localBleedPct = pBleed
                            localRevivePct = pRevive
                            if (!pShield) {
                                localSpawnShieldUntilMs = 0L
                                localShieldRemainingMs = 0
                            }
                        } else {
                            udpLan.updateRemoteShield(pid, pShield)
                            udpLan.updateRemoteVitalState(pid, pLife, pBleed, pRevive)
                        }
                    }
                }
                updateLocalRevivePromptLocked()
                syncPublishedMatchStatsLocked()
            }

            connectedCount = active
        }
        udpLan.markAllInactiveExceptSeen(activeMask)
    }

    private fun sendDiscoveryBeacon(sock: DatagramSocket) {
        if (beaconLength <= 0) return
        beaconPacket.port = DISCOVERY_PORT
        beaconPacket.length = beaconLength
        for (i in 0 until broadcastTargetCount) {
            val target = broadcastTargets[i] ?: continue
            try {
                beaconPacket.address = target
                sock.send(beaconPacket)
            } catch (_: IOException) {
            }
        }
    }

    private fun populateBroadcastTargets() {
        var count = 0
        try {
            broadcastTargets[count++] = InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            if (interfaces != null) {
                while (interfaces.hasMoreElements() && count < MAX_BROADCAST_TARGETS) {
                    val netIf = interfaces.nextElement()
                    if (!netIf.isUp || netIf.isLoopback) continue
                    val list = netIf.interfaceAddresses
                    for (i in 0 until list.size) {
                        if (count >= MAX_BROADCAST_TARGETS) break
                        val bcast = list[i].broadcast ?: continue
                        var duplicate = false
                        for (j in 0 until count) {
                            if (broadcastTargets[j] == bcast) {
                                duplicate = true
                                break
                            }
                        }
                        if (!duplicate) {
                            broadcastTargets[count++] = bcast
                        }
                    }
                }
            }
        } catch (_: SocketException) {
        }
        broadcastTargetCount = count
    }

    private fun matchesBeaconPrefix(data: ByteArray, length: Int): Boolean {
        if (length < BEACON_PREFIX_BYTES.size) return false
        for (i in BEACON_PREFIX_BYTES.indices) {
            if (data[i] != BEACON_PREFIX_BYTES[i]) return false
        }
        return true
    }

    private fun resetRosterLocked() {
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            players[i].reset()
            fastPlayerTeams[i] = GameMode.TEAM_NONE
            fastPlayerWeapons[i] = 0
            clientAddresses[i] = null
            clientPorts[i] = 0
            hasHitSeq[i] = false
            lastHitSeqs[i] = 0
        }
        latestScoreboard.entryCount = 0
        for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
            latestScoreboard.entries[i].reset()
        }
        for (i in 0 until MAX_KILL_FEED) {
            killFeedEvents[i].seq = 0
            killFeedEvents[i].killerId = -1
            killFeedEvents[i].victimId = -1
            killFeedEvents[i].weaponId = 0
            killFeedEvents[i].isHeadshot = false
            killFeedEvents[i].isFinish = false
            killFeedEvents[i].isKnock = false
        }
        killFeedCount = 0
        killFeedHead = 0
        lastScoreboardSeq = 0
        hasScoreboardSeq = false
        lastKillEventSeq = 0
        hasKillEventSeq = false
        lastRoundEndSeq = 0
        hasRoundEndSeq = false
        scoreboardDirty = false
        roundEndBurstPending = false
        pendingKillValid = false
        pendingKillIsFinish = false
        pendingKillIsKnock = false
        localLifeState = PlayerLifeState.ALIVE.code
        localBleedPct = 0
        localRevivePct = 0
        currentRoundNumber = 1
        roundsToWin = TeamMatchController.TARGET_ROUND_WINS
        phaseRemainingMs = 0
        roundBannerTeam = GameMode.TEAM_NONE
        roundBannerCompletedRound = 1
        canReviveTeammate = false
        reviveTargetPlayerId = -1
        nearbyTeammateRevivePct = 0
        localReviveHeld = false
        localSpawnShieldUntilMs = 0L
        localShieldActive = false
        localShieldRemainingMs = 0
        localHitSeq = 0
        hasConfirmedClientHitSeq = false
        lastConfirmedClientHitSeq = 0
        clearLocalHitMarker()
        udpLan.reset()
    }

    private fun countActiveLocked(): Int {
        var count = 0
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            if (players[i].active) count++
        }
        return count
    }

    private fun sleepRemainingTick(tickStartMs: Long) {
        val elapsed = System.currentTimeMillis() - tickStartMs
        val sleepMs = TICK_INTERVAL_MS - elapsed
        if (sleepMs > 0L) {
            try {
                Thread.sleep(sleepMs)
            } catch (_: InterruptedException) {
            }
        }
    }

    private fun resolveLocalIpv4(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "Sin LAN"
            while (interfaces.hasMoreElements()) {
                val netIf = interfaces.nextElement()
                if (!netIf.isUp || netIf.isLoopback) continue
                val addrs = netIf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr.address.size == 4) {
                        val host = addr.hostAddress
                        if (!host.isNullOrEmpty()) return host
                    }
                }
            }
            "Sin LAN"
        } catch (_: SocketException) {
            "Sin LAN"
        }
    }

    private fun acquireMulticastLock() {
        val lock = multicastLock ?: return
        if (!lock.isHeld) {
            lock.acquire()
        }
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        if (lock.isHeld) {
            lock.release()
        }
    }

    companion object {
        const val HOST_PORT: Int = LanProtocol.HOST_PORT
        const val DISCOVERY_PORT: Int = LanProtocol.DISCOVERY_PORT
        const val NO_TARGET: Int = 0x7F
        const val BEACON_PREFIX: String = "LAN_ARENA_ROOM"

        const val PKT_JOIN_REQUEST: Int = LanProtocol.MSG_JOIN_REQ
        const val PKT_JOIN_ACK: Int = LanProtocol.MSG_JOIN_OK
        const val PKT_CLIENT_STATE: Int = LanProtocol.MSG_CLIENT_STATE
        const val PKT_WORLD_STATE: Int = LanProtocol.MSG_WORLD_STATE
        const val PKT_LEAVE: Int = LanProtocol.MSG_LEAVE
        const val PKT_LEAVE_REQ: Int = LanProtocol.MSG_LEAVE_REQ
        const val PKT_ROOM_INFO_REQ: Int = LanProtocol.MSG_ROOM_INFO_REQ
        const val PKT_ROOM_INFO_RESP: Int = LanProtocol.MSG_ROOM_INFO_RESP
        const val PKT_JOIN_DENIED: Int = LanProtocol.MSG_JOIN_DENY
        const val PKT_AUTH_CHECK_REQ: Int = LanProtocol.MSG_AUTH_REQ
        const val PKT_AUTH_CHECK_RESP: Int = LanProtocol.MSG_AUTH_RESP
        const val PKT_NET_PONG: Int = LanProtocol.MSG_NET_PONG
        const val PKT_HIT_REPORT: Int = LanProtocol.MSG_HIT_REPORT
        const val PKT_HIT_CONFIRM: Int = LanProtocol.MSG_HIT_CONFIRM
        const val PKT_PLAYER_LEFT: Int = LanProtocol.MSG_PLAYER_LEFT
        const val PKT_ROOM_CLOSED: Int = LanProtocol.MSG_ROOM_CLOSED
        const val PKT_SCOREBOARD_SNAP: Int = LanProtocol.MSG_SCOREBOARD_SNAP
        const val PKT_KILL_EVENT: Int = LanProtocol.MSG_KILL_EVENT
        const val PKT_ROUND_END: Int = LanProtocol.MSG_ROUND_END

        const val DENY_WRONG_PASSWORD: Int = LanProtocol.DENY_WRONG_PASSWORD
        const val DENY_ROOM_FULL: Int = LanProtocol.DENY_ROOM_FULL
        const val SHA256_BYTES: Int = LanProtocol.SHA256_BYTES
        private const val RECONCILE_MIN_DIST_SQ: Float = 1.44f // ~1.2 m mínimo para evitar rubberbanding por RTT normal a 20 Hz

        private val BEACON_PREFIX_BYTES: ByteArray = BEACON_PREFIX.toByteArray(Charsets.US_ASCII)

        private const val TICK_INTERVAL_MS: Long = 50L // 20 Hz
        private const val SCOREBOARD_INTERVAL_MS: Long = 300L // ~3.3 Hz (2-4 Hz)
        private const val DISCOVERY_INTERVAL_MS: Long = 1000L // 1 Hz
        private const val JOIN_RETRY_MS: Long = 500L
        private const val CLIENT_TIMEOUT_MS: Long = 5000L
        private const val SOCKET_TIMEOUT_MS: Int = 40
        private const val MUZZLE_HOLD_MS: Long = 150L
        private const val ROUND_END_BURST_COUNT: Int = 3
        const val MAX_KILL_FEED: Int = 4

        // type(1) + id(1) + x,y,z,yaw,pitch(20) + hp(1) + fired/target(1) + damage(1) = 25 bytes
        private const val CLIENT_STATE_PACKET_BYTES: Int = 25
        // id(1) + x,y,z,yaw,pitch(20) + hp(1) + flags(1) = 23 bytes
        private const val WORLD_ENTRY_BYTES: Int = 23

        private const val RECV_BUFFER_SIZE: Int = 512
        private const val SEND_BUFFER_SIZE: Int = 512
        private const val MAX_BROADCAST_TARGETS: Int = 8

        private val SPAWN_X: FloatArray = floatArrayOf(0f, 0f, -11.2f, 11.2f, -11.2f, 11.2f, -11.9f, 11.9f)
        private val SPAWN_Z: FloatArray = floatArrayOf(14.2f, -14.2f, 10.6f, -10.6f, -10.6f, 10.6f, 0f, 0f)
        private val SPAWN_YAW: FloatArray = floatArrayOf(0f, 3.1415927f, 0.65f, -2.49f, 2.49f, -0.65f, 1.5707964f, -1.5707964f)

        private fun defaultHitMarkerDurationMs(kind: HitKind): Long = when (kind) {
            HitKind.HEAD -> 210L
            HitKind.SHIELD -> 170L
            HitKind.BODY -> 150L
            HitKind.NONE -> 0L
        }
    }
}
