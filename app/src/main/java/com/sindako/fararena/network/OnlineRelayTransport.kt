package com.sindako.fararena.network

import com.sindako.fararena.GameMode
import com.sindako.fararena.GamePrefs
import com.sindako.fararena.MapId
import com.sindako.fararena.PlayerState
import com.sindako.fararena.RoomInfo
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import kotlin.math.min

/**
 * Transporte Online ligero por código de sala (`FAR-XXXX`) mediante servidor relay UDP.
 *
 * - Compatible con Android 4.4.2 (API 19): usa exclusivamente `java.net.DatagramSocket` / `ByteBuffer`.
 * - Cero allocations por tick/frame en juego: encapsula y desencapsula paquetes `LanProtocol` sobre
 *   buffers preasignados (`txFrameBytes`, `rxFrameBytes`, `hbBytes`).
 * - Aísla cada cliente tras un puerto virtual único asignado por el relay (`2..65000`) y usa
 *   [HOST_VIRTUAL_PORT] (`1`) para el anfitrión, de modo que `NetworkManager` procesa snapshots,
 *   habilidades, skins, impactos y killfeed sin cambiar su formato binario.
 */
class OnlineRelayTransport(
    override val relayHost: String = DEFAULT_RELAY_HOST,
    override val relayPort: Int = DEFAULT_RELAY_PORT,
    roomCodeInput: String = "",
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val socketTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
    private val heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
    private val reconnectTimeoutMs: Long = DEFAULT_RECONNECT_TIMEOUT_MS,
    private val maxReconnectAttempts: Int = DEFAULT_MAX_RECONNECT_ATTEMPTS
) : NetTransport {

    private val sendLock: Any = Any()
    private val recvLock: Any = Any()
    private val metaLock: Any = Any()

    @Volatile
    private var socket: DatagramSocket? = null

    @Volatile
    var relayAddress: InetAddress? = null
        private set

    @Volatile
    private var state: NetTransport.ConnectionState = NetTransport.ConnectionState.DISCONNECTED

    @Volatile
    private var detail: String = "Desconectado"

    @Volatile
    override var roomCode: String = normalizeRoomCode(roomCodeInput).ifEmpty { generateRoomCode() }
        private set

    @Volatile
    var localVirtualPeerPort: Int = 0
        private set

    @Volatile
    var lastReportedPlayerCount: Int = 1
        private set

    @Volatile
    var lastReportedMaxPlayers: Int = PlayerState.MAX_PLAYERS
        private set

    @Volatile
    private var hostMode: Boolean = false

    @Volatile
    private var lastRelayRxMs: Long = 0L

    @Volatile
    private var lastHeartbeatTxMs: Long = 0L

    @Volatile
    private var reconnectAttempts: Int = 0

    // Metadatos actuales de la sala para registro/heartbeat en relay
    private var metaRoomName: String = "Sala Online"
    private var metaPlayerCount: Int = 1
    private var metaMaxPlayers: Int = PlayerState.MAX_PLAYERS
    private var metaHasPassword: Boolean = false
    private var metaRoundMinutes: Int = GamePrefs.DEFAULT_ROUND_MINUTES
    private var metaGameModeCode: Int = GameMode.FFA_SKIRMISH.wireCode
    private var metaMapIdCode: Int = MapId.SUN_ARENA.wireCode
    private var metaMatchStarted: Boolean = false

    // Buffers preasignados (cero allocations en envío/recepción de juego)
    private val codeBytes: ByteArray = ByteArray(ROOM_CODE_WIRE_BYTES)
    private val txFrameBytes: ByteArray = ByteArray(MAX_RELAY_FRAME_BYTES)
    private val txFrameBuf: ByteBuffer = ByteBuffer.wrap(txFrameBytes).order(ByteOrder.BIG_ENDIAN)
    private val txDatagram: DatagramPacket = DatagramPacket(txFrameBytes, 0)

    private val rxFrameBytes: ByteArray = ByteArray(MAX_RELAY_FRAME_BYTES)
    private val rxFrameBuf: ByteBuffer = ByteBuffer.wrap(rxFrameBytes).order(ByteOrder.BIG_ENDIAN)
    private val rxDatagram: DatagramPacket = DatagramPacket(rxFrameBytes, rxFrameBytes.size)

    private val hbBytes: ByteArray = ByteArray(160)
    private val hbBuf: ByteBuffer = ByteBuffer.wrap(hbBytes).order(ByteOrder.BIG_ENDIAN)
    private val hbDatagram: DatagramPacket = DatagramPacket(hbBytes, 0)

    override val mode: NetTransport.Mode
        get() = NetTransport.Mode.ONLINE_RELAY

    override val isOpen: Boolean
        get() {
            val s = socket ?: return false
            return !s.isClosed
        }

    override val connectionState: NetTransport.ConnectionState
        get() = state

    override val statusDetail: String
        get() = detail

    override val isAnnounceEnabled: Boolean
        get() = false

    override val socketOrNull: DatagramSocket?
        get() = socket

    override fun openHost(
        listenPort: Int,
        roomName: String,
        roundMinutes: Int,
        hasPassword: Boolean,
        gameModeCode: Int,
        mapIdCode: Int,
        matchStarted: Boolean
    ): Boolean {
        close()
        hostMode = true
        localVirtualPeerPort = HOST_VIRTUAL_PORT
        reconnectAttempts = 0
        synchronized(metaLock) {
            metaRoomName = GamePrefs.sanitizeRoomName(roomName)
            metaPlayerCount = 1
            metaMaxPlayers = PlayerState.MAX_PLAYERS
            metaHasPassword = hasPassword
            metaRoundMinutes = roundMinutes.coerceIn(1, 60)
            metaGameModeCode = gameModeCode
            metaMapIdCode = mapIdCode
            metaMatchStarted = matchStarted
        }
        encodeRoomCodeInto(roomCode, codeBytes)

        state = NetTransport.ConnectionState.CONNECTING
        detail = "Conectando al relay $relayHost:$relayPort..."

        val resolvedAddr = try {
            InetAddress.getByName(relayHost)
        } catch (_: Exception) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "No se pudo resolver relay $relayHost"
            return false
        }
        relayAddress = resolvedAddr

        val sock = try {
            DatagramSocket().apply {
                reuseAddress = true
                soTimeout = socketTimeoutMs
            }
        } catch (_: SocketException) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error abriendo socket Online"
            return false
        }
        socket = sock

        val deadlineMs = System.currentTimeMillis() + connectTimeoutMs
        var lastTxMs = 0L
        while (!sock.isClosed && System.currentTimeMillis() < deadlineMs) {
            val now = System.currentTimeMillis()
            if (now - lastTxMs >= HANDSHAKE_RETRY_MS) {
                lastTxMs = now
                sendCreateRoomControl(sock, resolvedAddr)
            }
            if (pollHandshakeAck(sock, expectingHost = true)) {
                lastRelayRxMs = System.currentTimeMillis()
                lastHeartbeatTxMs = lastRelayRxMs
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "En sala ($roomCode)"
                return true
            }
        }

        state = NetTransport.ConnectionState.ERROR_TIMEOUT
        detail = "Timeout conectando al relay ($relayHost:$relayPort)"
        closeSocketOnly()
        return false
    }

    override fun openClient(
        hostIp: String,
        hostPort: Int,
        roomCode: String
    ): Boolean {
        close()
        hostMode = false
        reconnectAttempts = 0
        val cleanCode = normalizeRoomCode(roomCode)
        if (!isValidRoomCode(cleanCode)) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Código de sala inválido"
            return false
        }
        this.roomCode = cleanCode
        encodeRoomCodeInto(cleanCode, codeBytes)

        state = NetTransport.ConnectionState.CONNECTING
        detail = "Conectando a sala $cleanCode..."

        val resolvedAddr = try {
            InetAddress.getByName(relayHost)
        } catch (_: Exception) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "No se pudo resolver relay $relayHost"
            return false
        }
        relayAddress = resolvedAddr

        val sock = try {
            DatagramSocket().apply {
                reuseAddress = true
                soTimeout = socketTimeoutMs
            }
        } catch (_: SocketException) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error abriendo socket Online"
            return false
        }
        socket = sock

        val deadlineMs = System.currentTimeMillis() + connectTimeoutMs
        var lastTxMs = 0L
        while (!sock.isClosed && System.currentTimeMillis() < deadlineMs) {
            val now = System.currentTimeMillis()
            if (now - lastTxMs >= HANDSHAKE_RETRY_MS) {
                lastTxMs = now
                sendJoinRoomControl(sock, resolvedAddr)
            }
            if (pollHandshakeAck(sock, expectingHost = false)) {
                lastRelayRxMs = System.currentTimeMillis()
                lastHeartbeatTxMs = lastRelayRxMs
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "En sala ($cleanCode)"
                return true
            }
            if (state == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                closeSocketOnly()
                return false
            }
        }

        state = NetTransport.ConnectionState.ERROR_TIMEOUT
        detail = "Timeout conectando a $cleanCode ($relayHost:$relayPort)"
        closeSocketOnly()
        return false
    }

    override fun sendPacket(
        data: ByteArray,
        length: Int,
        targetAddr: InetAddress?,
        targetPort: Int
    ): Boolean {
        val sock = socket ?: return false
        val relayAddr = relayAddress ?: return false
        if (sock.isClosed || length <= 0 || length + RELAY_DATA_HEADER_BYTES > MAX_RELAY_FRAME_BYTES) {
            return false
        }
        val destPeer = if (targetPort > 0) targetPort and 0xFFFF else HOST_VIRTUAL_PORT
        synchronized(sendLock) {
            return try {
                writeMagicAndCmd(txFrameBuf, CMD_RELAY_DATA)
                txFrameBuf.put(codeBytes, 0, ROOM_CODE_WIRE_BYTES)
                txFrameBuf.putShort(destPeer.toShort())
                txFrameBuf.putShort(length.toShort())
                txFrameBuf.put(data, 0, length)
                txDatagram.setData(txFrameBytes, 0, txFrameBuf.position())
                txDatagram.address = relayAddr
                txDatagram.port = relayPort
                sock.send(txDatagram)
                true
            } catch (_: IOException) {
                false
            }
        }
    }

    override fun receivePacket(
        outBuf: ByteArray,
        outOffset: Int,
        maxLen: Int,
        outSender: NetTransport.Endpoint
    ): Int {
        val sock = socket ?: return -1
        if (sock.isClosed) return -1
        synchronized(recvLock) {
            return try {
                rxDatagram.setData(rxFrameBytes, 0, rxFrameBytes.size)
                sock.receive(rxDatagram)
                val frameLen = rxDatagram.length
                if (frameLen < RELAY_HEADER_BYTES || !hasRelayMagic(rxFrameBytes, frameLen)) {
                    return 0
                }
                lastRelayRxMs = System.currentTimeMillis()
                reconnectAttempts = 0

                rxFrameBuf.position(4)
                rxFrameBuf.limit(frameLen)
                val cmd = rxFrameBuf.get().toInt() and 0xFF
                when (cmd) {
                    CMD_RELAY_DATA -> {
                        if (frameLen < RELAY_DATA_HEADER_BYTES) return 0
                        rxFrameBuf.position(5)
                        if (!matchesRoomCode(rxFrameBytes, 5)) return 0
                        rxFrameBuf.position(5 + ROOM_CODE_WIRE_BYTES)
                        val sourcePeerPort = rxFrameBuf.short.toInt() and 0xFFFF
                        val payloadLen = rxFrameBuf.short.toInt() and 0xFFFF
                        if (payloadLen <= 0 || payloadLen > maxLen || rxFrameBuf.remaining() < payloadLen) {
                            return 0
                        }
                        rxFrameBuf.get(outBuf, outOffset, payloadLen)
                        val effectiveAddr = relayAddress ?: rxDatagram.address
                        outSender.set(effectiveAddr, sourcePeerPort.coerceAtLeast(HOST_VIRTUAL_PORT))
                        payloadLen
                    }
                    CMD_HEARTBEAT_ACK -> {
                        if (rxFrameBuf.remaining() >= 2) {
                            val pCount = rxFrameBuf.get().toInt() and 0xFF
                            val mPlayers = (rxFrameBuf.get().toInt() and 0xFF).coerceIn(1, PlayerState.MAX_PLAYERS)
                            lastReportedPlayerCount = pCount.coerceIn(0, mPlayers)
                            lastReportedMaxPlayers = mPlayers
                        }
                        if (state != NetTransport.ConnectionState.IN_ROOM) {
                            state = NetTransport.ConnectionState.IN_ROOM
                            detail = "En sala ($roomCode)"
                        }
                        0
                    }
                    CMD_CREATE_ACK -> {
                        if (rxFrameBuf.remaining() >= ROOM_CODE_WIRE_BYTES + 1) {
                            val ok = (rxFrameBuf.get().toInt() and 0xFF) == 1
                            if (ok) {
                                state = NetTransport.ConnectionState.IN_ROOM
                                detail = "En sala ($roomCode)"
                            }
                        }
                        0
                    }
                    CMD_ROOM_ERROR -> {
                        val errCode = if (rxFrameBuf.remaining() >= 1) (rxFrameBuf.get().toInt() and 0xFF) else ERR_GENERIC
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = errorLabel(errCode)
                        -1
                    }
                    else -> 0
                }
            } catch (_: SocketTimeoutException) {
                0
            } catch (_: IOException) {
                if (sock.isClosed) -1 else 0
            }
        }
    }

    override fun updateHostRoomMeta(
        roomName: String,
        playerCount: Int,
        maxPlayers: Int,
        hasPassword: Boolean,
        roundMinutes: Int,
        gameModeCode: Int,
        mapIdCode: Int,
        matchStarted: Boolean
    ) {
        synchronized(metaLock) {
            metaRoomName = GamePrefs.sanitizeRoomName(roomName)
            metaPlayerCount = playerCount.coerceIn(1, PlayerState.MAX_PLAYERS)
            metaMaxPlayers = maxPlayers.coerceIn(1, PlayerState.MAX_PLAYERS)
            metaHasPassword = hasPassword
            metaRoundMinutes = roundMinutes.coerceIn(1, 60)
            metaGameModeCode = gameModeCode
            metaMapIdCode = mapIdCode
            metaMatchStarted = matchStarted
        }
        lastReportedPlayerCount = playerCount.coerceIn(1, PlayerState.MAX_PLAYERS)
        lastReportedMaxPlayers = maxPlayers.coerceIn(1, PlayerState.MAX_PLAYERS)
    }

    override fun tickHeartbeat(
        nowMs: Long,
        playerCount: Int,
        matchStarted: Boolean
    ) {
        val sock = socket ?: return
        val relayAddr = relayAddress ?: return
        if (sock.isClosed) return

        synchronized(metaLock) {
            metaPlayerCount = playerCount.coerceIn(0, PlayerState.MAX_PLAYERS)
            metaMatchStarted = matchStarted
        }
        if (hostMode) {
            lastReportedPlayerCount = playerCount.coerceIn(1, PlayerState.MAX_PLAYERS)
        }

        if (lastRelayRxMs > 0L && nowMs - lastRelayRxMs > reconnectTimeoutMs) {
            if (reconnectAttempts < maxReconnectAttempts) {
                reconnectAttempts++
                state = NetTransport.ConnectionState.CONNECTING
                detail = "Reconectando ($reconnectAttempts/$maxReconnectAttempts)..."
                if (hostMode) {
                    sendCreateRoomControl(sock, relayAddr)
                } else {
                    sendJoinRoomControl(sock, relayAddr)
                }
                lastHeartbeatTxMs = nowMs
                return
            } else {
                state = NetTransport.ConnectionState.ERROR_TIMEOUT
                detail = "Timeout con servidor relay"
                return
            }
        }

        if (nowMs - lastHeartbeatTxMs >= heartbeatIntervalMs) {
            lastHeartbeatTxMs = nowMs
            sendHeartbeatControl(sock, relayAddr)
        }
    }

    override fun close() {
        val sock = socket
        val relayAddr = relayAddress
        if (sock != null && !sock.isClosed && relayAddr != null) {
            try {
                sendLeaveControl(sock, relayAddr)
            } catch (_: Exception) {
            }
        }
        closeSocketOnly()
        hostMode = false
        localVirtualPeerPort = 0
        state = NetTransport.ConnectionState.DISCONNECTED
        detail = "Desconectado"
    }

    private fun closeSocketOnly() {
        val sock = socket
        socket = null
        if (sock != null) {
            try {
                if (!sock.isClosed) {
                    sock.close()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun sendCreateRoomControl(sock: DatagramSocket, relayAddr: InetAddress) {
        synchronized(sendLock) {
            try {
                val roomNameStr: String
                val pCount: Int
                val mPlayers: Int
                val hasPwd: Boolean
                val roundMins: Int
                val modeCode: Int
                val mapCode: Int
                val started: Boolean
                synchronized(metaLock) {
                    roomNameStr = metaRoomName
                    pCount = metaPlayerCount
                    mPlayers = metaMaxPlayers
                    hasPwd = metaHasPassword
                    roundMins = metaRoundMinutes
                    modeCode = metaGameModeCode
                    mapCode = metaMapIdCode
                    started = metaMatchStarted
                }
                writeMagicAndCmd(hbBuf, CMD_CREATE_ROOM)
                hbBuf.put(codeBytes, 0, ROOM_CODE_WIRE_BYTES)
                val nameRaw = roomNameStr.toByteArray(Charsets.UTF_8)
                val nameLen = min(nameRaw.size, LanProtocol.MAX_ROOM_NAME_BYTES)
                hbBuf.put(pCount.coerceIn(1, 255).toByte())
                hbBuf.put(mPlayers.coerceIn(1, 255).toByte())
                hbBuf.put(if (hasPwd) 1.toByte() else 0.toByte())
                hbBuf.put(roundMins.coerceIn(1, 60).toByte())
                hbBuf.put(modeCode.coerceIn(0, 255).toByte())
                hbBuf.put(mapCode.coerceIn(0, 255).toByte())
                hbBuf.put(if (started) 1.toByte() else 0.toByte())
                hbBuf.put(nameLen.toByte())
                if (nameLen > 0) {
                    hbBuf.put(nameRaw, 0, nameLen)
                }
                hbDatagram.setData(hbBytes, 0, hbBuf.position())
                hbDatagram.address = relayAddr
                hbDatagram.port = relayPort
                sock.send(hbDatagram)
            } catch (_: IOException) {
            }
        }
    }

    private fun sendJoinRoomControl(sock: DatagramSocket, relayAddr: InetAddress) {
        synchronized(sendLock) {
            try {
                writeMagicAndCmd(hbBuf, CMD_JOIN_ROOM)
                hbBuf.put(codeBytes, 0, ROOM_CODE_WIRE_BYTES)
                hbDatagram.setData(hbBytes, 0, hbBuf.position())
                hbDatagram.address = relayAddr
                hbDatagram.port = relayPort
                sock.send(hbDatagram)
            } catch (_: IOException) {
            }
        }
    }

    private fun sendHeartbeatControl(sock: DatagramSocket, relayAddr: InetAddress) {
        synchronized(sendLock) {
            try {
                val pCount: Int
                val mPlayers: Int
                val started: Boolean
                synchronized(metaLock) {
                    pCount = metaPlayerCount
                    mPlayers = metaMaxPlayers
                    started = metaMatchStarted
                }
                writeMagicAndCmd(hbBuf, CMD_HEARTBEAT)
                hbBuf.put(codeBytes, 0, ROOM_CODE_WIRE_BYTES)
                hbBuf.putShort(localVirtualPeerPort.coerceIn(0, 65535).toShort())
                hbBuf.put(pCount.coerceIn(0, 255).toByte())
                hbBuf.put(mPlayers.coerceIn(1, 255).toByte())
                hbBuf.put(if (started) 1.toByte() else 0.toByte())
                hbDatagram.setData(hbBytes, 0, hbBuf.position())
                hbDatagram.address = relayAddr
                hbDatagram.port = relayPort
                sock.send(hbDatagram)
            } catch (_: IOException) {
            }
        }
    }

    private fun sendLeaveControl(sock: DatagramSocket, relayAddr: InetAddress) {
        synchronized(sendLock) {
            try {
                writeMagicAndCmd(hbBuf, CMD_LEAVE_ROOM)
                hbBuf.put(codeBytes, 0, ROOM_CODE_WIRE_BYTES)
                hbBuf.putShort(localVirtualPeerPort.coerceIn(0, 65535).toShort())
                hbDatagram.setData(hbBytes, 0, hbBuf.position())
                hbDatagram.address = relayAddr
                hbDatagram.port = relayPort
                sock.send(hbDatagram)
            } catch (_: IOException) {
            }
        }
    }

    private fun pollHandshakeAck(sock: DatagramSocket, expectingHost: Boolean): Boolean {
        return try {
            rxDatagram.setData(rxFrameBytes, 0, rxFrameBytes.size)
            sock.receive(rxDatagram)
            val len = rxDatagram.length
            if (len < RELAY_HEADER_BYTES || !hasRelayMagic(rxFrameBytes, len)) return false
            rxFrameBuf.position(4)
            rxFrameBuf.limit(len)
            val cmd = rxFrameBuf.get().toInt() and 0xFF
            when (cmd) {
                CMD_CREATE_ACK -> {
                    if (!expectingHost || rxFrameBuf.remaining() < 1 + ROOM_CODE_WIRE_BYTES) return false
                    val ok = (rxFrameBuf.get().toInt() and 0xFF) == 1
                    val ackCode = readRoomCodeFrom(rxFrameBytes, rxFrameBuf.position())
                    if (ok && isValidRoomCode(ackCode)) {
                        roomCode = ackCode
                        encodeRoomCodeInto(ackCode, codeBytes)
                        localVirtualPeerPort = HOST_VIRTUAL_PORT
                        true
                    } else {
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = "El código de sala fue rechazado"
                        false
                    }
                }
                CMD_JOIN_ACK -> {
                    if (expectingHost || rxFrameBuf.remaining() < 5) return false
                    val ok = (rxFrameBuf.get().toInt() and 0xFF) == 1
                    val assignedPeer = rxFrameBuf.short.toInt() and 0xFFFF
                    val pCount = rxFrameBuf.get().toInt() and 0xFF
                    val mPlayers = (rxFrameBuf.get().toInt() and 0xFF).coerceIn(1, PlayerState.MAX_PLAYERS)
                    if (ok && assignedPeer >= CLIENT_VIRTUAL_PORT_MIN) {
                        localVirtualPeerPort = assignedPeer
                        lastReportedPlayerCount = pCount.coerceIn(1, mPlayers)
                        lastReportedMaxPlayers = mPlayers
                        true
                    } else {
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = "No se pudo entrar a $roomCode"
                        false
                    }
                }
                CMD_ROOM_ERROR -> {
                    val errCode = if (rxFrameBuf.remaining() >= 1) (rxFrameBuf.get().toInt() and 0xFF) else ERR_GENERIC
                    state = NetTransport.ConnectionState.ERROR_TIMEOUT
                    detail = errorLabel(errCode)
                    false
                }
                else -> false
            }
        } catch (_: SocketTimeoutException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    data class RelayQueryResult(
        val success: Boolean,
        val timedOut: Boolean,
        val errorMessage: String,
        val room: RoomInfo?
    )

    data class RelayListResult(
        val success: Boolean,
        val timedOut: Boolean,
        val errorMessage: String,
        val rooms: List<RoomInfo>
    )

    companion object {
        const val DEFAULT_RELAY_HOST: String = "relay.fararena.net"
        const val DEFAULT_RELAY_PORT: Int = 45460
        const val DEFAULT_CONNECT_TIMEOUT_MS: Int = 3500
        const val DEFAULT_READ_TIMEOUT_MS: Int = 80
        const val DEFAULT_HEARTBEAT_INTERVAL_MS: Long = 1500L
        const val DEFAULT_RECONNECT_TIMEOUT_MS: Long = 8500L
        const val DEFAULT_MAX_RECONNECT_ATTEMPTS: Int = 3
        private const val HANDSHAKE_RETRY_MS: Long = 450L

        const val HOST_VIRTUAL_PORT: Int = 1
        const val CLIENT_VIRTUAL_PORT_MIN: Int = 2

        const val ROOM_CODE_PREFIX: String = "FAR-"
        const val ROOM_CODE_WIRE_BYTES: Int = 8
        private const val CODE_ALPHABET: String = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        private val CODE_RANDOM: SecureRandom = SecureRandom()

        private const val MAGIC_0: Byte = 0x46.toByte() // 'F'
        private const val MAGIC_1: Byte = 0x52.toByte() // 'R'
        private const val MAGIC_2: Byte = 0x4C.toByte() // 'L'
        private const val MAGIC_3: Byte = 0x31.toByte() // '1'

        const val CMD_CREATE_ROOM: Int = 1
        const val CMD_CREATE_ACK: Int = 2
        const val CMD_JOIN_ROOM: Int = 3
        const val CMD_JOIN_ACK: Int = 4
        const val CMD_LIST_ROOMS_REQ: Int = 5
        const val CMD_LIST_ROOMS_RESP: Int = 6
        const val CMD_LEAVE_ROOM: Int = 7
        const val CMD_HEARTBEAT: Int = 8
        const val CMD_RELAY_DATA: Int = 9
        const val CMD_ROOM_ERROR: Int = 10
        const val CMD_HEARTBEAT_ACK: Int = 11
        const val CMD_QUERY_CODE_REQ: Int = 12
        const val CMD_QUERY_CODE_RESP: Int = 13

        const val ERR_GENERIC: Int = 0
        const val ERR_ROOM_NOT_FOUND: Int = 1
        const val ERR_ROOM_FULL: Int = 2
        const val ERR_CODE_TAKEN: Int = 3
        const val ERR_BAD_CODE: Int = 4

        private const val RELAY_HEADER_BYTES: Int = 5
        private const val RELAY_DATA_HEADER_BYTES: Int = 5 + ROOM_CODE_WIRE_BYTES + 4
        private const val MAX_RELAY_FRAME_BYTES: Int = 2048

        fun generateRoomCode(): String {
            val sb = StringBuilder(8)
            sb.append(ROOM_CODE_PREFIX)
            for (i in 0 until 4) {
                sb.append(CODE_ALPHABET[CODE_RANDOM.nextInt(CODE_ALPHABET.length)])
            }
            return sb.toString()
        }

        fun normalizeRoomCode(raw: String?): String {
            if (raw == null) return ""
            val cleaned = raw.trim().uppercase()
                .replace(" ", "")
                .replace("_", "-")
            if (cleaned.isEmpty()) return ""
            if (cleaned.startsWith(ROOM_CODE_PREFIX)) {
                val tail = cleaned.substring(ROOM_CODE_PREFIX.length).filter { it.isLetterOrDigit() }
                return if (tail.length == 4) "$ROOM_CODE_PREFIX$tail" else cleaned
            }
            val alnum = cleaned.filter { it.isLetterOrDigit() }
            if (alnum.length == 4) {
                return "$ROOM_CODE_PREFIX$alnum"
            }
            if (alnum.length == 7 && alnum.startsWith("FAR")) {
                return "$ROOM_CODE_PREFIX${alnum.substring(3)}"
            }
            return cleaned
        }

        fun isValidRoomCode(code: String): Boolean {
            if (!code.startsWith(ROOM_CODE_PREFIX) || code.length != 8) return false
            for (i in ROOM_CODE_PREFIX.length until code.length) {
                val c = code[i]
                if (!c.isLetterOrDigit()) return false
            }
            return true
        }

        fun formatConnectionStatus(
            state: NetTransport.ConnectionState,
            playerCount: Int = 0,
            maxPlayers: Int = PlayerState.MAX_PLAYERS,
            detail: String = ""
        ): String {
            return when (state) {
                NetTransport.ConnectionState.DISCONNECTED -> "Desconectado"
                NetTransport.ConnectionState.CONNECTING ->
                    if (detail.isNotEmpty()) detail else "Conectando"
                NetTransport.ConnectionState.IN_ROOM ->
                    "En sala (jugadores ${playerCount.coerceAtLeast(1)}/${maxPlayers.coerceAtLeast(1)})"
                NetTransport.ConnectionState.ERROR_TIMEOUT ->
                    if (detail.isNotEmpty()) "Error/Timeout · $detail" else "Error/Timeout"
            }
        }

        fun queryRoomByCode(
            relayHost: String,
            relayPort: Int,
            rawRoomCode: String,
            timeoutMs: Int = 2200
        ): RelayQueryResult {
            val code = normalizeRoomCode(rawRoomCode)
            if (!isValidRoomCode(code)) {
                return RelayQueryResult(false, false, "Código inválido (usa ej. FAR-4K9M)", null)
            }
            var sock: DatagramSocket? = null
            return try {
                val addr = InetAddress.getByName(relayHost)
                sock = DatagramSocket().apply { soTimeout = timeoutMs }

                val reqBytes = ByteArray(5 + ROOM_CODE_WIRE_BYTES)
                val reqBuf = ByteBuffer.wrap(reqBytes).order(ByteOrder.BIG_ENDIAN)
                writeMagicAndCmd(reqBuf, CMD_QUERY_CODE_REQ)
                val codeWire = ByteArray(ROOM_CODE_WIRE_BYTES)
                encodeRoomCodeInto(code, codeWire)
                reqBuf.put(codeWire, 0, ROOM_CODE_WIRE_BYTES)
                sock.send(DatagramPacket(reqBytes, reqBytes.size, addr, relayPort))

                val respBytes = ByteArray(512)
                val respPkt = DatagramPacket(respBytes, respBytes.size)
                sock.receive(respPkt)
                if (respPkt.length < RELAY_HEADER_BYTES || !hasRelayMagic(respBytes, respPkt.length)) {
                    return RelayQueryResult(false, false, "Respuesta inválida del relay", null)
                }
                val bb = ByteBuffer.wrap(respBytes, 0, respPkt.length).order(ByteOrder.BIG_ENDIAN)
                bb.position(4)
                val cmd = bb.get().toInt() and 0xFF
                if (cmd == CMD_ROOM_ERROR) {
                    val err = if (bb.remaining() >= 1) (bb.get().toInt() and 0xFF) else ERR_ROOM_NOT_FOUND
                    return RelayQueryResult(false, false, errorLabel(err), null)
                }
                if (cmd != CMD_QUERY_CODE_RESP) {
                    return RelayQueryResult(false, false, "Respuesta inesperada del relay", null)
                }
                val room = readRoomEntry(bb, relayHost, relayPort, System.currentTimeMillis())
                    ?: return RelayQueryResult(false, false, "Sala no encontrada", null)
                RelayQueryResult(true, false, "", room)
            } catch (_: SocketTimeoutException) {
                RelayQueryResult(false, true, "Sin respuesta del relay $relayHost:$relayPort", null)
            } catch (e: Exception) {
                RelayQueryResult(false, true, e.message ?: "Error consultando relay $relayHost:$relayPort", null)
            } finally {
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
            }
        }

        fun listActiveRooms(
            relayHost: String,
            relayPort: Int,
            timeoutMs: Int = 2000
        ): RelayListResult {
            var sock: DatagramSocket? = null
            return try {
                val addr = InetAddress.getByName(relayHost)
                sock = DatagramSocket().apply { soTimeout = timeoutMs }

                val reqBytes = ByteArray(5)
                val reqBuf = ByteBuffer.wrap(reqBytes).order(ByteOrder.BIG_ENDIAN)
                writeMagicAndCmd(reqBuf, CMD_LIST_ROOMS_REQ)
                sock.send(DatagramPacket(reqBytes, reqBytes.size, addr, relayPort))

                val respBytes = ByteArray(2048)
                val respPkt = DatagramPacket(respBytes, respBytes.size)
                sock.receive(respPkt)
                if (respPkt.length < 6 || !hasRelayMagic(respBytes, respPkt.length)) {
                    return RelayListResult(false, false, "Respuesta inválida del relay", emptyList())
                }
                val bb = ByteBuffer.wrap(respBytes, 0, respPkt.length).order(ByteOrder.BIG_ENDIAN)
                bb.position(4)
                val cmd = bb.get().toInt() and 0xFF
                if (cmd != CMD_LIST_ROOMS_RESP) {
                    return RelayListResult(false, false, "El relay no soporta listado activo", emptyList())
                }
                val count = (bb.get().toInt() and 0xFF).coerceIn(0, 32)
                val nowMs = System.currentTimeMillis()
                val out = ArrayList<RoomInfo>(count)
                for (i in 0 until count) {
                    val info = readRoomEntry(bb, relayHost, relayPort, nowMs) ?: break
                    out.add(info)
                }
                RelayListResult(true, false, "", out)
            } catch (_: SocketTimeoutException) {
                RelayListResult(false, true, "Sin respuesta del relay $relayHost:$relayPort", emptyList())
            } catch (e: Exception) {
                RelayListResult(false, true, e.message ?: "Error consultando relay $relayHost:$relayPort", emptyList())
            } finally {
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
            }
        }

        private fun readRoomEntry(
            bb: ByteBuffer,
            relayHost: String,
            relayPort: Int,
            nowMs: Long
        ): RoomInfo? {
            if (bb.remaining() < ROOM_CODE_WIRE_BYTES + 8) return null
            val rawCodeBytes = ByteArray(ROOM_CODE_WIRE_BYTES)
            bb.get(rawCodeBytes, 0, ROOM_CODE_WIRE_BYTES)
            val code = readRoomCodeFrom(rawCodeBytes, 0)
            val playerCount = bb.get().toInt() and 0xFF
            val maxPlayers = (bb.get().toInt() and 0xFF).coerceIn(1, PlayerState.MAX_PLAYERS)
            val hasPassword = (bb.get().toInt() and 0xFF) != 0
            val roundMinutes = (bb.get().toInt() and 0xFF).coerceIn(1, 60)
            val modeCode = bb.get().toInt() and 0xFF
            val mapCode = bb.get().toInt() and 0xFF
            val matchStarted = (bb.get().toInt() and 0xFF) != 0
            val nameLen = (bb.get().toInt() and 0xFF).coerceAtMost(LanProtocol.MAX_ROOM_NAME_BYTES)
            if (bb.remaining() < nameLen) return null
            val name = if (nameLen > 0) {
                val nBytes = ByteArray(nameLen)
                bb.get(nBytes, 0, nameLen)
                GamePrefs.sanitizeRoomName(String(nBytes, Charsets.UTF_8))
            } else {
                "Sala $code"
            }
            return RoomInfo(
                name = name,
                ip = relayHost,
                port = relayPort,
                playerCount = playerCount,
                maxPlayers = maxPlayers,
                hasPassword = hasPassword,
                roundMinutes = roundMinutes,
                lastSeenMs = nowMs,
                gameMode = GameMode.fromCode(modeCode),
                mapId = MapId.fromCode(mapCode),
                matchStarted = matchStarted,
                roomCode = code
            )
        }

        private fun writeMagicAndCmd(buf: ByteBuffer, cmd: Int) {
            buf.clear()
            buf.order(ByteOrder.BIG_ENDIAN)
            buf.put(MAGIC_0)
            buf.put(MAGIC_1)
            buf.put(MAGIC_2)
            buf.put(MAGIC_3)
            buf.put(cmd.toByte())
        }

        private fun hasRelayMagic(data: ByteArray, len: Int): Boolean {
            if (len < RELAY_HEADER_BYTES) return false
            return data[0] == MAGIC_0 &&
                data[1] == MAGIC_1 &&
                data[2] == MAGIC_2 &&
                data[3] == MAGIC_3
        }

        private fun encodeRoomCodeInto(code: String, dst: ByteArray) {
            val encoded = code.toByteArray(Charsets.UTF_8)
            val copyLen = min(encoded.size, ROOM_CODE_WIRE_BYTES)
            for (i in 0 until ROOM_CODE_WIRE_BYTES) {
                dst[i] = if (i < copyLen) encoded[i] else 0
            }
        }

        private fun readRoomCodeFrom(src: ByteArray, offset: Int): String {
            var len = 0
            while (len < ROOM_CODE_WIRE_BYTES && offset + len < src.size && src[offset + len] != 0.toByte()) {
                len++
            }
            return if (len > 0) String(src, offset, len, Charsets.UTF_8) else ""
        }

        private fun errorLabel(errCode: Int): String = when (errCode) {
            ERR_ROOM_NOT_FOUND -> "Código de sala no encontrado"
            ERR_ROOM_FULL -> "La sala está llena"
            ERR_CODE_TAKEN -> "Código de sala en uso"
            ERR_BAD_CODE -> "Código inválido"
            else -> "Error en servidor relay"
        }
    }

    private fun matchesRoomCode(src: ByteArray, offset: Int): Boolean {
        if (offset + ROOM_CODE_WIRE_BYTES > src.size) return false
        for (i in 0 until ROOM_CODE_WIRE_BYTES) {
            if (src[offset + i] != codeBytes[i]) return false
        }
        return true
    }
}
