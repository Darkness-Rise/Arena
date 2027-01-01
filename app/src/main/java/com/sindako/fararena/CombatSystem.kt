package com.sindako.fararena

import kotlin.math.sqrt

/**
 * Sistema ligero de combate y validación de impactos por extremidad (cero allocations).
 *
 * - Calcula daño final con [DamageConfig] usando la zona devuelta por [PlayerHitboxRig].
 * - Valida reportes de impacto en el host comprobando rango, estado vivo y coherencia básica
 *   contra la postura sincronizada/interpolada del objetivo.
 */
object CombatSystem {

    const val DEFAULT_MAX_RENDER_HIT_DISTANCE: Float = ArenaMapData.DEFAULT_CAMERA_FAR_PLANE
    const val HOST_DISTANCE_TOLERANCE_M: Float = 2.0f
    const val MAX_PELLETS_PER_SHOT: Int = 16
    private const val MAX_POSTURE_HEIGHT_MARGIN: Float = 0.85f
    private const val DEG_TO_RAD_D: Double = 0.017453292519943295
    private const val TWO_PI_D: Double = 6.283185307179586

    /**
     * Calcula la dirección de un perdigón dentro del cono circular [spreadDeg] usando RNG
     * primitivo xorshift32 y el buffer preasignado [outDir] (longitud >= 3).
     * Devuelve el siguiente estado `rngState` (cero asignaciones por disparo o frame).
     */
    fun writePelletDirection(
        baseDirX: Float,
        baseDirY: Float,
        baseDirZ: Float,
        rightX: Float,
        rightY: Float,
        rightZ: Float,
        upX: Float,
        upY: Float,
        upZ: Float,
        spreadDeg: Float,
        rngState: Int,
        outDir: FloatArray
    ): Int {
        if (spreadDeg <= 0.001f) {
            outDir[0] = baseDirX
            outDir[1] = baseDirY
            outDir[2] = baseDirZ
            return rngState
        }
        var s1 = xorshift32(if (rngState == 0) 0x5A17C3E9 else rngState)
        val s2 = xorshift32(s1)
        val u = ((s1 and 0x00FFFFFF).toDouble()) / 16777215.0
        val v = ((s2 and 0x00FFFFFF).toDouble()) / 16777215.0
        val radius = kotlin.math.sqrt(u).toFloat()
        val theta = v * TWO_PI_D
        val sx = radius * kotlin.math.cos(theta).toFloat()
        val sy = radius * kotlin.math.sin(theta).toFloat()
        val spreadTan = kotlin.math.tan(spreadDeg.toDouble() * DEG_TO_RAD_D).toFloat()

        val dx = baseDirX + (rightX * sx + upX * sy) * spreadTan
        val dy = baseDirY + (rightY * sx + upY * sy) * spreadTan
        val dz = baseDirZ + (rightZ * sx + upZ * sy) * spreadTan
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len > 0.0001f) {
            val invLen = 1.0f / len
            outDir[0] = dx * invLen
            outDir[1] = dy * invLen
            outDir[2] = dz * invLen
        } else {
            outDir[0] = baseDirX
            outDir[1] = baseDirY
            outDir[2] = baseDirZ
        }
        return s2
    }

    private fun xorshift32(state: Int): Int {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return x
    }

    /**
     * Distancia máxima de impacto ligada al plano lejano / distancia de renderizado del mapa activo.
     * En el host LAN es autoritativa (nunca proviene del cliente) y no asigna memoria por frame.
     */
    @Volatile
    var maxRenderHitDistance: Float = DEFAULT_MAX_RENDER_HIT_DISTANCE
        private set

    fun updateMaxRenderHitDistance(farPlane: Float) {
        if (farPlane.isNaN() || farPlane.isInfinite() || farPlane <= 0f) return
        maxRenderHitDistance = farPlane
    }

    /**
     * Alcance efectivo de disparo: `min(weaponEffectiveRange, maxRenderHitDistance)`.
     */
    fun effectiveHitRange(
        weaponEffectiveRange: Float,
        renderHitDistance: Float = maxRenderHitDistance
    ): Float {
        val safeRender = if (renderHitDistance.isNaN() || renderHitDistance.isInfinite() || renderHitDistance <= 0f) {
            DEFAULT_MAX_RENDER_HIT_DISTANCE
        } else {
            renderHitDistance
        }
        if (weaponEffectiveRange.isNaN() || weaponEffectiveRange.isInfinite() || weaponEffectiveRange <= 0f) {
            return safeRender
        }
        return if (weaponEffectiveRange < safeRender) weaponEffectiveRange else safeRender
    }

    /**
     * Completa el daño autoritativo dentro de [hit] a partir del daño base del arma.
     * Si el objetivo tiene escudo de respawn activo, ignora el daño en las 10 hitboxes.
     */
    fun applyZoneDamage(
        hit: PlayerHitboxRig.RaycastHit,
        weaponBaseDamage: Int,
        targetShieldActive: Boolean = false
    ): Int {
        if (targetShieldActive || !hit.hit || !hit.zone.isValidHit) {
            hit.damage = 0
            return 0
        }
        val finalDamage = DamageConfig.computeDamage(weaponBaseDamage, hit.zone)
        hit.damage = finalDamage
        return finalDamage
    }

    /**
     * Contenedor reutilizable para el resultado de validación de impacto en el host (cero allocs).
     */
    class HostHitValidation {
        var appliedDamage: Int = 0
        var hitKind: HitKind = HitKind.NONE

        fun reset() {
            appliedDamage = 0
            hitKind = HitKind.NONE
        }
    }

    /**
     * Valida en el host un impacto reportado por un cliente o por el propio host.
     * Devuelve el daño final aplicado (0 si el impacto se descarta o hay escudo activo).
     */
    fun validateHostHit(
        shooter: PlayerState,
        target: PlayerState,
        zone: HitboxZone,
        reportedBaseDamage: Int,
        gameMode: GameMode = GameMode.FFA_SKIRMISH,
        nowMs: Long = System.currentTimeMillis(),
        weaponEffectiveRange: Float = maxRenderHitDistance
    ): Int {
        if (!passesBaseHostChecks(shooter, target, zone, gameMode, weaponEffectiveRange)) return 0
        if (SpawnManager.hasActiveShield(target, nowMs)) return 0
        val safeBase = reportedBaseDamage.coerceAtLeast(1)
        return DamageConfig.computeDamage(safeBase, zone)
    }

    /**
     * Valida en el host distinguiendo entre impacto bloqueado por `SPAWN_SHIELD` ([HitKind.SHIELD])
     * y daño real ([HitKind.BODY] / [HitKind.HEAD]) sobre objetivos `ALIVE` o `KNOCKED`.
     */
    fun validateHostHitDetailed(
        shooter: PlayerState,
        target: PlayerState,
        zone: HitboxZone,
        reportedBaseDamage: Int,
        gameMode: GameMode = GameMode.FFA_SKIRMISH,
        nowMs: Long = System.currentTimeMillis(),
        outValidation: HostHitValidation,
        weaponEffectiveRange: Float = maxRenderHitDistance
    ) {
        outValidation.reset()
        if (!passesBaseHostChecks(shooter, target, zone, gameMode, weaponEffectiveRange)) return
        if (SpawnManager.hasActiveShield(target, nowMs)) {
            outValidation.appliedDamage = 0
            outValidation.hitKind = HitKind.SHIELD
            return
        }
        val safeBase = reportedBaseDamage.coerceAtLeast(1)
        val dmg = DamageConfig.computeDamage(safeBase, zone)
        if (dmg > 0) {
            outValidation.appliedDamage = dmg
            outValidation.hitKind = if (zone.isHead) HitKind.HEAD else HitKind.BODY
        }
    }

    private fun passesBaseHostChecks(
        shooter: PlayerState,
        target: PlayerState,
        zone: HitboxZone,
        gameMode: GameMode,
        weaponEffectiveRange: Float
    ): Boolean {
        if (!shooter.active || shooter.hp <= 0 || shooter.lifeState != PlayerLifeState.ALIVE.code) return false
        if (!target.active || target.hp <= 0 || target.lifeState == PlayerLifeState.ELIMINATED.code) return false
        if (!GameMode.canAttackTarget(gameMode, shooter.id, shooter.team, target.id, target.team)) {
            return false
        }
        if (!zone.isValidHit) return false

        val dx = target.x - shooter.x
        val dy = target.y - shooter.y
        val dz = target.z - shooter.z
        val distSq = dx * dx + dy * dy + dz * dz
        val allowedDist = effectiveHitRange(weaponEffectiveRange, maxRenderHitDistance) + HOST_DISTANCE_TOLERANCE_M
        if (distSq > allowedDist * allowedDist) return false

        // Verificación básica de rango vertical acorde a postura sincronizada del objetivo
        val expectedHeight = PlayerState.hitboxHeightForPosture(target.posture) + MAX_POSTURE_HEIGHT_MARGIN
        if (dy > expectedHeight + 4.5f || dy < -(expectedHeight + 4.5f)) return false

        // Verificación angular ligera para descartar reportes imposibles (detrás del tirador)
        val horizDistSq = dx * dx + dz * dz
        if (horizDistSq > 1.2f) {
            val inv = 1f / sqrt(horizDistSq)
            val toTargetX = dx * inv
            val toTargetZ = dz * inv
            val lookX = kotlin.math.sin(shooter.yaw.toDouble()).toFloat()
            val lookZ = -kotlin.math.cos(shooter.yaw.toDouble()).toFloat()
            val dot = toTargetX * lookX + toTargetZ * lookZ
            // Margen amplio por latencia LAN (permite hasta ~105° respecto al yaw actual)
            if (dot < -0.25f) return false
        }
        return true
    }

    /**
     * Pool preasignado de proyectiles normales (cero asignaciones por disparo o frame).
     * Permite simular trayectoria balística por segmento continuo sin efecto en área ni estado.
     */
    class ProjectilePool {
        var enabled: Boolean = true

        val active: BooleanArray = BooleanArray(MAX_PROJECTILES)
        val isFromBot: BooleanArray = BooleanArray(MAX_PROJECTILES)
        val isCosmetic: BooleanArray = BooleanArray(MAX_PROJECTILES)
        val shooterIds: IntArray = IntArray(MAX_PROJECTILES)
        val weaponIndices: IntArray = IntArray(MAX_PROJECTILES)
        val baseDamages: IntArray = IntArray(MAX_PROJECTILES)
        val posX: FloatArray = FloatArray(MAX_PROJECTILES)
        val posY: FloatArray = FloatArray(MAX_PROJECTILES)
        val posZ: FloatArray = FloatArray(MAX_PROJECTILES)
        val velX: FloatArray = FloatArray(MAX_PROJECTILES)
        val velY: FloatArray = FloatArray(MAX_PROJECTILES)
        val velZ: FloatArray = FloatArray(MAX_PROJECTILES)
        val gravities: FloatArray = FloatArray(MAX_PROJECTILES)
        val maxRanges: FloatArray = FloatArray(MAX_PROJECTILES)
        val traveledDists: FloatArray = FloatArray(MAX_PROJECTILES)
        val ages: FloatArray = FloatArray(MAX_PROJECTILES)
        val visOffX: FloatArray = FloatArray(MAX_PROJECTILES)
        val visOffY: FloatArray = FloatArray(MAX_PROJECTILES)
        val visOffZ: FloatArray = FloatArray(MAX_PROJECTILES)

        private var nextOverwriteSlot: Int = 0

        fun clear() {
            for (i in 0 until MAX_PROJECTILES) {
                active[i] = false
                isFromBot[i] = false
                isCosmetic[i] = false
                ages[i] = 0f
                traveledDists[i] = 0f
            }
            nextOverwriteSlot = 0
        }

        fun hasAnyActive(): Boolean {
            for (i in 0 until MAX_PROJECTILES) {
                if (active[i]) return true
            }
            return false
        }

        fun spawn(
            originX: Float,
            originY: Float,
            originZ: Float,
            dirX: Float,
            dirY: Float,
            dirZ: Float,
            speedMps: Float,
            gravity: Float,
            maxRange: Float,
            weaponIndex: Int,
            baseDamage: Int,
            shooterId: Int,
            fromBot: Boolean,
            cosmeticOnly: Boolean = false,
            muzzleX: Float = originX,
            muzzleY: Float = originY,
            muzzleZ: Float = originZ
        ): Boolean {
            if (!enabled || speedMps <= 0.1f || maxRange <= 0.1f) return false
            var slot = -1
            for (i in 0 until MAX_PROJECTILES) {
                if (!active[i]) {
                    slot = i
                    break
                }
            }
            if (slot < 0) {
                slot = nextOverwriteSlot
                nextOverwriteSlot = (nextOverwriteSlot + 1) % MAX_PROJECTILES
            }
            active[slot] = true
            isFromBot[slot] = fromBot
            isCosmetic[slot] = cosmeticOnly
            shooterIds[slot] = shooterId
            weaponIndices[slot] = weaponIndex
            baseDamages[slot] = baseDamage
            posX[slot] = originX
            posY[slot] = originY
            posZ[slot] = originZ
            velX[slot] = dirX * speedMps
            velY[slot] = dirY * speedMps
            velZ[slot] = dirZ * speedMps
            gravities[slot] = gravity
            maxRanges[slot] = maxRange
            traveledDists[slot] = 0f
            ages[slot] = 0f
            visOffX[slot] = muzzleX - originX
            visOffY[slot] = muzzleY - originY
            visOffZ[slot] = muzzleZ - originZ
            return true
        }

        companion object {
            const val MAX_PROJECTILES: Int = 24
            const val VISUAL_CONVERGE_SEC: Float = 0.065f
        }
    }
}
