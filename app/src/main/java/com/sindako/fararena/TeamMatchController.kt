package com.sindako.fararena

/**
 * Controlador autoritativo para el modo 4v4 sin respawn (`GameMode.TEAM_DEATHMATCH`).
 *
 * - Capacidad máxima: 4 jugadores por equipo (`ALPHA` vs `BRAVO`), sin fuego amigo.
 * - Ciclo por ronda: `ROUND_PREP` (bloqueo en zona de spawn) -> `ROUND_ACTIVE` -> `ROUND_INTERMISSION`.
 * - Supervivencia: `ALIVE` -> `KNOCKED` (sangrado 20s) -> `ELIMINATED` (o `ALIVE` vía `REVIVE`).
 * - Remate (`FINISH`): impacto armado o `MELEE` sobre un objetivo `KNOCKED` lo elimina al instante.
 * - Victoria de partida: primero en alcanzar `TARGET_ROUND_WINS` (4 rondas ganadas).
 * - Cero asignaciones de memoria durante el bucle de tick.
 */
class TeamMatchController {

    class DamageOutcome {
        var appliedDamage: Int = 0
        var knocked: Boolean = false
        var finished: Boolean = false
        var killerId: Int = -1
        var victimId: Int = -1
        var weaponId: Int = 0
        var headshot: Boolean = false

        fun reset() {
            appliedDamage = 0
            knocked = false
            finished = false
            killerId = -1
            victimId = -1
            weaponId = 0
            headshot = false
        }
    }

    class TickEvent {
        var bleedElimCount: Int = 0
        val bleedVictimIds: IntArray = IntArray(PlayerState.MAX_PLAYERS)
        val bleedKillerIds: IntArray = IntArray(PlayerState.MAX_PLAYERS)
        val bleedWeaponIds: IntArray = IntArray(PlayerState.MAX_PLAYERS)
        val bleedHeadshots: BooleanArray = BooleanArray(PlayerState.MAX_PLAYERS)

        var roundEnded: Boolean = false
        var matchEnded: Boolean = false
        var prepEnded: Boolean = false
        var startNextRound: Boolean = false
        var roundWinnerTeam: Int = GameMode.TEAM_NONE
        var roundEndReason: Int = MatchState.END_REASON_TEAM_WIPED
        var completedRoundNumber: Int = 1

        fun reset() {
            bleedElimCount = 0
            roundEnded = false
            matchEnded = false
            prepEnded = false
            startNextRound = false
            roundWinnerTeam = GameMode.TEAM_NONE
            roundEndReason = MatchState.END_REASON_TEAM_WIPED
            completedRoundNumber = 1
        }
    }

    val damageOutcome: DamageOutcome = DamageOutcome()
    val tickEvent: TickEvent = TickEvent()

    var alphaWins: Int = 0
        private set
    var bravoWins: Int = 0
        private set
    var roundNumber: Int = 1
        private set
    var roundPhase: Int = MatchState.PHASE_ROUND_PREP
        private set
    var phaseRemainingMs: Long = PlayerLifeState.PREP_DURATION_MS
        private set

    private var roundElapsedMs: Long = 0L
    private var prepRemainingMs: Long = 0L
    private var intermissionRemainingMs: Long = 0L

    fun resetMatch(matchState: MatchState, roundsToWin: Int = TARGET_ROUND_WINS) {
        val safeRounds = if (roundsToWin <= 0) TARGET_ROUND_WINS else roundsToWin.coerceIn(1, 10)
        matchState.roundsToWin = safeRounds
        matchState.killLimit = safeRounds
        matchState.currentRound = 1
        matchState.phase = MatchState.PHASE_ROUND_PREP
        matchState.phaseRemainingMs = PlayerLifeState.PREP_DURATION_MS.toInt()
        matchState.alphaScore = 0
        matchState.bravoScore = 0
        matchState.winnerTeam = GameMode.TEAM_NONE
        matchState.winnerPlayerId = -1
        matchState.lastRoundWinnerTeam = GameMode.TEAM_NONE
        matchState.lastRoundEndReason = MatchState.END_REASON_TEAM_WIPED
        alphaWins = 0
        bravoWins = 0
        roundNumber = 1
        roundPhase = MatchState.PHASE_ROUND_PREP
        prepRemainingMs = PlayerLifeState.PREP_DURATION_MS
        phaseRemainingMs = prepRemainingMs
        roundElapsedMs = 0L
        intermissionRemainingMs = 0L
        damageOutcome.reset()
        tickEvent.reset()
    }

