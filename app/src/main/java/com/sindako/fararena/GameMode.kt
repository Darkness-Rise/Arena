package com.sindako.fararena

/**
 * Modos oficiales de partida para FAR: Arena FPS.
 *
 * - [FFA_SKIRMISH]: Todos contra todos táctico con bajas individuales.
 * - [TEAM_DEATHMATCH]: Batalla por equipos ALPHA vs BRAVO sin fuego amigo.
 */
enum class GameMode(
    val wireCode: Int,
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val defaultKillLimit: Int,
    val allowsTeams: Boolean,
    val allowsFriendlyFire: Boolean,
    val isRoundBased: Boolean
) {
    FFA_SKIRMISH(
        wireCode = 0,
        displayName = "Escaramuza FFA",
        shortLabel = "FFA",
        description = "Todos contra todos táctico · Bajas individuales",
        defaultKillLimit = 20,
        allowsTeams = false,
        allowsFriendlyFire = true,
        isRoundBased = false
    ),
    TEAM_DEATHMATCH(
        wireCode = 1,
        displayName = "4v4 Sin Respawn",
        shortLabel = "4v4",
        description = "4v4 sin respawn · Primero a 4 rondas · Prep, derribo y remate",
        defaultKillLimit = TeamMatchController.TARGET_ROUND_WINS,
        allowsTeams = true,
        allowsFriendlyFire = false,
        isRoundBased = true
    );

    companion object {
        const val TEAM_NONE: Int = 0
        const val TEAM_ALPHA: Int = 1
        const val TEAM_BRAVO: Int = 2
        const val MAX_TEAM_PLAYERS: Int = 4

        fun fromCode(code: Int): GameMode {
            return if (code == TEAM_DEATHMATCH.wireCode) TEAM_DEATHMATCH else FFA_SKIRMISH
        }

        fun fromWireName(name: String?): GameMode {
            if (name.isNullOrEmpty()) return FFA_SKIRMISH
            return if (name == TEAM_DEATHMATCH.name ||
                name.equals("TDM", ignoreCase = true) ||
                name.equals("4v4", ignoreCase = true)
            ) {
                TEAM_DEATHMATCH
            } else {
                FFA_SKIRMISH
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
