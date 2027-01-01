package com.sindako.fararena

import android.graphics.Color
import android.view.View
import android.widget.Button
import android.widget.TextView
import com.sindako.fararena.network.LanProtocol

/**
 * Controlador de fin de ronda (`RoundEndController`).
 *
 * Muestra ganador, motivo de cierre, bajas/muertes y clasificación resumida,
 * ejecutando salida limpia hacia la sala previa o al menú principal.
 */
class RoundEndController(
    private val overlayView: View,
    private val networkManager: NetworkManager,
    private val onReturnToRoom: () -> Unit,
    private val onExitToMenu: () -> Unit
) {

    private val modeView: TextView = overlayView.findViewById(R.id.tv_match_end_mode)
    private val titleView: TextView = overlayView.findViewById(R.id.tv_match_end_title)
    private val reasonView: TextView = overlayView.findViewById(R.id.tv_match_end_reason)
    private val scoreView: TextView = overlayView.findViewById(R.id.tv_match_end_score)
    private val detailsView: TextView = overlayView.findViewById(R.id.tv_match_end_details)
    private val standingsView: TextView = overlayView.findViewById(R.id.tv_match_end_standings)
    private val returnRoomBtn: Button = overlayView.findViewById(R.id.btn_match_end_lobby)
    private val exitMenuBtn: Button = overlayView.findViewById(R.id.btn_match_end_exit)

    private val matchStateScratch: MatchState = MatchState()
    private val scoreboardScratch: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val sortedIndices: IntArray = IntArray(LanProtocol.MAX_SCOREBOARD_PLAYERS)
    private val standingsSb: StringBuilder = StringBuilder(256)

    var isVisible: Boolean = false
        private set

    private var lastScoreboardVersion: Int = -1
    private var navigationTriggered: Boolean = false

    init {
        returnRoomBtn.setOnClickListener {
            if (navigationTriggered) return@setOnClickListener
            SoundManager.playUiClick()
            navigationTriggered = true
            onReturnToRoom()
        }
        exitMenuBtn.setOnClickListener {
            if (navigationTriggered) return@setOnClickListener
            SoundManager.playUiClick()
            navigationTriggered = true
            onExitToMenu()
        }
    }

    /**
     * Comprueba si la ronda ha finalizado y muestra/actualiza el resumen final.
     * Devuelve `true` únicamente en el instante en que se abre por primera vez.
     */
    fun checkAndRender(): Boolean {
        if (networkManager.matchPhase != MatchState.PHASE_ENDED) {
            return false
        }
        val sbVer = networkManager.scoreboardVersion
        if (!isVisible) {
            isVisible = true
            lastScoreboardVersion = sbVer
            renderSummary()
            overlayView.visibility = View.VISIBLE
            return true
        }
        if (sbVer != lastScoreboardVersion) {
            lastScoreboardVersion = sbVer
            renderSummary()
        }
        return false
    }

    fun hide() {
        isVisible = false
        navigationTriggered = false
        overlayView.visibility = View.GONE
    }

    private fun renderSummary() {
        networkManager.snapshotMatchState(matchStateScratch)
        networkManager.snapshotScoreboard(scoreboardScratch)

        val mode = matchStateScratch.gameMode
        val myId = networkManager.localPlayerId
        val myKills = if (myId in 0 until PlayerState.MAX_ROSTER_SLOTS) matchStateScratch.playerKills[myId] else 0
        val myDeaths = if (myId in 0 until PlayerState.MAX_ROSTER_SLOTS) matchStateScratch.playerDeaths[myId] else 0
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE

        modeView.text = if (mode.isRoundBased) {
            "${mode.displayName.uppercase()} · PRIMERO A ${matchStateScratch.roundsToWin} RONDAS"
        } else {
            mode.displayName.uppercase()
        }
        reasonView.text = when (matchStateScratch.endReason) {
            MatchState.END_REASON_TIME_EXPIRED -> "Motivo: Tiempo agotado"
            MatchState.END_REASON_TEAM_WIPED -> "Motivo: ${matchStateScratch.roundsToWin} rondas ganadas"
            else -> "Motivo: Límite de ${matchStateScratch.killLimit} bajas"
        }

        if (mode.allowsTeams) {
            val myTeam = networkManager.localTeam
            val winTeam = matchStateScratch.winnerTeam
            titleView.text = when {
                winTeam == GameMode.TEAM_NONE -> "EMPATE"
                winTeam == myTeam -> "VICTORIA"
                else -> "DERROTA"
            }
            titleView.setTextColor(
                when {
                    winTeam == GameMode.TEAM_NONE -> Color.rgb(228, 236, 255)
                    winTeam == myTeam -> Color.rgb(122, 232, 148)
                    else -> Color.rgb(245, 130, 125)
                }
            )
            scoreView.text = if (mode.isRoundBased) {
                "Rondas: ALPHA ${matchStateScratch.alphaScore}  -  ${matchStateScratch.bravoScore} BRAVO"
            } else {
                "ALPHA ${matchStateScratch.alphaScore}  -  ${matchStateScratch.bravoScore} BRAVO"
            }
        } else {
            val winPid = matchStateScratch.winnerPlayerId
            val topKills = matchStateScratch.topFfaKills()
            titleView.text = when {
                winPid < 0 -> "EMPATE"
                winPid == myId -> "VICTORIA"
                else -> "FIN DE RONDA"
            }
            titleView.setTextColor(
                if (winPid == myId) Color.rgb(122, 232, 148) else Color.rgb(242, 244, 248)
            )
            scoreView.text = when {
                winPid == myId -> "Ganador: Tú · $topKills bajas"
                isOffline && winPid in 1 until PlayerState.MAX_ROSTER_SLOTS ->
                    "Ganador: ${networkManager.getOfflineBotDisplayName(winPid)} · $topKills bajas"
                winPid >= 0 -> "Ganador: Jugador #$winPid · $topKills bajas"
                else -> "Empate con $topKills bajas"
            }
        }

        detailsView.text = "Tu marcador: $myKills bajas · $myDeaths muertes"

        val count = scoreboardScratch.entryCount.coerceIn(0, LanProtocol.MAX_SCOREBOARD_PLAYERS)
        if (count > 0) {
            for (i in 0 until count) {
                sortedIndices[i] = i
            }
            for (i in 1 until count) {
                val key = sortedIndices[i]
                val ke = scoreboardScratch.entries[key]
                var j = i - 1
                while (j >= 0) {
                    val ce = scoreboardScratch.entries[sortedIndices[j]]
                    val better = ke.kills > ce.kills || (ke.kills == ce.kills && ke.deaths < ce.deaths)
                    if (!better) break
                    sortedIndices[j + 1] = sortedIndices[j]
                    j--
                }
                sortedIndices[j + 1] = key
            }

            standingsSb.setLength(0)
            val showCount = count.coerceAtMost(4)
            for (i in 0 until showCount) {
                if (i > 0) standingsSb.append('\n')
                val e = scoreboardScratch.entries[sortedIndices[i]]
                standingsSb.append(i + 1)
                standingsSb.append(". ")
                when {
                    e.playerId == myId -> standingsSb.append("Tú")
                    isOffline && e.playerId in 1 until PlayerState.MAX_ROSTER_SLOTS -> {
                        standingsSb.append(networkManager.getOfflineBotDisplayName(e.playerId))
                    }
                    else -> {
                        standingsSb.append("Jugador #")
                        standingsSb.append(e.playerId)
                    }
                }
                if (mode.allowsTeams) {
                    standingsSb.append(if (e.team == GameMode.TEAM_BRAVO) " [BRV]" else " [ALF]")
                }
                standingsSb.append(" · ")
                standingsSb.append(e.kills)
                standingsSb.append("B / ")
                standingsSb.append(e.deaths)
                standingsSb.append('M')
            }
            standingsView.text = standingsSb.toString()
            standingsView.visibility = View.VISIBLE
        } else {
            standingsView.visibility = View.GONE
        }
    }
}