    fun countTeamPlayers(players: Array<PlayerState>, team: Int, excludeId: Int = -1): Int {
        var count = 0
        for (i in 0 until players.size) {
            if (i == excludeId) continue
            val p = players[i]
            if (p.active && p.team == team) {
                count++
            }
        }
        return count
    }

    fun canJoinTeam(players: Array<PlayerState>, team: Int, excludeId: Int = -1): Boolean {
        if (team != GameMode.TEAM_ALPHA && team != GameMode.TEAM_BRAVO) return false
        return countTeamPlayers(players, team, excludeId) < MAX_TEAM_SIZE
    }

    fun assignBalancedTeam(players: Array<PlayerState>, excludeId: Int = -1): Int {
        val alphaCount = countTeamPlayers(players, GameMode.TEAM_ALPHA, excludeId)
        val bravoCount = countTeamPlayers(players, GameMode.TEAM_BRAVO, excludeId)
        if (alphaCount >= MAX_TEAM_SIZE && bravoCount >= MAX_TEAM_SIZE) {
            return GameMode.TEAM_NONE
        }
        return if (alphaCount <= bravoCount) {
            if (alphaCount < MAX_TEAM_SIZE) GameMode.TEAM_ALPHA else GameMode.TEAM_BRAVO
        } else {
            if (bravoCount < MAX_TEAM_SIZE) GameMode.TEAM_BRAVO else GameMode.TEAM_ALPHA
        }
    }

    /**
     * Inicializa el estado de un jugador recién unido según la fase de la ronda.
     * Si la ronda ya lleva combate avanzado con ambos equipos presentes, espera en `ELIMINATED`
     * hasta la siguiente ronda para respetar la regla sin respawn.
     */
    fun initializeJoinedPlayer(
        player: PlayerState,
        players: Array<PlayerState>,
        matchState: MatchState
    ) {
        val alphaCount = countTeamPlayers(players, GameMode.TEAM_ALPHA, excludeId = player.id)
        val bravoCount = countTeamPlayers(players, GameMode.TEAM_BRAVO, excludeId = player.id)
        val combatAlreadyUnderway = matchState.phase == MatchState.PHASE_ROUND_INTERMISSION ||
            (matchState.phase == MatchState.PHASE_ACTIVE &&
                alphaCount > 0 && bravoCount > 0 &&
                roundElapsedMs > LATE_JOIN_GRACE_MS)

        if (combatAlreadyUnderway) {
            player.lifeState = PlayerLifeState.ELIMINATED.code
            player.hp = 0
            player.knockedHp = 0
            player.bleedRemainingMs = 0L
            player.bleedPct = 0
            player.reviveProgressMs = 0L
            player.revivePct = 0
            player.posture = PlayerState.POSTURE_STAND
        } else {
            resetPlayerForRound(player)
        }
    }

    fun startNewRound(players: Array<PlayerState>, matchState: MatchState) {
        roundElapsedMs = 0L
        intermissionRemainingMs = 0L
        prepRemainingMs = PlayerLifeState.PREP_DURATION_MS
        roundNumber = matchState.currentRound
        roundPhase = MatchState.PHASE_ROUND_PREP
        phaseRemainingMs = prepRemainingMs
        matchState.phase = MatchState.PHASE_ROUND_PREP
        matchState.phaseRemainingMs = prepRemainingMs.toInt()
        for (i in 0 until players.size) {
            val p = players[i]
            if (p.active) {
                resetPlayerForRound(p)
            }
        }
    }

    fun resetPlayerForRound(player: PlayerState) {
        player.lifeState = PlayerLifeState.ALIVE.code
        player.hp = PlayerState.MAX_HP
        player.knockedHp = 0
        player.bleedRemainingMs = 0L
        player.bleedPct = 0
        player.reviveProgressMs = 0L
        player.revivePct = 0
        player.knockedById = -1
        player.knockedWeaponId = 0
        player.knockedHeadshot = false
        player.wantRevive = false
        player.reviverId = -1
        player.reviveTargetId = -1
        player.posture = PlayerState.POSTURE_STAND
        player.respawnTimer = 0f
        player.fired = false
    }

