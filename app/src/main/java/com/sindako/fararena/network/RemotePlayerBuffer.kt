package com.sindako.fararena.network

import com.sindako.fararena.PlayerState

/**
 * Buffer circular preasignado para interpolación de jugadores remotos.
 *
 * - Mantiene [CAPACITY] snapshots por jugador usando arrays primitivos paralelos
 *   (cero asignaciones de objetos en el hilo UDP ni en `onDrawFrame`).
 * - Descarta paquetes duplicados o fuera de orden (`seq <= lastSeq`).
 * - Interpola posición, rotación (ángulo más corto para `yaw`) y estado en
 *   `renderTime = nowMs - interpDelayMs`, haciendo *clamp* si hay pérdida temporal.
 */
class RemotePlayerBuffer {

    private val seqs: IntArray = IntArray(CAPACITY)
    private val timestampsMs: LongArray = LongArray(CAPACITY)
    private val xs: FloatArray = FloatArray(CAPACITY)
    private val ys: FloatArray = FloatArray(CAPACITY)
    private val zs: FloatArray = FloatArray(CAPACITY)
    private val yaws: FloatArray = FloatArray(CAPACITY)
    private val pitches: FloatArray = FloatArray(CAPACITY)
    private val hps: IntArray = IntArray(CAPACITY)
    private val skinIds: IntArray = IntArray(CAPACITY)
    private val armModels: IntArray = IntArray(CAPACITY)
    private val postures: IntArray = IntArray(CAPACITY)
    private val firedFlags: BooleanArray = BooleanArray(CAPACITY)
    private val shieldFlags: BooleanArray = BooleanArray(CAPACITY)
    private val lifeStates: IntArray = IntArray(CAPACITY)
    private val bleedPcts: IntArray = IntArray(CAPACITY)
    private val revivePcts: IntArray = IntArray(CAPACITY)
    private val armors: IntArray = IntArray(CAPACITY)
    private val platingFlags: BooleanArray = BooleanArray(CAPACITY)
    private val aimingFlags: BooleanArray = BooleanArray(CAPACITY)
    private val adsFactors: FloatArray = FloatArray(CAPACITY)
    private val slideProgresses: FloatArray = FloatArray(CAPACITY)
    private val reloadingFlags: BooleanArray = BooleanArray(CAPACITY)
    private val reloadProgresses: FloatArray = FloatArray(CAPACITY)
    private val burnTimesSec: FloatArray = FloatArray(CAPACITY)
    private val revivingFlags: BooleanArray = BooleanArray(CAPACITY)
    private val beingRevivedFlags: BooleanArray = BooleanArray(CAPACITY)

    private var head: Int = 0
    private var count: Int = 0
    private var hasLastSeq: Boolean = false
    var lastSeq: Int = 0
        private set
    var droppedCount: Int = 0
        private set
    var active: Boolean = false
        private set
    var playerId: Int = -1
        private set

    fun reset() {
        head = 0
        count = 0
        hasLastSeq = false
        lastSeq = 0
        droppedCount = 0
        active = false
        playerId = -1
    }

