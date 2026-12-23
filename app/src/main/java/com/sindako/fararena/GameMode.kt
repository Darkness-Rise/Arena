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
    val allowsFriendlyFire: Boolean
) {
    FFA_SKIRMISH(
        wireCode = 0,
        displayName = "Escaramuza FFA",
        shortLabel = "FFA",
        description = "Todos contra todos táctico · Bajas individuales",
        defaultKillLimit = 20,
        allowsTeams = false,
        allowsFriendlyFire = true
    ),
    TEAM_DEATHMATCH(
        wireCode = 1,
        displayName = "Duelo por Equipos",
        shortLabel = "TDM",
        description = "ALPHA vs BRAVO · Sin fuego amigo",
        defaultKillLimit = 30,
        allowsTeams = true,
        allowsFriendlyFire = false
    );

    companion object {
        const val TEAM_NONE: Int = 0
        const val TEAM_ALPHA: Int = 1
        const val TEAM_BRAVO: Int = 2

        fun fromCode(code: Int): GameMode {
            return if (code == TEAM_DEATHMATCH.wireCode) TEAM_DEATHMATCH else FFA_SKIRMISH
        }

        fun fromWireName(name: String?): GameMode {
            if (name.isNullOrEmpty()) return FFA_SKIRMISH
            return if (name == TEAM_DEATHMATCH.name || name.equals("TDM", ignoreCase = true)) {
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
         * Asigna un equipo equilibrado (ALPHA o BRAVO) sin asignaciones de memoria.
         */
        fun balanceTeam(players: Array<PlayerState>, excludeId: Int): Int {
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
            return if (alphaCount <= bravoCount) TEAM_ALPHA else TEAM_BRAVO
        }
    }
}
