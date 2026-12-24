package com.sindako.fararena

import android.app.Activity
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.sindako.fararena.network.LanProtocol

/**
 * Controlador del HUD compacto de partida, escudo de respawn, killfeed y tabla
 * desplegable/modal de marcador en vivo (`API 19`, sin asignaciones por frame en OpenGL).
 */
class MatchHudController(
    private val activity: Activity,
    rootView: View,
    private val networkManager: NetworkManager,
    private val slotDisplayNames: Array<String>,
    private val onScoreboardVisibilityChanged: (visible: Boolean) -> Unit
) {

    private class ScoreboardRowViews(
        val root: LinearLayout,
        val playerView: TextView,
        val teamView: TextView,
        val killsView: TextView,
        val deathsView: TextView,
        val statusView: TextView
    )

    private val hpTextView: TextView = rootView.findViewById(R.id.tv_hud_hp)
    private val ammoTextView: TextView = rootView.findViewById(R.id.tv_hud_ammo)
    private val timerTextView: TextView = rootView.findViewById(R.id.tv_hud_timer)
    private val teamBadgeTextView: TextView = rootView.findViewById(R.id.tv_hud_team_badge)
    private val modeScoreTextView: TextView = rootView.findViewById(R.id.tv_hud_mode_score)
    private val shieldTextView: TextView = rootView.findViewById(R.id.tv_hud_shield)
    private val netStatusTextView: TextView = rootView.findViewById(R.id.tv_hud_status)
    private val netDebugTextView: TextView = rootView.findViewById(R.id.tv_hud_net_debug)
    private val killFeedTextView: TextView = rootView.findViewById(R.id.tv_hud_killfeed)
    private val squadContainer: LinearLayout = rootView.findViewById(R.id.ll_hud_squad)
    private val mateViews: Array<TextView> = arrayOf(
        rootView.findViewById(R.id.tv_hud_mate_0),
        rootView.findViewById(R.id.tv_hud_mate_1),
        rootView.findViewById(R.id.tv_hud_mate_2),
        rootView.findViewById(R.id.tv_hud_mate_3)
    )
    private val roundBannerView: TextView = rootView.findViewById(R.id.tv_hud_round_banner)
    private val reviveBtn: Button = rootView.findViewById(R.id.btn_hud_revive)

    private val scoreboardBtn: Button = rootView.findViewById(R.id.btn_hud_scoreboard)
    private val scoreboardOverlay: View = rootView.findViewById(R.id.scoreboard_overlay)
    private val scoreboardHeaderView: TextView = rootView.findViewById(R.id.tv_scoreboard_header)
    private val scoreboardSummaryView: TextView = rootView.findViewById(R.id.tv_scoreboard_team_summary)
    private val scoreboardCloseBtn: Button = rootView.findViewById(R.id.btn_scoreboard_close)
    private val rowsContainer: LinearLayout = rootView.findViewById(R.id.scoreboard_rows_container)

    private val scoreboardSnap: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val killFeedScratch: Array<LanProtocol.KillEventMessage> =
        Array(NetworkManager.MAX_KILL_FEED) { LanProtocol.KillEventMessage() }
    private val sortedIndices: IntArray = IntArray(LanProtocol.MAX_SCOREBOARD_PLAYERS)
    private val squadIds: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadHps: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadStates: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadBleeds: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadRevives: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val formatSb: StringBuilder = StringBuilder(256)
    private val rowViews: Array<ScoreboardRowViews>

    private var showNetDebug: Boolean = false
    private var scoreboardOpen: Boolean = false
    private var lastScoreboardVersion: Int = -1
    private var lastScoreboardSec: Int = -1
    private var lastKillFeedVersion: Int = -1
    private var lastShieldTenths: Int = -1

    init {
        val density = activity.resources.displayMetrics.density
        val rowPadV = (5f * density + 0.5f).toInt()
        val rowMarginBottom = (3f * density + 0.5f).toInt()

        rowViews = Array(LanProtocol.MAX_SCOREBOARD_PLAYERS) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                weightSum = 10f
                setPadding(0, rowPadV, 0, rowPadV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = rowMarginBottom
                }
                visibility = View.GONE
            }
            val playerTv = createRowCell(3.2f, Gravity.START or Gravity.CENTER_VERTICAL, true)
            val teamTv = createRowCell(1.4f, Gravity.CENTER, true)
            val killsTv = createRowCell(1.2f, Gravity.CENTER, true)
            val deathsTv = createRowCell(1.2f, Gravity.CENTER, false)
            val statusTv = createRowCell(3.0f, Gravity.END or Gravity.CENTER_VERTICAL, false)

            row.addView(playerTv)
            row.addView(teamTv)
            row.addView(killsTv)
            row.addView(deathsTv)
            row.addView(statusTv)
            rowsContainer.addView(row)
            ScoreboardRowViews(row, playerTv, teamTv, killsTv, deathsTv, statusTv)
        }

        scoreboardBtn.setOnClickListener { toggleScoreboard() }
        scoreboardCloseBtn.setOnClickListener { hideScoreboard() }
        scoreboardOverlay.setOnClickListener { hideScoreboard() }
    }

    private fun createRowCell(weight: Float, gravity: Int, bold: Boolean): TextView {
        return TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            this.gravity = gravity
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(228, 236, 255))
            if (bold) {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            setSingleLine(true)
        }
    }

    fun setShowNetDebug(show: Boolean) {
        showNetDebug = show
        netDebugTextView.visibility = if (show) View.VISIBLE else View.GONE
    }

    fun isScoreboardVisible(): Boolean = scoreboardOpen

    fun toggleScoreboard() {
        if (scoreboardOpen) {
            hideScoreboard()
        } else {
            showScoreboard()
        }
    }

    fun showScoreboard() {
        if (scoreboardOpen) return
        scoreboardOpen = true
        scoreboardOverlay.visibility = View.VISIBLE
        lastScoreboardVersion = -1
        renderScoreboardTable()
        onScoreboardVisibilityChanged(true)
    }

    fun hideScoreboard() {
        if (!scoreboardOpen) return
        scoreboardOpen = false
        scoreboardOverlay.visibility = View.GONE
        onScoreboardVisibilityChanged(false)
    }

    fun update(renderer: GameRenderer?) {
        val mode = networkManager.gameMode
        val lifeState = networkManager.localLifeState
        val isKnocked = mode.isRoundBased && lifeState == PlayerLifeState.KNOCKED.code
        val isEliminated = mode.isRoundBased && lifeState == PlayerLifeState.ELIMINATED.code

        if (renderer != null) {
            val slotTag = WeaponSlot.fromIndex(renderer.hudActiveSlot).shortTag
            if (isEliminated) {
                ammoTextView.text = "ELIMINADO"
                ammoTextView.setTextColor(Color.rgb(232, 118, 112))
            } else if (isKnocked) {
                ammoTextView.text = "DERRIBADO"
                ammoTextView.setTextColor(Color.rgb(245, 184, 86))
            } else if (renderer.hudIsMelee) {
                ammoTextView.text = "$slotTag · MELEE"
                ammoTextView.setTextColor(Color.rgb(168, 178, 255))
            } else if (renderer.hudIsReloading) {
                ammoTextView.text = "RECARGANDO..."
                ammoTextView.setTextColor(Color.rgb(168, 212, 255))
            } else {
                ammoTextView.text = "$slotTag · ${renderer.hudAmmoCurrent}/${renderer.hudAmmoMax}"
                ammoTextView.setTextColor(
                    if (renderer.hudAmmoCurrent <= 4) Color.rgb(245, 152, 86) else Color.rgb(228, 236, 255)
                )
            }
        }

        val hp = networkManager.localHp
        if (isEliminated) {
            hpTextView.text = "ELIMINADO"
            hpTextView.setTextColor(Color.rgb(245, 108, 102))
        } else if (isKnocked) {
            val revPct = networkManager.localRevivePct
            if (revPct > 0) {
                hpTextView.text = "REAN $revPct%"
                hpTextView.setTextColor(Color.rgb(142, 224, 255))
            } else {
                val remBleed = (100 - networkManager.localBleedPct).coerceIn(0, 100)
                hpTextView.text = "DERRIBADO · $remBleed%"
                hpTextView.setTextColor(Color.rgb(245, 184, 86))
            }
        } else if (hp <= 0) {
            hpTextView.text = "HP: 0 (Respawn...)"
            hpTextView.setTextColor(Color.rgb(245, 108, 102))
        } else {
            hpTextView.text = "HP: $hp"
            hpTextView.setTextColor(
                if (hp <= 25) Color.rgb(245, 152, 86) else Color.rgb(122, 232, 148)
            )
        }

        val shieldOn = !isKnocked && !isEliminated && hp > 0 &&
            networkManager.matchPhase == MatchState.PHASE_ACTIVE &&
            networkManager.localShieldActive && networkManager.localShieldRemainingMs > 0
        if (shieldOn) {
            val tenths = ((networkManager.localShieldRemainingMs + 99) / 100).coerceAtLeast(1)
            if (shieldTextView.visibility != View.VISIBLE || lastShieldTenths != tenths) {
                lastShieldTenths = tenths
                shieldTextView.visibility = View.VISIBLE
                shieldTextView.text = "ESCUDO ${tenths / 10}.${tenths % 10}s"
            }
        } else if (shieldTextView.visibility != View.GONE) {
            lastShieldTenths = -1
            shieldTextView.visibility = View.GONE
        }

        val totalSec = networkManager.remainingRoundSeconds.coerceAtLeast(0)
        if (mode.isRoundBased && networkManager.matchPhase == MatchState.PHASE_ROUND_PREP) {
            val prepSec = ((networkManager.phaseRemainingMs + 999) / 1000).coerceAtLeast(1)
            timerTextView.text = "PREP ${prepSec}s"
            timerTextView.setBackgroundColor(Color.argb(216, 45, 43, 140))
        } else {
            val mins = totalSec / 60
            val secs = totalSec % 60
            val secStr = if (secs < 10) "0$secs" else "$secs"
            val minStr = if (mins < 10) "0$mins" else "$mins"
            timerTextView.text = "$minStr:$secStr"
            timerTextView.setBackgroundColor(Color.argb(175, 45, 43, 140))
        }

        if (mode.allowsTeams) {
            val myTeam = networkManager.localTeam
            teamBadgeTextView.visibility = View.VISIBLE
            if (myTeam == GameMode.TEAM_BRAVO) {
                teamBadgeTextView.text = "BRAVO"
                teamBadgeTextView.setBackgroundColor(Color.rgb(140, 43, 59))
            } else {
                teamBadgeTextView.text = "ALPHA"
                teamBadgeTextView.setBackgroundColor(Color.rgb(45, 43, 140))
            }
            if (mode.isRoundBased) {
                modeScoreTextView.text =
                    "R${networkManager.roundNumber} · ALPHA ${networkManager.alphaWins}-${networkManager.bravoWins} BRAVO (A ${networkManager.roundsToWin})"
            } else {
                modeScoreTextView.text = "ALPHA ${networkManager.alphaScore} - ${networkManager.bravoScore} BRAVO"
            }
        } else {
            teamBadgeTextView.visibility = View.GONE
            modeScoreTextView.text = "FFA · ${networkManager.localKills}/${networkManager.killLimit}"
        }

        updateSquadStrip(mode)
        updateContextualReviveButton(mode)
        updateRoundBanner(mode, isKnocked, isEliminated)

        val roleLabel = when (networkManager.role) {
            NetworkManager.Role.HOST -> "HOST"
            NetworkManager.Role.CLIENT -> "CLIENT"
            NetworkManager.Role.OFFLINE -> "OFFLINE"
        }
        val activeSlotIdx = (renderer?.hudActiveSlot ?: 0).coerceIn(0, 2)
        val weaponName = slotDisplayNames[activeSlotIdx].ifEmpty {
            WeaponCatalog.defaultForSlot(WeaponSlot.fromIndex(activeSlotIdx)).displayName
        }
        val playersText = "${networkManager.connectedCount}/${PlayerState.MAX_PLAYERS}"
        netStatusTextView.text = "$roleLabel · ${networkManager.statusText} · $weaponName · $playersText"

        if (showNetDebug) {
            val jitterInt = networkManager.jitterMs.toInt()
            val jitterDec = ((networkManager.jitterMs - jitterInt) * 10f).toInt().coerceIn(0, 9)
            netDebugTextView.text =
                "RTT: ${networkManager.rttMs} ms · Jitter: $jitterInt.$jitterDec ms · " +
                "Drop: ${networkManager.droppedPackets} · OoO: ${networkManager.outOfOrderPackets} · " +
                "Interp: ${networkManager.getInterpDelayMs()} ms"
        }

        val kfVer = networkManager.killFeedVersion
        if (kfVer != lastKillFeedVersion) {
            lastKillFeedVersion = kfVer
            renderKillFeed()
        }

        if (scoreboardOpen) {
            val sbVer = networkManager.scoreboardVersion
            if (sbVer != lastScoreboardVersion || totalSec != lastScoreboardSec) {
                lastScoreboardVersion = sbVer
                lastScoreboardSec = totalSec
                renderScoreboardTable()
            }
        }
    }

    private fun updateSquadStrip(mode: GameMode) {
        if (!mode.isRoundBased) {
            if (squadContainer.visibility != View.GONE) {
                squadContainer.visibility = View.GONE
            }
            return
        }
        if (squadContainer.visibility != View.VISIBLE) {
            squadContainer.visibility = View.VISIBLE
        }
        val squadCount = networkManager.copySquadStatus(
            outIds = squadIds,
            outHps = squadHps,
            outLifeStates = squadStates,
            outBleedPcts = squadBleeds,
            outRevivePcts = squadRevives
        )
        val localId = networkManager.localPlayerId
        for (i in 0 until TeamMatchController.MAX_TEAM_SIZE) {
            val view = mateViews[i]
            if (i >= squadCount) {
                view.text = "VACÍO"
                view.setBackgroundColor(Color.argb(176, 18, 19, 24))
                view.setTextColor(Color.rgb(107, 117, 144))
                continue
            }
            val pid = squadIds[i]
            val hp = squadHps[i]
            val ls = squadStates[i]
            val bleed = squadBleeds[i]
            val rev = squadRevives[i]

            formatSb.setLength(0)
            if (pid == localId) {
                formatSb.append("TÚ")
            } else {
                formatSb.append('#')
                formatSb.append(pid)
            }
            when (ls) {
                PlayerLifeState.ELIMINATED.code -> {
                    formatSb.append(" · ELIM")
                    view.setBackgroundColor(Color.argb(192, 46, 20, 24))
                    view.setTextColor(Color.rgb(235, 118, 112))
                }
                PlayerLifeState.KNOCKED.code -> {
                    if (rev > 0) {
                        formatSb.append(" · REAN ")
                        formatSb.append(rev)
                        formatSb.append('%')
                        view.setBackgroundColor(Color.argb(204, 28, 46, 86))
                        view.setTextColor(Color.rgb(142, 224, 255))
                    } else {
                        val rem = (100 - bleed).coerceIn(0, 100)
                        formatSb.append(" · DERR ")
                        formatSb.append(rem)
                        formatSb.append('%')
                        view.setBackgroundColor(Color.argb(204, 58, 38, 16))
                        view.setTextColor(Color.rgb(245, 184, 86))
                    }
                }
                else -> {
                    formatSb.append(" · ")
                    formatSb.append(hp)
                    formatSb.append("HP")
                    view.setBackgroundColor(
                        if (pid == localId) Color.argb(204, 34, 33, 98) else Color.argb(184, 22, 36, 30)
                    )
                    view.setTextColor(
                        if (hp <= 25) Color.rgb(245, 152, 86) else Color.rgb(122, 232, 148)
                    )
                }
            }
            view.text = formatSb.toString()
        }
    }

    private fun updateContextualReviveButton(mode: GameMode) {
        val showRevive = mode.isRoundBased &&
            networkManager.matchPhase == MatchState.PHASE_ACTIVE &&
            networkManager.canReviveTeammate
        if (showRevive) {
            if (reviveBtn.visibility != View.VISIBLE) {
                reviveBtn.visibility = View.VISIBLE
            }
            val pct = networkManager.nearbyTeammateRevivePct
            if (pct > 0) {
                formatSb.setLength(0)
                formatSb.append("REANIMANDO ")
                formatSb.append(pct)
                formatSb.append('%')
                reviveBtn.text = formatSb.toString()
            } else {
                reviveBtn.setText(R.string.btn_revive)
            }
        } else {
            if (reviveBtn.visibility != View.GONE) {
                reviveBtn.visibility = View.GONE
                networkManager.setLocalReviveHeld(false)
            }
        }
    }

    private fun updateRoundBanner(mode: GameMode, isKnocked: Boolean, isEliminated: Boolean) {
        if (!mode.isRoundBased) {
            if (roundBannerView.visibility != View.GONE) {
                roundBannerView.visibility = View.GONE
            }
            return
        }
        when {
            networkManager.matchPhase == MatchState.PHASE_ROUND_PREP -> {
                val prepSec = ((networkManager.phaseRemainingMs + 999) / 1000).coerceAtLeast(1)
                formatSb.setLength(0)
                formatSb.append("PREPARACIÓN · RONDA ")
                formatSb.append(networkManager.roundNumber)
                formatSb.append(" · ")
                formatSb.append(prepSec)
                formatSb.append("s (ZONA SPAWN)")
                roundBannerView.setTextColor(Color.rgb(168, 224, 255))
                roundBannerView.text = formatSb.toString()
                roundBannerView.visibility = View.VISIBLE
            }
            networkManager.matchPhase == MatchState.PHASE_ROUND_INTERMISSION -> {
                val winTeam = networkManager.roundBannerTeam
                val roundNum = networkManager.roundBannerCompletedRound
                formatSb.setLength(0)
                formatSb.append("RONDA ")
                formatSb.append(roundNum)
                if (winTeam == GameMode.TEAM_NONE) {
                    formatSb.append(" · EMPATE DE RONDA")
                    roundBannerView.setTextColor(Color.rgb(228, 236, 255))
                } else {
                    formatSb.append(" · GANA ")
                    formatSb.append(GameMode.teamShortLabel(winTeam))
                    roundBannerView.setTextColor(
                        if (winTeam == networkManager.localTeam) Color.rgb(122, 232, 148)
                        else Color.rgb(245, 130, 125)
                    )
                }
                roundBannerView.text = formatSb.toString()
                roundBannerView.visibility = View.VISIBLE
            }
            isKnocked -> {
                val revPct = networkManager.localRevivePct
                formatSb.setLength(0)
                if (revPct > 0) {
                    formatSb.append("TE ESTÁN REANIMANDO · ")
                    formatSb.append(revPct)
                    formatSb.append('%')
                    roundBannerView.setTextColor(Color.rgb(142, 224, 255))
                } else {
                    val remBleed = (100 - networkManager.localBleedPct).coerceIn(0, 100)
                    formatSb.append("DERRIBADO · Sangrado ")
                    formatSb.append(remBleed)
                    formatSb.append('%')
                    roundBannerView.setTextColor(Color.rgb(245, 184, 86))
                }
                roundBannerView.text = formatSb.toString()
                roundBannerView.visibility = View.VISIBLE
            }
            isEliminated -> {
                roundBannerView.text = "ELIMINADO · Esperando siguiente ronda"
                roundBannerView.setTextColor(Color.rgb(245, 118, 112))
                roundBannerView.visibility = View.VISIBLE
            }
            else -> {
                if (roundBannerView.visibility != View.GONE) {
                    roundBannerView.visibility = View.GONE
                }
            }
        }
    }

    private fun renderKillFeed() {
        val count = networkManager.copyKillFeed(killFeedScratch)
        if (count <= 0) {
            killFeedTextView.visibility = View.GONE
            return
        }
        val localId = networkManager.localPlayerId
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        formatSb.setLength(0)
        for (i in 0 until count) {
            if (i > 0) formatSb.append('\n')
            val ev = killFeedScratch[i]
            appendPlayerTag(ev.killerId, localId, isOffline)
            formatSb.append(" [")
            formatSb.append(WeaponCatalog.displayNameForIndex(ev.weaponId))
            formatSb.append("] -> ")
            appendPlayerTag(ev.victimId, localId, isOffline)
            if (ev.isHeadshot) {
                formatSb.append(" [HS]")
            }
            if (ev.isFinish) {
                formatSb.append(" [REMATE]")
            } else if (ev.isKnock) {
                formatSb.append(" [DERRIBÓ]")
            }
        }
        killFeedTextView.text = formatSb.toString()
        killFeedTextView.visibility = View.VISIBLE
    }

    private fun renderScoreboardTable() {
        networkManager.snapshotScoreboard(scoreboardSnap)
        val mode = GameMode.fromCode(scoreboardSnap.gameModeCode)
        val totalSec = scoreboardSnap.remainingSeconds.coerceAtLeast(0)
        val mins = totalSec / 60
        val secs = totalSec % 60

        formatSb.setLength(0)
        formatSb.append(mode.displayName.uppercase())
        if (mode.isRoundBased) {
            formatSb.append(" · RONDA ")
            formatSb.append(scoreboardSnap.currentRound)
            formatSb.append(" (A ")
            formatSb.append(scoreboardSnap.roundsToWin)
            formatSb.append(") · ")
        } else {
            formatSb.append(" · LÍMITE ")
            formatSb.append(scoreboardSnap.killLimit)
            formatSb.append(" · ")
        }
        if (mins < 10) formatSb.append('0')
        formatSb.append(mins)
        formatSb.append(':')
        if (secs < 10) formatSb.append('0')
        formatSb.append(secs)
        scoreboardHeaderView.text = formatSb.toString()

        if (mode.allowsTeams) {
            val prefix = if (mode.isRoundBased) "RONDAS " else ""
            scoreboardSummaryView.text =
                "${prefix}ALPHA ${scoreboardSnap.alphaScore}  ·  ${scoreboardSnap.bravoScore} BRAVO   |   " +
                "TÚ: ${networkManager.localKills}B / ${networkManager.localDeaths}M"
        } else {
            scoreboardSummaryView.text =
                "TU MARCADOR: ${networkManager.localKills} bajas · ${networkManager.localDeaths} muertes"
        }

        val count = scoreboardSnap.entryCount.coerceIn(0, LanProtocol.MAX_SCOREBOARD_PLAYERS)
        sortScoreboardEntries(count)

        val localId = networkManager.localPlayerId
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE

        for (i in 0 until LanProtocol.MAX_SCOREBOARD_PLAYERS) {
            val row = rowViews[i]
            if (i >= count) {
                row.root.visibility = View.GONE
                continue
            }
            val e = scoreboardSnap.entries[sortedIndices[i]]
            val isLocal = e.playerId == localId
            row.root.visibility = View.VISIBLE
            row.root.setBackgroundColor(
                if (isLocal) Color.rgb(30, 32, 66) else Color.rgb(19, 20, 28)
            )

            formatSb.setLength(0)
            appendPlayerTag(e.playerId, localId, isOffline)
            if (!isLocal) {
                formatSb.append(" (ID ")
                formatSb.append(e.playerId)
                formatSb.append(')')
            }
            row.playerView.text = formatSb.toString()
            row.playerView.setTextColor(
                if (isLocal) Color.rgb(168, 224, 255) else Color.rgb(235, 240, 250)
            )

            if (mode.allowsTeams) {
                if (e.team == GameMode.TEAM_BRAVO) {
                    row.teamView.text = "BRV"
                    row.teamView.setTextColor(Color.rgb(245, 130, 125))
                } else {
                    row.teamView.text = "ALF"
                    row.teamView.setTextColor(Color.rgb(142, 168, 255))
                }
            } else {
                row.teamView.text = "FFA"
                row.teamView.setTextColor(Color.rgb(156, 168, 194))
            }

            row.killsView.text = e.kills.toString()
            row.deathsView.text = e.deaths.toString()

            val wName = WeaponCatalog.displayNameForIndex(e.weaponIndex)
            formatSb.setLength(0)
            when {
                mode.isRoundBased && (e.lifeState == PlayerLifeState.ELIMINATED.code || !e.alive) -> {
                    formatSb.append("ELIM · ")
                    formatSb.append(wName)
                    row.statusView.setTextColor(Color.rgb(245, 118, 112))
                }
                mode.isRoundBased && e.lifeState == PlayerLifeState.KNOCKED.code -> {
                    if (e.revivePct > 0) {
                        formatSb.append("REAN ")
                        formatSb.append(e.revivePct)
                        formatSb.append("% · ")
                        formatSb.append(wName)
                        row.statusView.setTextColor(Color.rgb(142, 224, 255))
                    } else {
                        formatSb.append("DERR ")
                        formatSb.append((100 - e.bleedPct).coerceIn(0, 100))
                        formatSb.append("% · ")
                        formatSb.append(wName)
                        row.statusView.setTextColor(Color.rgb(245, 184, 86))
                    }
                }
                !e.alive -> {
                    formatSb.append("RESPAWN · ")
                    formatSb.append(wName)
                    row.statusView.setTextColor(Color.rgb(245, 130, 125))
                }
                e.shieldActive -> {
                    formatSb.append("ESCUDO · ")
                    formatSb.append(wName)
                    row.statusView.setTextColor(Color.rgb(156, 232, 255))
                }
                else -> {
                    formatSb.append(wName)
                    row.statusView.setTextColor(Color.rgb(176, 190, 218))
                }
            }
            row.statusView.text = formatSb.toString()
        }
    }

    private fun sortScoreboardEntries(count: Int) {
        for (i in 0 until count) {
            sortedIndices[i] = i
        }
        // Ordenación por inserción sin asignaciones: más bajas primero, menos muertes desempata
        for (i in 1 until count) {
            val key = sortedIndices[i]
            val ke = scoreboardSnap.entries[key]
            var j = i - 1
            while (j >= 0) {
                val ce = scoreboardSnap.entries[sortedIndices[j]]
                val better = ke.kills > ce.kills || (ke.kills == ce.kills && ke.deaths < ce.deaths)
                if (!better) break
                sortedIndices[j + 1] = sortedIndices[j]
                j--
            }
            sortedIndices[j + 1] = key
        }
    }

    private fun appendPlayerTag(playerId: Int, localId: Int, isOffline: Boolean) {
        when {
            playerId == localId -> formatSb.append("Tú")
            isOffline && playerId == 1 -> formatSb.append("Bot Arena")
            playerId >= 0 -> {
                formatSb.append("Jugador #")
                formatSb.append(playerId)
            }
            else -> formatSb.append("Arena")
        }
    }
}
