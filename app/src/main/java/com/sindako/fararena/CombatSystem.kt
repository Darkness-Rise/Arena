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

    const val MAX_HIT_DISTANCE: Float = 42.0f
    private const val MAX_HIT_DISTANCE_SQ: Float = MAX_HIT_DISTANCE * MAX_HIT_DISTANCE
    private const val MAX_POSTURE_HEIGHT_MARGIN: Float = 0.85f

    /**
     * Completa el daño autoritativo dentro de [hit] a partir del daño base del arma.
     * Si el objetivo tiene escudo de respawn activo, ignora el daño en las 6 hitboxes.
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
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (!passesBaseHostChecks(shooter, target, zone, gameMode)) return 0
        if (SpawnManager.hasActiveShield(target, nowMs)) return 0
        val safeBase = reportedBaseDamage.coerceIn(1, DamageConfig.MAX_ALLOWED_BASE_DAMAGE)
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
        outValidation: HostHitValidation
    ) {
        outValidation.reset()
        if (!passesBaseHostChecks(shooter, target, zone, gameMode)) return
        if (SpawnManager.hasActiveShield(target, nowMs)) {
            outValidation.appliedDamage = 0
            outValidation.hitKind = HitKind.SHIELD
            return
        }
        val safeBase = reportedBaseDamage.coerceIn(1, DamageConfig.MAX_ALLOWED_BASE_DAMAGE)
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
        gameMode: GameMode
    ): Boolean {
        if (!shooter.active || shooter.hp <= 0 || shooter.lifeState != PlayerLifeState.ALIVE.code) return false
        if (!target.active || target.hp <= 0 || target.lifeState == PlayerLifeState.ELIMINATED.code) return false
        if (shooter.id == target.id) return false
        if (!gameMode.allowsFriendlyFire &&
            gameMode.allowsTeams &&
            shooter.team != GameMode.TEAM_NONE &&
            shooter.team == target.team
        ) {
            return false
        }
        if (!zone.isValidHit) return false

        val dx = target.x - shooter.x
        val dy = target.y - shooter.y
        val dz = target.z - shooter.z
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq > MAX_HIT_DISTANCE_SQ) return false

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
}