    /**
     * Inserta un snapshot remoto si `seq > lastSeq`.
     * Devuelve `false` si se descartó por duplicado o fuera de orden.
     */
    fun push(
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
    ): Boolean {
        if (hasLastSeq && !isNewerSeq(seq, lastSeq)) {
            droppedCount++
            return false
        }

        hasLastSeq = true
        lastSeq = seq
        active = true
        playerId = id

        val slot = head
        seqs[slot] = seq
        timestampsMs[slot] = timestampMs
        xs[slot] = x
        ys[slot] = y
        zs[slot] = z
        yaws[slot] = yaw
        pitches[slot] = pitch
        hps[slot] = hp
        firedFlags[slot] = fired
        skinIds[slot] = skinId
        armModels[slot] = armModel
        val cleanPosture = if (lifeState == 1) PlayerState.POSTURE_KNOCKED else posture
        postures[slot] = cleanPosture
        shieldFlags[slot] = shieldActive
        lifeStates[slot] = lifeState
        bleedPcts[slot] = bleedPct
        revivePcts[slot] = revivePct
        armors[slot] = armor.coerceIn(0, PlayerState.MAX_ARMOR)
        platingFlags[slot] = isPlating
        aimingFlags[slot] = isAiming
        adsFactors[slot] = if (isAiming) adsFactor.coerceIn(0f, 1f) else 0f
        slideProgresses[slot] = if (cleanPosture == PlayerState.POSTURE_SLIDE) slideProgress.coerceIn(0f, 1f) else 0f
        val canReload = cleanPosture != PlayerState.POSTURE_KNOCKED && lifeState == 0 && hp > 0
        reloadingFlags[slot] = canReload && isReloading
        reloadProgresses[slot] = if (reloadingFlags[slot]) reloadProgress.coerceIn(0f, 1f) else 0f
        burnTimesSec[slot] = if (hp > 0 && lifeState != 2) burnTimeLeft.coerceAtLeast(0f) else 0f
        revivingFlags[slot] = lifeState == 0 && hp > 0 && isReviving
        beingRevivedFlags[slot] = lifeState == 1 && isBeingRevived

        head = (slot + 1) and INDEX_MASK
        if (count < CAPACITY) {
            count++
        }
        return true
    }