    /**
     * Aplica daño autoritativo en modo 4v4:
     * - Si el objetivo está `ALIVE` y llega a 0 HP, pasa a `KNOCKED`.
     * - Si ya está `KNOCKED`, un impacto armado o golpe `MELEE` lo remata (`ELIMINATED`).
     */
    fun applyAuthoritativeDamage(
        attackerId: Int,
        target: PlayerState,
        damage: Int,
        weaponIndex: Int,
        isHeadshot: Boolean,
        isMelee: Boolean,
        matchState: MatchState
    ): DamageOutcome {
        damageOutcome.reset()
        if (!target.active || damage <= 0) return damageOutcome
        if (matchState.phase != MatchState.PHASE_ACTIVE) return damageOutcome

        if (target.lifeState == PlayerLifeState.ALIVE.code) {
            val applied = damage.coerceAtMost(target.hp.coerceAtLeast(0))
            target.hp = (target.hp - applied).coerceAtLeast(0)
            damageOutcome.appliedDamage = applied
            if (target.hp <= 0) {
                target.lifeState = PlayerLifeState.KNOCKED.code
                target.hp = PlayerLifeState.KNOCKED_MAX_HP
                target.knockedHp = PlayerLifeState.KNOCKED_MAX_HP
                target.bleedRemainingMs = PlayerLifeState.BLEED_DURATION_MS
                target.bleedPct = 100
                target.reviveProgressMs = 0L
                target.revivePct = 0
                target.posture = PlayerState.POSTURE_KNOCKED
                target.knockedById = attackerId
                target.knockedWeaponId = weaponIndex
                target.knockedHeadshot = isHeadshot
                target.wantRevive = false
                target.reviverId = -1
                target.reviveTargetId = -1
                target.fired = false
                damageOutcome.knocked = true
                damageOutcome.killerId = attackerId
                damageOutcome.victimId = target.id
                damageOutcome.weaponId = weaponIndex
                damageOutcome.headshot = isHeadshot
            }
            return damageOutcome
        }

        if (target.lifeState == PlayerLifeState.KNOCKED.code) {
            val currentKnockHp = target.knockedHp.coerceAtLeast(1)
            val applied = if (isMelee) currentKnockHp else damage.coerceAtMost(currentKnockHp)
            target.knockedHp = (currentKnockHp - applied).coerceAtLeast(0)
            target.hp = target.knockedHp
            damageOutcome.appliedDamage = applied
            if (isMelee || target.knockedHp <= 0) {
                eliminatePlayer(target, attackerId, weaponIndex, isHeadshot, matchState)
                damageOutcome.finished = true
                damageOutcome.killerId = attackerId
                damageOutcome.victimId = target.id
                damageOutcome.weaponId = weaponIndex
                damageOutcome.headshot = isHeadshot
            }
            return damageOutcome
        }

        return damageOutcome
    }

    private fun eliminatePlayer(
        target: PlayerState,
        killerId: Int,
        weaponIndex: Int,
        isHeadshot: Boolean,
        matchState: MatchState
    ) {
        target.lifeState = PlayerLifeState.ELIMINATED.code
        target.hp = 0
        target.knockedHp = 0
        target.bleedRemainingMs = 0L
        target.bleedPct = 0
        target.reviveProgressMs = 0L
        target.revivePct = 0
        target.posture = PlayerState.POSTURE_STAND
        target.wantRevive = false
        target.reviverId = -1
        target.reviveTargetId = -1
        target.fired = false
        target.respawnTimer = 0f
        target.shieldActive = false
        target.spawnShieldRemainingMs = 0
        target.spawnShieldUntilMs = 0L

        matchState.recordKill(killerId, target.id)
        if (target.id in 0 until PlayerState.MAX_PLAYERS) {
            target.deaths = matchState.playerDeaths[target.id]
        }
    }

