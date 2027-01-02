package com.sindako.fararena.network

import android.util.Base64
import com.sindako.fararena.GameMode
import com.sindako.fararena.GamePrefs
import com.sindako.fararena.MapId
import com.sindako.fararena.PlayerState
import com.sindako.fararena.RoomInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection
import kotlin.math.min

/**
 * Transporte Online para FAR: Arena FPS.
 *
 * - URL base por defecto centralizada en [DEFAULT_SERVER_URL] (`wss://arena-server-tpe7.onrender.com/ws`).
 * - Usa WebSocket seguro (`wss://`) con TLS 1.2 y SNI (compatible con Android 4.4.2 / API 19, cero deps externas).
 * - Envía paquetes compactos `{"t":"p","d":[...]}` limitados a ~20 Hz (50 ms) para posición/rotación y
 *   `{"t":"r","d":...}` para disparos, daño, derribos (`downerId`), remates y estados de ronda (TDM).
 * - Mantiene fallback UDP legacy únicamente si el usuario configura un relay UDP manual en Avanzado.
 * - Las Salas LAN ([LanTransport]) no pasan por esta clase y permanecen intactas.
 */
class OnlineRelayTransport(
    override val relayHost: String = DEFAULT_SERVER_URL,
    override val relayPort: Int = DEFAULT_SERVER_PORT,
    roomCodeInput: String = "",
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val socketTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
    private val heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
    private val reconnectTimeoutMs: Long = DEFAULT_RECONNECT_TIMEOUT_MS,
    private val maxReconnectAttempts: Int = DEFAULT_MAX_RECONNECT_ATTEMPTS
) : NetTransport {

    private val isWebSocketMode: Boolean = isHttpOrWsEndpoint(relayHost)
    private val resolvedServerUrl: String = if (isWebSocketMode) normalizeServerUrl(relayHost) else ""

    private val sendLock: Any = Any()
    private val recvLock: Any = Any()
    private val metaLock: Any = Any()

    // --- Estado WebSocket (modo principal Render HTTPS/WSS) ---
    @Volatile
    private var wsClient: CompactWsClient? = null

    @Volatile
    private var lastPosTxMs: Long = 0L

    @Volatile
    private var lastKillDownerId: Int = -1

    @Volatile
    private var closedByServerOrUser: Boolean = false

    @Volatile
    private var intentionalClose: Boolean = false

    private val txJsonBuilder: StringBuilder = StringBuilder(512)
    private val rxParseBuf: ByteBuffer = ByteBuffer.allocate(MAX_RELAY_FRAME_BYTES).order(ByteOrder.BIG_ENDIAN)

    // --- Estado UDP legacy (solo override avanzado) ---
    @Volatile
    private var socket: DatagramSocket? = null

    @Volatile
    var relayAddress: InetAddress? = null
        private set

    // --- Estado común ---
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
    var lastReportedMaxPlayers: Int = GameMode.FFA.maxPlayers
        private set

    @Volatile
    private var hostMode: Boolean = false

    @Volatile
    private var lastRelayRxMs: Long = 0L

    @Volatile
    private var lastHeartbeatTxMs: Long = 0L

    @Volatile
    private var reconnectAttempts: Int = 0

    // Metadatos actuales de la sala para registro/heartbeat
    private var metaRoomName: String = "Sala Online"
    private var metaPlayerCount: Int = 1
    private var metaMaxPlayers: Int = GameMode.FFA.maxPlayers
    private var metaHasPassword: Boolean = false
    private var metaRoundMinutes: Int = GamePrefs.DEFAULT_ROUND_MINUTES
    private var metaGameModeCode: Int = GameMode.FFA.wireCode
    private var metaMapIdCode: Int = MapId.SUN_ARENA.wireCode
    private var metaMatchStarted: Boolean = false

    // Buffers preasignados para UDP legacy (cero allocs en envío/recepción)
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

    val usesWebSocket: Boolean
        get() = isWebSocketMode

    fun setPendingKillDownerId(downerId: Int) {
        lastKillDownerId = downerId
    }

    override val mode: NetTransport.Mode
        get() = NetTransport.Mode.ONLINE_RELAY

    override val isOpen: Boolean
        get() {
            return if (isWebSocketMode) {
                val c = wsClient
                c != null && c.isConnected && !intentionalClose && !closedByServerOrUser
            } else {
                val s = socket ?: return false
                !s.isClosed
            }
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
        intentionalClose = false
        closedByServerOrUser = false
        hostMode = true
        localVirtualPeerPort = HOST_VIRTUAL_PORT
        reconnectAttempts = 0
        val resolvedMode = GameMode.fromCode(gameModeCode)
        synchronized(metaLock) {
            metaRoomName = GamePrefs.sanitizeRoomName(roomName)
            metaPlayerCount = 1
            metaMaxPlayers = resolvedMode.maxPlayers
            metaHasPassword = hasPassword
            metaRoundMinutes = roundMinutes.coerceIn(1, 60)
            metaGameModeCode = resolvedMode.wireCode
            metaMapIdCode = mapIdCode
            metaMatchStarted = matchStarted
        }
        lastReportedMaxPlayers = resolvedMode.maxPlayers
        encodeRoomCodeInto(roomCode, codeBytes)

        if (!resolvedMode.isPlayable) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Battle Royale: Próximamente / Coming Soon"
            closedByServerOrUser = true
            return false
        }

        return if (isWebSocketMode) {
            openHostWebSocket()
        } else {
            openHostLegacyUdp()
        }
    }

    override fun openClient(
        hostIp: String,
        hostPort: Int,
        roomCode: String
    ): Boolean {
        close()
        intentionalClose = false
        closedByServerOrUser = false
        hostMode = false
        reconnectAttempts = 0
        val cleanCode = normalizeRoomCode(roomCode)
        if (!isValidRoomCode(cleanCode)) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Código de sala inválido"
            closedByServerOrUser = true
            return false
        }
        this.roomCode = cleanCode
        encodeRoomCodeInto(cleanCode, codeBytes)

        return if (isWebSocketMode) {
            openClientWebSocket(cleanCode)
        } else {
            openClientLegacyUdp(cleanCode)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Modo Principal: WebSocket seguro (wss://arena-server-tpe7.onrender.com/ws)
    // ─────────────────────────────────────────────────────────────────────────────

    private fun openHostWebSocket(): Boolean {
        state = NetTransport.ConnectionState.CONNECTING
        detail = "Conectando al servidor online..."

        val client = CompactWsClient(
            rawUrl = resolvedServerUrl,
            connectTimeoutMs = WS_CONNECT_TIMEOUT_MS,
            readTimeoutMs = WS_READ_TIMEOUT_MS
        )
        if (!client.connect()) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "No se pudo conectar con ${displayHost(resolvedServerUrl)}"
            return false
        }
        ensureWsSentinelHandle()
        wsClient = client
        if (!sendWsCreateRoom(client)) {
            client.close()
            wsClient = null
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error creando sala online"
            return false
        }

        val deadlineMs = System.currentTimeMillis() + WS_HANDSHAKE_WAIT_MS
        while (!intentionalClose && !closedByServerOrUser && client.isConnected && System.currentTimeMillis() < deadlineMs) {
            val raw = client.receiveText()
            if (raw == null) break
            if (raw.isEmpty()) continue
            if (handleWsControlMessage(raw, expectingHost = true)) {
                lastRelayRxMs = System.currentTimeMillis()
                lastHeartbeatTxMs = lastRelayRxMs
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "Conectado ($roomCode)"
                return true
            }
            if (state == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                client.close()
                wsClient = null
                return false
            }
        }

        if (state != NetTransport.ConnectionState.ERROR_TIMEOUT) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Timeout creando sala ($roomCode)"
        }
        client.close()
        wsClient = null
        return false
    }

    private fun openClientWebSocket(cleanCode: String): Boolean {
        state = NetTransport.ConnectionState.CONNECTING
        detail = "Conectando a sala $cleanCode..."

        val client = CompactWsClient(
            rawUrl = resolvedServerUrl,
            connectTimeoutMs = WS_CONNECT_TIMEOUT_MS,
            readTimeoutMs = WS_READ_TIMEOUT_MS
        )
        if (!client.connect()) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "No se pudo conectar con ${displayHost(resolvedServerUrl)}"
            return false
        }
        ensureWsSentinelHandle()
        wsClient = client
        if (!sendWsJoinRoom(client, cleanCode)) {
            client.close()
            wsClient = null
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error enviando join_room"
            return false
        }

        val deadlineMs = System.currentTimeMillis() + WS_HANDSHAKE_WAIT_MS
        while (!intentionalClose && !closedByServerOrUser && client.isConnected && System.currentTimeMillis() < deadlineMs) {
            val raw = client.receiveText()
            if (raw == null) break
            if (raw.isEmpty()) continue
            if (handleWsControlMessage(raw, expectingHost = false)) {
                lastRelayRxMs = System.currentTimeMillis()
                lastHeartbeatTxMs = lastRelayRxMs
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "Conectado ($roomCode)"
                return true
            }
            if (state == NetTransport.ConnectionState.ERROR_TIMEOUT) {
                client.close()
                wsClient = null
                return false
            }
        }

        if (state != NetTransport.ConnectionState.ERROR_TIMEOUT) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Timeout conectando a $cleanCode"
        }
        client.close()
        wsClient = null
        return false
    }

    private fun sendWsCreateRoom(client: CompactWsClient): Boolean {
        val roomNameStr: String
        val mPlayers: Int
        val hasPwd: Boolean
        val roundMins: Int
        val modeObj: GameMode
        val mapCode: Int
        val started: Boolean
        synchronized(metaLock) {
            roomNameStr = metaRoomName
            modeObj = GameMode.fromCode(metaGameModeCode)
            mPlayers = if (metaMaxPlayers > 0) metaMaxPlayers else modeObj.maxPlayers
            hasPwd = metaHasPassword
            roundMins = metaRoundMinutes
            mapCode = metaMapIdCode
            started = metaMatchStarted
        }
        val payload = JSONObject().apply {
            put("type", "create_room")
            put("t", "create_room")
            put("code", roomCode)
            put("name", roomNameStr)
            put("mode", modeObj.wireModeForServer())
            put("max", mPlayers)
            put("roundMinutes", roundMins)
            put("map", MapId.fromCode(mapCode).name)
            put("mapCode", mapCode)
            put("hasPassword", hasPwd)
            put("started", started)
        }
        return client.sendText(payload.toString())
    }

    private fun sendWsJoinRoom(client: CompactWsClient, cleanCode: String): Boolean {
        val payload = JSONObject().apply {
            put("type", "join_room")
            put("t", "join_room")
            put("code", cleanCode)
        }
        return client.sendText(payload.toString())
    }

    private fun handleWsControlMessage(raw: String, expectingHost: Boolean): Boolean {
        return try {
            val obj = JSONObject(raw)
            val msgType = (obj.optString("type").ifEmpty { obj.optString("t") }).lowercase()
            when (msgType) {
                "create_room_ack", "room_created", "created" -> {
                    if (!expectingHost) return false
                    if (obj.has("ok") && !obj.optBoolean("ok", true)) {
                        val err = obj.optString("error").ifEmpty { obj.optString("message", "No se pudo crear la sala") }
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = mapServerError(err)
                        closedByServerOrUser = true
                        return false
                    }
                    val serverCode = normalizeRoomCode(obj.optString("code", roomCode))
                    if (isValidRoomCode(serverCode)) {
                        roomCode = serverCode
                        encodeRoomCodeInto(serverCode, codeBytes)
                    }
                    val modeObj = GameMode.fromServerMode(if (obj.has("mode")) obj.opt("mode") else metaGameModeCode)
                    val serverMax = obj.optInt("max", obj.optInt("maxPlayers", modeObj.maxPlayers))
                        .coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
                    val serverCount = obj.optInt("players", obj.optInt("count", 1)).coerceIn(1, serverMax)
                    lastReportedMaxPlayers = serverMax
                    lastReportedPlayerCount = serverCount
                    synchronized(metaLock) {
                        metaMaxPlayers = serverMax
                        metaPlayerCount = serverCount
                    }
                    localVirtualPeerPort = HOST_VIRTUAL_PORT
                    true
                }
                "join_room_ack", "room_joined", "joined" -> {
                    if (expectingHost) return false
                    if (obj.has("ok") && !obj.optBoolean("ok", true)) {
                        val err = obj.optString("error").ifEmpty { obj.optString("message", "No se pudo entrar a la sala") }
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = mapServerError(err)
                        closedByServerOrUser = true
                        return false
                    }
                    val modeObj = GameMode.fromServerMode(if (obj.has("mode")) obj.opt("mode") else GameMode.FFA.wireCode)
                    if (modeObj == GameMode.BR && !GameMode.BR.isPlayable) {
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = "Battle Royale: Próximamente / Coming Soon"
                        closedByServerOrUser = true
                        return false
                    }
                    val serverMax = obj.optInt("max", obj.optInt("maxPlayers", modeObj.maxPlayers))
                        .coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
                    val serverCount = obj.optInt("players", obj.optInt("count", 1)).coerceAtLeast(1)
                    if (obj.optBoolean("full", false) || serverCount > serverMax) {
                        state = NetTransport.ConnectionState.ERROR_TIMEOUT
                        detail = "La sala está llena"
                        closedByServerOrUser = true
                        return false
                    }
                    val peer = obj.optInt("peerId", obj.optInt("peer", CLIENT_VIRTUAL_PORT_MIN))
                        .coerceIn(CLIENT_VIRTUAL_PORT_MIN, 65000)
                    localVirtualPeerPort = peer
                    lastReportedMaxPlayers = serverMax
                    lastReportedPlayerCount = serverCount.coerceIn(1, serverMax)
                    synchronized(metaLock) {
                        metaMaxPlayers = serverMax
                        metaGameModeCode = modeObj.wireCode
                    }
                    true
                }
                "room_closed", "closed" -> {
                    val reason = obj.optString("reason").ifEmpty { obj.optString("message", "El servidor cerró la sala") }
                    state = NetTransport.ConnectionState.ERROR_TIMEOUT
                    detail = mapServerError(reason)
                    closedByServerOrUser = true
                    false
                }
                "error", "err" -> {
                    val err = obj.optString("error").ifEmpty { obj.optString("code").ifEmpty { obj.optString("message", "Error en servidor") } }
                    state = NetTransport.ConnectionState.ERROR_TIMEOUT
                    detail = mapServerError(err)
                    closedByServerOrUser = true
                    false
                }
                "pong", "hb_ack", "heartbeat_ack" -> {
                    val maxP = obj.optInt("max", obj.optInt("maxPlayers", lastReportedMaxPlayers))
                        .coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
                    val cnt = obj.optInt("players", obj.optInt("count", lastReportedPlayerCount))
                        .coerceIn(0, maxP)
                    lastReportedMaxPlayers = maxP
                    lastReportedPlayerCount = cnt
                    false
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun attemptWebSocketReconnect(nowMs: Long): Boolean {
        if (intentionalClose || closedByServerOrUser) return false
        if (reconnectAttempts >= maxReconnectAttempts) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Desconectado del servidor online"
            closedByServerOrUser = true
            return false
        }
        reconnectAttempts++
        state = NetTransport.ConnectionState.RECONNECTING
        detail = "Reconectando ($reconnectAttempts/$maxReconnectAttempts)..."

        try {
            wsClient?.close()
        } catch (_: Exception) {
        }
        wsClient = null

        val backoffMs = (RECONNECT_BASE_BACKOFF_MS * reconnectAttempts).coerceAtMost(RECONNECT_MAX_BACKOFF_MS)
        try {
            Thread.sleep(backoffMs)
        } catch (_: InterruptedException) {
            return false
        }
        if (intentionalClose || closedByServerOrUser) return false

        val client = CompactWsClient(
            rawUrl = resolvedServerUrl,
            connectTimeoutMs = WS_CONNECT_TIMEOUT_MS,
            readTimeoutMs = WS_READ_TIMEOUT_MS
        )
        if (!client.connect()) {
            return false
        }
        val sent = if (hostMode) sendWsCreateRoom(client) else sendWsJoinRoom(client, roomCode)
        if (!sent) {
            client.close()
            return false
        }
        wsClient = client
        val deadline = System.currentTimeMillis() + WS_HANDSHAKE_WAIT_MS
        while (!intentionalClose && !closedByServerOrUser && client.isConnected && System.currentTimeMillis() < deadline) {
            val raw = client.receiveText() ?: break
            if (raw.isEmpty()) continue
            if (handleWsControlMessage(raw, expectingHost = hostMode)) {
                lastRelayRxMs = System.currentTimeMillis()
                lastHeartbeatTxMs = lastRelayRxMs
                reconnectAttempts = 0
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "Conectado ($roomCode)"
                return true
            }
            if (closedByServerOrUser) {
                client.close()
                wsClient = null
                return false
            }
        }
        client.close()
        wsClient = null
        lastHeartbeatTxMs = nowMs
        return false
    }

    private fun sendWebSocketPacket(
        data: ByteArray,
        length: Int,
        targetPort: Int
    ): Boolean {
        val client = wsClient ?: return false
        if (!client.isConnected || intentionalClose || closedByServerOrUser || length <= 0) {
            return false
        }
        val pktType = data[0].toInt() and 0xFF
        val now = System.currentTimeMillis()
        val destPeer = if (targetPort > 0) targetPort and 0xFFFF else HOST_VIRTUAL_PORT

        if (pktType == LanProtocol.MSG_CLIENT_STATE || pktType == LanProtocol.MSG_WORLD_STATE) {
            // Limitar posición/rotación a ~20 Hz (50 ms)
            if (now - lastPosTxMs < POSITION_INTERVAL_MS) {
                return true
            }
            lastPosTxMs = now
            val json = synchronized(sendLock) {
                encodeCompactPositionJson(data, length, pktType, destPeer)
            } ?: return false
            return client.sendText(json)
        }

        val json = synchronized(sendLock) {
            encodeReliableEventJson(data, length, pktType, destPeer)
        }
        return client.sendText(json)
    }

    private fun encodeCompactPositionJson(
        data: ByteArray,
        length: Int,
        pktType: Int,
        destPeer: Int
    ): String? {
        txJsonBuilder.setLength(0)
        if (pktType == LanProtocol.MSG_CLIENT_STATE && length >= LanProtocol.CLIENT_STATE_SEQ_BYTES) {
            val bb = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
            bb.get() // pktType
            val pid = bb.get().toInt() and 0xFF
            val seq = bb.int
            val tsMs = bb.long
            val x = round2(bb.float)
            val y = round2(bb.float)
            val z = round2(bb.float)
            val yaw = round3(bb.float)
            val pitch = round3(bb.float)
            val hp = bb.get().toInt() and 0xFF
            val fired = bb.get().toInt() and 0xFF
            val dmg = bb.get().toInt() and 0xFF
            val posture = if (bb.remaining() >= 1) bb.get().toInt() and 0xFF else 0
            val weapon = if (bb.remaining() >= 1) bb.get().toInt() and 0xFF else 0
            val skinArm = if (bb.remaining() >= 1) bb.get().toInt() and 0xFF else 0
            val slide = if (bb.remaining() >= 1) bb.get().toInt() and 0xFF else 0
            val reload = if (bb.remaining() >= 1) bb.get().toInt() and 0xFF else 0

            txJsonBuilder.append("{\"t\":\"p\",\"to\":").append(destPeer)
                .append(",\"from\":").append(localVirtualPeerPort)
                .append(",\"d\":[")
                .append(pid).append(',')
                .append(seq).append(',')
                .append(tsMs).append(',')
                .append(x).append(',')
                .append(y).append(',')
                .append(z).append(',')
                .append(yaw).append(',')
                .append(pitch).append(',')
                .append(hp).append(',')
                .append(fired).append(',')
                .append(dmg).append(',')
                .append(posture).append(',')
                .append(weapon).append(',')
                .append(skinArm).append(',')
                .append(slide).append(',')
                .append(reload)
                .append("]}")
            return txJsonBuilder.toString()
        }
        if (pktType == LanProtocol.MSG_WORLD_STATE && length >= LanProtocol.WORLD_STATE_HEADER_SEQ_BYTES) {
            val bb = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
            bb.get() // pktType
            val count = bb.get().toInt() and 0xFF
            val remSec = bb.short.toInt() and 0xFFFF
            val worldSeq = bb.int
            val hostTsMs = bb.long
            val b64 = Base64.encodeToString(data, 0, length, Base64.NO_WRAP)
            txJsonBuilder.append("{\"t\":\"p\",\"to\":").append(destPeer)
                .append(",\"from\":").append(localVirtualPeerPort)
                .append(",\"d\":[")
                .append(worldSeq).append(',')
                .append(remSec).append(',')
                .append(count).append(',')
                .append(hostTsMs).append(",\"")
                .append(b64).append("\"]}")
            return txJsonBuilder.toString()
        }
        return null
    }

    private fun encodeReliableEventJson(
        data: ByteArray,
        length: Int,
        pktType: Int,
        destPeer: Int
    ): String {
        val b64 = Base64.encodeToString(data, 0, length, Base64.NO_WRAP)
        val bb = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
        bb.get() // pktType

        val dObj = JSONObject()
        dObj.put("from", localVirtualPeerPort)
        dObj.put("to", destPeer)
        dObj.put("mt", pktType)
        dObj.put("raw", b64)

        when (pktType) {
            LanProtocol.MSG_KILL_EVENT -> {
                dObj.put("k", "kill")
                if (bb.remaining() >= 9) {
                    val seq = bb.int
                    val killerId = bb.get().toInt() and 0xFF
                    val victimId = bb.get().toInt() and 0xFF
                    val weaponId = bb.get().toInt() and 0xFF
                    val isHs = (bb.get().toInt() and 0xFF) != 0
                    val flags = bb.get().toInt() and 0xFF
                    val isFinish = (flags and 0x01) != 0
                    val isKnock = (flags and 0x02) != 0
                    val downer = if (lastKillDownerId >= 0) lastKillDownerId else killerId
                    lastKillDownerId = -1
                    dObj.put("seq", seq)
                    dObj.put("killerId", killerId)
                    dObj.put("victimId", victimId)
                    dObj.put("downerId", downer)
                    dObj.put("weaponId", weaponId)
                    dObj.put("hs", isHs)
                    dObj.put("finish", isFinish)
                    dObj.put("knock", isKnock)
                }
            }
            LanProtocol.MSG_HIT_REPORT -> {
                dObj.put("k", "shot")
                if (bb.remaining() >= 9) {
                    dObj.put("attackerId", bb.get().toInt() and 0xFF)
                    dObj.put("targetId", bb.get().toInt() and 0xFF)
                    dObj.put("zone", bb.get().toInt() and 0xFF)
                    dObj.put("dmg", bb.get().toInt() and 0xFF)
                    dObj.put("seq", bb.int)
                    dObj.put("weaponId", bb.get().toInt() and 0xFF)
                }
            }
            LanProtocol.MSG_HIT_CONFIRM -> {
                dObj.put("k", "dmg")
                if (bb.remaining() >= 9) {
                    dObj.put("targetId", bb.get().toInt() and 0xFF)
                    dObj.put("zone", bb.get().toInt() and 0xFF)
                    dObj.put("applied", bb.get().toInt() and 0xFF)
                    dObj.put("killed", (bb.get().toInt() and 0xFF) != 0)
                    dObj.put("hitKind", bb.get().toInt() and 0xFF)
                    dObj.put("seq", bb.int)
                }
            }
            LanProtocol.MSG_ROUND_END -> {
                dObj.put("k", "round")
                if (bb.remaining() >= 14) {
                    dObj.put("seq", bb.int)
                    val mCode = bb.get().toInt() and 0xFF
                    dObj.put("mode", GameMode.fromCode(mCode).wireName)
                    dObj.put("reason", bb.get().toInt() and 0xFF)
                    dObj.put("winnerTeam", bb.get().toInt() and 0xFF)
                    dObj.put("winnerId", bb.get().toInt() and 0xFF)
                    dObj.put("alpha", bb.short.toInt() and 0xFFFF)
                    dObj.put("bravo", bb.short.toInt() and 0xFFFF)
                    dObj.put("round", bb.get().toInt() and 0xFF)
                    dObj.put("final", (bb.get().toInt() and 0xFF) != 0)
                }
            }
            LanProtocol.MSG_MATCH_START -> {
                dObj.put("k", "start")
                if (bb.remaining() >= 6) {
                    dObj.put("seq", bb.int)
                    dObj.put("mapCode", bb.get().toInt() and 0xFF)
                    val mCode = bb.get().toInt() and 0xFF
                    dObj.put("mode", GameMode.fromCode(mCode).wireName)
                }
            }
            LanProtocol.MSG_SKILL_ACTIVATE -> {
                dObj.put("k", "skill")
                if (bb.remaining() >= 6) {
                    dObj.put("seq", bb.int)
                    dObj.put("playerId", bb.get().toInt() and 0xFF)
                    dObj.put("skillId", bb.get().toInt() and 0xFF)
                }
            }
            else -> dObj.put("k", "ev")
        }

        val env = JSONObject()
        env.put("t", "r")
        env.put("d", dObj)
        return env.toString()
    }

    private fun receiveWebSocketPacket(
        outBuf: ByteArray,
        outOffset: Int,
        maxLen: Int,
        outSender: NetTransport.Endpoint
    ): Int {
        if (intentionalClose || closedByServerOrUser) return -1
        val client = wsClient
        if (client == null || !client.isConnected) {
            return if (attemptWebSocketReconnect(System.currentTimeMillis())) 0 else {
                if (closedByServerOrUser) -1 else 0
            }
        }
        synchronized(recvLock) {
            val raw = client.receiveText()
            if (raw == null) {
                val closeCode = client.lastCloseCode
                val closeReason = client.lastCloseReason
                if (closeCode == 1000 && closeReason.contains("closed", ignoreCase = true)) {
                    state = NetTransport.ConnectionState.ERROR_TIMEOUT
                    detail = if (closeReason.isNotEmpty()) mapServerError(closeReason) else "El servidor cerró la sala"
                    closedByServerOrUser = true
                    return -1
                }
                return if (attemptWebSocketReconnect(System.currentTimeMillis())) 0 else {
                    if (closedByServerOrUser) -1 else 0
                }
            }
            if (raw.isEmpty()) return 0

            lastRelayRxMs = System.currentTimeMillis()
            reconnectAttempts = 0
            if (state == NetTransport.ConnectionState.RECONNECTING) {
                state = NetTransport.ConnectionState.IN_ROOM
                detail = "Conectado ($roomCode)"
            }

            return try {
                val obj = JSONObject(raw)
                val t = obj.optString("t").ifEmpty { obj.optString("type") }
                when (t) {
                    "p" -> decodeCompactPositionJson(obj, outBuf, outOffset, maxLen, outSender)
                    "r" -> decodeReliableEventJson(obj, outBuf, outOffset, maxLen, outSender)
                    else -> {
                        handleWsControlMessage(raw, expectingHost = hostMode)
                        if (closedByServerOrUser) -1 else 0
                    }
                }
            } catch (_: Exception) {
                0
            }
        }
    }

    private fun decodeCompactPositionJson(
        obj: JSONObject,
        outBuf: ByteArray,
        outOffset: Int,
        maxLen: Int,
        outSender: NetTransport.Endpoint
    ): Int {
        val arr = obj.optJSONArray("d") ?: return 0
        val srcPeer = obj.optInt("from", HOST_VIRTUAL_PORT).coerceAtLeast(HOST_VIRTUAL_PORT)
        val loopback = InetAddress.getLoopbackAddress()

        if (arr.length() >= 16 && maxLen >= LanProtocol.CLIENT_STATE_SEQ_RELOAD_BYTES) {
            rxParseBuf.clear()
            rxParseBuf.put(LanProtocol.MSG_CLIENT_STATE.toByte())
            rxParseBuf.put(arr.optInt(0, 0).toByte())
            rxParseBuf.putInt(arr.optInt(1, 0))
            rxParseBuf.putLong(arr.optLong(2, System.currentTimeMillis()))
            rxParseBuf.putFloat(arr.optDouble(3, 0.0).toFloat())
            rxParseBuf.putFloat(arr.optDouble(4, 0.0).toFloat())
            rxParseBuf.putFloat(arr.optDouble(5, 0.0).toFloat())
            rxParseBuf.putFloat(arr.optDouble(6, 0.0).toFloat())
            rxParseBuf.putFloat(arr.optDouble(7, 0.0).toFloat())
            rxParseBuf.put(arr.optInt(8, PlayerState.MAX_HP).toByte())
            rxParseBuf.put(arr.optInt(9, 0).toByte())
            rxParseBuf.put(arr.optInt(10, 0).toByte())
            rxParseBuf.put(arr.optInt(11, 0).toByte())
            rxParseBuf.put(arr.optInt(12, 0).toByte())
            rxParseBuf.put(arr.optInt(13, 0).toByte())
            rxParseBuf.put(arr.optInt(14, 0).toByte())
            rxParseBuf.put(arr.optInt(15, 0).toByte())
            val len = rxParseBuf.position()
            System.arraycopy(rxParseBuf.array(), 0, outBuf, outOffset, len)
            outSender.set(loopback, srcPeer)
            return len
        }
        if (arr.length() >= 5) {
            val b64 = arr.optString(4, "")
            if (b64.isNotEmpty()) {
                val decoded = Base64.decode(b64, Base64.NO_WRAP)
                if (decoded.isNotEmpty() && decoded.size <= maxLen) {
                    System.arraycopy(decoded, 0, outBuf, outOffset, decoded.size)
                    outSender.set(loopback, srcPeer)
                    return decoded.size
                }
            }
        }
        return 0
    }

    private fun decodeReliableEventJson(
        obj: JSONObject,
        outBuf: ByteArray,
        outOffset: Int,
        maxLen: Int,
        outSender: NetTransport.Endpoint
    ): Int {
        val d = obj.optJSONObject("d") ?: return 0
        val srcPeer = d.optInt("from", obj.optInt("from", HOST_VIRTUAL_PORT)).coerceAtLeast(HOST_VIRTUAL_PORT)
        val loopback = InetAddress.getLoopbackAddress()

        val b64 = d.optString("raw", "")
        if (b64.isNotEmpty()) {
            val decoded = Base64.decode(b64, Base64.NO_WRAP)
            if (decoded.isNotEmpty() && decoded.size <= maxLen) {
                System.arraycopy(decoded, 0, outBuf, outOffset, decoded.size)
                outSender.set(loopback, srcPeer)
                return decoded.size
            }
        }

        // Síntesis directa si el servidor envía eventos JSON estructurados sin campo raw
        val k = d.optString("k", "").lowercase()
        rxParseBuf.clear()
        when (k) {
            "kill" -> {
                if (maxLen < LanProtocol.KILL_EVENT_BYTES) return 0
                val seq = d.optInt("seq", 0)
                val downer = d.optInt("downerId", -1)
                val killer = if (downer >= 0) downer else d.optInt("killerId", 0)
                val victim = d.optInt("victimId", 0)
                val weapon = d.optInt("weaponId", 0)
                val isHs = d.optBoolean("hs", false)
                val isFinish = d.optBoolean("finish", false)
                val isKnock = d.optBoolean("knock", false)
                val flags = (if (isFinish) 0x01 else 0) or (if (isKnock) 0x02 else 0)
                rxParseBuf.put(LanProtocol.MSG_KILL_EVENT.toByte())
                rxParseBuf.putInt(seq)
                rxParseBuf.put(killer.toByte())
                rxParseBuf.put(victim.toByte())
                rxParseBuf.put(weapon.toByte())
                rxParseBuf.put(if (isHs) 1.toByte() else 0.toByte())
                rxParseBuf.put(flags.toByte())
            }
            "round" -> {
                if (maxLen < LanProtocol.ROUND_END_BYTES) return 0
                val modeObj = GameMode.fromServerMode(if (d.has("mode")) d.opt("mode") else metaGameModeCode)
                rxParseBuf.put(LanProtocol.MSG_ROUND_END.toByte())
                rxParseBuf.putInt(d.optInt("seq", 0))
                rxParseBuf.put(modeObj.wireCode.toByte())
                rxParseBuf.put(d.optInt("reason", 0).toByte())
                rxParseBuf.put(d.optInt("winnerTeam", GameMode.TEAM_NONE).toByte())
                rxParseBuf.put(d.optInt("winnerId", 255).toByte())
                rxParseBuf.putShort(d.optInt("alpha", 0).toShort())
                rxParseBuf.putShort(d.optInt("bravo", 0).toShort())
                rxParseBuf.put(d.optInt("round", 1).toByte())
                rxParseBuf.put(if (d.optBoolean("final", false)) 1.toByte() else 0.toByte())
            }
            "shot" -> {
                if (maxLen < LanProtocol.HIT_REPORT_BYTES) return 0
                rxParseBuf.put(LanProtocol.MSG_HIT_REPORT.toByte())
                rxParseBuf.put(d.optInt("attackerId", 0).toByte())
                rxParseBuf.put(d.optInt("targetId", 0).toByte())
                rxParseBuf.put(d.optInt("zone", 0).toByte())
                rxParseBuf.put(d.optInt("dmg", 0).toByte())
                rxParseBuf.putInt(d.optInt("seq", 0))
                rxParseBuf.put(d.optInt("weaponId", 0).toByte())
            }
            "dmg" -> {
                if (maxLen < LanProtocol.HIT_CONFIRM_BYTES) return 0
                rxParseBuf.put(LanProtocol.MSG_HIT_CONFIRM.toByte())
                rxParseBuf.put(d.optInt("targetId", 0).toByte())
                rxParseBuf.put(d.optInt("zone", 0).toByte())
                rxParseBuf.put(d.optInt("applied", 0).toByte())
                rxParseBuf.put(if (d.optBoolean("killed", false)) 1.toByte() else 0.toByte())
                rxParseBuf.put(d.optInt("hitKind", 0).toByte())
                rxParseBuf.putInt(d.optInt("seq", 0))
            }
            else -> return 0
        }
        val len = rxParseBuf.position()
        if (len <= 0 || len > maxLen) return 0
        System.arraycopy(rxParseBuf.array(), 0, outBuf, outOffset, len)
        outSender.set(loopback, srcPeer)
        return len
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Fallback Legacy UDP Relay (solo modo avanzado manual)
    // ─────────────────────────────────────────────────────────────────────────────

    private fun openHostLegacyUdp(): Boolean {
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
                detail = "Conectado ($roomCode)"
                return true
            }
        }

        state = NetTransport.ConnectionState.ERROR_TIMEOUT
        detail = "Timeout conectando al relay ($relayHost:$relayPort)"
        closeSocketOnly()
        return false
    }

    private fun openClientLegacyUdp(cleanCode: String): Boolean {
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
                detail = "Conectado ($cleanCode)"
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

    // ─────────────────────────────────────────────────────────────────────────────
    // API común NetTransport
    // ─────────────────────────────────────────────────────────────────────────────

    override fun sendPacket(
        data: ByteArray,
        length: Int,
        targetAddr: InetAddress?,
        targetPort: Int
    ): Boolean {
        if (isWebSocketMode) {
            return sendWebSocketPacket(data, length, targetPort)
        }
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
        if (isWebSocketMode) {
            return receiveWebSocketPacket(outBuf, outOffset, maxLen, outSender)
        }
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
                            val mPlayers = (rxFrameBuf.get().toInt() and 0xFF).coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
                            lastReportedPlayerCount = pCount.coerceIn(0, mPlayers)
                            lastReportedMaxPlayers = mPlayers
                        }
                        if (state != NetTransport.ConnectionState.IN_ROOM) {
                            state = NetTransport.ConnectionState.IN_ROOM
                            detail = "Conectado ($roomCode)"
                        }
                        0
                    }
                    CMD_CREATE_ACK -> {
                        if (rxFrameBuf.remaining() >= ROOM_CODE_WIRE_BYTES + 1) {
                            val ok = (rxFrameBuf.get().toInt() and 0xFF) == 1
                            if (ok) {
                                state = NetTransport.ConnectionState.IN_ROOM
                                detail = "Conectado ($roomCode)"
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
        val safeMax = maxPlayers.coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
        synchronized(metaLock) {
            metaRoomName = GamePrefs.sanitizeRoomName(roomName)
            metaPlayerCount = playerCount.coerceIn(1, safeMax)
            metaMaxPlayers = safeMax
            metaHasPassword = hasPassword
            metaRoundMinutes = roundMinutes.coerceIn(1, 60)
            metaGameModeCode = gameModeCode
            metaMapIdCode = mapIdCode
            metaMatchStarted = matchStarted
        }
        lastReportedPlayerCount = playerCount.coerceIn(1, safeMax)
        lastReportedMaxPlayers = safeMax
    }

    override fun tickHeartbeat(
        nowMs: Long,
        playerCount: Int,
        matchStarted: Boolean
    ) {
        if (isWebSocketMode) {
            if (intentionalClose || closedByServerOrUser) return
            val client = wsClient
            if (client == null || !client.isConnected) {
                attemptWebSocketReconnect(nowMs)
                return
            }
            val safeMax = lastReportedMaxPlayers.coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
            synchronized(metaLock) {
                metaPlayerCount = playerCount.coerceIn(0, safeMax)
                metaMatchStarted = matchStarted
            }
            if (hostMode) {
                lastReportedPlayerCount = playerCount.coerceIn(1, safeMax)
            }
            if (lastRelayRxMs > 0L && nowMs - lastRelayRxMs > reconnectTimeoutMs) {
                attemptWebSocketReconnect(nowMs)
                return
            }
            if (nowMs - lastHeartbeatTxMs >= heartbeatIntervalMs) {
                lastHeartbeatTxMs = nowMs
                val hb = JSONObject().apply {
                    put("t", "ping")
                    put("code", roomCode)
                    put("players", playerCount.coerceIn(0, safeMax))
                    put("max", safeMax)
                    put("started", matchStarted)
                }
                if (!client.sendText(hb.toString())) {
                    client.sendPing()
                }
            }
            return
        }

        val sock = socket ?: return
        val relayAddr = relayAddress ?: return
        if (sock.isClosed) return

        val safeMax = lastReportedMaxPlayers.coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
        synchronized(metaLock) {
            metaPlayerCount = playerCount.coerceIn(0, safeMax)
            metaMatchStarted = matchStarted
        }
        if (hostMode) {
            lastReportedPlayerCount = playerCount.coerceIn(1, safeMax)
        }

        if (lastRelayRxMs > 0L && nowMs - lastRelayRxMs > reconnectTimeoutMs) {
            if (reconnectAttempts < maxReconnectAttempts) {
                reconnectAttempts++
                state = NetTransport.ConnectionState.RECONNECTING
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
                detail = "Desconectado del relay"
                return
            }
        }

        if (nowMs - lastHeartbeatTxMs >= heartbeatIntervalMs) {
            lastHeartbeatTxMs = nowMs
            sendHeartbeatControl(sock, relayAddr)
        }
    }

    override fun close() {
        intentionalClose = true
        val ws = wsClient
        wsClient = null
        if (ws != null) {
            try {
                if (ws.isConnected) {
                    val leave = JSONObject().apply {
                        put("t", if (hostMode) "close_room" else "leave_room")
                        put("code", roomCode)
                    }
                    ws.sendText(leave.toString())
                }
            } catch (_: Exception) {
            }
            ws.close()
        }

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

    private fun ensureWsSentinelHandle() {
        relayAddress = InetAddress.getLoopbackAddress()
        val existing = socket
        if (existing == null || existing.isClosed) {
            socket = try {
                DatagramSocket()
            } catch (_: Exception) {
                null
            }
        }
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
                    val mPlayers = (rxFrameBuf.get().toInt() and 0xFF).coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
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
        /** Punto único de configuración de la URL WebSocket segura del servidor Online. */
        const val DEFAULT_SERVER_URL: String = "wss://arena-server-tpe7.onrender.com/ws"
        const val DEFAULT_SERVER_HOST: String = "arena-server-tpe7.onrender.com"
        const val DEFAULT_WS_PATH: String = "/ws"
        const val DEFAULT_SERVER_PORT: Int = 443

        /** Constantes legacy conservadas para modo avanzado UDP manual. */
        const val LEGACY_UDP_RELAY_HOST: String = "relay.fararena.net"
        const val LEGACY_UDP_RELAY_PORT: Int = 45460
        const val DEFAULT_RELAY_HOST: String = DEFAULT_SERVER_URL
        const val DEFAULT_RELAY_PORT: Int = DEFAULT_SERVER_PORT

        const val POSITION_INTERVAL_MS: Long = 50L // ~20 Hz
        const val MAX_ONLINE_ROOM_PLAYERS: Int = PlayerState.MAX_ROSTER_SLOTS

        const val DEFAULT_CONNECT_TIMEOUT_MS: Int = 3500
        const val DEFAULT_READ_TIMEOUT_MS: Int = 80
        const val WS_CONNECT_TIMEOUT_MS: Int = 8000
        const val WS_HANDSHAKE_WAIT_MS: Long = 6500L
        const val WS_READ_TIMEOUT_MS: Int = 100
        const val DEFAULT_HEARTBEAT_INTERVAL_MS: Long = 2000L
        const val DEFAULT_RECONNECT_TIMEOUT_MS: Long = 10000L
        const val DEFAULT_MAX_RECONNECT_ATTEMPTS: Int = 4
        private const val RECONNECT_BASE_BACKOFF_MS: Long = 1000L
        private const val RECONNECT_MAX_BACKOFF_MS: Long = 4000L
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

        fun isHttpOrWsEndpoint(raw: String?): Boolean {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty()) return true
            return clean.startsWith("https://", ignoreCase = true) ||
                clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("wss://", ignoreCase = true) ||
                clean.startsWith("ws://", ignoreCase = true) ||
                clean.equals(LEGACY_UDP_RELAY_HOST, ignoreCase = true)
        }

        fun normalizeServerUrl(raw: String?): String {
            val clean = raw?.trim().orEmpty().trimEnd('/')
            if (clean.isEmpty() || clean.equals(LEGACY_UDP_RELAY_HOST, ignoreCase = true)) {
                return DEFAULT_SERVER_URL
            }
            val withWsScheme = when {
                clean.startsWith("wss://", ignoreCase = true) ||
                    clean.startsWith("ws://", ignoreCase = true) -> clean
                clean.startsWith("https://", ignoreCase = true) -> "wss://" + clean.substring(8)
                clean.startsWith("http://", ignoreCase = true) -> "ws://" + clean.substring(7)
                else -> "wss://$clean"
            }
            val schemeEnd = withWsScheme.indexOf("://")
            val pathStart = if (schemeEnd >= 0) withWsScheme.indexOf('/', schemeEnd + 3) else -1
            return if (pathStart < 0) {
                "$withWsScheme$DEFAULT_WS_PATH"
            } else {
                val path = withWsScheme.substring(pathStart)
                if (path.isEmpty() || path == "/") {
                    withWsScheme.substring(0, pathStart) + DEFAULT_WS_PATH
                } else {
                    withWsScheme
                }
            }
        }

        fun toHttpBaseUrl(raw: String?): String {
            val wsUrl = normalizeServerUrl(raw)
            val httpUrl = when {
                wsUrl.startsWith("wss://", ignoreCase = true) -> "https://" + wsUrl.substring(6)
                wsUrl.startsWith("ws://", ignoreCase = true) -> "http://" + wsUrl.substring(5)
                else -> wsUrl
            }
            val schemeEnd = httpUrl.indexOf("://")
            val pathStart = if (schemeEnd >= 0) httpUrl.indexOf('/', schemeEnd + 3) else -1
            return if (pathStart >= 0) {
                val hostPart = httpUrl.substring(0, pathStart)
                val path = httpUrl.substring(pathStart).trimEnd('/')
                if (path.equals(DEFAULT_WS_PATH, ignoreCase = true) || path.isEmpty()) hostPart else httpUrl.trimEnd('/')
            } else {
                httpUrl.trimEnd('/')
            }
        }

        fun displayHost(urlOrHost: String?): String {
            val clean = normalizeServerUrl(urlOrHost)
            return clean
                .removePrefix("wss://")
                .removePrefix("ws://")
                .removePrefix("https://")
                .removePrefix("http://")
                .trimEnd('/')
                .ifEmpty { "$DEFAULT_SERVER_HOST$DEFAULT_WS_PATH" }
        }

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
                    if (detail.isNotEmpty()) detail else "Conectando..."
                NetTransport.ConnectionState.RECONNECTING ->
                    if (detail.isNotEmpty()) detail else "Reconectando..."
                NetTransport.ConnectionState.IN_ROOM ->
                    if (maxPlayers <= 0) {
                        "Conectado"
                    } else {
                        "Conectado (${playerCount.coerceAtLeast(1)}/${maxPlayers.coerceAtLeast(1)})"
                    }
                NetTransport.ConnectionState.ERROR_TIMEOUT ->
                    if (detail.isNotEmpty()) "Desconectado · $detail" else "Desconectado"
            }
        }

        fun queryRoomByCode(
            relayHost: String,
            relayPort: Int,
            rawRoomCode: String,
            timeoutMs: Int = 4500
        ): RelayQueryResult {
            val code = normalizeRoomCode(rawRoomCode)
            if (!isValidRoomCode(code)) {
                return RelayQueryResult(false, false, "Código inválido (usa ej. FAR-4K9M)", null)
            }
            if (isHttpOrWsEndpoint(relayHost)) {
                return queryRoomByCodeHttpOrWs(normalizeServerUrl(relayHost), relayPort, code, timeoutMs)
            }
            return queryRoomByCodeLegacyUdp(relayHost, relayPort, code, timeoutMs.coerceAtMost(2500))
        }

        fun listActiveRooms(
            relayHost: String,
            relayPort: Int,
            timeoutMs: Int = 4500
        ): RelayListResult {
            if (isHttpOrWsEndpoint(relayHost)) {
                return listActiveRoomsHttpOrWs(normalizeServerUrl(relayHost), relayPort, timeoutMs)
            }
            return listActiveRoomsLegacyUdp(relayHost, relayPort, timeoutMs.coerceAtMost(2500))
        }

        private fun httpGetJson(urlStr: String, timeoutMs: Int): Pair<Int, String> {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                if (this is HttpsURLConnection) {
                    sslSocketFactory = Tls12SocketFactory.socketFactory()
                }
            }
            return try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = if (stream != null) {
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                } else {
                    ""
                }
                Pair(code, body)
            } finally {
                conn.disconnect()
            }
        }

        private fun listActiveRoomsHttpOrWs(
            wsUrl: String,
            port: Int,
            timeoutMs: Int
        ): RelayListResult {
            val normalizedWs = normalizeServerUrl(wsUrl)
            val ws = CompactWsClient(normalizedWs, connectTimeoutMs = timeoutMs, readTimeoutMs = 180)
            try {
                if (ws.connect()) {
                    ws.sendText(JSONObject().apply {
                        put("type", "list_rooms")
                        put("t", "list_rooms")
                    }.toString())
                    val deadline = System.currentTimeMillis() + timeoutMs
                    while (ws.isConnected && System.currentTimeMillis() < deadline) {
                        val raw = ws.receiveText() ?: break
                        if (raw.isEmpty()) continue
                        val obj = try {
                            JSONObject(raw)
                        } catch (_: Exception) {
                            continue
                        }
                        val t = obj.optString("type").ifEmpty { obj.optString("t") }.lowercase()
                        if (t == "rooms" || t == "list_rooms_resp" || obj.has("rooms")) {
                            val arr = obj.optJSONArray("rooms") ?: JSONArray()
                            return RelayListResult(true, false, "", parseRoomJsonArray(arr, normalizedWs, port, System.currentTimeMillis()))
                        }
                    }
                    return RelayListResult(true, false, "", emptyList())
                }
            } catch (_: Exception) {
            } finally {
                ws.close()
            }

            // Fallback HTTP REST opcional si el servidor no respondió por WS
            val nowMs = System.currentTimeMillis()
            try {
                val httpBase = toHttpBaseUrl(normalizedWs)
                val (code, body) = httpGetJson("$httpBase/rooms", timeoutMs.coerceAtMost(2500))
                if (code in 200..299 && body.trim().startsWith("{")) {
                    val obj = JSONObject(body)
                    val arr = obj.optJSONArray("rooms") ?: JSONArray()
                    return RelayListResult(true, false, "", parseRoomJsonArray(arr, normalizedWs, port, nowMs))
                }
                if (code in 200..299 && body.trim().startsWith("[")) {
                    val arr = JSONArray(body)
                    return RelayListResult(true, false, "", parseRoomJsonArray(arr, normalizedWs, port, nowMs))
                }
            } catch (_: Exception) {
            }
            return RelayListResult(false, true, "Sin respuesta de ${displayHost(normalizedWs)}", emptyList())
        }

        private fun queryRoomByCodeHttpOrWs(
            wsUrl: String,
            port: Int,
            code: String,
            timeoutMs: Int
        ): RelayQueryResult {
            val normalizedWs = normalizeServerUrl(wsUrl)
            val ws = CompactWsClient(normalizedWs, connectTimeoutMs = timeoutMs, readTimeoutMs = 180)
            try {
                if (ws.connect()) {
                    ws.sendText(JSONObject().apply {
                        put("type", "query_room")
                        put("t", "query_room")
                        put("code", code)
                    }.toString())
                    val deadline = System.currentTimeMillis() + timeoutMs
                    while (ws.isConnected && System.currentTimeMillis() < deadline) {
                        val raw = ws.receiveText() ?: break
                        if (raw.isEmpty()) continue
                        val obj = try {
                            JSONObject(raw)
                        } catch (_: Exception) {
                            continue
                        }
                        val t = obj.optString("type").ifEmpty { obj.optString("t") }.lowercase()
                        if (t == "error" || t == "err") {
                            val err = obj.optString("error").ifEmpty { obj.optString("message", "Sala no encontrada") }
                            return RelayQueryResult(false, false, mapServerError(err), null)
                        }
                        if (t == "room" || t == "query_room_resp" || obj.has("room")) {
                            val roomObj = obj.optJSONObject("room") ?: obj
                            val room = parseRoomJson(roomObj, normalizedWs, port, System.currentTimeMillis(), fallbackCode = code)
                                ?: return RelayQueryResult(false, false, "Sala no encontrada", null)
                            return RelayQueryResult(true, false, "", room)
                        }
                    }
                    return RelayQueryResult(false, true, "Sala $code no encontrada en ${displayHost(normalizedWs)}", null)
                }
            } catch (_: Exception) {
            } finally {
                ws.close()
            }

            // Fallback HTTP REST opcional
            val nowMs = System.currentTimeMillis()
            try {
                val httpBase = toHttpBaseUrl(normalizedWs)
                val (httpCode, body) = httpGetJson("$httpBase/rooms/$code", timeoutMs.coerceAtMost(2500))
                if (httpCode == 404) {
                    return RelayQueryResult(false, false, "Código de sala no encontrado", null)
                }
                if (httpCode in 200..299 && body.trim().startsWith("{")) {
                    val obj = JSONObject(body)
                    val roomObj = obj.optJSONObject("room") ?: obj
                    val room = parseRoomJson(roomObj, normalizedWs, port, nowMs, fallbackCode = code)
                    if (room != null) {
                        return RelayQueryResult(true, false, "", room)
                    }
                }
            } catch (_: Exception) {
            }
            return RelayQueryResult(false, true, "Sin respuesta de ${displayHost(normalizedWs)}", null)
        }

        internal fun parseRoomJsonArray(
            arr: JSONArray,
            serverUrl: String,
            port: Int,
            nowMs: Long
        ): List<RoomInfo> {
            val out = ArrayList<RoomInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val info = parseRoomJson(obj, serverUrl, port, nowMs) ?: continue
                out.add(info)
            }
            return out
        }

        internal fun parseRoomJson(
            obj: JSONObject,
            serverUrl: String,
            port: Int,
            nowMs: Long,
            fallbackCode: String = ""
        ): RoomInfo? {
            val code = normalizeRoomCode(obj.optString("code", fallbackCode))
            if (code.isEmpty()) return null
            val modeObj = GameMode.fromServerMode(if (obj.has("mode")) obj.opt("mode") else obj.optInt("modeCode", 0))
            val maxPlayers = obj.optInt("max", obj.optInt("maxPlayers", modeObj.maxPlayers))
                .coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
            val playerCount = obj.optInt("players", obj.optInt("count", obj.optInt("playerCount", 0)))
                .coerceIn(0, maxPlayers)
            val mapId = if (obj.has("mapCode")) {
                MapId.fromCode(obj.optInt("mapCode", MapId.SUN_ARENA.wireCode))
            } else {
                val mapName = obj.optString("map", "")
                MapId.values().firstOrNull { it.name.equals(mapName, ignoreCase = true) } ?: MapId.SUN_ARENA
            }
            return RoomInfo(
                name = GamePrefs.sanitizeRoomName(obj.optString("name", "Sala $code")),
                ip = serverUrl,
                port = if (port > 0) port else DEFAULT_SERVER_PORT,
                playerCount = playerCount,
                maxPlayers = maxPlayers,
                hasPassword = obj.optBoolean("hasPassword", false),
                roundMinutes = obj.optInt("roundMinutes", obj.optInt("roundMin", GamePrefs.DEFAULT_ROUND_MINUTES)).coerceIn(1, 60),
                lastSeenMs = nowMs,
                gameMode = modeObj,
                mapId = mapId,
                matchStarted = obj.optBoolean("started", obj.optBoolean("matchStarted", false)),
                roomCode = code
            )
        }

        private fun queryRoomByCodeLegacyUdp(
            relayHost: String,
            relayPort: Int,
            code: String,
            timeoutMs: Int
        ): RelayQueryResult {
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

        private fun listActiveRoomsLegacyUdp(
            relayHost: String,
            relayPort: Int,
            timeoutMs: Int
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
            val maxPlayers = (bb.get().toInt() and 0xFF).coerceIn(1, MAX_ONLINE_ROOM_PLAYERS)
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

        private fun round2(v: Float): Float = kotlin.math.round(v * 100f) * 0.01f
        private fun round3(v: Float): Float = kotlin.math.round(v * 1000f) * 0.001f

        private fun mapServerError(raw: String): String {
            val u = raw.uppercase()
            return when {
                u.contains("FULL") || u.contains("LLENA") -> "La sala está llena"
                u.contains("NOT_FOUND") || u.contains("NO ENCONTRADA") -> "Código de sala no encontrado"
                u.contains("CLOSED") || u.contains("CERR") -> "El servidor cerró la sala"
                u.contains("TAKEN") -> "Código de sala en uso"
                u.contains("MODE_DISABLED") || u.contains("BR") -> "Battle Royale: Próximamente / Coming Soon"
                raw.isNotBlank() -> raw
                else -> "Error en servidor online"
            }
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
            else -> "Error en servidor online"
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
