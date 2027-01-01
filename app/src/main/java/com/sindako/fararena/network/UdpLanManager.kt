package com.sindako.fararena.network

import android.net.wifi.WifiManager
import android.os.Looper
import com.sindako.fararena.PlayerState
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Gestor de sesión LAN UDP, secuenciación, buffers de interpolación y cierre idempotente.
 *
 * Diseñado para usarse desde `NetworkManager` (hilo UDP) y `GameRenderer` (hilo GL)
 * sin asignaciones de memoria por frame ni fugas de sockets / `MulticastLock`.
 */
class UdpLanManager {

    private val lock: Any = Any()

    // Control atómico idempotente de ciclo de vida de sesión (evita cierres dobles)
    private val sessionClosed: AtomicBoolean = AtomicBoolean(true)
    private val announceEnabled: AtomicBoolean = AtomicBoolean(false)

    // Referencias de transporte adjuntas únicamente durante la sesión activa
    @Volatile
    private var attachedGameSocket: DatagramSocket? = null

    @Volatile
    private var attachedDiscoverySocket: DatagramSocket? = null

    @Volatile
    private var attachedMulticastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var attachedIsHost: Boolean = false

    @Volatile
    private var attachedIsClient: Boolean = false

    @Volatile
    private var attachedLocalPlayerId: Int = 0

    @Volatile
    private var attachedHostAddr: InetAddress? = null

    @Volatile
    private var attachedHostPort: Int = LanProtocol.HOST_PORT

    @Volatile
    private var onStopSessionAction: (() -> Unit)? = null

    @Volatile
    private var onBroadcastRoomClosedAction: ((DatagramSocket, Int, Int) -> Unit)? = null

    @Volatile
    private var onSendClientLeaveAction: ((ByteArray, Int, InetAddress, Int) -> Unit)? = null

    @Volatile
    private var onCloseTransportAction: (() -> Unit)? = null

    // Buffer dedicado para ráfaga de cierre (LEAVE_REQ / ROOM_CLOSED), cero allocs
    private val closeBytes: ByteArray = ByteArray(LanProtocol.SESSION_EVENT_BYTES)
    private val closeBuffer: ByteBuffer = ByteBuffer.wrap(closeBytes).order(ByteOrder.BIG_ENDIAN)
    private val closePacket: DatagramPacket = DatagramPacket(closeBytes, LanProtocol.SESSION_EVENT_BYTES)

    // Pool fijo de buffers de interpolación por jugador (0..MAX_PLAYERS-1)
    private val remoteBuffers: Array<RemotePlayerBuffer> =
        Array(PlayerState.MAX_PLAYERS) { RemotePlayerBuffer() }

