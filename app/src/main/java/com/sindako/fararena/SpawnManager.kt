package com.sindako.fararena

/**
 * Gestor de respawn seguro por modo y escudo corto de protección tras aparecer (`0 allocs`).
 *
 * - Selecciona el punto de spawn más seguro según `FFA_SKIRMISH` o `TEAM_DEATHMATCH`.
 * - Activa `spawnShieldRemainingMs` (por defecto 1750 ms) y lo cancela al instante
 *   cuando el jugador dispara o ataca.
 */
object SpawnManager {

    const val DEFAULT_SPAWN_SHIELD_MS: Long = 1750L

    fun selectSafeSpawn(
        playerId: Int,
        mode: GameMode,
        playerTeam: Int,
        players: Array<PlayerState>,
        seedCounter: Int,
        outSpawn: FloatArray,
        mapId: MapId = ArenaCollider.activeMapId
    ) {
        ArenaCollider.selectSafestSpawn(
            playerId = playerId,
            mode = mode,
            playerTeam = playerTeam,
            players = players,
            seedCounter = seedCounter,
            outSpawn = outSpawn,
            mapId = mapId
        )
    }

    fun selectSafeBotRespawn(
        mode: GameMode,
        botTeam: Int,
        hasLastDeath: Boolean,
        lastDeathX: Float,
        lastDeathZ: Float,
        lastSpawnIndex: Int,
        playerX: Float,
        playerZ: Float,
        bots: Array<PlayerState>,
        botCount: Int,
        selfIndex: Int,
        seedCounter: Int,
        outSpawn: FloatArray,
        mapId: MapId = ArenaCollider.activeMapId,
        playerTeam: Int = GameMode.TEAM_NONE
    ): Int {
        return ArenaCollider.selectSafeBotRespawn(
            mode = mode,
            botTeam = botTeam,
            hasLastDeath = hasLastDeath,
            lastDeathX = lastDeathX,
            lastDeathZ = lastDeathZ,
            lastSpawnIndex = lastSpawnIndex,
            playerX = playerX,
            playerZ = playerZ,
            bots = bots,
            botCount = botCount,
            selfIndex = selfIndex,
            seedCounter = seedCounter,
            outSpawn = outSpawn,
            mapId = mapId,
            playerTeam = playerTeam
        )
    }

    fun activateShield(
        player: PlayerState,
        nowMs: Long,
        durationMs: Long = DEFAULT_SPAWN_SHIELD_MS
    ) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        player.spawnShieldUntilMs = nowMs + safeDuration
        player.spawnShieldRemainingMs = safeDuration.toInt()
        player.shieldActive = safeDuration > 0L
    }

    fun refreshShield(player: PlayerState, nowMs: Long): Boolean {
        if (!player.shieldActive && player.spawnShieldUntilMs <= 0L) {
            player.spawnShieldRemainingMs = 0
            return false
        }
        val rem = player.spawnShieldUntilMs - nowMs
        if (rem <= 0L) {
            player.spawnShieldUntilMs = 0L
            player.spawnShieldRemainingMs = 0
            player.shieldActive = false
            return false
        }
        player.spawnShieldRemainingMs = rem.toInt()
        player.shieldActive = true
        return true
    }

    fun cancelShield(player: PlayerState) {
        player.spawnShieldUntilMs = 0L
        player.spawnShieldRemainingMs = 0
        player.shieldActive = false
    }

    fun hasActiveShield(player: PlayerState, nowMs: Long): Boolean {
        if (player.spawnShieldUntilMs > 0L) {
            if (nowMs < player.spawnShieldUntilMs) {
                return true
            }
            cancelShield(player)
            return false
        }
        return player.shieldActive
    }

    fun computeRemainingMs(untilMs: Long, nowMs: Long): Int {
        if (untilMs <= 0L) return 0
        val rem = untilMs - nowMs
        return if (rem > 0L) rem.toInt() else 0
    }
}
