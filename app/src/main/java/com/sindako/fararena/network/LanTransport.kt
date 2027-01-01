package com.sindako.fararena.network

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException

/**
 * Implementación UDP LAN local de [NetTransport].
 *
 * Mantiene intacto el socket UDP actual (discovery broadcast + tráfico directo IP:puerto),
 * reutilizando [DatagramPacket] preasignados para evitar allocations por tick.
 */
class LanTransport(
    private val socketTimeoutMs: Int = DEFAULT_SOCKET_TIMEOUT_MS
) : NetTransport {

    private val sendLock: Any = Any()
    private val recvLock: Any = Any()

    @Volatile
    private var socket: DatagramSocket? = null

    @Volatile
    private var state: NetTransport.ConnectionState = NetTransport.ConnectionState.DISCONNECTED

    @Volatile
    private var detail: String = "Desconectado"

    @Volatile
    private var hostMode: Boolean = false

    private val sendPacketScratch: DatagramPacket = DatagramPacket(ByteArray(1), 0)
    private val recvPacketScratch: DatagramPacket = DatagramPacket(ByteArray(1), 0)

    override val mode: NetTransport.Mode
        get() = NetTransport.Mode.LAN

    override val isOpen: Boolean
        get() {
            val s = socket ?: return false
            return !s.isClosed
        }

    override val connectionState: NetTransport.ConnectionState
        get() = state

    override val statusDetail: String
        get() = detail

    override val roomCode: String
        get() = ""

    override val relayHost: String
        get() = ""

    override val relayPort: Int
        get() = 0

    override val isAnnounceEnabled: Boolean
        get() = hostMode && isOpen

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
        state = NetTransport.ConnectionState.CONNECTING
        detail = "Abriendo puerto UDP $listenPort..."
        return try {
            val sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = socketTimeoutMs
                bind(InetSocketAddress(listenPort))
            }
            socket = sock
            state = NetTransport.ConnectionState.IN_ROOM
            detail = "Sala LAN UDP :$listenPort"
            true
        } catch (_: SocketException) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error puerto UDP $listenPort"
            socket = null
            false
        }
    }

    override fun openClient(
        hostIp: String,
        hostPort: Int,
        roomCode: String
    ): Boolean {
        close()
        hostMode = false
        state = NetTransport.ConnectionState.CONNECTING
        detail = if (hostIp.isNotEmpty()) "Conectando a $hostIp:$hostPort..." else "Buscando sala LAN..."
        return try {
            val sock = DatagramSocket().apply {
                reuseAddress = true
                soTimeout = socketTimeoutMs
            }
            socket = sock
            true
        } catch (_: SocketException) {
            state = NetTransport.ConnectionState.ERROR_TIMEOUT
            detail = "Error socket cliente UDP"
            socket = null
            false
        }
    }

    fun markInRoom(roomSummary: String = "En sala LAN") {
        state = NetTransport.ConnectionState.IN_ROOM
        detail = roomSummary
    }

    fun markError(reason: String) {
        state = NetTransport.ConnectionState.ERROR_TIMEOUT
        detail = reason
    }

    override fun sendPacket(
        data: ByteArray,
        length: Int,
        targetAddr: InetAddress?,
        targetPort: Int
    ): Boolean {
        val sock = socket ?: return false
        if (sock.isClosed || targetAddr == null || targetPort <= 0 || length <= 0) return false
        synchronized(sendLock) {
            return try {
                sendPacketScratch.setData(data, 0, length)
                sendPacketScratch.address = targetAddr
                sendPacketScratch.port = targetPort
                sock.send(sendPacketScratch)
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
                recvPacketScratch.setData(outBuf, outOffset, maxLen)
                sock.receive(recvPacketScratch)
                val len = recvPacketScratch.length
                if (len > 0) {
                    outSender.set(recvPacketScratch.address, recvPacketScratch.port)
                }
                len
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
        // LAN transmite anuncios periódicos directamente mediante sendDiscoveryBeacon()
    }

    override fun tickHeartbeat(
        nowMs: Long,
        playerCount: Int,
        matchStarted: Boolean
    ) {
        // No requiere keepalive separado en LAN (WORLD_STATE y CLIENT_STATE cumplen la función)
    }

    override fun close() {
        val sock = socket
        socket = null
        hostMode = false
        state = NetTransport.ConnectionState.DISCONNECTED
        detail = "Desconectado"
        if (sock != null) {
            try {
                if (!sock.isClosed) {
                    sock.close()
                }
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val DEFAULT_SOCKET_TIMEOUT_MS: Int = 50
    }
}
