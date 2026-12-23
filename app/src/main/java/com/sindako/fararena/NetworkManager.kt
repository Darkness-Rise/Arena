package com.sindako.fararena

import android.content.Context
import android.net.wifi.WifiManager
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
        localWeaponIndex = weapons.weaponIndex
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

    private val hitReportBytes: ByteArray = ByteArray(LanProtocol.HIT_REPORT_BYTES)
    private val hitReportBuffer: ByteBuffer = ByteBuffer.wrap(hitReportBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitReportPacket: DatagramPacket = DatagramPacket(hitReportBytes, LanProtocol.HIT_REPORT_BYTES)

    private val hitConfirmBytes: ByteArray = ByteArray(LanProtocol.HIT_CONFIRM_BYTES)
    private val hitConfirmBuffer: ByteBuffer = ByteBuffer.wrap(hitConfirmBytes).order(ByteOrder.BIG_ENDIAN)
    private val hitConfirmPacket: DatagramPacket = DatagramPacket(hitConfirmBytes, LanProtocol.HIT_CONFIRM_BYTES)

    private val lastHitSeqs: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val hasHitSeq: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)
    private var localHitSeq: Int = 0

    // Confirmación ligera de impacto recibida del host (consumida por GameRenderer)
    @Volatile
    private var pendingConfirmZoneCode: Int = -1

    @Volatile
    private var pendingConfirmDamage: Int = 0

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

    fun startOffline(skinId: Int = 0, weaponDamage: Int = PlayerState.DAMAGE_PER_SHOT, roundMins: Int = 5) {
        stop()
        udpLan.beginSession(isHost = false, isClient = false)
        role = Role.OFFLINE
        localPlayerId = 0
        localSkinId = skinId
        localWeaponDamage = weaponDamage
        localHp = PlayerState.MAX_HP
        connectedCount = 1
        roundMinutes = roundMins.coerceIn(1, 30)
        remainingRoundSeconds = roundMinutes * 60
        hostIpText = "Local"
        statusText = "Práctica local"
        joinDeniedMessage = null
        sessionEndedMessage = null

        synchronized(stateLock) {
            resetRosterLocked()
            localX = SPAWN_X[0]
            localY = 0f
            localZ = SPAWN_Z[0]
            localYaw = SPAWN_YAW[0]
            localPitch = 0f
            pendingRespawn = true
            respawnX = SPAWN_X[0]
            respawnZ = SPAWN_Z[0]
            respawnYaw = SPAWN_YAW[0]
        }
    }

    fun startHost(
        name: String,
        roundMins: Int,
        passwordHashHex: String,
        skinId: Int,
        weaponDamage: Int,
        port: Int = HOST_PORT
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
        roomPasswordHash = GamePrefs.hexToBytes(passwordHashHex)
        roomHasPassword = roomPasswordHash.size == SHA256_BYTES
        hostIpText = resolveLocalIpv4()
        statusText = if (roomHasPassword) "Sala privada $hostIpText" else "Sala $hostIpText"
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

        synchronized(stateLock) {
            resetRosterLocked()
            val p0 = players[0]
            p0.set(0, true, SPAWN_X[0], 0f, SPAWN_Z[0], SPAWN_YAW[0], 0f, PlayerState.MAX_HP, false, skinId, localArmModel)
            p0.weaponIndex = localWeaponIndex
            p0.lastSeenMs = System.currentTimeMillis()
            localX = SPAWN_X[0]
            localY = 0f
            localZ = SPAWN_Z[0]
            localYaw = SPAWN_YAW[0]
            localPitch = 0f
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
            pendingRespawn = true
            respawnX = SPAWN_X[0]
            respawnZ = SPAWN_Z[0]
            respawnYaw = SPAWN_YAW[0]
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
        weaponDamage: Int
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
            localX = 0f
            localY = 0f
            localZ = 6.5f
            localYaw = 0f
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
        val safePosture = posture.coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_SLIDE)
        synchronized(stateLock) {
            localX = x
            localY = y
            localZ = z
            localYaw = yaw
            localPitch = pitch
            localPosture = safePosture
            if (role == Role.HOST) {
                val p0 = players[0]
                if (p0.active && p0.hp > 0) {
                    p0.x = x
                    p0.y = y
                    p0.z = z
                    p0.yaw = yaw
                    p0.pitch = pitch
                    p0.posture = safePosture
                }
            }
        }
    }

    fun recordLocalShot(
        hitTargetId: Int,
        baseDamage: Int = localWeaponDamage,
        hitZone: HitboxZone = HitboxZone.TORSO
    ) {
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (role == Role.HOST) {
                val p0 = players[0]
                p0.fired = true
                p0.firedUntilMs = now + MUZZLE_HOLD_MS
                if (hitTargetId in 1 until PlayerState.MAX_PLAYERS && hitZone.isValidHit) {
                    val finalDmg = CombatSystem.validateHostHit(p0, players[hitTargetId], hitZone, baseDamage)
                    if (finalDmg > 0) {
                        applyHitLocked(hitTargetId, finalDmg, now)
                        pendingConfirmZoneCode = hitZone.code
                        pendingConfirmDamage = finalDmg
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
            sendHitReportPacket(hitTargetId, hitZone, baseDamage)
        }
    }

    /**
     * Consume la última confirmación de impacto recibida del host (zona + daño) sin allocs.
     * Devuelve el código de [HitboxZone] o `-1` si no hay confirmación pendiente.
     */
    fun consumeHitConfirm(outDamage: IntArray): Int {
        val z = pendingConfirmZoneCode
        if (z < 0) return -1
        outDamage[0] = pendingConfirmDamage
        pendingConfirmZoneCode = -1
        pendingConfirmDamage = 0
        return z
    }

    private fun sendHitReportPacket(targetId: Int, zone: HitboxZone, baseDamage: Int) {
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
                seq = seq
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
                    remoteWeaponIdx = LoadoutPrefs.weaponIndexOf(wId)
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
                                recvBuffer.get() // activeSlot validado (0..2)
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
        synchronized(stateLock) {
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (players[i].active &&
                    clientPorts[i] == port &&
                    clientAddresses[i] == addr
                ) {
                    assignedId = i
                    players[i].lastSeenMs = now
                    players[i].skinId = skinId
                    players[i].armModel = remoteArmModel
                    players[i].weaponIndex = remoteWeaponIdx
                    players[i].customSkinHash = remoteSkinHash
                    players[i].localSkinSlot = safeFallbackSlot
                    break
                }
            }
            if (assignedId == -1) {
                for (i in 1 until PlayerState.MAX_PLAYERS) {
                    if (!players[i].active) {
                        assignedId = i
                        clientAddresses[i] = addr
                        clientPorts[i] = port
                        players[i].set(
                            id = i,
                            active = true,
                            x = SPAWN_X[i],
                            y = 0f,
                            z = SPAWN_Z[i],
                            yaw = SPAWN_YAW[i],
                            pitch = 0f,
                            hp = PlayerState.MAX_HP,
                            fired = false,
                            skinId = skinId,
                            armModel = remoteArmModel
                        )
                        players[i].weaponIndex = remoteWeaponIdx
                        players[i].customSkinHash = remoteSkinHash
                        players[i].localSkinSlot = safeFallbackSlot
                        players[i].lastSeenMs = now
                        players[i].respawnTimer = 0f
                        players[i].firedUntilMs = 0L
                        break
                    }
                }
            }
            connectedCount = countActiveLocked()
        }

        if (assignedId >= 1) {
            try {
                ctrlRespBuffer.clear()
                ctrlRespBuffer.put(PKT_JOIN_ACK.toByte())
                ctrlRespBuffer.put(assignedId.toByte())
                ctrlRespBuffer.put(roundMinutes.toByte())
                ctrlRespPacket.address = addr
                ctrlRespPacket.port = port
                ctrlRespPacket.length = 3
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
        val posture = if (recvBuffer.remaining() >= 1) {
            (recvBuffer.get().toInt() and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_SLIDE)
        } else {
            PlayerState.POSTURE_STAND
        }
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

        synchronized(stateLock) {
            val p = players[playerId]
            if (!p.active) return
            if (clientPorts[playerId] != port || clientAddresses[playerId] != addr) return

            p.lastSeenMs = now
            if (p.hp > 0) {
                p.x = x
                p.y = y
                p.z = z
                p.yaw = yaw
                p.pitch = pitch
                p.posture = posture
            }
            if (didFire) {
                p.fired = true
                p.firedUntilMs = now + MUZZLE_HOLD_MS
                // Si el cliente envió un paquete heredado sin MSG_HIT_REPORT, mantiene compatibilidad
                if (!hasSeqHeader && p.hp > 0 && hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitTargetId != playerId) {
                    applyHitLocked(hitTargetId, damage, now)
                }
            }
            snapHp = p.hp
            snapFired = p.fired
            snapSkinId = p.skinId
            snapArmModel = p.armModel
        }

        val pushSeq = if (hasSeqHeader) seq else udpLan.nextOutgoingSeq()
        udpLan.pushRemoteSnapshot(
            id = playerId,
            seq = pushSeq,
            timestampMs = now,
            x = x,
            y = y,
            z = z,
            yaw = yaw,
            pitch = pitch,
            hp = snapHp,
            fired = snapFired,
            skinId = snapSkinId,
            armModel = snapArmModel,
            posture = posture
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
        if (attackerId !in 1 until PlayerState.MAX_PLAYERS) return
        if (targetId !in 0 until PlayerState.MAX_PLAYERS || targetId == attackerId) return

        val zone = HitboxZone.fromCode(zoneCode)
        if (!zone.isValidHit) return

        var appliedDamage = 0
        var killed = false
        synchronized(stateLock) {
            val shooter = players[attackerId]
            val target = players[targetId]
            if (!shooter.active) return
            if (clientPorts[attackerId] != port || clientAddresses[attackerId] != addr) return

            if (hasHitSeq[attackerId] && (hitSeq - lastHitSeqs[attackerId]) <= 0) {
                return
            }
            hasHitSeq[attackerId] = true
            lastHitSeqs[attackerId] = hitSeq

            appliedDamage = CombatSystem.validateHostHit(shooter, target, zone, baseDamage)
            if (appliedDamage > 0) {
                val beforeHp = target.hp
                applyHitLocked(targetId, appliedDamage, now)
                killed = beforeHp > 0 && target.hp <= 0
                shooter.fired = true
                shooter.firedUntilMs = now + MUZZLE_HOLD_MS
            }
        }

        if (appliedDamage > 0) {
            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                try {
                    val len = LanProtocol.writeHitConfirm(
                        hitConfirmBuffer,
                        targetId = targetId,
                        zoneCode = zone.code,
                        appliedDamage = appliedDamage,
                        killed = killed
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
                clientAddresses[playerId] = null
                clientPorts[playerId] = 0
                hasHitSeq[playerId] = false
                lastHitSeqs[playerId] = 0
                connectedCount = countActiveLocked()
                evicted = true
            }
        }
        if (evicted) {
            udpLan.evictRemotePlayer(playerId)
            broadcastPlayerLeft(sock, playerId, reason)
        }
    }

    private fun applyHitLocked(targetId: Int, damage: Int, now: Long) {
        val target = players[targetId]
        if (!target.active || target.hp <= 0) return
        val nextHp = target.hp - damage
        if (nextHp <= 0) {
            target.hp = 0
            target.respawnTimer = PlayerState.RESPAWN_SECONDS
        } else {
            target.hp = nextHp
        }
        target.lastSeenMs = if (targetId == 0) now else target.lastSeenMs
        if (targetId == 0) {
            localHp = target.hp
        }
    }

    private fun runHostTickLoop() {
        populateBroadcastTargets()
        var lastTickMs = System.currentTimeMillis()
        var lastBroadcastMs = 0L
        var roundAccumSec = 0f

        while (running) {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastTickMs).coerceIn(0L, 100L)) * 0.001f
            lastTickMs = now

            // Count down round timer (auto-restarts round cleanly when reaching 0)
            roundAccumSec += dtSec
            if (roundAccumSec >= 1.0f) {
                roundAccumSec -= 1.0f
                val rem = remainingRoundSeconds - 1
                remainingRoundSeconds = if (rem < 0) roundMinutes * 60 else rem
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
                synchronized(stateLock) {
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue

                        if (i != 0 && now - p.lastSeenMs > CLIENT_TIMEOUT_MS) {
                            p.reset()
                            clientAddresses[i] = null
                            clientPorts[i] = 0
                            hasHitSeq[i] = false
                            lastHitSeqs[i] = 0
                            timedOutMask = timedOutMask or (1 shl i)
                            continue
                        }

                        if (p.fired && now >= p.firedUntilMs) {
                            p.fired = false
                        }

                        if (p.hp <= 0) {
                            p.respawnTimer -= dtSec
                            if (p.respawnTimer <= 0f) {
                                p.hp = PlayerState.MAX_HP
                                p.respawnTimer = 0f
                                p.x = SPAWN_X[i]
                                p.y = 0f
                                p.z = SPAWN_Z[i]
                                p.yaw = SPAWN_YAW[i]
                                p.pitch = 0f
                                if (i == 0) {
                                    localHp = PlayerState.MAX_HP
                                    pendingRespawn = true
                                    respawnX = p.x
                                    respawnZ = p.z
                                    respawnYaw = p.yaw
                                }
                            }
                        }

                        activeCount++
                    }
                    connectedCount = activeCount
                    localHp = players[0].hp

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
            }

            sleepRemainingTick(lastTickMs)
        }
    }

    private fun updateBeaconPayload() {
        val flag = if (roomHasPassword) "1" else "0"
        val text = "$BEACON_PREFIX|$roomName|$hostListenPort|$connectedCount|${PlayerState.MAX_PLAYERS}|$flag|$roundMinutes"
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
                            if (assigned in 1 until PlayerState.MAX_PLAYERS) {
                                localPlayerId = assigned
                                roundMinutes = mins
                                remainingRoundSeconds = mins * 60
                                lastHostPacketMs = System.currentTimeMillis()
                                udpLan.updateClientEndpoint(assigned, targetHost, targetHostPort)
                                statusText = "ID #$assigned conectado"
                                synchronized(stateLock) {
                                    localX = SPAWN_X[assigned]
                                    localY = 0f
                                    localZ = SPAWN_Z[assigned]
                                    localYaw = SPAWN_YAW[assigned]
                                    localPitch = 0f
                                    pendingRespawn = true
                                    respawnX = SPAWN_X[assigned]
                                    respawnZ = SPAWN_Z[assigned]
                                    respawnYaw = SPAWN_YAW[assigned]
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
                    PKT_NET_PONG -> {
                        if (len >= LanProtocol.NET_PONG_BYTES) {
                            val echoTs = recvBuffer.long
                            udpLan.recordPong(echoTs, System.currentTimeMillis())
                        }
                    }
                    PKT_HIT_CONFIRM -> {
                        if (len >= LanProtocol.HIT_CONFIRM_BYTES) {
                            recvBuffer.get() // targetId
                            val zoneCode = recvBuffer.get().toInt() and 0xFF
                            val appliedDmg = recvBuffer.get().toInt() and 0xFF
                            if (zoneCode in 0 until HitboxZone.ZONE_COUNT && appliedDmg > 0) {
                                pendingConfirmDamage = appliedDmg
                                pendingConfirmZoneCode = zoneCode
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
                                    connectedCount = countActiveLocked()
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
            postureByte = localPosture and 0x03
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
        var activeMask = 0

        synchronized(stateLock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                players[i].active = false
            }

            var active = 0
            for (i in 0 until entryCount) {
                val id = recvBuffer.get().toInt() and 0xFF
                val x = recvBuffer.float
                val y = recvBuffer.float
                val z = recvBuffer.float
                val yaw = recvBuffer.float
                val pitch = recvBuffer.float
                val hp = recvBuffer.get().toInt() and 0xFF
                val flags = recvBuffer.get().toInt() and 0xFF
                val fired = (flags and 0x80) != 0
                val armModel = if ((flags and 0x40) != 0) LanProtocol.ARM_SLIM else LanProtocol.ARM_CLASSIC
                val posture = ((flags ushr 4) and 0x03).coerceIn(PlayerState.POSTURE_STAND, PlayerState.POSTURE_SLIDE)
                val skinId = (flags and 0x0F).coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)

                if (id in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[id]
                    p.set(id, true, x, y, z, yaw, pitch, hp, fired, skinId, armModel, posture)
                    activeMask = activeMask or (1 shl id)
                    active++
                    if (id == myId) {
                        localHp = hp
                        if (prevHp <= 0 && hp > 0) {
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
                            posture = posture
                        )
                    }
                }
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
            clientAddresses[i] = null
            clientPorts[i] = 0
            hasHitSeq[i] = false
            lastHitSeqs[i] = 0
        }
        localHitSeq = 0
        pendingConfirmZoneCode = -1
        pendingConfirmDamage = 0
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

        const val DENY_WRONG_PASSWORD: Int = LanProtocol.DENY_WRONG_PASSWORD
        const val DENY_ROOM_FULL: Int = LanProtocol.DENY_ROOM_FULL
        const val SHA256_BYTES: Int = LanProtocol.SHA256_BYTES
        private const val RECONCILE_MIN_DIST_SQ: Float = 1.44f // ~1.2 m mínimo para evitar rubberbanding por RTT normal a 20 Hz

        private val BEACON_PREFIX_BYTES: ByteArray = BEACON_PREFIX.toByteArray(Charsets.US_ASCII)

        private const val TICK_INTERVAL_MS: Long = 50L // 20 Hz
        private const val DISCOVERY_INTERVAL_MS: Long = 1000L // 1 Hz
        private const val JOIN_RETRY_MS: Long = 500L
        private const val CLIENT_TIMEOUT_MS: Long = 5000L
        private const val SOCKET_TIMEOUT_MS: Int = 40
        private const val MUZZLE_HOLD_MS: Long = 150L

        // type(1) + id(1) + x,y,z,yaw,pitch(20) + hp(1) + fired/target(1) + damage(1) = 25 bytes
        private const val CLIENT_STATE_PACKET_BYTES: Int = 25
        // id(1) + x,y,z,yaw,pitch(20) + hp(1) + flags(1) = 23 bytes
        private const val WORLD_ENTRY_BYTES: Int = 23

        private const val RECV_BUFFER_SIZE: Int = 512
        private const val SEND_BUFFER_SIZE: Int = 256
        private const val MAX_BROADCAST_TARGETS: Int = 8

        private val SPAWN_X: FloatArray = floatArrayOf(0f, 0f, -6.5f, 6.5f, -4.6f, 4.6f, -4.6f, 4.6f)
        private val SPAWN_Z: FloatArray = floatArrayOf(6.5f, -6.5f, 0f, 0f, 4.6f, 4.6f, -4.6f, -4.6f)
        private val SPAWN_YAW: FloatArray = floatArrayOf(0f, 3.1415927f, 1.5707964f, -1.5707964f, 0.7854f, -0.7854f, 2.3562f, -2.3562f)
    }
}