    // Secuencia saliente y control de paquetes entrantes
    private var localSeq: Int = 0
    private var lastWorldSeq: Int = 0
    private var hasWorldSeq: Boolean = false
    private val lastClientSeqs: IntArray = IntArray(PlayerState.MAX_PLAYERS)
    private val hasClientSeq: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)

    // Estimación de desfase entre reloj local y reloj del host (en ms)
    private var hostClockOffsetMs: Long = 0L
    private var hasHostClockOffset: Boolean = false

    // Métricas ligeras de red para el overlay de depuración (solo primitivos)
    @Volatile
    var rttMs: Int = 0
        private set

    @Volatile
    var jitterMs: Float = 0f
        private set

    @Volatile
    var droppedPackets: Int = 0
        private set

    @Volatile
    var outOfOrderPackets: Int = 0
        private set

    @Volatile
    var interpDelayMs: Long = LanProtocol.DEFAULT_INTERP_DELAY_MS

    val isClosed: Boolean
        get() = sessionClosed.get()

    val isAnnounceEnabled: Boolean
        get() = announceEnabled.get()

    private var lastRttSampleMs: Float = 0f
    private var hasRttSample: Boolean = false

    // Corrección suave pendiente desde el host hacia el jugador local
    private var hasPendingCorrection: Boolean = false
    private var corrX: Float = 0f
    private var corrY: Float = 0f
    private var corrZ: Float = 0f

    fun beginSession(isHost: Boolean, isClient: Boolean) {
        reset()
        attachedIsHost = isHost
        attachedIsClient = isClient
        announceEnabled.set(isHost)
        sessionClosed.set(false)
    }

    fun attachTransport(
        gameSocket: DatagramSocket?,
        discoverySocket: DatagramSocket?,
        multicastLock: WifiManager.MulticastLock?,
        localPlayerId: Int,
        hostAddr: InetAddress?,
        hostPort: Int,
        onStopSession: (() -> Unit)?,
        onBroadcastRoomClosed: ((DatagramSocket, Int, Int) -> Unit)?,
        onSendClientLeave: ((ByteArray, Int, InetAddress, Int) -> Unit)? = null,
        onCloseTransport: (() -> Unit)? = null
    ) {
        attachedGameSocket = gameSocket
        attachedDiscoverySocket = discoverySocket
        attachedMulticastLock = multicastLock
        attachedLocalPlayerId = localPlayerId
        attachedHostAddr = hostAddr
        attachedHostPort = hostPort
        onStopSessionAction = onStopSession
        onBroadcastRoomClosedAction = onBroadcastRoomClosed
        onSendClientLeaveAction = onSendClientLeave
        onCloseTransportAction = onCloseTransport
    }

    fun updateActiveSockets(gameSocket: DatagramSocket?, discoverySocket: DatagramSocket?) {
        if (gameSocket != null) attachedGameSocket = gameSocket
        if (discoverySocket != null) attachedDiscoverySocket = discoverySocket
    }

    fun updateClientEndpoint(localPlayerId: Int, hostAddr: InetAddress?, hostPort: Int) {
        attachedLocalPlayerId = localPlayerId
        attachedHostAddr = hostAddr
        attachedHostPort = hostPort
    }

    fun stopAnnounce() {
        announceEnabled.set(false)
    }

    /**
     * Cierra la sesión LAN de forma idempotente mediante [AtomicBoolean].
     *
     * - Host: detiene `ANNOUNCE`, emite ráfaga corta de `ROOM_CLOSED`, cierra sockets y libera
     *   el `MulticastLock` en `finally`.
     * - Cliente: emite ráfaga corta de `LEAVE_REQ`, detiene hilos/timers, libera `MulticastLock`
     *   y cierra sockets en `finally`.
     */
    fun closeSession(reason: Int = LanProtocol.REASON_VOLUNTARY) {
        if (!sessionClosed.compareAndSet(false, true)) {
            return
        }

        announceEnabled.set(false)

        val wasHost = attachedIsHost
        val wasClient = attachedIsClient
        val myId = attachedLocalPlayerId
        val targetHost = attachedHostAddr
        val targetPort = attachedHostPort
        val gameSock = attachedGameSocket
        val discSock = attachedDiscoverySocket
        val mcLock = attachedMulticastLock
        val stopHook = onStopSessionAction
        val hostBroadcastHook = onBroadcastRoomClosedAction
        val clientLeaveHook = onSendClientLeaveAction
        val closeTransportHook = onCloseTransportAction

        // Limpiar referencias inmediatamente para evitar fugas o dobles accesos
        attachedIsHost = false
        attachedIsClient = false
        attachedGameSocket = null
        attachedDiscoverySocket = null
        attachedMulticastLock = null
        attachedHostAddr = null
        onStopSessionAction = null
        onBroadcastRoomClosedAction = null
        onSendClientLeaveAction = null
        onCloseTransportAction = null

        stopHook?.invoke()
        resetBuffersOnly()

        // Cerrar socket de descubrimiento inmediatamente para desbloquear su receive()
        closeQuietly(discSock)

        val needsBurst = (wasHost && hostBroadcastHook != null && gameSock != null && !gameSock.isClosed) ||
            (wasClient && reason == LanProtocol.REASON_VOLUNTARY &&
                myId in 1 until PlayerState.MAX_PLAYERS &&
                targetHost != null && gameSock != null && !gameSock.isClosed)

        val isMainThread = try {
            Looper.myLooper() == Looper.getMainLooper()
        } catch (_: Throwable) {
            false
        }

        val closeTask = Runnable {
            try {
                if (wasHost && hostBroadcastHook != null && gameSock != null && !gameSock.isClosed) {
                    val hostReason = if (reason == LanProtocol.REASON_VOLUNTARY) {
                        LanProtocol.REASON_HOST_LEFT
                    } else {
                        reason
                    }
                    val seq = nextOutgoingSeq()
                    for (attempt in 0 until ROOM_CLOSED_BURST_COUNT) {
                        hostBroadcastHook.invoke(gameSock, seq + attempt, hostReason)
                        if (attempt < ROOM_CLOSED_BURST_COUNT - 1) {
                            sleepQuietly(BURST_SPACING_MS)
                        }
                    }
                } else if (wasClient && reason == LanProtocol.REASON_VOLUNTARY &&
                    myId in 1 until PlayerState.MAX_PLAYERS &&
                    targetHost != null && gameSock != null && !gameSock.isClosed
                ) {
                    val seq = nextOutgoingSeq()
                    for (attempt in 0 until LEAVE_BURST_COUNT) {
                        try {
                            val len = LanProtocol.writeLeaveReq(closeBuffer, myId, seq + attempt, reason)
                            if (clientLeaveHook != null) {
                                clientLeaveHook.invoke(closeBytes, len, targetHost, targetPort)
                            } else {
                                closePacket.address = targetHost
                                closePacket.port = targetPort
                                closePacket.length = len
                                gameSock.send(closePacket)
                            }
                        } catch (_: IOException) {
                            break
                        }
                        if (attempt < LEAVE_BURST_COUNT - 1) {
                            sleepQuietly(BURST_SPACING_MS)
                        }
                    }
                }
            } finally {
                try {
                    closeTransportHook?.invoke()
                } catch (_: Exception) {
                }
                closeQuietly(gameSock)
                closeQuietly(discSock)
                releaseMulticastLockQuietly(mcLock)
            }
        }

        if (needsBurst && isMainThread) {
            Thread(closeTask, "FarArena-CloseSession").apply {
                isDaemon = true
                start()
            }
        } else {
            closeTask.run()
        }
    }

    private fun closeQuietly(socket: DatagramSocket?) {
        if (socket == null) return
        try {
            if (!socket.isClosed) {
                socket.close()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLockQuietly(lockRef: WifiManager.MulticastLock?) {
        if (lockRef == null) return
        try {
            if (lockRef.isHeld) {
                lockRef.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    private fun resetBuffersOnly() {
        synchronized(lock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                remoteBuffers[i].reset()
                lastClientSeqs[i] = 0
                hasClientSeq[i] = false
            }
            hasPendingCorrection = false
            corrX = 0f
            corrY = 0f
            corrZ = 0f
        }
    }

    fun reset() {
        synchronized(lock) {
            localSeq = 0
            lastWorldSeq = 0
            hasWorldSeq = false
            hasHostClockOffset = false
            hostClockOffsetMs = 0L
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                remoteBuffers[i].reset()
                lastClientSeqs[i] = 0
                hasClientSeq[i] = false
            }
            rttMs = 0
            jitterMs = 0f
            droppedPackets = 0
            outOfOrderPackets = 0
            lastRttSampleMs = 0f
            hasRttSample = false
            hasPendingCorrection = false
            corrX = 0f
            corrY = 0f
            corrZ = 0f
        }
    }

    fun nextOutgoingSeq(): Int {
        synchronized(lock) {
            localSeq++
            return localSeq
        }
    }

    /**
     * Valida la secuencia de un paquete `CLIENT_STATE` recibido por el host.
     * Descarta duplicados o fuera de orden (`seq <= lastSeq`).
     */
    fun acceptClientSeq(playerId: Int, seq: Int): Boolean {
        if (playerId !in 0 until PlayerState.MAX_PLAYERS) return false
        synchronized(lock) {
            if (hasClientSeq[playerId]) {
                val prev = lastClientSeqs[playerId]
                if (!RemotePlayerBuffer.isNewerSeq(seq, prev)) {
                    outOfOrderPackets++
                    return false
                }
                val gap = seq - prev - 1
                if (gap > 0 && gap < 200) {
                    droppedPackets += gap
                }
            }
            hasClientSeq[playerId] = true
            lastClientSeqs[playerId] = seq
            return true
        }
    }

    /**
     * Expulsa un jugador remoto limpiando su secuencia y su [RemotePlayerBuffer].
     */
    fun evictRemotePlayer(playerId: Int) {
        if (playerId !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            hasClientSeq[playerId] = false
            lastClientSeqs[playerId] = 0
            remoteBuffers[playerId].reset()
        }
    }

    fun clearClientSeq(playerId: Int) {
        evictRemotePlayer(playerId)
    }

    /**
     * Valida la secuencia de un paquete `WORLD_STATE` recibido por el cliente.
     */
    fun acceptWorldSeq(seq: Int, hostTimestampMs: Long, localNowMs: Long): Boolean {
        synchronized(lock) {
            if (hasWorldSeq) {
                if (!RemotePlayerBuffer.isNewerSeq(seq, lastWorldSeq)) {
                    outOfOrderPackets++
                    return false
                }
                val gap = seq - lastWorldSeq - 1
                if (gap > 0 && gap < 200) {
                    droppedPackets += gap
                }
            }
            hasWorldSeq = true
            lastWorldSeq = seq

            // Alinear reloj del host usando filtro exponencial para minimizar saltos por RTT
            val rawOffset = localNowMs - hostTimestampMs
            if (!hasHostClockOffset) {
                hostClockOffsetMs = rawOffset
                hasHostClockOffset = true
            } else {
                hostClockOffsetMs += ((rawOffset - hostClockOffsetMs) * 0.10f).toLong()
            }
            return true
        }
    }

    /**
     * Registra una muestra de RTT cuando llega `PKT_NET_PONG` del host.
     */
    fun recordPong(echoTimestampMs: Long, nowMs: Long) {
        val sample = (nowMs - echoTimestampMs).coerceIn(0L, 2000L).toFloat()
        synchronized(lock) {
            if (!hasRttSample) {
                hasRttSample = true
                lastRttSampleMs = sample
                rttMs = sample.toInt()
                jitterMs = 0f
            } else {
                val delta = abs(sample - lastRttSampleMs)
                // Filtro RFC 3550 para jitter y EMA para RTT
                jitterMs += (delta - jitterMs) * 0.125f
                lastRttSampleMs = lastRttSampleMs * 0.8f + sample * 0.2f
                rttMs = lastRttSampleMs.toInt()
            }
        }
    }

    fun pushRemoteSnapshot(
        id: Int,
        seq: Int,
        timestampMs: Long,
        x: Float,
        y: Float,
        z: Float,
        yaw: Float,
        pitch: Float,
        hp: Int,
        fired: Boolean,
        skinId: Int,
        armModel: Int,
        posture: Int = PlayerState.POSTURE_STAND,
        shieldActive: Boolean = false,
        lifeState: Int = 0,
        bleedPct: Int = 0,
        revivePct: Int = 0,
        armor: Int = 0,
        isPlating: Boolean = false,
        isAiming: Boolean = false,
        adsFactor: Float = 0f,
        slideProgress: Float = 0f,
        isReloading: Boolean = false,
        reloadProgress: Float = 0f,
        burnTimeLeft: Float = 0f,
        isReviving: Boolean = false,
        isBeingRevived: Boolean = false
    ) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            val alignedTs = if (hasHostClockOffset && id != -1) {
                timestampMs + hostClockOffsetMs
            } else {
                timestampMs
            }
            remoteBuffers[id].push(
                id = id,
                seq = seq,
                timestampMs = alignedTs,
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
                shieldActive = shieldActive,
                lifeState = lifeState,
                bleedPct = bleedPct,
                revivePct = revivePct,
                armor = armor,
                isPlating = isPlating,
                isAiming = isAiming,
                adsFactor = adsFactor,
                slideProgress = slideProgress,
                isReloading = isReloading,
                reloadProgress = reloadProgress,
                burnTimeLeft = burnTimeLeft,
                isReviving = isReviving,
                isBeingRevived = isBeingRevived
            )
        }
    }

    fun updateRemoteShield(id: Int, shieldActive: Boolean) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestShield(shieldActive)
        }
    }

    fun updateRemoteVitalState(id: Int, lifeState: Int, bleedPct: Int, revivePct: Int) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestVitalState(lifeState, bleedPct, revivePct)
        }
    }

    fun updateRemoteReviveAnimState(id: Int, isReviving: Boolean, isBeingRevived: Boolean, revivePct: Int) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestReviveAnimState(isReviving, isBeingRevived, revivePct)
        }
    }

    fun updateRemoteArmorState(id: Int, armor: Int, isPlating: Boolean) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestArmorState(armor, isPlating)
        }
    }

    fun updateRemoteAimState(id: Int, isAiming: Boolean, adsFactor: Float) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestAimState(isAiming, adsFactor)
        }
    }

    fun updateRemoteSlideState(id: Int, isSliding: Boolean, slideProgress: Float) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestSlideState(isSliding, slideProgress)
        }
    }

    fun updateRemoteBurnState(id: Int, burnTimeLeftSec: Float) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestBurnState(burnTimeLeftSec)
        }
    }

    fun updateRemoteReloadState(id: Int, isReloading: Boolean, reloadProgress: Float) {
        if (sessionClosed.get() || id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            remoteBuffers[id].setLatestReloadState(isReloading, reloadProgress)
        }
    }

    fun markAllInactiveExceptSeen(activeMask: Int) {
        synchronized(lock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                if ((activeMask and (1 shl i)) == 0) {
                    remoteBuffers[i].markInactive()
                }
            }
        }
    }

    /**
     * Llena `dst` con los estados interpolados en `renderTime = nowMs - interpDelayMs`.
     * No bloquea ni asigna memoria si la sesión ya fue cerrada.
     */
    fun sampleAll(dst: Array<PlayerState>, localPlayerId: Int, nowMs: Long): Int {
        if (sessionClosed.get()) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                dst[i].active = false
            }
            return 0
        }
        val renderTime = nowMs - interpDelayMs
        var count = 0
        synchronized(lock) {
            for (i in 0 until PlayerState.MAX_PLAYERS) {
                if (i == localPlayerId) {
                    dst[i].active = false
                    continue
                }
                if (remoteBuffers[i].sample(renderTime, dst[i])) {
                    count++
                }
            }
        }
        return count
    }

    /**
     * Programa una corrección suave cuando el host reporta una posición distinta a la local.
     */
    fun submitLocalCorrection(dx: Float, dy: Float, dz: Float) {
        if (sessionClosed.get()) return
        synchronized(lock) {
            corrX = dx
            corrY = dy
            corrZ = dz
            hasPendingCorrection = true
        }
    }

    /**
     * Consume el error de posición pendiente para suavizarlo gradualmente en el hilo GL.
     */
    fun consumeLocalCorrection(outDelta: FloatArray): Boolean {
        if (sessionClosed.get()) return false
        synchronized(lock) {
            if (!hasPendingCorrection) return false
            outDelta[0] = corrX
            outDelta[1] = corrY
            outDelta[2] = corrZ
            hasPendingCorrection = false
            corrX = 0f
            corrY = 0f
            corrZ = 0f
            return true
        }
    }

    private companion object {
        const val LEAVE_BURST_COUNT: Int = 3
        const val ROOM_CLOSED_BURST_COUNT: Int = 3
        const val BURST_SPACING_MS: Long = 18L
    }
}
