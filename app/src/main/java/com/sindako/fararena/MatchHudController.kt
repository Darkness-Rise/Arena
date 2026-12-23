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
        if (renderer != null) {
            val slotTag = WeaponSlot.fromIndex(renderer.hudActiveSlot).shortTag
            if (renderer.hudIsMelee) {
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
        if (hp <= 0) {
            hpTextView.text = "HP: 0 (Respawn...)"
            hpTextView.setTextColor(Color.rgb(245, 108, 102))
        } else {
            hpTextView.text = "HP: $hp"
            hpTextView.setTextColor(
                if (hp <= 25) Color.rgb(245, 152, 86) else Color.rgb(122, 232, 148)
            )
        }

        val shieldOn = hp > 0 && networkManager.localShieldActive && networkManager.localShieldRemainingMs > 0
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
        val mins = totalSec / 60
        val secs = totalSec % 60
        val secStr = if (secs < 10) "0$secs" else "$secs"
        val minStr = if (mins < 10) "0$mins" else "$mins"
        timerTextView.text = "$minStr:$secStr"

        val mode = networkManager.gameMode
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
            modeScoreTextView.text = "ALPHA ${networkManager.alphaScore} - ${networkManager.bravoScore} BRAVO"
        } else {
            teamBadgeTextView.visibility = View.GONE
            modeScoreTextView.text = "FFA · ${networkManager.localKills}/${networkManager.killLimit}"
        }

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
        formatSb.append(" · LÍMITE ")
        formatSb.append(scoreboardSnap.killLimit)
        formatSb.append(" · ")
        if (mins < 10) formatSb.append('0')
        formatSb.append(mins)
        formatSb.append(':')
        if (secs < 10) formatSb.append('0')
        formatSb.append(secs)
        scoreboardHeaderView.text = formatSb.toString()

        if (mode.allowsTeams) {
            scoreboardSummaryView.text =
                "ALPHA ${scoreboardSnap.alphaScore}  ·  ${scoreboardSnap.bravoScore} BRAVO   |   " +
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
