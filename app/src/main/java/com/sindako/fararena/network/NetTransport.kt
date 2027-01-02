package com.sindako.fararena.network

import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Abstracción ligera de transporte de red compatible con Android API 19 (`minSdk 19`).
 *
 * Permite reutilizar íntegramente el protocolo de snapshots y eventos de [LanProtocol] y
 * `NetworkManager` sobre UDP LAN local ([LanTransport]) o salas Online por código vía relay
 * ([OnlineRelayTransport]) sin asignar memoria en el hilo OpenGL (`onDrawFrame`).
 */
interface NetTransport {

    enum class Mode {
        LAN,
        ONLINE_RELAY
    }

    enum class ConnectionState {
        DISCONNECTED,
        CONNECTING,
        RECONNECTING,
        IN_ROOM,
        ERROR_TIMEOUT
    }

    /**
     * Contenedor mutable preasignado para origen de paquetes entrantes (cero allocs por paquete).
     *
     * En [LanTransport], `port` es el puerto UDP real del peer remoto.
     * En [OnlineRelayTransport], `address` es la IP del servidor relay y `port` es el identificador
     * virtual del peer asignado por el relay (`1` para el host, `2..65000` para cada cliente).
     */
    class Endpoint {
        var address: InetAddress? = null
        var port: Int = 0

        fun set(addr: InetAddress?, endpointPort: Int) {
            address = addr
            port = endpointPort
        }

        fun clear() {
            address = null
            port = 0
        }
    }

    val mode: Mode
    val isOpen: Boolean
    val connectionState: ConnectionState
    val statusDetail: String
    val roomCode: String
    val relayHost: String
    val relayPort: Int
    val isAnnounceEnabled: Boolean
    val socketOrNull: DatagramSocket?

    fun openHost(
        listenPort: Int,
        roomName: String,
        roundMinutes: Int,
        hasPassword: Boolean,
        gameModeCode: Int,
        mapIdCode: Int,
        matchStarted: Boolean
    ): Boolean

    fun openClient(
        hostIp: String,
        hostPort: Int,
        roomCode: String
    ): Boolean

    fun sendPacket(
        data: ByteArray,
        length: Int,
        targetAddr: InetAddress?,
        targetPort: Int
    ): Boolean

    /**
     * Recibe el siguiente paquete de aplicación (`LanProtocol` / `NetworkManager`) en [outBuf].
     *
     * @return longitud en bytes (`> 0`), `0` si expiró timeout o se procesó un paquete interno de
     * control del transporte, o `-1` si ocurrió un error fatal / cierre.
     */
    fun receivePacket(
        outBuf: ByteArray,
        outOffset: Int,
        maxLen: Int,
        outSender: Endpoint
    ): Int

    fun updateHostRoomMeta(
        roomName: String,
        playerCount: Int,
        maxPlayers: Int,
        hasPassword: Boolean,
        roundMinutes: Int,
        gameModeCode: Int,
        mapIdCode: Int,
        matchStarted: Boolean
    )

    fun tickHeartbeat(
        nowMs: Long,
        playerCount: Int,
        matchStarted: Boolean
    )

    fun close()
}
