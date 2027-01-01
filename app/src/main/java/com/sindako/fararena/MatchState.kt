package com.sindako.fararena

/**
 * Estado autoritativo y ligero de la partida (cero asignaciones durante el bucle de juego).
 */
class MatchState {

    var gameMode: GameMode = GameMode.FFA_SKIRMISH
    var phase: Int = PHASE_ACTIVE
    var killLimit: Int = GameMode.FFA_SKIRMISH.defaultKillLimit
    var alphaScore: Int = 0
    var bravoScore: Int = 0
    var currentRound: Int = 1
    var roundsToWin: Int = 4
    var phaseRemainingMs: Int = 0
    var winnerTeam: Int = GameMode.TEAM_NONE
    var winnerPlayerId: Int = -1
    var endReason: Int = END_REASON_KILL_LIMIT
    var lastRoundWinnerTeam: Int = GameMode.TEAM_NONE
    var lastRoundEndReason: Int = END_REASON_TEAM_WIPED

    val playerKills: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    val playerDeaths: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)
    val playerTeams: IntArray = IntArray(PlayerState.MAX_ROSTER_SLOTS)

    fun reset(mode: GameMode, limit: Int = mode.defaultKillLimit) {
        gameMode = mode
        phase = if (mode.isRoundBased) PHASE_ROUND_PREP else PHASE_ACTIVE
        killLimit = limit.coerceIn(1, 100)
        roundsToWin = if (mode.isRoundBased) limit.coerceIn(1, 10) else TeamMatchController.TARGET_ROUND_WINS
        currentRound = 1
        phaseRemainingMs = if (mode.isRoundBased) PlayerLifeState.PREP_DURATION_MS.toInt() else 0
        alphaScore = 0
        bravoScore = 0
        winnerTeam = GameMode.TEAM_NONE
        winnerPlayerId = -1
        endReason = END_REASON_KILL_LIMIT
        lastRoundWinnerTeam = GameMode.TEAM_NONE
        lastRoundEndReason = END_REASON_TEAM_WIPED
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            playerKills[i] = 0
            playerDeaths[i] = 0
            playerTeams[i] = GameMode.TEAM_NONE
        }
    }

    fun isEnded(): Boolean = phase == PHASE_ENDED

    fun setPlayerTeam(playerId: Int, team: Int) {
        if (playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        playerTeams[playerId] = if (gameMode.allowsTeams) {
            if (team == GameMode.TEAM_BRAVO) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
        } else {
            GameMode.TEAM_NONE
        }
    }

    fun clearPlayerSlot(playerId: Int) {
        if (playerId !in 0 until PlayerState.MAX_ROSTER_SLOTS) return
        playerKills[playerId] = 0
        playerDeaths[playerId] = 0
        playerTeams[playerId] = GameMode.TEAM_NONE
    }

    fun recordKill(killerId: Int, victimId: Int) {
        if (phase == PHASE_ENDED) return
        if (victimId in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            playerDeaths[victimId]++
        }
        if (killerId in 0 until PlayerState.MAX_ROSTER_SLOTS && killerId != victimId) {
            playerKills[killerId]++
            if (gameMode.allowsTeams && !gameMode.isRoundBased) {
                val killerTeam = playerTeams[killerId]
                if (killerTeam == GameMode.TEAM_ALPHA) {
                    alphaScore++
                } else if (killerTeam == GameMode.TEAM_BRAVO) {
                    bravoScore++
                }
            }
        }
        evaluateKillLimit()
    }

    fun evaluateKillLimit() {
        if (phase == PHASE_ENDED) return
        if (gameMode.isRoundBased) {
            if (alphaScore >= roundsToWin) {
                phase = PHASE_ENDED
                endReason = END_REASON_TEAM_WIPED
                winnerTeam = GameMode.TEAM_ALPHA
                winnerPlayerId = -1
            } else if (bravoScore >= roundsToWin) {
                phase = PHASE_ENDED
                endReason = END_REASON_TEAM_WIPED
                winnerTeam = GameMode.TEAM_BRAVO
                winnerPlayerId = -1
            }
        } else if (gameMode.allowsTeams) {
            if (alphaScore >= killLimit) {
                phase = PHASE_ENDED
                endReason = END_REASON_KILL_LIMIT
                winnerTeam = GameMode.TEAM_ALPHA
                winnerPlayerId = -1
            } else if (bravoScore >= killLimit) {
                phase = PHASE_ENDED
                endReason = END_REASON_KILL_LIMIT
                winnerTeam = GameMode.TEAM_BRAVO
                winnerPlayerId = -1
            }
        } else {
            for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
                if (playerKills[i] >= killLimit) {
                    phase = PHASE_ENDED
                    endReason = END_REASON_KILL_LIMIT
                    winnerTeam = GameMode.TEAM_NONE
                    winnerPlayerId = i
                    return
                }
            }
        }
    }

    fun evaluateTimeExpired(remainingSeconds: Int) {
        if (phase == PHASE_ENDED || remainingSeconds > 0) return
        phase = PHASE_ENDED
        endReason = END_REASON_TIME_EXPIRED
        if (gameMode.allowsTeams) {
            winnerPlayerId = -1
            winnerTeam = when {
                alphaScore > bravoScore -> GameMode.TEAM_ALPHA
                bravoScore > alphaScore -> GameMode.TEAM_BRAVO
                else -> GameMode.TEAM_NONE
            }
        } else {
            winnerTeam = GameMode.TEAM_NONE
            winnerPlayerId = findUniqueFfaLeader()
        }
    }

    fun topFfaKills(): Int {
        var best = 0
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            if (playerKills[i] > best) {
                best = playerKills[i]
            }
        }
        return best
    }

    fun findUniqueFfaLeader(): Int {
        var bestKills = -1
        var bestId = -1
        var tie = false
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            val k = playerKills[i]
            if (k > bestKills) {
                bestKills = k
                bestId = i
                tie = false
            } else if (k == bestKills) {
                tie = true
            }
        }
        return if (tie || bestKills <= 0) -1 else bestId
    }

    fun copyFrom(other: MatchState) {
        gameMode = other.gameMode
        phase = other.phase
        killLimit = other.killLimit
        alphaScore = other.alphaScore
        bravoScore = other.bravoScore
        currentRound = other.currentRound
        roundsToWin = other.roundsToWin
        phaseRemainingMs = other.phaseRemainingMs
        winnerTeam = other.winnerTeam
        winnerPlayerId = other.winnerPlayerId
        endReason = other.endReason
        lastRoundWinnerTeam = other.lastRoundWinnerTeam
        lastRoundEndReason = other.lastRoundEndReason
        for (i in 0 until PlayerState.MAX_ROSTER_SLOTS) {
            playerKills[i] = other.playerKills[i]
            playerDeaths[i] = other.playerDeaths[i]
            playerTeams[i] = other.playerTeams[i]
        }
    }

    companion object {
        const val PHASE_ACTIVE: Int = 0
        const val PHASE_ROUND_ACTIVE: Int = PHASE_ACTIVE
        const val PHASE_ENDED: Int = 1
        const val PHASE_ROUND_INTERMISSION: Int = 2
        const val PHASE_ROUND_PREP: Int = 3

        const val END_REASON_KILL_LIMIT: Int = 0
        const val END_REASON_TIME_EXPIRED: Int = 1
        const val END_REASON_TEAM_WIPED: Int = 2
    }
}
