package com.sindako.fararena

import android.content.Context
import android.net.wifi.WifiManager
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
    private var pendingLocalShot: Boolean = false
    private var pendingHitTargetId: Int = NO_TARGET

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

    // Separate tiny packets to avoid racing with tickThread's sendBuffer
    private val joinAckBytes: ByteArray = ByteArray(2)
    private val joinAckPacket: DatagramPacket = DatagramPacket(joinAckBytes, joinAckBytes.size)
    private val leaveBytes: ByteArray = ByteArray(2)
    private val leavePacket: DatagramPacket = DatagramPacket(leaveBytes, leaveBytes.size)

    private val discRecvBytes: ByteArray = ByteArray(64)
    private val discRecvPacket: DatagramPacket = DatagramPacket(discRecvBytes, discRecvBytes.size)

    private val beaconBytes: ByteArray = BEACON_TEXT.toByteArray(Charsets.US_ASCII)
    private val beaconPacket: DatagramPacket = DatagramPacket(beaconBytes, beaconBytes.size)

    private val broadcastTargets: Array<InetAddress?> = arrayOfNulls(MAX_BROADCAST_TARGETS)
    private var broadcastTargetCount: Int = 0

    // Client endpoint pointing to discovered host
    @Volatile
    private var hostAddress: InetAddress? = null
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

    fun startOffline() {
        stop()
        role = Role.OFFLINE
        localPlayerId = 0
        localHp = PlayerState.MAX_HP
        connectedCount = 1
        hostIpText = "Local"
        statusText = "Práctica local"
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

    fun startHost() {
        stop()
        acquireMulticastLock()
        running = true
        role = Role.HOST
        localPlayerId = 0
        localHp = PlayerState.MAX_HP
        connectedCount = 1
        hostIpText = resolveLocalIpv4()
        statusText = "Sala $hostIpText"

        synchronized(stateLock) {
            resetRosterLocked()
            val p0 = players[0]
            p0.set(0, true, SPAWN_X[0], 0f, SPAWN_Z[0], SPAWN_YAW[0], 0f, PlayerState.MAX_HP, false)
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

        recvThread = Thread({ runHostReceiveLoop() }, "LanArena-HostRecv").apply {
            isDaemon = true
            start()
        }
        tickThread = Thread({ runHostTickLoop() }, "LanArena-HostTick").apply {
            isDaemon = true
            start()
        }
    }

    fun startClient() {
        stop()
        acquireMulticastLock()
        running = true
        role = Role.CLIENT
        localPlayerId = -1
        localHp = PlayerState.MAX_HP
        connectedCount = 0
        hostAddress = null
        hostIpText = "Buscando..."
        statusText = "Buscando sala..."
        lastHostPacketMs = 0L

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

        discThread = Thread({ runClientDiscoveryLoop() }, "LanArena-ClientDisc").apply {
            isDaemon = true
            start()
        }
        tickThread = Thread({ runClientNetworkLoop() }, "LanArena-ClientNet").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        val wasClient = role == Role.CLIENT && localPlayerId in 1 until PlayerState.MAX_PLAYERS
        val targetHost = hostAddress
        val activeGameSock = gameSocket
        val activeDiscSock = discoverySocket
        val myId = localPlayerId

        running = false
        gameSocket = null
        discoverySocket = null
        hostAddress = null
        recvThread = null
        tickThread = null
        discThread = null

        try {
            activeDiscSock?.close()
        } catch (_: Exception) {
        }

        if (wasClient && targetHost != null && activeGameSock != null && !activeGameSock.isClosed) {
            // Send PKT_LEAVE off the main thread to avoid NetworkOnMainThreadException on API 19+
            Thread({
                try {
                    leaveBytes[0] = PKT_LEAVE.toByte()
                    leaveBytes[1] = myId.toByte()
                    leavePacket.address = targetHost
                    leavePacket.port = HOST_PORT
                    leavePacket.length = 2
                    activeGameSock.send(leavePacket)
                } catch (_: IOException) {
                } finally {
                    try {
                        activeGameSock.close()
                    } catch (_: Exception) {
                    }
                }
            }, "LanArena-Leave").apply {
                isDaemon = true
                start()
            }
        } else {
            try {
                activeGameSock?.close()
            } catch (_: Exception) {
            }
        }
        releaseMulticastLock()
    }

    fun updateLocalState(x: Float, y: Float, z: Float, yaw: Float, pitch: Float) {
        synchronized(stateLock) {
            localX = x
            localY = y
            localZ = z
            localYaw = yaw
            localPitch = pitch
            if (role == Role.HOST) {
                val p0 = players[0]
                if (p0.active && p0.hp > 0) {
                    p0.x = x
                    p0.y = y
                    p0.z = z
                    p0.yaw = yaw
                    p0.pitch = pitch
                }
            }
        }
    }

    fun recordLocalShot(hitTargetId: Int) {
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (role == Role.HOST) {
                val p0 = players[0]
                p0.fired = true
                p0.firedUntilMs = now + MUZZLE_HOLD_MS
                if (hitTargetId in 1 until PlayerState.MAX_PLAYERS) {
                    applyHitLocked(hitTargetId, now)
                }
            } else if (role == Role.CLIENT) {
                pendingLocalShot = true
                pendingHitTargetId = hitTargetId
            }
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
                bind(InetSocketAddress(HOST_PORT))
            }
            gameSocket = sock
        } catch (_: SocketException) {
            statusText = "Error puerto UDP $HOST_PORT"
            running = false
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
                    PKT_JOIN_REQUEST -> handleJoinRequest(sock, senderAddr, senderPort, now)
                    PKT_CLIENT_STATE -> {
                        if (len >= CLIENT_STATE_PACKET_BYTES) {
                            handleClientStatePacket(senderAddr, senderPort, now)
                        }
                    }
                    PKT_LEAVE -> {
                        if (len >= 2) {
                            val id = recvBuffer.get().toInt() and 0xFF
                            handleClientLeave(id, senderAddr, senderPort)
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

    private fun handleJoinRequest(
        sock: DatagramSocket,
        addr: InetAddress,
        port: Int,
        now: Long
    ) {
        var assignedId = -1
        synchronized(stateLock) {
            // Re-use slot if same client retries JOIN
            for (i in 1 until PlayerState.MAX_PLAYERS) {
                if (players[i].active &&
                    clientPorts[i] == port &&
                    clientAddresses[i] == addr
                ) {
                    assignedId = i
                    players[i].lastSeenMs = now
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
                            fired = false
                        )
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
                joinAckBytes[0] = PKT_JOIN_ACK.toByte()
                joinAckBytes[1] = assignedId.toByte()
                joinAckPacket.address = addr
                joinAckPacket.port = port
                joinAckPacket.length = 2
                sock.send(joinAckPacket)
            } catch (_: IOException) {
            }
        }
    }

    private fun handleClientStatePacket(addr: InetAddress, port: Int, now: Long) {
        val playerId = recvBuffer.get().toInt() and 0xFF
        val x = recvBuffer.float
        val y = recvBuffer.float
        val z = recvBuffer.float
        val yaw = recvBuffer.float
        val pitch = recvBuffer.float
        val clientHpIgnored = recvBuffer.get().toInt() and 0xFF
        val firedAndTarget = recvBuffer.get().toInt() and 0xFF
        if (playerId !in 1 until PlayerState.MAX_PLAYERS || clientHpIgnored < 0) return

        val didFire = (firedAndTarget and 0x80) != 0
        val hitTargetId = firedAndTarget and 0x7F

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
            }
            if (didFire) {
                p.fired = true
                p.firedUntilMs = now + MUZZLE_HOLD_MS
                if (hitTargetId in 0 until PlayerState.MAX_PLAYERS && hitTargetId != playerId) {
                    applyHitLocked(hitTargetId, now)
                }
            }
        }
    }

    private fun handleClientLeave(playerId: Int, addr: InetAddress, port: Int) {
        if (playerId !in 1 until PlayerState.MAX_PLAYERS) return
        synchronized(stateLock) {
            if (clientPorts[playerId] == port && clientAddresses[playerId] == addr) {
                players[playerId].reset()
                clientAddresses[playerId] = null
                clientPorts[playerId] = 0
                connectedCount = countActiveLocked()
            }
        }
    }

    private fun applyHitLocked(targetId: Int, now: Long) {
        val target = players[targetId]
        if (!target.active || target.hp <= 0) return
        val nextHp = target.hp - PlayerState.DAMAGE_PER_SHOT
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

        while (running) {
            val now = System.currentTimeMillis()
            val dtSec = ((now - lastTickMs).coerceIn(0L, 100L)) * 0.001f
            lastTickMs = now

            val sock = gameSocket
            if (sock != null && !sock.isClosed) {
                // 1 Hz room discovery broadcast on port 45455
                if (now - lastBroadcastMs >= DISCOVERY_INTERVAL_MS) {
                    lastBroadcastMs = now
                    sendDiscoveryBeacon(sock)
                }

                // Update timeouts, muzzle flash expiry, respawns, and build snapshot
                var payloadLen = 0
                var activeCount = 0
                synchronized(stateLock) {
                    for (i in 0 until PlayerState.MAX_PLAYERS) {
                        val p = players[i]
                        if (!p.active) continue

                        if (i != 0 && now - p.lastSeenMs > CLIENT_TIMEOUT_MS) {
                            p.reset()
                            clientAddresses[i] = null
                            clientPorts[i] = 0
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

                    // Serialize PKT_WORLD_STATE once into reusable sendBuffer
                    sendBuffer.clear()
                    sendBuffer.put(PKT_WORLD_STATE.toByte())
                    sendBuffer.put(activeCount.toByte())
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
                        sendBuffer.put(if (p.fired) 1.toByte() else 0.toByte())
                    }
                    payloadLen = sendBuffer.position()
                }

                // Send world snapshot to all connected clients (20 Hz)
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
        } catch (_: SocketException) {
            statusText = "Error puerto discovery $DISCOVERY_PORT"
            return
        }

        while (running) {
            try {
                discRecvPacket.length = discRecvBytes.size
                discSock.receive(discRecvPacket)
                if (matchesBeacon(discRecvBytes, discRecvPacket.length)) {
                    val discovered = discRecvPacket.address
                    if (hostAddress == null) {
                        hostAddress = discovered
                        hostIpText = discovered.hostAddress ?: "Host LAN"
                        statusText = "Sala hallada ($hostIpText)..."
                    }
                }
            } catch (_: SocketTimeoutException) {
                // Periodic wakeup
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun runClientNetworkLoop() {
        val sock: DatagramSocket
        try {
            sock = DatagramSocket().apply {
                reuseAddress = true
                soTimeout = SOCKET_TIMEOUT_MS
            }
            gameSocket = sock
        } catch (_: SocketException) {
            statusText = "Error socket cliente"
            running = false
            return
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
                        try {
                            sendBuffer.clear()
                            sendBuffer.put(PKT_JOIN_REQUEST.toByte())
                            sendPacket.address = targetHost
                            sendPacket.port = HOST_PORT
                            sendPacket.length = 1
                            sock.send(sendPacket)
                        } catch (_: IOException) {
                        }
                    }
                } else {
                    if (lastHostPacketMs > 0L && now - lastHostPacketMs > CLIENT_TIMEOUT_MS) {
                        synchronized(stateLock) {
                            resetRosterLocked()
                        }
                        localPlayerId = -1
                        connectedCount = 0
                        hostAddress = null
                        hostIpText = "Buscando..."
                        statusText = "Conexión perdida. Buscando..."
                        continue
                    }

                    if (now - lastSendTickMs >= TICK_INTERVAL_MS) {
                        lastSendTickMs = now
                        sendClientState(sock, targetHost)
                    }
                }
            }

            // Drain incoming packets quickly using pre-allocated recvPacket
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
                            if (assigned in 1 until PlayerState.MAX_PLAYERS) {
                                localPlayerId = assigned
                                lastHostPacketMs = System.currentTimeMillis()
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
                    PKT_WORLD_STATE -> {
                        if (len >= 2) {
                            lastHostPacketMs = System.currentTimeMillis()
                            handleWorldStatePacket(len)
                        }
                    }
                }
            } catch (_: SocketTimeoutException) {
                // Loop again to send at 20 Hz
            } catch (_: IOException) {
                if (running) {
                    continue
                }
            }
        }
    }

    private fun sendClientState(sock: DatagramSocket, targetHost: InetAddress) {
        val x: Float
        val y: Float
        val z: Float
        val yaw: Float
        val pitch: Float
        val hp: Int
        val firedByte: Int
        val myId = localPlayerId

        synchronized(stateLock) {
            x = localX
            y = localY
            z = localZ
            yaw = localYaw
            pitch = localPitch
            hp = localHp
            val targetId = if (pendingLocalShot) {
                pendingHitTargetId.coerceIn(0, NO_TARGET)
            } else {
                NO_TARGET
            }
            firedByte = if (pendingLocalShot) (0x80 or targetId) else 0
            pendingLocalShot = false
            pendingHitTargetId = NO_TARGET
        }

        try {
            sendBuffer.clear()
            sendBuffer.put(PKT_CLIENT_STATE.toByte())
            sendBuffer.put(myId.toByte())
            sendBuffer.putFloat(x)
            sendBuffer.putFloat(y)
            sendBuffer.putFloat(z)
            sendBuffer.putFloat(yaw)
            sendBuffer.putFloat(pitch)
            sendBuffer.put(hp.coerceIn(0, PlayerState.MAX_HP).toByte())
            sendBuffer.put(firedByte.toByte())

            sendPacket.address = targetHost
            sendPacket.port = HOST_PORT
            sendPacket.length = CLIENT_STATE_PACKET_BYTES
            sock.send(sendPacket)
        } catch (_: IOException) {
        }
    }

    private fun handleWorldStatePacket(len: Int) {
        val entryCount = recvBuffer.get().toInt() and 0xFF
        val expectedBytes = 2 + entryCount * WORLD_ENTRY_BYTES
        if (entryCount > PlayerState.MAX_PLAYERS || len < expectedBytes) return

        val myId = localPlayerId
        val prevHp = localHp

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
                val fired = (recvBuffer.get().toInt() and 0xFF) != 0

                if (id in 0 until PlayerState.MAX_PLAYERS) {
                    val p = players[id]
                    p.set(id, true, x, y, z, yaw, pitch, hp, fired)
                    active++
                    if (id == myId) {
                        localHp = hp
                        if (prevHp <= 0 && hp > 0) {
                            pendingRespawn = true
                            respawnX = x
                            respawnZ = z
                            respawnYaw = yaw
                        }
                    }
                }
            }
            connectedCount = active
        }
    }

    private fun sendDiscoveryBeacon(sock: DatagramSocket) {
        beaconPacket.port = DISCOVERY_PORT
        beaconPacket.length = beaconBytes.size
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

    private fun matchesBeacon(data: ByteArray, length: Int): Boolean {
        if (length != beaconBytes.size) return false
        for (i in 0 until length) {
            if (data[i] != beaconBytes[i]) return false
        }
        return true
    }

    private fun resetRosterLocked() {
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            players[i].reset()
            clientAddresses[i] = null
            clientPorts[i] = 0
        }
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
        const val HOST_PORT: Int = 45454
        const val DISCOVERY_PORT: Int = 45455
        const val NO_TARGET: Int = 0x7F

        private const val BEACON_TEXT: String = "LAN_ARENA_ROOM"
        private const val TICK_INTERVAL_MS: Long = 50L // 20 Hz
        private const val DISCOVERY_INTERVAL_MS: Long = 1000L // 1 Hz
        private const val JOIN_RETRY_MS: Long = 500L
        private const val CLIENT_TIMEOUT_MS: Long = 5000L
        private const val SOCKET_TIMEOUT_MS: Int = 40
        private const val MUZZLE_HOLD_MS: Long = 150L

        private const val PKT_JOIN_REQUEST: Int = 1
        private const val PKT_JOIN_ACK: Int = 2
        private const val PKT_CLIENT_STATE: Int = 3
        private const val PKT_WORLD_STATE: Int = 4
        private const val PKT_LEAVE: Int = 5

        // type(1) + id(1) + x,y,z,yaw,pitch(20) + hp(1) + fired/target(1) = 24 bytes
        private const val CLIENT_STATE_PACKET_BYTES: Int = 24
        // id(1) + x,y,z,yaw,pitch(20) + hp(1) + fired(1) = 23 bytes
        private const val WORLD_ENTRY_BYTES: Int = 23

        private const val RECV_BUFFER_SIZE: Int = 512
        private const val SEND_BUFFER_SIZE: Int = 256
        private const val MAX_BROADCAST_TARGETS: Int = 8

        private val SPAWN_X: FloatArray = floatArrayOf(0f, 0f, -6.5f, 6.5f, -4.6f, 4.6f, -4.6f, 4.6f)
        private val SPAWN_Z: FloatArray = floatArrayOf(6.5f, -6.5f, 0f, 0f, 4.6f, 4.6f, -4.6f, -4.6f)
        private val SPAWN_YAW: FloatArray = floatArrayOf(0f, 3.1415927f, 1.5707964f, -1.5707964f, 0.7854f, -0.7854f, 2.3562f, -2.3562f)
    }
}
