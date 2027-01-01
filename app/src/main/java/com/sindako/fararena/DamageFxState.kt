package com.sindako.fararena

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Motor central cero-alloc para efectos visuales de daño en 1P y 3P.
 *
 * - Usa exclusivamente arreglos primitivos preasignados y un buffer circular
 *   para eventos entrantes de red/offline (`NetworkManager` -> `GameRenderer`).
 * - Calcula arcos direccionales respecto a la posición en red del atacante en vivo.
 * - Maneja sacudida exponencial (`EXPLOSIVE`), roll lateral, dip de caída (`FALL`)
 *   y pulso continuo de quemadura (`BURN`).
 */
class DamageFxState {

    // Cola circular de eventos de daño (hilo Red -> hilo GL)
    private val queueLock: Any = Any()
    private val qVictimId: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qAttackerId: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qDamageType: IntArray = IntArray(EVENT_QUEUE_CAP)
    private val qIntensity: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qRelX: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qRelY: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private val qRelZ: FloatArray = FloatArray(EVENT_QUEUE_CAP)
    private var qHead: Int = 0
    private var qTail: Int = 0
    private var qCount: Int = 0

    // Estado visual 3P por jugador (0..MAX_ROSTER_SLOTS-1)
    private val tpFlashTimer: FloatArray = FloatArray(PlayerState.MAX_ROSTER_SLOTS)
    private val tpFlashDuration: FloatArray = FloatArray(PlayerState.MAX_ROSTER_SLOTS)
    private val tpFlashType: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    private val tpBurnEmberAccum: FloatArray = FloatArray(PlayerState.MAX_ROSTER_SLOTS)

    // Estado visual 1P (víctima local)
    var bulletVignette: Float = 0f
        private set
    var meleeVignette: Float = 0f
        private set
    var burnVignette: Float = 0f
        private set
    var explosiveVignette: Float = 0f
        private set
    var fallVignette: Float = 0f
        private set
    private var burnTickBoost: Float = 0f
    private var burnPulsePhase: Float = 0f

    // Arcos direccionales activos (máx 4 simultáneos, buffer circular)
    private val arcTimer: FloatArray = FloatArray(MAX_DIR_ARCS)
    private val arcDuration: FloatArray = FloatArray(MAX_DIR_ARCS)
    private val arcIntensity: FloatArray = FloatArray(MAX_DIR_ARCS)
    private val arcTypeCode: IntArray = IntArray(MAX_DIR_ARCS)
    private val arcAttackerId: IntArray = IntArray(MAX_DIR_ARCS)
    private val arcFallbackDirX: FloatArray = FloatArray(MAX_DIR_ARCS)
    private val arcFallbackDirZ: FloatArray = FloatArray(MAX_DIR_ARCS)
    private var arcCursor: Int = 0

    // Sacudida de cámara, roll lateral y dip de caída
    private var shakeTimer: Float = 0f
    private var shakeDuration: Float = 0.01f
    private var shakeAmp: Float = 0f
    private var shakeFreq: Float = 38f
    private var shakePhase: Float = 0f
    private var shakeExponential: Boolean = false
    private var rollKickDeg: Float = 0f
    private var fallDipY: Float = 0f
    private var fallDipVelY: Float = 0f
    private var prng: Int = 0x4F2A91B3

    var camShakeX: Float = 0f
        private set
    var camShakeY: Float = 0f
        private set
    var camShakeRollDeg: Float = 0f
        private set
    var camFallDipY: Float = 0f
        private set

