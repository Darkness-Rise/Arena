package com.sindako.fararena.network

import com.sindako.fararena.PlayerState
import kotlin.math.abs

/**
 * Gestor de métricas UDP, secuenciación, buffers de interpolación y reconciliación suave.
 *
 * Diseñado para usarse desde `NetworkManager` (hilo UDP) y `GameRenderer` (hilo GL)
 * sin asignaciones de memoria por frame ni por paquete.
 */
class UdpLanManager {

    private val lock: Any = Any()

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

    private var lastRttSampleMs: Float = 0f
    private var hasRttSample: Boolean = false

    // Corrección suave pendiente desde el host hacia el jugador local
    private var hasPendingCorrection: Boolean = false
    private var corrX: Float = 0f
    private var corrY: Float = 0f
    private var corrZ: Float = 0f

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

    fun clearClientSeq(playerId: Int) {
        if (playerId !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            hasClientSeq[playerId] = false
            lastClientSeqs[playerId] = 0
            remoteBuffers[playerId].reset()
        }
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
        posture: Int = PlayerState.POSTURE_STAND
    ) {
        if (id !in 0 until PlayerState.MAX_PLAYERS) return
        synchronized(lock) {
            // Normalizar timestamp al reloj local cuando proviene del host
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
                posture = posture
            )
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
     * Cero asignaciones de memoria.
     */
    fun sampleAll(dst: Array<PlayerState>, localPlayerId: Int, nowMs: Long): Int {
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
}