    fun setLatestShield(shieldActive: Boolean) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        shieldFlags[newestIdx] = shieldActive
    }

    fun setLatestVitalState(lifeState: Int, bleedPct: Int, revivePct: Int) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        lifeStates[newestIdx] = lifeState
        bleedPcts[newestIdx] = bleedPct
        revivePcts[newestIdx] = revivePct
    }

    fun setLatestReviveAnimState(isReviving: Boolean, isBeingRevived: Boolean, revivePct: Int) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        revivingFlags[newestIdx] = lifeStates[newestIdx] == 0 && hps[newestIdx] > 0 && isReviving
        beingRevivedFlags[newestIdx] = lifeStates[newestIdx] == 1 && isBeingRevived
        if (isReviving || isBeingRevived) {
            revivePcts[newestIdx] = revivePct.coerceIn(0, 100)
        }
    }

    fun setLatestArmorState(armor: Int, isPlating: Boolean) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        armors[newestIdx] = armor.coerceIn(0, PlayerState.MAX_ARMOR)
        platingFlags[newestIdx] = isPlating
    }

    fun setLatestAimState(isAiming: Boolean, adsFactor: Float) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        aimingFlags[newestIdx] = isAiming
        adsFactors[newestIdx] = if (isAiming) adsFactor.coerceIn(0f, 1f) else 0f
    }

    fun setLatestSlideState(isSliding: Boolean, slideProgress: Float) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        if (lifeStates[newestIdx] == 1) {
            postures[newestIdx] = PlayerState.POSTURE_KNOCKED
            slideProgresses[newestIdx] = 0f
            return
        }
        if (isSliding) {
            postures[newestIdx] = PlayerState.POSTURE_SLIDE
            slideProgresses[newestIdx] = slideProgress.coerceIn(0f, 1f)
        } else {
            if (postures[newestIdx] == PlayerState.POSTURE_SLIDE) {
                postures[newestIdx] = PlayerState.POSTURE_STAND
            }
            slideProgresses[newestIdx] = 0f
        }
    }

    fun setLatestReloadState(isReloading: Boolean, reloadProgress: Float) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        val canReload = lifeStates[newestIdx] == 0 && hps[newestIdx] > 0 && postures[newestIdx] != PlayerState.POSTURE_KNOCKED
        if (canReload && isReloading) {
            reloadingFlags[newestIdx] = true
            reloadProgresses[newestIdx] = reloadProgress.coerceIn(0f, 1f)
        } else {
            reloadingFlags[newestIdx] = false
            reloadProgresses[newestIdx] = 0f
        }
    }

    fun setLatestBurnState(burnTimeLeftSec: Float) {
        if (count <= 0) return
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK
        val aliveLike = hps[newestIdx] > 0 && lifeStates[newestIdx] != 2
        burnTimesSec[newestIdx] = if (aliveLike && burnTimeLeftSec > 0f) burnTimeLeftSec else 0f
    }

    fun markInactive() {
        active = false
    }

    /**
     * Escribe el estado interpolado para `renderTimeMs` dentro de `outState`.
     * Cero asignaciones de memoria.
     */
    fun sample(renderTimeMs: Long, outState: PlayerState): Boolean {
        if (!active || count <= 0) {
            outState.active = false
            return false
        }

        val oldestIdx = (head - count + CAPACITY) and INDEX_MASK
        val newestIdx = (head - 1 + CAPACITY) and INDEX_MASK

        // Si solo hay 1 muestra, devolverla directamente
        if (count == 1) {
            writeSample(newestIdx, outState)
            return true
        }

        // Clamp al pasado si el renderTime es anterior al snapshot más viejo
        if (renderTimeMs <= timestampsMs[oldestIdx]) {
            writeSample(oldestIdx, outState)
            return true
        }

        // Clamp al futuro si hay pérdida temporal de paquetes (sin extrapolación descontrolada)
        if (renderTimeMs >= timestampsMs[newestIdx]) {
            writeSample(newestIdx, outState)
            return true
        }

        // Buscar el par [a, b] tal que timestampsMs[a] <= renderTimeMs <= timestampsMs[b]
        var idxA = oldestIdx
        var idxB = (oldestIdx + 1) and INDEX_MASK
        var step = 0
        val maxSteps = count - 1
        while (step < maxSteps) {
            val tB = timestampsMs[idxB]
            if (renderTimeMs <= tB) {
                break
            }
            idxA = idxB
            idxB = (idxB + 1) and INDEX_MASK
            step++
        }

        val tA = timestampsMs[idxA]
        val tB = timestampsMs[idxB]
        val span = tB - tA
        val frac = if (span > 0L) {
            ((renderTimeMs - tA).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        val ix = lerp(xs[idxA], xs[idxB], frac)
        val iy = lerp(ys[idxA], ys[idxB], frac)
        val iz = lerp(zs[idxA], zs[idxB], frac)
        val iYaw = lerpAngleRad(yaws[idxA], yaws[idxB], frac)
        val iPitch = lerp(pitches[idxA], pitches[idxB], frac)
        val canAimB = lifeStates[idxB] == 0 && !platingFlags[idxB]
        val iAiming = canAimB && aimingFlags[idxB]
        val iAdsFactor = if (canAimB) lerp(adsFactors[idxA], adsFactors[idxB], frac) else 0f
        val postureB = if (lifeStates[idxB] == 1) PlayerState.POSTURE_KNOCKED else postures[idxB]
        val iSlideProgress = if (postureB == PlayerState.POSTURE_SLIDE) {
            if (postures[idxA] == PlayerState.POSTURE_SLIDE && slideProgresses[idxB] >= slideProgresses[idxA]) {
                lerp(slideProgresses[idxA], slideProgresses[idxB], frac)
            } else {
                slideProgresses[idxB]
            }
        } else {
            0f
        }
        val canReloadB = lifeStates[idxB] == 0 && hps[idxB] > 0 && postureB != PlayerState.POSTURE_KNOCKED
        val iReloading = canReloadB && reloadingFlags[idxB]
        val iReloadProgress = if (iReloading) {
            if (reloadingFlags[idxA] && reloadProgresses[idxB] >= reloadProgresses[idxA]) {
                lerp(reloadProgresses[idxA], reloadProgresses[idxB], frac)
            } else {
                reloadProgresses[idxB]
            }
        } else {
            0f
        }

        // Estado discreto desde la muestra más reciente del intervalo
        outState.set(
            id = playerId,
            active = true,
            x = ix,
            y = iy,
            z = iz,
            yaw = iYaw,
            pitch = iPitch,
            hp = hps[idxB],
            fired = firedFlags[idxB],
            skinId = skinIds[idxB],
            armModel = armModels[idxB],
            posture = postureB,
            shieldActive = shieldFlags[idxB],
            lifeState = lifeStates[idxB],
            bleedPct = bleedPcts[idxB],
            revivePct = revivePcts[idxB],
            armor = armors[idxB],
            isPlating = platingFlags[idxB],
            isAiming = iAiming,
            adsFactor = iAdsFactor,
            slideProgress = iSlideProgress,
            isReloading = iReloading,
            reloadProgress = iReloadProgress,
            burnTimeLeft = burnTimesSec[idxB],
            isReviving = lifeStates[idxB] == 0 && hps[idxB] > 0 && revivingFlags[idxB],
            isBeingRevived = lifeStates[idxB] == 1 && beingRevivedFlags[idxB]
        )
        return true
    }

    private fun writeSample(idx: Int, outState: PlayerState) {
        val canAim = lifeStates[idx] == 0 && !platingFlags[idx]
        val sampleAiming = canAim && aimingFlags[idx]
        val sampleAdsFactor = if (sampleAiming) adsFactors[idx] else 0f
        val samplePosture = if (lifeStates[idx] == 1) PlayerState.POSTURE_KNOCKED else postures[idx]
        val sampleSlideProg = if (samplePosture == PlayerState.POSTURE_SLIDE) slideProgresses[idx] else 0f
        val sampleReloading = lifeStates[idx] == 0 && hps[idx] > 0 && samplePosture != PlayerState.POSTURE_KNOCKED && reloadingFlags[idx]
        val sampleReloadProg = if (sampleReloading) reloadProgresses[idx] else 0f
        outState.set(
            id = playerId,
            active = true,
            x = xs[idx],
            y = ys[idx],
            z = zs[idx],
            yaw = yaws[idx],
            pitch = pitches[idx],
            hp = hps[idx],
            fired = firedFlags[idx],
            skinId = skinIds[idx],
            armModel = armModels[idx],
            posture = samplePosture,
            shieldActive = shieldFlags[idx],
            lifeState = lifeStates[idx],
            bleedPct = bleedPcts[idx],
            revivePct = revivePcts[idx],
            armor = armors[idx],
            isPlating = platingFlags[idx],
            isAiming = sampleAiming,
            adsFactor = sampleAdsFactor,
            slideProgress = sampleSlideProg,
            isReloading = sampleReloading,
            reloadProgress = sampleReloadProg,
            burnTimeLeft = burnTimesSec[idx],
            isReviving = lifeStates[idx] == 0 && hps[idx] > 0 && revivingFlags[idx],
            isBeingRevived = lifeStates[idx] == 1 && beingRevivedFlags[idx]
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float {
        return a + (b - a) * t
    }

    private fun lerpAngleRad(a: Float, b: Float, t: Float): Float {
        var delta = b - a
        while (delta > PI_F) delta -= TWO_PI_F
        while (delta < -PI_F) delta += TWO_PI_F
        return a + delta * t
    }

    companion object {
        // Potencia de 2 para usar máscara bitwise en vez de módulo
        const val CAPACITY: Int = 8
        private const val INDEX_MASK: Int = CAPACITY - 1
        private const val PI_F: Float = 3.1415927f
        private const val TWO_PI_F: Float = 6.2831855f

        /**
         * Comparación segura de secuencia (maneja wrap-around de Int de 32 bits).
         */
        fun isNewerSeq(candidate: Int, previous: Int): Boolean {
            return (candidate - previous) > 0
        }
    }
}
