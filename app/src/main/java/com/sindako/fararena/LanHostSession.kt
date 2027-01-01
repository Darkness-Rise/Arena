package com.sindako.fararena

import com.sindako.fararena.network.LanProtocol

/**
 * Contenedor ligero para transferir la sesión UDP del host abierta en `CreateRoomActivity`
 * directamente a `MainActivity` al pulsar **Iniciar**, sin cerrar sockets ni desconectar clientes.
 *
 * Solo debe almacenar instancias de [NetworkManager] creadas con `applicationContext`.
 */
object LanHostSession {

    @Volatile
    private var pendingHost: NetworkManager? = null

    @Volatile
    private var pendingClient: NetworkManager? = null

    fun store(host: NetworkManager) {
        val previous = pendingHost
        pendingHost = host
        if (previous != null && previous !== host) {
            previous.closeSession(LanProtocol.REASON_HOST_LEFT)
        }
    }

    fun consume(): NetworkManager? {
        val host = pendingHost
        pendingHost = null
        return host
    }

    fun closeAndClear(reason: Int = LanProtocol.REASON_HOST_LEFT) {
        val host = pendingHost
        pendingHost = null
        host?.closeSession(reason)
    }

    fun storeClient(client: NetworkManager) {
        val previous = pendingClient
        pendingClient = client
        if (previous != null && previous !== client) {
            previous.closeSession(LanProtocol.REASON_VOLUNTARY)
        }
    }

    fun consumeClient(): NetworkManager? {
        val client = pendingClient
        pendingClient = null
        return client
    }

    fun closeClientAndClear(reason: Int = LanProtocol.REASON_VOLUNTARY) {
        val client = pendingClient
        pendingClient = null
        client?.closeSession(reason)
    }
}
