package com.sindako.fararena

/**
 * Modos oficiales de partida para FAR: Arena FPS.
 *
 * - [FFA] (antes `FFA_SKIRMISH`): Free for All — todos contra todos táctico con reaparición automática.
 * - [TDM] (antes `TEAM_DEATHMATCH`): Batalla de escuadras — 4v4 por equipos sin respawn, derribos y remates.
 * - [BR]: Battle Royale — próximamente / Coming Soon (bloqueado hasta habilitar [BR_MODE_ENABLED]).
 */
enum class GameMode(
    val wireCode: Int,
    val wireName: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val defaultKillLimit: Int,
    val maxPlayers: Int,
    val allowsTeams: Boolean,
    val allowsFriendlyFire: Boolean,
    val isRoundBased: Boolean,
    val hasInfiniteReserveAmmo: Boolean = true
) {
    FFA(
        wireCode = 0,
        wireName = "FFA",
        displayName = "Free for All",
        shortLabel = "FFA",
        description = "Todos contra todos táctico · Sin equipos · Reaparición automática",
        defaultKillLimit = 20,
        maxPlayers = 10,
        allowsTeams = false,
        allowsFriendlyFire = true,
        isRoundBased = false,
        hasInfiniteReserveAmmo = true
    ),
    TDM(
        wireCode = 1,
        wireName = "TDM",
        displayName = "Batalla de escuadras",
        shortLabel = "TDM",
        description = "4v4 sin respawn · Primero a 4 rondas · Prep, derribo y remate",
        defaultKillLimit = TeamMatchController.TARGET_ROUND_WINS,
        maxPlayers = 8,
        allowsTeams = true,
        allowsFriendlyFire = false,
        isRoundBased = true,
        hasInfiniteReserveAmmo = true
    ),
    BR(
        wireCode = 2,
        wireName = "BR",
        displayName = "Battle Royale",
        shortLabel = "BR",
        description = "Próximamente / Coming Soon",
        defaultKillLimit = 1,
        maxPlayers = 20,
        allowsTeams = true,
        allowsFriendlyFire = false,
        isRoundBased = false,
        hasInfiniteReserveAmmo = false
    );

    val isPlayable: Boolean
        get() = this != BR || BR_MODE_ENABLED

    /**
     * Etiqueta `mode` enviada a `create_room` / servidor online.
     * Solo envía `"BR"` cuando [BR_MODE_ENABLED] está activo.
     */
    fun wireModeForServer(): String {
        return if (this == BR && !BR_MODE_ENABLED) FFA.wireName else wireName
    }

    companion object {
        /** Flag de pruebas/activación para habilitar Battle Royale cuando se defina su lógica. */
        const val BR_MODE_ENABLED: Boolean = false

        const val TEAM_NONE: Int = 0
        const val TEAM_ALPHA: Int = 1
        const val TEAM_BRAVO: Int = 2
        const val MAX_TEAM_PLAYERS: Int = 4
        /** Valor sentinela para modos con reserva infinita (FFA / TDM). Un futuro modo BR usa >= 0 desde inventario. */
        const val UNLIMITED_RESERVE_AMMO: Int = -1

        fun fromCode(code: Int): GameMode {
            return when (code) {
                TDM.wireCode -> TDM
                BR.wireCode -> BR
                else -> FFA
            }
        }

        fun fromServerMode(raw: Any?): GameMode {
            return when (raw) {
                is Number -> fromCode(raw.toInt())
                is String -> fromWireName(raw)
                else -> FFA
            }
        }

        fun fromWireName(name: String?): GameMode {
            if (name.isNullOrBlank()) return FFA
            val clean = name.trim()
            return when {
                clean.equals(TDM.name, ignoreCase = true) ||
                    clean.equals(TDM.wireName, ignoreCase = true) ||
                    clean.equals("TEAM_DEATHMATCH", ignoreCase = true) ||
                    clean.equals("4v4", ignoreCase = true) ||
                    clean.equals(TDM.displayName, ignoreCase = true) -> TDM
                clean.equals(BR.name, ignoreCase = true) ||
                    clean.equals(BR.wireName, ignoreCase = true) ||
                    clean.equals("BATTLE_ROYALE", ignoreCase = true) ||
                    clean.equals(BR.displayName, ignoreCase = true) -> BR
                clean.equals(FFA.name, ignoreCase = true) ||
                    clean.equals(FFA.wireName, ignoreCase = true) ||
                    clean.equals("FFA_SKIRMISH", ignoreCase = true) ||
                    clean.equals(FFA.displayName, ignoreCase = true) ||
                    clean.startsWith("Escaramuza", ignoreCase = true) -> FFA
                else -> FFA
            }
        }

        fun teamShortLabel(team: Int): String {
            return when (team) {
                TEAM_ALPHA -> "ALPHA"
                TEAM_BRAVO -> "BRAVO"
                else -> "LIBRE"
            }
        }

        /**
         * Regla única de puntería y fuego amigo (cero asignaciones):
         * - FFA (`!mode.allowsTeams`): válido si `targetId != attackerId`.
         * - TDM / BR (`mode.allowsTeams`): válido si `targetId != attackerId` y
         *   `targetTeam != attackerTeam` (bloqueando fuego amigo entre aliados y jugador).
         */
        fun canAttackTarget(
            mode: GameMode,
            attackerId: Int,
            attackerTeam: Int,
            targetId: Int,
            targetTeam: Int
        ): Boolean {
            if (targetId < 0 || targetId == attackerId) return false
            if (!mode.allowsTeams || mode.allowsFriendlyFire) return true
            if (attackerId < 0) return true
            return targetTeam != attackerTeam
        }

        /**
         * Asigna un equipo equilibrado (ALPHA o BRAVO) con tope máximo por equipo sin asignaciones.
         */
        fun balanceTeam(players: Array<PlayerState>, excludeId: Int): Int {
            return balanceTeamWithCap(players, excludeId, MAX_TEAM_PLAYERS)
        }

        fun balanceTeamWithCap(
            players: Array<PlayerState>,
            excludeId: Int,
            maxPerTeam: Int = MAX_TEAM_PLAYERS
        ): Int {
            var alphaCount = 0
            var bravoCount = 0
            for (i in 0 until players.size) {
                if (i == excludeId) continue
                val p = players[i]
                if (!p.active) continue
                if (p.team == TEAM_ALPHA) {
                    alphaCount++
                } else if (p.team == TEAM_BRAVO) {
                    bravoCount++
                }
            }
            if (alphaCount >= maxPerTeam && bravoCount >= maxPerTeam) {
                return TEAM_NONE
            }
            return if (alphaCount <= bravoCount) {
                if (alphaCount < maxPerTeam) TEAM_ALPHA else TEAM_BRAVO
            } else {
                if (bravoCount < maxPerTeam) TEAM_BRAVO else TEAM_ALPHA
            }
        }
    }
}