    fun reset() {
        synchronized(queueLock) {
            qHead = 0
            qTail = 0
            qCount = 0
        }
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            tpFlashTimer[i] = 0f
            tpFlashDuration[i] = 0.01f
            tpFlashType[i] = DamageType.BULLET.code
            tpBurnEmberAccum[i] = 0f
        }
        resetLocalEffects()
    }

    fun clearThirdPersonPlayer(playerId: Int) {
        if (playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        tpFlashTimer[playerId] = 0f
        tpFlashDuration[playerId] = 0.01f
        tpFlashType[playerId] = DamageType.BULLET.code
        tpBurnEmberAccum[playerId] = 0f
    }

    fun resetLocalEffects() {
        bulletVignette = 0f
        meleeVignette = 0f
        burnVignette = 0f
        explosiveVignette = 0f
        fallVignette = 0f
        burnTickBoost = 0f
        burnPulsePhase = 0f
        for (i in 0 until MAX_DIR_ARCS) {
            arcTimer[i] = 0f
            arcDuration[i] = 0.01f
            arcIntensity[i] = 0f
            arcTypeCode[i] = DamageType.BULLET.code
            arcAttackerId[i] = -1
            arcFallbackDirX[i] = 0f
            arcFallbackDirZ[i] = -1f
        }
        arcCursor = 0
        shakeTimer = 0f
        shakeDuration = 0.01f
        shakeAmp = 0f
        shakePhase = 0f
        shakeExponential = false
        rollKickDeg = 0f
        fallDipY = 0f
        fallDipVelY = 0f
        camShakeX = 0f
        camShakeY = 0f
        camShakeRollDeg = 0f
        camFallDipY = 0f
    }

    fun enqueueEvent(
        victimId: Int,
        attackerId: Int,
        damageTypeCode: Int,
        intensity: Float,
        relX: Float,
        relY: Float,
        relZ: Float
    ) {
        if (victimId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        if (DamageType.fromCode(damageTypeCode) == null) return
        val safeInt = if (intensity.isNaN() || intensity.isInfinite()) 0.5f else intensity.coerceIn(0.05f, 1.0f)
        val sx = if (relX.isNaN() || relX.isInfinite()) 0f else relX.coerceIn(-320f, 320f)
        val sy = if (relY.isNaN() || relY.isInfinite()) 1.1f else relY.coerceIn(-320f, 320f)
        val sz = if (relZ.isNaN() || relZ.isInfinite()) 0f else relZ.coerceIn(-320f, 320f)

        synchronized(queueLock) {
            val slot: Int
            if (qCount >= EVENT_QUEUE_CAP) {
                slot = qHead
                qHead = (qHead + 1) and EVENT_QUEUE_MASK
                qTail = (qTail + 1) and EVENT_QUEUE_MASK
            } else {
                slot = qTail
                qTail = (qTail + 1) and EVENT_QUEUE_MASK
                qCount++
            }
            qVictimId[slot] = victimId
            qAttackerId[slot] = if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) attackerId else -1
            qDamageType[slot] = damageTypeCode
            qIntensity[slot] = safeInt
            qRelX[slot] = sx
            qRelY[slot] = sy
            qRelZ[slot] = sz
        }
    }

    fun pollEvent(outInts: IntArray, outFloats: FloatArray): Boolean {
        synchronized(queueLock) {
            if (qCount <= 0) return false
            val slot = qHead
            qHead = (qHead + 1) and EVENT_QUEUE_MASK
            qCount--
            outInts[0] = qVictimId[slot]
            outInts[1] = qAttackerId[slot]
            outInts[2] = qDamageType[slot]
            outFloats[0] = qIntensity[slot]
            outFloats[1] = qRelX[slot]
            outFloats[2] = qRelY[slot]
            outFloats[3] = qRelZ[slot]
            return true
        }
    }

    fun triggerThirdPersonFlash(playerId: Int, damageTypeCode: Int, intensity: Float) {
        if (playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        val dur = when (damageTypeCode) {
            DamageType.MELEE.code -> 0.19f
            DamageType.EXPLOSIVE.code -> 0.24f
            DamageType.BURN.code -> 0.16f
            DamageType.FALL.code, DamageType.GENERIC.code -> 0.14f
            else -> 0.13f
        }
        tpFlashType[playerId] = damageTypeCode
        tpFlashDuration[playerId] = dur
        tpFlashTimer[playerId] = dur * (0.75f + 0.25f * intensity.coerceIn(0f, 1f))
    }

    fun stepThirdPerson(dt: Float) {
        if (dt <= 0f) return
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            val t = tpFlashTimer[i]
            if (t > 0f) {
                val next = t - dt
                tpFlashTimer[i] = if (next > 0f) next else 0f
            }
        }
    }

    /**
     * Evalúa si toca emitir un paso de partículas de brasa/humo en 3P (sin allocs).
     */
    fun shouldEmitBurnStep(playerId: Int, dt: Float, isBurning: Boolean, reducedMode: Boolean): Boolean {
        if (playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return false
        if (!isBurning || dt <= 0f) {
            tpBurnEmberAccum[playerId] = 0f
            return false
        }
        val interval = if (reducedMode) 0.125f else 0.060f
        tpBurnEmberAccum[playerId] += dt
        if (tpBurnEmberAccum[playerId] >= interval) {
            tpBurnEmberAccum[playerId] -= interval
            if (tpBurnEmberAccum[playerId] > interval) {
                tpBurnEmberAccum[playerId] = 0f
            }
            return true
        }
        return false
    }

    fun writePlayerTint(
        playerId: Int,
        baseR: Float,
        baseG: Float,
        baseB: Float,
        burnTimeLeft: Float,
        timeSec: Float,
        outRgb: FloatArray
    ) {
        var r = baseR
        var g = baseG
        var b = baseB

        if (burnTimeLeft > 0f) {
            val pulse = 0.5f + 0.5f * sin((timeSec * 14.0f + playerId * 1.3f).toDouble()).toFloat()
            val w = (0.32f + 0.34f * pulse) * (burnTimeLeft / 0.45f).coerceIn(0.35f, 1f)
            r = r + (1.58f - r) * w
            g = g + (0.86f - g) * w
            b = b + (0.34f - b) * w
        }

        if (playerId in 0 until PlayerState.MAX_ROSTER_SLOTS && tpFlashTimer[playerId] > 0f) {
            val norm = (tpFlashTimer[playerId] / tpFlashDuration[playerId].coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val flashW = norm * norm
            when (tpFlashType[playerId]) {
                DamageType.MELEE.code -> {
                    r = r + (1.85f - r) * flashW
                    g = g + (0.58f - g) * flashW
                    b = b + (0.48f - b) * flashW
                }
                DamageType.EXPLOSIVE.code -> {
                    r = r + (2.05f - r) * flashW
                    g = g + (1.42f - g) * flashW
                    b = b + (0.65f - b) * flashW
                }
                DamageType.BURN.code -> {
                    r = r + (1.80f - r) * flashW
                    g = g + (0.98f - g) * flashW
                    b = b + (0.32f - b) * flashW
                }
                DamageType.FALL.code, DamageType.GENERIC.code -> {
                    r = r + (1.48f - r) * flashW
                    g = g + (0.92f - g) * flashW
                    b = b + (0.72f - b) * flashW
                }
                else -> {
                    // BULLET: flash rojo-cálido nítido en impacto
                    r = r + (1.82f - r) * flashW
                    g = g + (0.66f - g) * flashW
                    b = b + (0.58f - b) * flashW
                }
            }
        }

        outRgb[0] = r
        outRgb[1] = g
        outRgb[2] = b
    }

    fun triggerLocalHit(
        damageTypeCode: Int,
        intensity: Float,
        attackerId: Int,
        fallbackDirX: Float,
        fallbackDirZ: Float,
        victimSinYaw: Float,
        victimCosYaw: Float
    ) {
        val power = intensity.coerceIn(0.12f, 1.0f)
        val rollDirSign = computeSideSign(fallbackDirX, fallbackDirZ, victimSinYaw, victimCosYaw)
        when (damageTypeCode) {
            DamageType.BULLET.code -> {
                val boost = (0.42f + 0.56f * power).coerceIn(0f, 1f)
                if (boost > bulletVignette) bulletVignette = boost
                triggerShake(amp = 0.018f + 0.024f * power, dur = 0.14f, freq = 46f, exponential = false)
                rollKickDeg = (rollKickDeg + rollDirSign * (1.4f + 2.1f * power)).coerceIn(-5.5f, 5.5f)
                pushDirectionalArc(damageTypeCode, power, attackerId, fallbackDirX, fallbackDirZ, 0.95f)
            }
            DamageType.MELEE.code -> {
                val boost = (0.58f + 0.42f * power).coerceIn(0f, 1f)
                if (boost > meleeVignette) meleeVignette = boost
                triggerShake(amp = 0.032f + 0.036f * power, dur = 0.22f, freq = 34f, exponential = false)
                rollKickDeg = (rollKickDeg + rollDirSign * (3.2f + 3.8f * power)).coerceIn(-8.5f, 8.5f)
                pushDirectionalArc(damageTypeCode, power, attackerId, fallbackDirX, fallbackDirZ, 1.15f)
            }
            DamageType.BURN.code -> {
                burnTickBoost = (0.48f + 0.42f * power).coerceIn(0f, 1f)
                triggerShake(amp = 0.008f + 0.010f * power, dur = 0.16f, freq = 26f, exponential = false)
                if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                    pushDirectionalArc(damageTypeCode, power * 0.72f, attackerId, fallbackDirX, fallbackDirZ, 0.85f)
                }
            }
            DamageType.EXPLOSIVE.code -> {
                val boost = (0.72f + 0.28f * power).coerceIn(0f, 1f)
                if (boost > explosiveVignette) explosiveVignette = boost
                triggerShake(amp = 0.055f + 0.065f * power, dur = 0.48f, freq = 44f, exponential = true)
                rollKickDeg = (rollKickDeg + rollDirSign * (4.0f + 4.5f * power)).coerceIn(-9.5f, 9.5f)
                fallDipVelY = (fallDipVelY - (0.65f + 0.85f * power)).coerceIn(-2.2f, 2.2f)
                pushDirectionalArc(damageTypeCode, power, attackerId, fallbackDirX, fallbackDirZ, 1.35f)
            }
            DamageType.FALL.code, DamageType.GENERIC.code -> {
                val boost = (0.42f + 0.52f * power).coerceIn(0f, 1f)
                if (boost > fallVignette) fallVignette = boost
                triggerShake(amp = 0.022f + 0.026f * power, dur = 0.26f, freq = 30f, exponential = true)
                rollKickDeg = (rollKickDeg + nextSigned() * (1.8f + 2.4f * power)).coerceIn(-6.5f, 6.5f)
                fallDipVelY = (fallDipVelY - (1.45f + 1.80f * power)).coerceIn(-3.6f, 3.6f)
            }
        }
    }

    /**
     * Aplica un dip vertical sutil de aterrizaje (sin daño) para dar peso físico a los saltos.
     */
    fun triggerSoftLandingDip(impactSpeedMps: Float) {
        if (impactSpeedMps <= 4.2f) return
        val strength = ((impactSpeedMps - 4.2f) / 7.5f).coerceIn(0.08f, 0.72f)
        fallDipVelY = (fallDipVelY - 1.15f * strength).coerceIn(-2.8f, 2.8f)
        rollKickDeg = (rollKickDeg + nextSigned() * 0.65f * strength).coerceIn(-6.5f, 6.5f)
    }

    fun stepLocal(dt: Float, localBurnTimeLeft: Float) {
        if (dt <= 0f) return

        bulletVignette = (bulletVignette - dt * 3.1f).coerceAtLeast(0f)
        meleeVignette = (meleeVignette - dt * 2.5f).coerceAtLeast(0f)
        explosiveVignette = (explosiveVignette - dt * 1.85f).coerceAtLeast(0f)
        fallVignette = (fallVignette - dt * 2.2f).coerceAtLeast(0f)
        burnTickBoost = (burnTickBoost - dt * 2.4f).coerceAtLeast(0f)

        if (localBurnTimeLeft > 0f) {
            burnPulsePhase = (burnPulsePhase + dt * 9.5f) % 6.2831855f
            val baseBurn = 0.28f + 0.24f * (0.5f + 0.5f * sin(burnPulsePhase.toDouble()).toFloat())
            val fadeEnd = (localBurnTimeLeft / 0.35f).coerceIn(0.30f, 1f)
            val targetBurn = (baseBurn * fadeEnd + burnTickBoost * 0.45f).coerceIn(0f, 1f)
            val blend = (dt * 14f).coerceIn(0f, 1f)
            burnVignette += (targetBurn - burnVignette) * blend
        } else {
            burnVignette = (burnVignette - dt * 3.0f).coerceAtLeast(0f)
        }

        for (i in 0 until MAX_DIR_ARCS) {
            if (arcTimer[i] > 0f) {
                val next = arcTimer[i] - dt
                arcTimer[i] = if (next > 0f) next else 0f
            }
        }

        if (shakeTimer > 0f) {
            shakeTimer = (shakeTimer - dt).coerceAtLeast(0f)
            shakePhase += dt * shakeFreq
            val ratio = (shakeTimer / shakeDuration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val env = if (shakeExponential) exp((-4.8f * (1f - ratio)).toDouble()).toFloat() * ratio else ratio * ratio
            val curAmp = shakeAmp * env
            camShakeX = sin((shakePhase * 1.13f).toDouble()).toFloat() * curAmp * 0.72f
            camShakeY = cos((shakePhase * 1.47f).toDouble()).toFloat() * curAmp
            val shakeRoll = sin((shakePhase * 0.89f).toDouble()).toFloat() * (curAmp * 46f)
            camShakeRollDeg = rollKickDeg + shakeRoll
        } else {
            camShakeX = 0f
            camShakeY = 0f
            camShakeRollDeg = rollKickDeg
        }

        rollKickDeg *= exp((-8.5f * dt).toDouble()).toFloat()
        if (rollKickDeg > -0.01f && rollKickDeg < 0.01f) rollKickDeg = 0f

        // Resorte amortiguado para dip de caída en Y
        val springForce = -115.0f * fallDipY - 17.5f * fallDipVelY
        fallDipVelY += springForce * dt
        fallDipY = (fallDipY + fallDipVelY * dt).coerceIn(-0.28f, 0.06f)
        if (fallDipY > -0.001f && fallDipY < 0.001f && fallDipVelY > -0.01f && fallDipVelY < 0.01f) {
            fallDipY = 0f
            fallDipVelY = 0f
        }
        camFallDipY = fallDipY
    }

    /**
     * Escribe los arcos direccionales activos (ángulo 0 = frente, +PI/2 = derecha, PI = atrás)
     * calculados en vivo desde la posición en red del atacante. Cero asignaciones.
     */
    fun writeDirectionalArcs(
        localX: Float,
        localZ: Float,
        cameraYawRad: Float,
        playersSource: Array<PlayerState>,
        offlineTargets: Array<PlayerState>?,
        offlineBotCount: Int,
        isOffline: Boolean,
        outAnglesRad: FloatArray,
        outAlphas: FloatArray,
        outTypes: IntArray
    ): Int {
        var count = 0
        val fwdX = sin(cameraYawRad.toDouble()).toFloat()
        val fwdZ = -cos(cameraYawRad.toDouble()).toFloat()
        val rightX = cos(cameraYawRad.toDouble()).toFloat()
        val rightZ = sin(cameraYawRad.toDouble()).toFloat()

        for (i in 0 until MAX_DIR_ARCS) {
            val t = arcTimer[i]
            if (t <= 0f) continue
            val norm = (t / arcDuration[i].coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val alpha = (norm * 1.15f).coerceIn(0f, 1f) * arcIntensity[i]
            if (alpha <= 0.01f) continue

            var dx = arcFallbackDirX[i]
            var dz = arcFallbackDirZ[i]
            val aid = arcAttackerId[i]
            if (isOffline && offlineTargets != null) {
                val safeCount = offlineBotCount.coerceIn(0, offlineTargets.size)
                for (b in 0 until safeCount) {
                    val bt = offlineTargets[b]
                    if (bt.id == aid && bt.active) {
                        dx = bt.x - localX
                        dz = bt.z - localZ
                        break
                    }
                }
            } else if (!isOffline && aid in 0 until playersSource.size) {
                val atk = playersSource[aid]
                if (atk.active) {
                    dx = atk.x - localX
                    dz = atk.z - localZ
                }
            }
            val lenSq = dx * dx + dz * dz
            val angleRad = if (lenSq > 0.0004f) {
                val inv = 1f / sqrt(lenSq)
                val nx = dx * inv
                val nz = dz * inv
                val dotFwd = nx * fwdX + nz * fwdZ
                val dotRight = nx * rightX + nz * rightZ
                atan2(dotRight.toDouble(), dotFwd.toDouble()).toFloat()
            } else {
                0f
            }

            outAnglesRad[count] = angleRad
            outAlphas[count] = alpha.coerceIn(0f, 1f)
            outTypes[count] = arcTypeCode[i]
            count++
            if (count >= outAnglesRad.size) break
        }
        return count
    }

    private fun triggerShake(amp: Float, dur: Float, freq: Float, exponential: Boolean) {
        if (amp >= shakeAmp * (shakeTimer / shakeDuration.coerceAtLeast(0.01f)) || shakeTimer <= 0.01f) {
            shakeAmp = amp.coerceAtMost(0.14f)
            shakeDuration = dur.coerceAtLeast(0.05f)
            shakeTimer = shakeDuration
            shakeFreq = freq
            shakeExponential = exponential
        }
    }

    private fun pushDirectionalArc(
        damageTypeCode: Int,
        intensity: Float,
        attackerId: Int,
        fallbackDirX: Float,
        fallbackDirZ: Float,
        durationSec: Float
    ) {
        // Reutiliza ranura del mismo atacante si ya existe para evitar apilar duplicados
        var slot = -1
        if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            for (i in 0 until MAX_DIR_ARCS) {
                if (arcTimer[i] > 0f && arcAttackerId[i] == attackerId) {
                    slot = i
                    break
                }
            }
        }
        if (slot < 0) {
            for (i in 0 until MAX_DIR_ARCS) {
                if (arcTimer[i] <= 0f) {
                    slot = i
                    break
                }
            }
        }
        if (slot < 0) {
            slot = arcCursor
            arcCursor = (arcCursor + 1) % MAX_DIR_ARCS
        }
        arcDuration[slot] = durationSec
        arcTimer[slot] = durationSec
        arcIntensity[slot] = intensity.coerceIn(0.25f, 1f)
        arcTypeCode[slot] = damageTypeCode
        arcAttackerId[slot] = if (attackerId in 0 until PlayerState.MAX_ROSTER_SLOTS) attackerId else -1
        val lenSq = fallbackDirX * fallbackDirX + fallbackDirZ * fallbackDirZ
        if (lenSq > 0.0004f) {
            val inv = 1f / sqrt(lenSq)
            arcFallbackDirX[slot] = fallbackDirX * inv
            arcFallbackDirZ[slot] = fallbackDirZ * inv
        } else {
            arcFallbackDirX[slot] = 0f
            arcFallbackDirZ[slot] = 1f
        }
    }

    private fun computeSideSign(dirX: Float, dirZ: Float, sinYaw: Float, cosYaw: Float): Float {
        val lenSq = dirX * dirX + dirZ * dirZ
        if (lenSq <= 0.0004f) return nextSigned()
        val rightX = cosYaw
        val rightZ = sinYaw
        val dot = dirX * rightX + dirZ * rightZ
        return if (dot >= 0f) 1f else -1f
    }

    private fun nextSigned(): Float {
        prng = prng * 1664525 + 1013904223
        return if ((prng and 1) == 0) 1f else -1f
    }

    companion object {
        const val MAX_DIR_ARCS: Int = 4
        private const val EVENT_QUEUE_CAP: Int = 16
        private const val EVENT_QUEUE_MASK: Int = EVENT_QUEUE_CAP - 1
    }
}