    /**
     * Avanza sangrado, canales de reanimación, condición de fin de ronda e intermedios.
     */
    fun stepTick(
        dtMs: Long,
        roundSecondsRemaining: Int,
        players: Array<PlayerState>,
        matchState: MatchState
    ): TickEvent {
        tickEvent.reset()
        if (matchState.phase == MatchState.PHASE_ENDED) {
            roundPhase = MatchState.PHASE_ENDED
            phaseRemainingMs = 0L
            matchState.phaseRemainingMs = 0
            return tickEvent
        }

        if (matchState.phase == MatchState.PHASE_ROUND_INTERMISSION) {
            intermissionRemainingMs = (intermissionRemainingMs - dtMs).coerceAtLeast(0L)
            roundPhase = MatchState.PHASE_ROUND_INTERMISSION
            phaseRemainingMs = intermissionRemainingMs
            matchState.phaseRemainingMs = intermissionRemainingMs.toInt()
            if (intermissionRemainingMs <= 0L) {
                matchState.currentRound++
                startNewRound(players, matchState)
                tickEvent.startNextRound = true
            }
            return tickEvent
        }

        if (matchState.phase == MatchState.PHASE_ROUND_PREP) {
            prepRemainingMs = (prepRemainingMs - dtMs).coerceAtLeast(0L)
            roundPhase = MatchState.PHASE_ROUND_PREP
            phaseRemainingMs = prepRemainingMs
            matchState.phaseRemainingMs = prepRemainingMs.toInt()
            if (prepRemainingMs <= 0L) {
                matchState.phase = MatchState.PHASE_ACTIVE
                roundPhase = MatchState.PHASE_ACTIVE
                phaseRemainingMs = (roundSecondsRemaining.coerceAtLeast(0) * 1000L)
                matchState.phaseRemainingMs = phaseRemainingMs.toInt().coerceAtMost(600_000)
                tickEvent.prepEnded = true
            }
            return tickEvent
        }

        roundPhase = MatchState.PHASE_ACTIVE
        roundNumber = matchState.currentRound
        phaseRemainingMs = (roundSecondsRemaining.coerceAtLeast(0) * 1000L)
        matchState.phaseRemainingMs = phaseRemainingMs.toInt().coerceAtMost(600_000)
        roundElapsedMs += dtMs

        // Limpiar referencias previas de target de reanimación en jugadores activos
        for (i in 0 until players.size) {
            players[i].reviveTargetId = -1
        }

        // 1. Procesar reanimaciones y sangrado de jugadores derribados
        for (i in 0 until players.size) {
            val target = players[i]
            if (!target.active || target.lifeState != PlayerLifeState.KNOCKED.code) {
                continue
            }

            val reviver = findValidReviver(target, players)
            if (reviver != null) {
                target.reviverId = reviver.id
                reviver.reviveTargetId = target.id
                target.reviveProgressMs += dtMs
                target.revivePct = ((target.reviveProgressMs * 100L) / PlayerLifeState.REVIVE_DURATION_MS)
                    .toInt()
                    .coerceIn(0, 100)

                if (target.reviveProgressMs >= PlayerLifeState.REVIVE_DURATION_MS) {
                    completeRevive(target, reviver)
                }
            } else {
                // Cancelación limpia al salir de rango, soltar botón o morir el aliado
                target.reviverId = -1
                target.reviveProgressMs = 0L
                target.revivePct = 0

                target.bleedRemainingMs = (target.bleedRemainingMs - dtMs).coerceAtLeast(0L)
                target.bleedPct = ((target.bleedRemainingMs * 100L) / PlayerLifeState.BLEED_DURATION_MS)
                    .toInt()
                    .coerceIn(0, 100)

                if (target.bleedRemainingMs <= 0L) {
                    val finalKiller = target.knockedById
                    val finalWeapon = target.knockedWeaponId
                    val finalHeadshot = target.knockedHeadshot
                    eliminatePlayer(target, finalKiller, finalWeapon, finalHeadshot, matchState)
                    val idx = tickEvent.bleedElimCount
                    if (idx < PlayerState.MAX_PLAYERS) {
                        tickEvent.bleedVictimIds[idx] = target.id
                        tickEvent.bleedKillerIds[idx] = finalKiller
                        tickEvent.bleedWeaponIds[idx] = finalWeapon
                        tickEvent.bleedHeadshots[idx] = finalHeadshot
                        tickEvent.bleedElimCount = idx + 1
                    }
                }
            }
        }

        // 2. Verificar condición de fin de ronda
        var alphaTotal = 0
        var alphaAlive = 0
        var alphaKnocked = 0
        var alphaHpSum = 0

        var bravoTotal = 0
        var bravoAlive = 0
        var bravoKnocked = 0
        var bravoHpSum = 0

        for (i in 0 until players.size) {
            val p = players[i]
            if (!p.active) continue
            if (p.team == GameMode.TEAM_ALPHA) {
                alphaTotal++
                if (p.lifeState == PlayerLifeState.ALIVE.code) {
                    alphaAlive++
                    alphaHpSum += p.hp.coerceAtLeast(0)
                } else if (p.lifeState == PlayerLifeState.KNOCKED.code) {
                    alphaKnocked++
                }
            } else if (p.team == GameMode.TEAM_BRAVO) {
                bravoTotal++
                if (p.lifeState == PlayerLifeState.ALIVE.code) {
                    bravoAlive++
                    bravoHpSum += p.hp.coerceAtLeast(0)
                } else if (p.lifeState == PlayerLifeState.KNOCKED.code) {
                    bravoKnocked++
                }
            }
        }

        val bothTeamsPresent = alphaTotal > 0 && bravoTotal > 0
        var roundWonByTeam = GameMode.TEAM_NONE
        var roundFinished = false
        var endReason = MatchState.END_REASON_TEAM_WIPED

        if (bothTeamsPresent) {
            val alphaStanding = alphaAlive + alphaKnocked
            val bravoStanding = bravoAlive + bravoKnocked
            if (alphaStanding == 0 && bravoStanding > 0) {
                roundWonByTeam = GameMode.TEAM_BRAVO
                roundFinished = true
                endReason = MatchState.END_REASON_TEAM_WIPED
            } else if (bravoStanding == 0 && alphaStanding > 0) {
                roundWonByTeam = GameMode.TEAM_ALPHA
                roundFinished = true
                endReason = MatchState.END_REASON_TEAM_WIPED
            } else if (alphaStanding == 0 && bravoStanding == 0) {
                roundWonByTeam = GameMode.TEAM_NONE
                roundFinished = true
                endReason = MatchState.END_REASON_TEAM_WIPED
            } else if (roundSecondsRemaining <= 0) {
                roundWonByTeam = when {
                    alphaAlive > bravoAlive -> GameMode.TEAM_ALPHA
                    bravoAlive > alphaAlive -> GameMode.TEAM_BRAVO
                    alphaStanding > bravoStanding -> GameMode.TEAM_ALPHA
                    bravoStanding > alphaStanding -> GameMode.TEAM_BRAVO
                    alphaHpSum > bravoHpSum -> GameMode.TEAM_ALPHA
                    bravoHpSum > alphaHpSum -> GameMode.TEAM_BRAVO
                    else -> GameMode.TEAM_NONE
                }
                roundFinished = true
                endReason = MatchState.END_REASON_TIME_EXPIRED
            }
        } else if (roundSecondsRemaining <= 0) {
            roundWonByTeam = when {
                alphaScoreAdvantage(alphaAlive, bravoAlive) -> GameMode.TEAM_ALPHA
                bravoAlive > alphaAlive -> GameMode.TEAM_BRAVO
                else -> GameMode.TEAM_NONE
            }
            roundFinished = true
            endReason = MatchState.END_REASON_TIME_EXPIRED
        }

        if (roundFinished) {
            concludeRound(roundWonByTeam, endReason, matchState)
        }

        return tickEvent
    }

    private fun alphaScoreAdvantage(alphaAlive: Int, bravoAlive: Int): Boolean = alphaAlive > bravoAlive

    private fun findValidReviver(target: PlayerState, players: Array<PlayerState>): PlayerState? {
        // Priorizar al reanimador actual si sigue válido para evitar cambios bruscos
        val currentId = target.reviverId
        if (currentId in 0 until players.size) {
            val current = players[currentId]
            if (isEligibleReviver(current, target)) {
                return current
            }
        }

        var best: PlayerState? = null
        var bestDistSq = PlayerLifeState.REVIVE_RADIUS_SQ
        for (i in 0 until players.size) {
            val candidate = players[i]
            if (!isEligibleReviver(candidate, target)) continue
            val dx = candidate.x - target.x
            val dy = candidate.y - target.y
            val dz = candidate.z - target.z
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq <= bestDistSq) {
                bestDistSq = distSq
                best = candidate
            }
        }
        return best
    }

    private fun isEligibleReviver(candidate: PlayerState, target: PlayerState): Boolean {
        if (!candidate.active || candidate.id == target.id) return false
        if (candidate.lifeState != PlayerLifeState.ALIVE.code || candidate.hp <= 0) return false
        if (candidate.team == GameMode.TEAM_NONE || candidate.team != target.team) return false
        if (!candidate.wantRevive) return false
        // Si ya está canalizando a otro compañero distinto, no reasignar hasta terminar/soltar
        if (candidate.reviveTargetId >= 0 && candidate.reviveTargetId != target.id) return false
        val dx = candidate.x - target.x
        val dy = candidate.y - target.y
        val dz = candidate.z - target.z
        val distSq = dx * dx + dy * dy + dz * dz
        return distSq <= PlayerLifeState.REVIVE_RADIUS_SQ
    }

    private fun completeRevive(target: PlayerState, reviver: PlayerState) {
        target.lifeState = PlayerLifeState.ALIVE.code
        target.hp = PlayerLifeState.REVIVE_RETURN_HP
        target.knockedHp = 0
        target.bleedRemainingMs = 0L
        target.bleedPct = 0
        target.reviveProgressMs = 0L
        target.revivePct = 0
        target.posture = PlayerState.POSTURE_STAND
        target.knockedById = -1
        target.knockedWeaponId = 0
        target.knockedHeadshot = false
        target.reviverId = -1
        reviver.reviveTargetId = -1
    }

    private fun concludeRound(
        winningTeam: Int,
        endReason: Int,
        matchState: MatchState
    ) {
        val completedRound = matchState.currentRound
        if (winningTeam == GameMode.TEAM_ALPHA) {
            matchState.alphaScore++
        } else if (winningTeam == GameMode.TEAM_BRAVO) {
            matchState.bravoScore++
        }
        alphaWins = matchState.alphaScore
        bravoWins = matchState.bravoScore
        roundNumber = completedRound
        matchState.lastRoundWinnerTeam = winningTeam
        matchState.lastRoundEndReason = endReason

        tickEvent.completedRoundNumber = completedRound
        tickEvent.roundWinnerTeam = winningTeam
        tickEvent.roundEndReason = endReason

        val matchFinished = matchState.alphaScore >= matchState.roundsToWin ||
            matchState.bravoScore >= matchState.roundsToWin

        if (matchFinished) {
            matchState.phase = MatchState.PHASE_ENDED
            matchState.phaseRemainingMs = 0
            matchState.endReason = endReason
            matchState.winnerTeam = when {
                matchState.alphaScore > matchState.bravoScore -> GameMode.TEAM_ALPHA
                matchState.bravoScore > matchState.alphaScore -> GameMode.TEAM_BRAVO
                else -> winningTeam
            }
            matchState.winnerPlayerId = -1
            roundPhase = MatchState.PHASE_ENDED
            phaseRemainingMs = 0L
            tickEvent.matchEnded = true
        } else {
            matchState.phase = MatchState.PHASE_ROUND_INTERMISSION
            intermissionRemainingMs = PlayerLifeState.INTERMISSION_MS
            roundPhase = MatchState.PHASE_ROUND_INTERMISSION
            phaseRemainingMs = intermissionRemainingMs
            matchState.phaseRemainingMs = intermissionRemainingMs.toInt()
            tickEvent.roundEnded = true
        }
    }

    companion object {
        const val MAX_TEAM_SIZE: Int = 4
        const val TARGET_ROUND_WINS: Int = 4
        private const val LATE_JOIN_GRACE_MS: Long = 10_000L
    }
}
