package com.sindako.fararena

import android.annotation.TargetApi
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.sindako.fararena.network.LanProtocol

/**
 * Controlador del HUD minimalista en partida (`API 19`, cero asignaciones por frame).
 *
 * - Superior izquierda: botón de pausa (engranaje), ping LAN throttled (750 ms) con color
 *   semántico y lista dinámica de aliados reales (máx. 3, sin slots vacíos ni IA; oculta en FFA).
 * - Superior centro: reloj (`MM:SS`) y marcador compacto con interacción Hold-to-View que
 *   muestra la tabla de puntuación sin bloquear movimiento ni disparo.
 * - Inferior centro: barra horizontal de HP con valor numérico centrado (`100 HP`).
 */
class MatchHudController(
    private val activity: Activity,
    rootView: View,
    private val networkManager: NetworkManager,
    @Suppress("UNUSED_PARAMETER")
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

    private class AllyRowViews(
        val root: LinearLayout,
        val nameView: TextView,
        val armorTrackView: View,
        val armorFillDrawable: ClipDrawable,
        val hpFillDrawable: ClipDrawable,
        val stateView: TextView,
        var lastColorBucket: Int = -1,
        var lastLevel: Int = -1,
        var lastArmorLevel: Int = -1,
        var lastArmorTrackAlpha: Float = -1f
    )

    private class KillFeedSlot(
        val chars: CharArray = CharArray(KILL_FEED_MAX_CHARS),
        var charLen: Int = 0,
        var active: Boolean = false,
        var dirty: Boolean = false,
        var expireAtMs: Long = 0L,
        var lastAlphaQuant: Int = -1
    )

    // Superior izquierda: ping + aliados dinámicos
    private val pingTextView: TextView = rootView.findViewById(R.id.tv_hud_ping)
    private val squadContainer: LinearLayout = rootView.findViewById(R.id.ll_hud_squad)
    private val allyRows: Array<AllyRowViews>

    // Superior centro: reloj + marcador + Hold-to-View
    private val topCenterBar: LinearLayout = rootView.findViewById(R.id.ll_hud_top_center)
    private val timerTextView: TextView = rootView.findViewById(R.id.tv_hud_timer)
    private val modeScoreTextView: TextView = rootView.findViewById(R.id.tv_hud_mode_score)
    private val teamScoreContainer: LinearLayout = rootView.findViewById(R.id.ll_hud_team_score)
    private val roundTagView: TextView = rootView.findViewById(R.id.tv_hud_round_tag)
    private val scoreAllyView: TextView = rootView.findViewById(R.id.tv_hud_score_ally)
    private val scoreEnemyView: TextView = rootView.findViewById(R.id.tv_hud_score_enemy)

    // Inferior centro: barras segmentadas de blindaje (5x50 = 250) + barra horizontal de vida (200 HP) + escudo
    private val armorSegmentsContainer: LinearLayout = rootView.findViewById(R.id.ll_hud_armor_segments)
    private val armorFillDrawables: Array<ClipDrawable> = arrayOf(
        bindClipDrawable(rootView.findViewById(R.id.v_hud_armor_fill_0)),
        bindClipDrawable(rootView.findViewById(R.id.v_hud_armor_fill_1)),
        bindClipDrawable(rootView.findViewById(R.id.v_hud_armor_fill_2)),
        bindClipDrawable(rootView.findViewById(R.id.v_hud_armor_fill_3)),
        bindClipDrawable(rootView.findViewById(R.id.v_hud_armor_fill_4))
    )
    private val lastArmorSegLevels: IntArray = IntArray(PlayerState.MAX_ARMOR_PLATES) { -1 }
    private var lastArmorVisible: Int = -1
    private val hpFillView: View = rootView.findViewById(R.id.v_hud_hp_fill)
    private val hpFillDrawable: ClipDrawable = bindClipDrawable(hpFillView)
    private val hpTextView: TextView = rootView.findViewById(R.id.tv_hud_hp)
    private val ammoTextView: TextView = rootView.findViewById(R.id.tv_hud_ammo)
    private val shieldTextView: TextView = rootView.findViewById(R.id.tv_hud_shield)

    private fun bindClipDrawable(view: View): ClipDrawable {
        val cd = view.background.mutate() as ClipDrawable
        view.background = cd
        return cd
    }

    // Elementos contextuales / secundarios
    private val fpsTextView: TextView = rootView.findViewById(R.id.tv_hud_fps)
    private val netDebugTextView: TextView = rootView.findViewById(R.id.tv_hud_net_debug)
    private val skillIconView: SkillHudIconView = rootView.findViewById(R.id.v_hud_skill_icon)
    private val masteryBadgeTextView: TextView = rootView.findViewById(R.id.tv_hud_mastery_badge)
    private val toastAlertTextView: TextView = rootView.findViewById(R.id.tv_hud_toast_alert)
    private val killFeedContainer: LinearLayout = rootView.findViewById(R.id.ll_hud_killfeed)
    private val killFeedRowViews: Array<TextView>
    private val roundBannerView: TextView = rootView.findViewById(R.id.tv_hud_round_banner)

    // Barra compacta de espectador por equipo (< / >)
    private val spectatorBar: View = rootView.findViewById(R.id.ll_hud_spectator_bar)
    private val spectatorPrevBtn: Button = rootView.findViewById(R.id.btn_spectator_prev)
    private val spectatorNextBtn: Button = rootView.findViewById(R.id.btn_spectator_next)
    private val spectatorLabelView: TextView = rootView.findViewById(R.id.tv_spectator_label)
    private var lastSpecVisible: Int = View.GONE
    private var lastSpecTargetId: Int = Int.MIN_VALUE
    private var lastSpecHp: Int = -1
    private var lastSpecKnocked: Boolean = false
    private var lastSpecFreeCam: Boolean = false
    private var lastSpecHasAllies: Boolean = false

    // Tabla de puntuación (Hold-to-View, no bloquea el HUD táctil)
    private val scoreboardOverlay: View = rootView.findViewById(R.id.scoreboard_overlay)
    private val scoreboardHeaderView: TextView = rootView.findViewById(R.id.tv_scoreboard_header)
    private val scoreboardSummaryView: TextView = rootView.findViewById(R.id.tv_scoreboard_team_summary)
    private val scoreboardCloseBtn: Button = rootView.findViewById(R.id.btn_scoreboard_close)
    private val rowsContainer: LinearLayout = rootView.findViewById(R.id.scoreboard_rows_container)

    // Filtros de color preasignados (cero allocations en cambios de estado de HP)
    private val filterGood = PorterDuffColorFilter(COLOR_HP_GOOD, PorterDuff.Mode.SRC_IN)
    private val filterWarn = PorterDuffColorFilter(COLOR_HP_WARN, PorterDuff.Mode.SRC_IN)
    private val filterCrit = PorterDuffColorFilter(COLOR_HP_CRIT, PorterDuff.Mode.SRC_IN)
    private val filterKnocked = PorterDuffColorFilter(COLOR_KNOCKED, PorterDuff.Mode.SRC_IN)
    private val filterRevive = PorterDuffColorFilter(COLOR_REVIVE, PorterDuff.Mode.SRC_IN)
    private val filterShield = PorterDuffColorFilter(COLOR_SHIELD, PorterDuff.Mode.SRC_IN)

    // Buffers preasignados para texto numérico (cero allocations por frame)
    private val pingChars: CharArray = CharArray(12)
    private val timerChars: CharArray = CharArray(5)
    private val hpChars: CharArray = CharArray(10)
    private val ammoChars: CharArray = CharArray(14)
    private val roundChars: CharArray = CharArray(5)
    private val scoreBufA: CharArray = CharArray(24)
    private val scoreBufB: CharArray = CharArray(24)
    private val formatSb: StringBuilder = StringBuilder(256)

    private val scoreboardSnap: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val killFeedScratch: Array<LanProtocol.KillEventMessage> =
        Array(NetworkManager.MAX_KILL_FEED) { LanProtocol.KillEventMessage() }
    private val killFeedSlots: Array<KillFeedSlot> =
        Array(NetworkManager.MAX_KILL_FEED) { KillFeedSlot() }
    private val seenKillSeqs: IntArray = IntArray(NetworkManager.MAX_KILL_FEED * 2)
    private var seenKillCount: Int = 0
    private var seenKillHead: Int = 0
    private var lastKillFeedContainerVis: Int = View.GONE
    private val headshotSuffix: String
    private val sortedIndices: IntArray = IntArray(LanProtocol.MAX_SCOREBOARD_PLAYERS)
    private val squadIds: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadHps: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadStates: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadBleeds: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadRevives: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadArmors: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val squadPlateCounts: IntArray = IntArray(TeamMatchController.MAX_TEAM_SIZE)
    private val rowViews: Array<ScoreboardRowViews>

    private var showNetDebug: Boolean = false
    private var showFps: Boolean = SettingsPrefs.DEFAULT_SHOW_FPS
    private var lastFpsUpdateMs: Long = 0L
    private var lastDisplayedFps: Int = -1
    private var killfeedFormat: Int = SettingsPrefs.DEFAULT_KILLFEED_FORMAT
    private var showPlateCounter: Boolean = SettingsPrefs.DEFAULT_SHOW_PLATE_COUNTER
    private var showSkillCooldownHud: Boolean = SettingsPrefs.DEFAULT_SHOW_SKILL_COOLDOWN_HUD
    private var showWeaponMasteryAlert: Boolean = SettingsPrefs.DEFAULT_SHOW_WEAPON_MASTERY_ALERT
    private var showActiveSkillNotice: Boolean = SettingsPrefs.DEFAULT_SHOW_ACTIVE_SKILL_NOTICE
    private var hudFontScaleFactor: Float = 1.0f
    private var lastAppliedFontScale: Float = -1f
    private var lastReloadBlockedSeq: Int = 0
    private var lastSkillActivatedSeq: Int = 0
    private var toastExpireAtMs: Long = 0L
    private var lastToastVisible: Int = View.GONE
    private var lastSkillStatusVis: Int = View.GONE
    private var lastMasteryVis: Int = View.GONE
    private var scoreboardOpen: Boolean = false
    private var scoreboardHoldPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var lastScoreboardVersion: Int = -1
    private var lastScoreboardSec: Int = -1
    private var lastKillFeedVersion: Int = -1
    private var lastShieldTenths: Int = -1
    private var lastPingUpdateMs: Long = 0L
    private var lastPingValue: Int = Int.MIN_VALUE
    private var lastPingRole: NetworkManager.Role? = null
    private var lastTimerSec: Int = -1
    private var lastTimerPrep: Boolean = false
    private var lastHpColorBucket: Int = -1
    private var lastHpLevel: Int = -1
    private var lastHpDisplayed: Int = -1
    private var lastHpModeKey: Int = -1
    private var lastAmmoCurrent: Int = Int.MIN_VALUE
    private var lastAmmoReserve: Int = Int.MIN_VALUE
    private var lastAmmoMelee: Boolean = false
    private var lastAmmoVisible: Int = -1
    private var lastAmmoColorBucket: Int = -1
    private var lastScoreKeyA: Int = Int.MIN_VALUE
    private var lastScoreKeyB: Int = Int.MIN_VALUE
    private var lastScoreModeFlag: Int = -1
    private var lastRoundNumber: Int = Int.MIN_VALUE

    init {
        val density = activity.resources.displayMetrics.density
        val rowPadV = (5f * density + 0.5f).toInt()
        val rowMarginBottom = (3f * density + 0.5f).toInt()

        // Precrear exactamente MAX_ALLIES (3) filas compactas reutilizables para aliados reales
        allyRows = Array(MAX_ALLIES) {
            createAllyRow(density)
        }

        // Pool fijo de filas del killfeed (ring buffer, cero allocations por baja ni por frame)
        killFeedRowViews = Array(NetworkManager.MAX_KILL_FEED) {
            createKillFeedRow(density)
        }
        headshotSuffix = resolveHeadshotSuffix(killFeedRowViews[0].paint)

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

        // Hold-to-View: mantener presionado reloj/marcador abre scoreboard; soltar lo cierra al instante
        scoreboardCloseBtn.visibility = View.GONE
        setupScoreboardHoldListener()
        scoreboardCloseBtn.setOnClickListener { hideScoreboard() }
    }

    private fun createKillFeedRow(density: Float): TextView {
        val padH = (6f * density + 0.5f).toInt()
        val padV = (2f * density + 0.5f).toInt()
        val marginBot = (2f * density + 0.5f).toInt()
        return TextView(activity).apply {
            setBackgroundColor(COLOR_KILLFEED_BG)
            setTextColor(COLOR_KILLFEED_TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setSingleLine(true)
            setPadding(padH, padV, padH, padV)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isClickable = false
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = marginBot
            }
            visibility = View.GONE
        }.also {
            killFeedContainer.addView(it)
        }
    }

    private fun resolveHeadshotSuffix(basePaint: Paint): String {
        return if (canRenderGlyph(basePaint, SKULL_EMOJI)) {
            HEADSHOT_SUFFIX_EMOJI
        } else {
            HEADSHOT_SUFFIX_FALLBACK
        }
    }

    private fun canRenderGlyph(basePaint: Paint, glyph: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return hasGlyphApi23(basePaint, glyph)
        }
        val probePaint = Paint(basePaint).apply {
            textSize = 20f
            color = Color.WHITE
            alpha = 255
        }
        if (probePaint.measureText(glyph) <= 0f) {
            return false
        }
        var glyphBmp: Bitmap? = null
        var tofuBmp: Bitmap? = null
        return try {
            val size = 32
            glyphBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            tofuBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(glyphBmp)
            canvas.drawText(glyph, 2f, 24f, probePaint)
            canvas.setBitmap(tofuBmp)
            canvas.drawText(NOTDEF_PROBE, 2f, 24f, probePaint)

            val total = size * size
            val glyphPixels = IntArray(total)
            val tofuPixels = IntArray(total)
            glyphBmp.getPixels(glyphPixels, 0, size, 0, 0, size, size)
            tofuBmp.getPixels(tofuPixels, 0, size, 0, 0, size, size)

            var hasVisiblePixel = false
            var differsFromTofu = false
            for (i in 0 until total) {
                val gp = glyphPixels[i]
                if ((gp ushr 24) != 0) {
                    hasVisiblePixel = true
                }
                if (gp != tofuPixels[i]) {
                    differsFromTofu = true
                }
                if (hasVisiblePixel && differsFromTofu) {
                    return true
                }
            }
            false
        } catch (_: Throwable) {
            false
        } finally {
            glyphBmp?.recycle()
            tofuBmp?.recycle()
        }
    }

    @TargetApi(Build.VERSION_CODES.M)
    private fun hasGlyphApi23(paint: Paint, glyph: String): Boolean {
        return paint.hasGlyph(glyph)
    }

    private fun createAllyRow(density: Float): AllyRowViews {
        val padH = (6f * density + 0.5f).toInt()
        val padV = (3f * density + 0.5f).toInt()
        val marginBot = (3f * density + 0.5f).toInt()
        val barW = (52f * density + 0.5f).toInt()
        val armorBarH = (2f * density + 0.5f).toInt()
        val armorGap = (1f * density + 0.5f).toInt()
        val barH = (4f * density + 0.5f).toInt()
        val barMarginL = (6f * density + 0.5f).toInt()
        val stateMarginL = (5f * density + 0.5f).toInt()
        val barPad = (1f * density + 0.5f).toInt()

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_hud_capsule)
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = marginBot
            }
            visibility = View.GONE
        }

        val nameTv = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.rgb(228, 236, 252))
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val barsCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                barW,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = barMarginL
            }
        }

        val armorTrack = FrameLayout(activity).apply {
            setBackgroundColor(COLOR_ALLY_ARMOR_TRACK)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                armorBarH
            ).apply {
                bottomMargin = armorGap
            }
        }
        val armorFillView = View(activity).apply {
            setBackgroundResource(R.drawable.bg_hud_armor_fill)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val armorClipDrawable = armorFillView.background.mutate() as ClipDrawable
        armorFillView.background = armorClipDrawable
        armorTrack.addView(armorFillView)

        val barTrack = FrameLayout(activity).apply {
            setBackgroundResource(R.drawable.bg_hud_hp_track)
            setPadding(barPad, barPad, barPad, barPad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                barH
            )
        }
        val barFillView = View(activity).apply {
            setBackgroundResource(R.drawable.bg_hud_hp_fill)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val clipDrawable = barFillView.background.mutate() as ClipDrawable
        barFillView.background = clipDrawable
        barTrack.addView(barFillView)

        barsCol.addView(armorTrack)
        barsCol.addView(barTrack)

        val stateTv = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = stateMarginL
            }
        }

        row.addView(nameTv)
        row.addView(barsCol)
        row.addView(stateTv)
        squadContainer.addView(row)
        return AllyRowViews(row, nameTv, armorTrack, armorClipDrawable, clipDrawable, stateTv)
    }

    private fun setupScoreboardHoldListener() {
        topCenterBar.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val idx = event.actionIndex
                    if (scoreboardHoldPointerId == MotionEvent.INVALID_POINTER_ID) {
                        scoreboardHoldPointerId = event.getPointerId(idx)
                        view.isPressed = true
                        showScoreboard()
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == scoreboardHoldPointerId) {
                        scoreboardHoldPointerId = MotionEvent.INVALID_POINTER_ID
                        view.isPressed = false
                        hideScoreboard()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (scoreboardHoldPointerId != MotionEvent.INVALID_POINTER_ID) {
                        scoreboardHoldPointerId = MotionEvent.INVALID_POINTER_ID
                        view.isPressed = false
                        hideScoreboard()
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun createRowCell(weight: Float, gravity: Int, bold: Boolean): TextView {
        return TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            this.gravity = gravity
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(Color.rgb(228, 236, 255))
            if (bold) {
                setTypeface(typeface, Typeface.BOLD)
            }
            setSingleLine(true)
        }
    }

    fun setShowNetDebug(show: Boolean) {
        showNetDebug = show
        netDebugTextView.visibility = if (show) View.VISIBLE else View.GONE
    }

    fun setShowFps(show: Boolean) {
        showFps = show
        fpsTextView.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            lastFpsUpdateMs = 0L
            lastDisplayedFps = -1
        }
    }

    fun applyHudSettings(
        killfeedFormat: Int,
        showPlateCounter: Boolean,
        @Suppress("UNUSED_PARAMETER") showReloadBlockedAlert: Boolean = false,
        showSkillCooldownHud: Boolean,
        showWeaponMasteryAlert: Boolean,
        showActiveSkillNotice: Boolean,
        hudFontScaleCode: Int
    ) {
        val nextKf = killfeedFormat.coerceIn(SettingsPrefs.KILLFEED_NARRATIVE, SettingsPrefs.KILLFEED_HIDDEN)
        if (nextKf != this.killfeedFormat) {
            this.killfeedFormat = nextKf
            clearKillFeedPool()
            lastKillFeedVersion = -1
        }
        this.showPlateCounter = showPlateCounter
        this.showSkillCooldownHud = showSkillCooldownHud
        this.showWeaponMasteryAlert = showWeaponMasteryAlert
        this.showActiveSkillNotice = showActiveSkillNotice
        hudFontScaleFactor = SettingsPrefs.hudFontScaleFactor(hudFontScaleCode)
        if (hudFontScaleFactor != lastAppliedFontScale) {
            lastAppliedFontScale = hudFontScaleFactor
            val s = hudFontScaleFactor
            hpTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * s)
            ammoTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * s)
            timerTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * s)
            modeScoreTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * s)
            fpsTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f * s)
            masteryBadgeTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f * s)
            toastAlertTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * s)
            for (i in killFeedRowViews.indices) {
                killFeedRowViews[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f * s)
            }
        }
        if (!showPlateCounter) {
            lastArmorVisible = View.GONE
            armorSegmentsContainer.visibility = View.GONE
        }
        if (!showSkillCooldownHud) {
            lastSkillStatusVis = View.GONE
            skillIconView.visibility = View.GONE
        }
        if (!showWeaponMasteryAlert) {
            lastMasteryVis = View.GONE
            masteryBadgeTextView.visibility = View.GONE
        }
    }

    fun isScoreboardVisible(): Boolean = scoreboardOpen

    fun showScoreboard() {
        if (scoreboardOpen) return
        scoreboardOpen = true
        scoreboardOverlay.visibility = View.VISIBLE
        lastScoreboardVersion = -1
        renderScoreboardTable()
        onScoreboardVisibilityChanged(true)
    }

    fun hideScoreboard() {
        scoreboardHoldPointerId = MotionEvent.INVALID_POINTER_ID
        topCenterBar.isPressed = false
        if (!scoreboardOpen) return
        scoreboardOpen = false
        scoreboardOverlay.visibility = View.GONE
        onScoreboardVisibilityChanged(false)
    }

    fun update(renderer: GameRenderer?) {
        val nowMs = SystemClock.elapsedRealtime()
        val mode = networkManager.gameMode
        val lifeState = networkManager.localLifeState
        val isKnocked = mode.isRoundBased && lifeState == PlayerLifeState.KNOCKED.code
        val isEliminated = mode.isRoundBased && lifeState == PlayerLifeState.ELIMINATED.code
        val hp = networkManager.localHp.coerceIn(0, PlayerState.MAX_HP)
        val shieldOn = !isKnocked && !isEliminated && hp > 0 &&
            networkManager.matchPhase == MatchState.PHASE_ACTIVE &&
            networkManager.localShieldActive && networkManager.localShieldRemainingMs > 0

        updatePingIndicator(nowMs)
        updateBottomHpBar(hp, isKnocked, isEliminated, shieldOn)
        updateAmmoCounter(renderer, mode, hp, isKnocked, isEliminated)
        updateTopCenterClockAndScore(mode)
        updateAlliesStack(mode)
        if (!mode.isRoundBased || isKnocked || isEliminated || hp <= 0 ||
            networkManager.matchPhase != MatchState.PHASE_ACTIVE || !networkManager.canReviveTeammate
        ) {
            networkManager.setLocalReviveHeld(false)
        }
        updateSpectatorBar(renderer)
        updateRoundBanner(mode, isKnocked, isEliminated)
        updateSkillAndAlerts(renderer, nowMs, hp, isKnocked, isEliminated)

        if (showFps && renderer != null && (nowMs - lastFpsUpdateMs) >= FPS_UI_REFRESH_MS) {
            lastFpsUpdateMs = nowMs
            val fps = renderer.hudMeasuredFps.coerceIn(0, MAX_FPS_LABEL)
            if (fps != lastDisplayedFps) {
                lastDisplayedFps = fps
                fpsTextView.text = FPS_LABELS[fps]
            }
        }

        if (showNetDebug) {
            val jitterInt = networkManager.jitterMs.toInt()
            val jitterDec = ((networkManager.jitterMs - jitterInt) * 10f).toInt().coerceIn(0, 9)
            formatSb.setLength(0)
            formatSb.append("RTT ")
            formatSb.append(networkManager.rttMs)
            formatSb.append(" ms · J ")
            formatSb.append(jitterInt)
            formatSb.append('.')
            formatSb.append(jitterDec)
            formatSb.append(" · D ")
            formatSb.append(networkManager.droppedPackets)
            formatSb.append(" · I ")
            formatSb.append(networkManager.getInterpDelayMs())
            formatSb.append(" ms · ")
            if (networkManager.isOnlineMode) {
                formatSb.append("ONLINE ")
                formatSb.append(networkManager.activeRoomCode)
            } else {
                formatSb.append("LAN")
            }
            netDebugTextView.text = formatSb.toString()
        }

        if (killfeedFormat == SettingsPrefs.KILLFEED_HIDDEN) {
            if (lastKillFeedContainerVis != View.GONE) {
                clearKillFeedPool()
            }
        } else {
            val kfVer = networkManager.killFeedVersion
            if (kfVer != lastKillFeedVersion) {
                val resetFeed = kfVer < lastKillFeedVersion
                lastKillFeedVersion = kfVer
                ingestKillFeed(nowMs, resetFeed)
            }
            updateKillFeedExpiry(nowMs)
        }

        if (scoreboardOpen) {
            val totalSec = networkManager.remainingRoundSeconds.coerceAtLeast(0)
            val sbVer = networkManager.scoreboardVersion
            if (sbVer != lastScoreboardVersion || totalSec != lastScoreboardSec) {
                lastScoreboardVersion = sbVer
                lastScoreboardSec = totalSec
                renderScoreboardTable()
            }
        }
    }

    /**
     * Actualiza el ping LAN con cadencia controlada (`PING_REFRESH_MS`) reutilizando `pingChars`.
     */
    private fun updatePingIndicator(nowMs: Long) {
        if (lastPingUpdateMs != 0L && (nowMs - lastPingUpdateMs) < PING_REFRESH_MS) {
            return
        }
        lastPingUpdateMs = nowMs

        val role = networkManager.role
        val rtt = networkManager.rttMs
        if (role == lastPingRole && rtt == lastPingValue) return
        lastPingRole = role
        lastPingValue = rtt

        when (role) {
            NetworkManager.Role.OFFLINE -> {
                pingChars[0] = 'L'; pingChars[1] = 'A'; pingChars[2] = 'N'
                pingTextView.setText(pingChars, 0, 3)
                pingTextView.setTextColor(COLOR_PING_NEUTRAL)
            }
            NetworkManager.Role.HOST -> {
                pingChars[0] = '0'; pingChars[1] = ' '; pingChars[2] = 'm'; pingChars[3] = 's'
                pingTextView.setText(pingChars, 0, 4)
                pingTextView.setTextColor(COLOR_PING_GOOD)
            }
            NetworkManager.Role.CLIENT -> {
                if (rtt <= 0) {
                    pingChars[0] = '-'; pingChars[1] = '-'; pingChars[2] = ' '; pingChars[3] = 'm'; pingChars[4] = 's'
                    pingTextView.setText(pingChars, 0, 5)
                    pingTextView.setTextColor(COLOR_PING_NEUTRAL)
                } else {
                    val safeRtt = if (rtt > 999) 999 else rtt
                    var pos = writeIntChars(pingChars, 0, safeRtt)
                    pingChars[pos++] = ' '
                    pingChars[pos++] = 'm'
                    pingChars[pos++] = 's'
                    pingTextView.setText(pingChars, 0, pos)
                    pingTextView.setTextColor(
                        when {
                            safeRtt < 60 -> COLOR_PING_GOOD
                            safeRtt <= 120 -> COLOR_PING_WARN
                            else -> COLOR_PING_BAD
                        }
                    )
                }
            }
        }
    }

    private fun updateBottomHpBar(hp: Int, isKnocked: Boolean, isEliminated: Boolean, shieldOn: Boolean) {
        val armor = networkManager.localArmor.coerceIn(0, PlayerState.MAX_ARMOR)
        val armorVis = if (!showPlateCounter || isEliminated || isKnocked || hp <= 0) View.GONE else View.VISIBLE
        if (lastArmorVisible != armorVis) {
            lastArmorVisible = armorVis
            armorSegmentsContainer.visibility = armorVis
        }
        if (armorVis == View.VISIBLE) {
            for (s in 0 until PlayerState.MAX_ARMOR_PLATES) {
                val segStart = s * PlayerState.ARMOR_PLATE_VALUE
                val segRaw = (armor - segStart).coerceIn(0, PlayerState.ARMOR_PLATE_VALUE)
                val segLevel = (segRaw * 10000) / PlayerState.ARMOR_PLATE_VALUE
                if (lastArmorSegLevels[s] != segLevel) {
                    lastArmorSegLevels[s] = segLevel
                    armorFillDrawables[s].level = segLevel
                }
            }
        }

        if (shieldOn) {
            val tenths = ((networkManager.localShieldRemainingMs + 99) / 100).coerceAtLeast(1)
            if (shieldTextView.visibility != View.VISIBLE || lastShieldTenths != tenths) {
                lastShieldTenths = tenths
                shieldTextView.visibility = View.VISIBLE
                formatSb.setLength(0)
                formatSb.append("ESCUDO ")
                formatSb.append(tenths / 10)
                formatSb.append('.')
                formatSb.append(tenths % 10)
                formatSb.append('s')
                shieldTextView.text = formatSb.toString()
            }
        } else if (shieldTextView.visibility != View.GONE) {
            lastShieldTenths = -1
            shieldTextView.visibility = View.GONE
        }

        val modeKey: Int
        val displayVal: Int
        val level: Int
        val bucket: Int
        when {
            isEliminated -> {
                modeKey = 3; displayVal = 0; level = 0; bucket = BUCKET_CRIT
            }
            isKnocked -> {
                val revPct = networkManager.localRevivePct.coerceIn(0, 100)
                if (revPct > 0) {
                    modeKey = 2; displayVal = revPct; level = revPct * 100; bucket = BUCKET_REVIVE
                } else {
                    val rawDowned = networkManager.localDownedHp
                    val downedHpInt = if (rawDowned > 0f) {
                        val trunc = rawDowned.toInt()
                        (if (rawDowned > trunc.toFloat()) trunc + 1 else trunc)
                            .coerceIn(0, PlayerLifeState.KNOCKED_MAX_HP)
                    } else {
                        hp.coerceIn(0, PlayerLifeState.KNOCKED_MAX_HP)
                    }
                    modeKey = 1
                    displayVal = downedHpInt
                    level = ((downedHpInt * 10000) / PlayerLifeState.KNOCKED_MAX_HP).coerceIn(0, 10000)
                    bucket = BUCKET_KNOCKED
                }
            }
            else -> {
                modeKey = 0; displayVal = hp; level = ((hp * 10000) / PlayerState.MAX_HP).coerceIn(0, 10000)
                bucket = when {
                    shieldOn -> BUCKET_SHIELD
                    hp <= 50 -> BUCKET_CRIT
                    hp <= 100 -> BUCKET_WARN
                    else -> BUCKET_GOOD
                }
            }
        }

        if (level != lastHpLevel) {
            lastHpLevel = level
            hpFillDrawable.level = level
        }
        if (bucket != lastHpColorBucket) {
            lastHpColorBucket = bucket
            hpFillDrawable.colorFilter = filterForBucket(bucket)
        }
        if (modeKey != lastHpModeKey || displayVal != lastHpDisplayed) {
            lastHpModeKey = modeKey
            lastHpDisplayed = displayVal
            when (modeKey) {
                3 -> hpTextView.text = "ELIMINADO"
                2 -> {
                    formatSb.setLength(0)
                    formatSb.append("REAN ")
                    formatSb.append(displayVal)
                    formatSb.append('%')
                    hpTextView.text = formatSb.toString()
                }
                1 -> {
                    formatSb.setLength(0)
                    formatSb.append("DERRIBADO ")
                    formatSb.append(displayVal)
                    formatSb.append('/')
                    formatSb.append(PlayerLifeState.KNOCKED_MAX_HP)
                    hpTextView.text = formatSb.toString()
                }
                else -> {
                    var pos = writeIntChars(hpChars, 0, displayVal)
                    hpChars[pos++] = ' '
                    hpChars[pos++] = 'H'
                    hpChars[pos++] = 'P'
                    hpTextView.setText(hpChars, 0, pos)
                }
            }
        }
    }

    /**
     * Actualiza el contador compacto de munición (`cargador / reserva`) junto a la barra de 200 HP.
     * Reutiliza `ammoChars` y solo muta la vista cuando cambia algún valor (cero asignaciones).
     */
    private fun updateAmmoCounter(
        renderer: GameRenderer?,
        mode: GameMode,
        hp: Int,
        isKnocked: Boolean,
        isEliminated: Boolean
    ) {
        val showAmmo = renderer != null && !isEliminated && !isKnocked && hp > 0
        val visFlag = if (showAmmo) 1 else 0
        if (visFlag != lastAmmoVisible) {
            lastAmmoVisible = visFlag
            ammoTextView.visibility = if (showAmmo) View.VISIBLE else View.GONE
        }
        if (!showAmmo || renderer == null) return

        val isMelee = renderer.hudIsMelee
        val mag = renderer.hudAmmoCurrent.coerceIn(0, 999)
        val maxMag = renderer.hudAmmoMax.coerceAtLeast(1)
        val reserve = if (mode.hasInfiniteReserveAmmo) {
            GameMode.UNLIMITED_RESERVE_AMMO
        } else {
            renderer.hudAmmoReserve
        }
        val colorBucket = when {
            isMelee -> AMMO_BUCKET_MELEE
            mag <= 0 -> AMMO_BUCKET_EMPTY
            mag * 4 <= maxMag -> AMMO_BUCKET_LOW
            else -> AMMO_BUCKET_NORMAL
        }

        if (colorBucket != lastAmmoColorBucket) {
            lastAmmoColorBucket = colorBucket
            ammoTextView.setTextColor(
                when (colorBucket) {
                    AMMO_BUCKET_EMPTY -> COLOR_AMMO_EMPTY
                    AMMO_BUCKET_LOW -> COLOR_AMMO_LOW
                    AMMO_BUCKET_MELEE -> COLOR_AMMO_MELEE
                    else -> COLOR_AMMO_NORMAL
                }
            )
        }

        if (isMelee != lastAmmoMelee || mag != lastAmmoCurrent || reserve != lastAmmoReserve) {
            lastAmmoMelee = isMelee
            lastAmmoCurrent = mag
            lastAmmoReserve = reserve
            if (isMelee) {
                ammoChars[0] = '\u221E'
                ammoTextView.setText(ammoChars, 0, 1)
            } else {
                var pos = writeIntChars(ammoChars, 0, mag)
                ammoChars[pos++] = ' '
                ammoChars[pos++] = '/'
                ammoChars[pos++] = ' '
                if (reserve < 0) {
                    ammoChars[pos++] = '\u221E'
                } else {
                    pos = writeIntChars(ammoChars, pos, reserve.coerceAtMost(9999))
                }
                ammoTextView.setText(ammoChars, 0, pos)
            }
        }
    }

    private fun updateTopCenterClockAndScore(mode: GameMode) {
        val isPrep = mode.isRoundBased && networkManager.matchPhase == MatchState.PHASE_ROUND_PREP
        if (isPrep) {
            val prepSec = ((networkManager.phaseRemainingMs + 999) / 1000).coerceAtLeast(1)
            if (!lastTimerPrep || prepSec != lastTimerSec) {
                lastTimerPrep = true
                lastTimerSec = prepSec
                formatSb.setLength(0)
                formatSb.append("PREP ")
                formatSb.append(prepSec)
                formatSb.append('s')
                timerTextView.text = formatSb.toString()
            }
        } else if (networkManager.isOfflineUnlimitedTime) {
            if (lastTimerPrep || lastTimerSec != -2) {
                lastTimerPrep = false
                lastTimerSec = -2
                timerTextView.text = "∞"
            }
        } else {
            val totalSec = networkManager.remainingRoundSeconds.coerceAtLeast(0)
            if (lastTimerPrep || totalSec != lastTimerSec) {
                lastTimerPrep = false
                lastTimerSec = totalSec
                val mins = totalSec / 60
                val secs = totalSec % 60
                timerChars[0] = ('0'.code + ((mins / 10) % 10)).toChar()
                timerChars[1] = ('0'.code + (mins % 10)).toChar()
                timerChars[2] = ':'
                timerChars[3] = ('0'.code + (secs / 10)).toChar()
                timerChars[4] = ('0'.code + (secs % 10)).toChar()
                timerTextView.setText(timerChars, 0, 5)
            }
        }

        if (mode.allowsTeams) {
            if (lastScoreModeFlag != 1) {
                lastScoreModeFlag = 1
                modeScoreTextView.visibility = View.GONE
                teamScoreContainer.visibility = View.VISIBLE
                lastScoreKeyA = Int.MIN_VALUE
                lastScoreKeyB = Int.MIN_VALUE
            }
            val isBravo = networkManager.localTeam == GameMode.TEAM_BRAVO
            val allyVal = if (mode.isRoundBased) {
                if (isBravo) networkManager.bravoWins else networkManager.alphaWins
            } else {
                if (isBravo) networkManager.bravoScore else networkManager.alphaScore
            }
            val enemyVal = if (mode.isRoundBased) {
                if (isBravo) networkManager.alphaWins else networkManager.bravoWins
            } else {
                if (isBravo) networkManager.alphaScore else networkManager.bravoScore
            }

            if (mode.isRoundBased) {
                if (roundTagView.visibility != View.VISIBLE) roundTagView.visibility = View.VISIBLE
                val roundNum = networkManager.roundNumber.coerceIn(0, 999)
                if (roundNum != lastRoundNumber) {
                    lastRoundNumber = roundNum
                    roundChars[0] = 'R'
                    val len = writeIntChars(roundChars, 1, roundNum)
                    roundTagView.setText(roundChars, 0, len)
                }
            } else if (roundTagView.visibility != View.GONE) {
                roundTagView.visibility = View.GONE
                lastRoundNumber = Int.MIN_VALUE
            }

            if (allyVal != lastScoreKeyA) {
                lastScoreKeyA = allyVal
                var pos = copyLiteral(scoreBufA, 0, "Aliados ")
                pos = writeIntChars(scoreBufA, pos, allyVal.coerceAtLeast(0))
                scoreAllyView.setText(scoreBufA, 0, pos)
            }
            if (enemyVal != lastScoreKeyB) {
                lastScoreKeyB = enemyVal
                var pos = writeIntChars(scoreBufB, 0, enemyVal.coerceAtLeast(0))
                pos = copyLiteral(scoreBufB, pos, " Rivales")
                scoreEnemyView.setText(scoreBufB, 0, pos)
            }
        } else {
            if (lastScoreModeFlag != 0) {
                lastScoreModeFlag = 0
                teamScoreContainer.visibility = View.GONE
                modeScoreTextView.visibility = View.VISIBLE
                lastScoreKeyA = Int.MIN_VALUE
                lastScoreKeyB = Int.MIN_VALUE
            }
            val kills = networkManager.localKills.coerceAtLeast(0)
            val limit = networkManager.killLimit.coerceAtLeast(1)
            if (kills != lastScoreKeyA || limit != lastScoreKeyB) {
                lastScoreKeyA = kills
                lastScoreKeyB = limit
                var pos = copyLiteral(scoreBufA, 0, "Tú: ")
                pos = writeIntChars(scoreBufA, pos, kills)
                pos = copyLiteral(scoreBufA, pos, " / ")
                pos = writeIntChars(scoreBufA, pos, limit)
                modeScoreTextView.setText(scoreBufA, 0, pos)
            }
        }
    }

    /**
     * Muestra únicamente aliados reales conectados en modos con equipos (máx. 3, excluyendo al jugador local).
     * Nunca muestra bloques vacíos ni placeholders de IA.
     */
    private fun updateAlliesStack(mode: GameMode) {
        if (!mode.allowsTeams) {
            if (squadContainer.visibility != View.GONE) {
                squadContainer.visibility = View.GONE
            }
            return
        }

        val squadCount = networkManager.copySquadStatus(
            outIds = squadIds,
            outHps = squadHps,
            outLifeStates = squadStates,
            outBleedPcts = squadBleeds,
            outRevivePcts = squadRevives,
            outArmors = squadArmors,
            outPlateCounts = squadPlateCounts
        )
        val localId = networkManager.localPlayerId
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        var shownAllies = 0

        for (i in 0 until squadCount) {
            val pid = squadIds[i]
            if (pid == localId) continue
            if (shownAllies >= MAX_ALLIES) break

            val row = allyRows[shownAllies]
            if (row.root.visibility != View.VISIBLE) {
                row.root.visibility = View.VISIBLE
            }
            row.nameView.text = if (isOffline && pid in 1 until PlayerState.MAX_ROSTER_SLOTS) {
                networkManager.getOfflineBotDisplayName(pid)
            } else if (pid in ALLY_SHORT_TAGS.indices) {
                ALLY_SHORT_TAGS[pid]
            } else {
                "#?"
            }

            val hp = squadHps[i].coerceIn(0, PlayerState.MAX_HP)
            val ls = squadStates[i]
            val bleed = squadBleeds[i]
            val rev = squadRevives[i]

            val level: Int
            val bucket: Int
            val stateText: String?
            val stateColor: Int
            when {
                mode.isRoundBased && ls == PlayerLifeState.ELIMINATED.code -> {
                    level = 0
                    bucket = BUCKET_CRIT
                    stateText = "ELIM"
                    stateColor = COLOR_HP_CRIT
                }
                mode.isRoundBased && ls == PlayerLifeState.KNOCKED.code -> {
                    if (rev > 0) {
                        level = rev.coerceIn(0, 100) * 100
                        bucket = BUCKET_REVIVE
                        stateText = "REAN"
                        stateColor = COLOR_REVIVE
                    } else {
                        val rem = (100 - bleed).coerceIn(0, 100)
                        level = rem * 100
                        bucket = BUCKET_KNOCKED
                        stateText = "DERR"
                        stateColor = COLOR_KNOCKED
                    }
                }
                hp <= 0 -> {
                    level = 0
                    bucket = BUCKET_CRIT
                    stateText = "KO"
                    stateColor = COLOR_HP_CRIT
                }
                hp <= 60 -> {
                    level = ((hp * 10000) / PlayerState.MAX_HP).coerceIn(0, 10000)
                    bucket = BUCKET_CRIT
                    stateText = null
                    stateColor = COLOR_HP_CRIT
                }
                else -> {
                    level = ((hp * 10000) / PlayerState.MAX_HP).coerceIn(0, 10000)
                    bucket = if (hp <= 110) BUCKET_WARN else BUCKET_GOOD
                    stateText = null
                    stateColor = COLOR_HP_GOOD
                }
            }

            val armor = squadArmors[i].coerceIn(0, PlayerState.MAX_ARMOR)
            val plates = squadPlateCounts[i].coerceIn(0, PlayerState.MAX_ARMOR_PLATES)
            val isElimOrDead = (mode.isRoundBased && ls == PlayerLifeState.ELIMINATED.code) || hp <= 0
            val armorLevel = if (isElimOrDead || armor <= 0) {
                0
            } else {
                // Mismo escalado continuo que las placas del HUD inferior (50 = 1 placa, 250 = 5 placas)
                ((armor * 10000) / PlayerState.MAX_ARMOR).coerceIn(0, 10000)
            }
            val armorTrackAlpha = when {
                isElimOrDead -> 0f
                plates <= 0 && armor <= 0 -> 0.25f
                else -> 1f
            }
            if (row.lastArmorLevel != armorLevel) {
                row.lastArmorLevel = armorLevel
                row.armorFillDrawable.level = armorLevel
            }
            if (row.lastArmorTrackAlpha != armorTrackAlpha) {
                row.lastArmorTrackAlpha = armorTrackAlpha
                row.armorTrackView.alpha = armorTrackAlpha
            }

            if (row.lastLevel != level) {
                row.lastLevel = level
                row.hpFillDrawable.level = level
            }
            if (row.lastColorBucket != bucket) {
                row.lastColorBucket = bucket
                row.hpFillDrawable.colorFilter = filterForBucket(bucket)
            }
            if (stateText != null) {
                if (row.stateView.visibility != View.VISIBLE) row.stateView.visibility = View.VISIBLE
                row.stateView.text = stateText
                row.stateView.setTextColor(stateColor)
            } else if (row.stateView.visibility != View.GONE) {
                row.stateView.visibility = View.GONE
            }
            shownAllies++
        }

        for (i in shownAllies until MAX_ALLIES) {
            if (allyRows[i].root.visibility != View.GONE) {
                allyRows[i].root.visibility = View.GONE
            }
        }
        val desiredContainerVis = if (shownAllies > 0) View.VISIBLE else View.GONE
        if (squadContainer.visibility != desiredContainerVis) {
            squadContainer.visibility = desiredContainerVis
        }
    }

    private fun filterForBucket(bucket: Int): PorterDuffColorFilter {
        return when (bucket) {
            BUCKET_WARN -> filterWarn
            BUCKET_CRIT -> filterCrit
            BUCKET_KNOCKED -> filterKnocked
            BUCKET_REVIVE -> filterRevive
            BUCKET_SHIELD -> filterShield
            else -> filterGood
        }
    }

    private fun updateSpectatorBar(renderer: GameRenderer?) {
        val spec = renderer?.getDeathSpectatorState()
        val show = spec != null &&
            spec.hudSpectatorVisible &&
            networkManager.matchPhase != MatchState.PHASE_ENDED
        val vis = if (show) View.VISIBLE else View.GONE
        if (vis != lastSpecVisible) {
            lastSpecVisible = vis
            spectatorBar.visibility = vis
            if (vis != View.VISIBLE) {
                lastSpecTargetId = Int.MIN_VALUE
                return
            }
        }
        if (vis != View.VISIBLE || spec == null) return

        val tid = spec.hudSpectatedPlayerId
        val hp = spec.hudSpectatedHp
        val knocked = spec.hudSpectatedKnocked
        val freeCam = spec.hudSpectatorFreeCam
        val hasAllies = spec.hudHasLivingTeammates
        if (tid == lastSpecTargetId &&
            hp == lastSpecHp &&
            knocked == lastSpecKnocked &&
            freeCam == lastSpecFreeCam &&
            hasAllies == lastSpecHasAllies
        ) {
            return
        }
        lastSpecTargetId = tid
        lastSpecHp = hp
        lastSpecKnocked = knocked
        lastSpecFreeCam = freeCam
        lastSpecHasAllies = hasAllies

        val navVis = if (!freeCam && hasAllies) View.VISIBLE else View.GONE
        if (spectatorPrevBtn.visibility != navVis) spectatorPrevBtn.visibility = navVis
        if (spectatorNextBtn.visibility != navVis) spectatorNextBtn.visibility = navVis

        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        formatSb.setLength(0)
        if (freeCam || !hasAllies || tid < 0) {
            formatSb.append("SIN ALIADOS VIVOS · CÁMARA LIBRE")
            spectatorLabelView.setTextColor(Color.rgb(198, 210, 234))
        } else {
            formatSb.append("ESPECTANDO · ")
            if (isOffline && tid in 1 until PlayerState.MAX_ROSTER_SLOTS) {
                formatSb.append(networkManager.getOfflineBotDisplayName(tid))
            } else {
                formatSb.append("Jugador #")
                formatSb.append(tid)
            }
            if (knocked) {
                formatSb.append(" · DERRIBADO")
                spectatorLabelView.setTextColor(Color.rgb(245, 184, 86))
            } else {
                formatSb.append(" · ")
                formatSb.append(hp)
                formatSb.append(" HP")
                spectatorLabelView.setTextColor(Color.rgb(238, 242, 255))
            }
        }
        spectatorLabelView.text = formatSb.toString()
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
                    val rawDowned = networkManager.localDownedHp
                    val downedHpInt = if (rawDowned > 0f) {
                        val trunc = rawDowned.toInt()
                        (if (rawDowned > trunc.toFloat()) trunc + 1 else trunc)
                            .coerceIn(0, PlayerLifeState.KNOCKED_MAX_HP)
                    } else {
                        ((100 - networkManager.localBleedPct).coerceIn(0, 100) * PlayerLifeState.KNOCKED_MAX_HP) / 100
                    }
                    formatSb.append("DERRIBADO · ")
                    formatSb.append(downedHpInt)
                    formatSb.append('/')
                    formatSb.append(PlayerLifeState.KNOCKED_MAX_HP)
                    formatSb.append(" HP")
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

    private fun updateSkillAndAlerts(
        renderer: GameRenderer?,
        nowMs: Long,
        hp: Int,
        isKnocked: Boolean,
        isEliminated: Boolean
    ) {
        if (renderer == null) {
            if (lastSkillStatusVis != View.GONE) {
                lastSkillStatusVis = View.GONE
                skillIconView.visibility = View.GONE
            }
            if (lastMasteryVis != View.GONE) {
                lastMasteryVis = View.GONE
                masteryBadgeTextView.visibility = View.GONE
            }
        } else {
            val skillId = renderer.hudActiveSkillId
            val shouldShowSkill = showSkillCooldownHud &&
                skillId != SkillCatalog.SKILL_ID_NONE &&
                !isEliminated &&
                !isKnocked &&
                hp > 0
            val skillVis = if (shouldShowSkill) View.VISIBLE else View.GONE
            if (lastSkillStatusVis != skillVis) {
                lastSkillStatusVis = skillVis
                skillIconView.visibility = skillVis
            }
            if (shouldShowSkill) {
                skillIconView.setSkillState(
                    state = renderer.hudActiveSkillState,
                    durationLeftSec = renderer.hudActiveSkillDurationLeftSec,
                    durationMaxSec = renderer.hudActiveSkillDurationMaxSec,
                    cooldownLeftSec = renderer.hudActiveSkillCooldownLeftSec,
                    cooldownMaxSec = renderer.hudActiveSkillCooldownMaxSec,
                    catCode = renderer.hudActiveSkillCategoryCode,
                    catColor = renderer.hudActiveSkillCategoryColor
                )
            }

            val masteryVis = if (showWeaponMasteryAlert && renderer.hudActiveWeaponMasteryMatch) {
                View.VISIBLE
            } else {
                View.GONE
            }
            if (lastMasteryVis != masteryVis) {
                lastMasteryVis = masteryVis
                masteryBadgeTextView.visibility = masteryVis
            }

            val rbSeq = renderer.hudReloadBlockedSeq
            if (rbSeq != lastReloadBlockedSeq) {
                lastReloadBlockedSeq = rbSeq
                // Silencioso: la recarga se bloquea al plaquear sin mostrar alerta intrusiva en pantalla
            }

            val actSeq = renderer.hudActiveSkillActivatedSeq
            if (actSeq != lastSkillActivatedSeq) {
                lastSkillActivatedSeq = actSeq
                val actDef = SkillCatalog.findById(renderer.hudActiveSkillId)
                if (showActiveSkillNotice && actDef != null && actDef.type.isActiveOrSemi) {
                    formatSb.setLength(0)
                    formatSb.append("Activada: ")
                    formatSb.append(actDef.name)
                    toastAlertTextView.text = formatSb.toString()
                    toastAlertTextView.setTextColor(COLOR_SKILL_ACTIVE)
                    toastExpireAtMs = nowMs + 1_700L
                    if (lastToastVisible != View.VISIBLE) {
                        lastToastVisible = View.VISIBLE
                        toastAlertTextView.visibility = View.VISIBLE
                    }
                }
            }
        }

        if (lastToastVisible == View.VISIBLE && nowMs >= toastExpireAtMs) {
            lastToastVisible = View.GONE
            toastAlertTextView.visibility = View.GONE
        }
    }

    private fun clearKillFeedPool() {
        seenKillCount = 0
        seenKillHead = 0
        for (i in 0 until NetworkManager.MAX_KILL_FEED) {
            val slot = killFeedSlots[i]
            slot.active = false
            slot.dirty = false
            slot.charLen = 0
            slot.expireAtMs = 0L
            slot.lastAlphaQuant = -1
            val tv = killFeedRowViews[i]
            if (tv.visibility != View.GONE) {
                tv.visibility = View.GONE
            }
        }
        if (lastKillFeedContainerVis != View.GONE) {
            lastKillFeedContainerVis = View.GONE
            killFeedContainer.visibility = View.GONE
        }
    }

    private fun wasKillSeqSeen(seq: Int): Boolean {
        for (i in 0 until seenKillCount) {
            if (seenKillSeqs[i] == seq) return true
        }
        return false
    }

    private fun markKillSeqSeen(seq: Int) {
        seenKillSeqs[seenKillHead] = seq
        seenKillHead = (seenKillHead + 1) % seenKillSeqs.size
        if (seenKillCount < seenKillSeqs.size) {
            seenKillCount++
        }
    }

    private fun ingestKillFeed(nowMs: Long, resetFeed: Boolean) {
        if (resetFeed) {
            clearKillFeedPool()
        }
        val count = networkManager.copyKillFeed(killFeedScratch)
        if (count <= 0) {
            clearKillFeedPool()
            return
        }
        val localId = networkManager.localPlayerId
        val isOffline = networkManager.role == NetworkManager.Role.OFFLINE
        val maxRows = NetworkManager.MAX_KILL_FEED
        // copyKillFeed devuelve del más nuevo al más antiguo; recorremos al revés para preservar orden cronológico
        for (i in count - 1 downTo 0) {
            val ev = killFeedScratch[i]
            if (wasKillSeqSeen(ev.seq)) continue
            markKillSeqSeen(ev.seq)

            // Rotación sin asignaciones: el slot más antiguo pasa al frente como el más nuevo
            val recycled = killFeedSlots[maxRows - 1]
            for (j in maxRows - 1 downTo 1) {
                val prev = killFeedSlots[j - 1]
                killFeedSlots[j] = prev
                if (prev.active) {
                    prev.dirty = true
                }
            }
            killFeedSlots[0] = recycled

            val chars = recycled.chars
            var pos = appendPlayerTagChars(chars, 0, ev.killerId, localId, isOffline)
            if (killfeedFormat == SettingsPrefs.KILLFEED_COMPACT) {
                pos = copyLiteral(
                    chars,
                    pos,
                    when {
                        ev.isFinish -> " -> "
                        ev.isKnock -> " [K] "
                        else -> " > "
                    }
                )
                pos = appendPlayerTagChars(chars, pos, ev.victimId, localId, isOffline)
                pos = copyLiteral(chars, pos, " (")
                pos = copyLiteral(chars, pos, WeaponCatalog.displayNameForIndex(ev.weaponId))
                pos = copyLiteral(chars, pos, ")")
            } else {
                pos = copyLiteral(
                    chars,
                    pos,
                    when {
                        ev.isFinish -> " ha rematado a "
                        ev.isKnock -> " ha derribado a "
                        else -> " ha eliminado a "
                    }
                )
                pos = appendPlayerTagChars(chars, pos, ev.victimId, localId, isOffline)
                pos = copyLiteral(chars, pos, " con ")
                pos = copyLiteral(chars, pos, WeaponCatalog.displayNameForIndex(ev.weaponId))
            }
            if (ev.isHeadshot) {
                pos = copyLiteral(chars, pos, headshotSuffix)
            }
            recycled.charLen = pos
            recycled.active = true
            recycled.dirty = true
            recycled.expireAtMs = nowMs + KILL_FEED_TTL_MS
            recycled.lastAlphaQuant = -1
        }
    }

    private fun updateKillFeedExpiry(nowMs: Long) {
        var anyActive = false
        for (i in 0 until NetworkManager.MAX_KILL_FEED) {
            val slot = killFeedSlots[i]
            val tv = killFeedRowViews[i]
            if (!slot.active) {
                if (tv.visibility != View.GONE) {
                    tv.visibility = View.GONE
                }
                continue
            }
            val remMs = slot.expireAtMs - nowMs
            if (remMs <= 0L) {
                slot.active = false
                slot.dirty = false
                slot.charLen = 0
                slot.lastAlphaQuant = -1
                if (tv.visibility != View.GONE) {
                    tv.visibility = View.GONE
                }
                continue
            }
            anyActive = true
            if (slot.dirty) {
                tv.setText(slot.chars, 0, slot.charLen)
                if (tv.visibility != View.VISIBLE) {
                    tv.visibility = View.VISIBLE
                }
                slot.dirty = false
                slot.lastAlphaQuant = -1
            }
            val alphaQuant = if (remMs < KILL_FEED_FADE_MS) {
                ((remMs * 100L) / KILL_FEED_FADE_MS).toInt().coerceIn(0, 100)
            } else {
                100
            }
            if (slot.lastAlphaQuant != alphaQuant) {
                slot.lastAlphaQuant = alphaQuant
                tv.alpha = alphaQuant * 0.01f
            }
        }
        val targetVis = if (anyActive) View.VISIBLE else View.GONE
        if (lastKillFeedContainerVis != targetVis) {
            lastKillFeedContainerVis = targetVis
            killFeedContainer.visibility = targetVis
        }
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
            isOffline && playerId in 1 until PlayerState.MAX_ROSTER_SLOTS -> {
                formatSb.append(networkManager.getOfflineBotDisplayName(playerId))
            }
            playerId >= 0 -> {
                formatSb.append("Jugador #")
                formatSb.append(playerId)
            }
            else -> formatSb.append("Arena")
        }
    }

    private fun appendPlayerTagChars(
        dst: CharArray,
        startIdx: Int,
        playerId: Int,
        localId: Int,
        isOffline: Boolean
    ): Int {
        return when {
            playerId == localId -> copyLiteral(dst, startIdx, "Tú")
            isOffline && playerId in 1 until PlayerState.MAX_ROSTER_SLOTS -> {
                copyLiteral(dst, startIdx, networkManager.getOfflineBotDisplayName(playerId))
            }
            playerId >= 0 -> {
                var pos = copyLiteral(dst, startIdx, "Jugador #")
                if (pos <= dst.size - 4) {
                    pos = writeIntChars(dst, pos, playerId)
                }
                pos
            }
            else -> copyLiteral(dst, startIdx, "Arena")
        }
    }

    private fun writeIntChars(dst: CharArray, startIdx: Int, value: Int): Int {
        var pos = startIdx
        var v = if (value < 0) 0 else value
        when {
            v >= 1000 -> {
                val q = v / 1000
                dst[pos++] = ('0'.code + (q % 10)).toChar()
                v %= 1000
                dst[pos++] = ('0'.code + (v / 100)).toChar()
                v %= 100
                dst[pos++] = ('0'.code + (v / 10)).toChar()
                dst[pos++] = ('0'.code + (v % 10)).toChar()
            }
            v >= 100 -> {
                dst[pos++] = ('0'.code + (v / 100)).toChar()
                v %= 100
                dst[pos++] = ('0'.code + (v / 10)).toChar()
                dst[pos++] = ('0'.code + (v % 10)).toChar()
            }
            v >= 10 -> {
                dst[pos++] = ('0'.code + (v / 10)).toChar()
                dst[pos++] = ('0'.code + (v % 10)).toChar()
            }
            else -> {
                dst[pos++] = ('0'.code + v).toChar()
            }
        }
        return pos
    }

    private fun copyLiteral(dst: CharArray, startIdx: Int, literal: String): Int {
        var pos = startIdx
        val len = literal.length
        var i = 0
        while (i < len && pos < dst.size) {
            dst[pos++] = literal[i]
            i++
        }
        return pos
    }

    private companion object {
        const val MAX_ALLIES: Int = TeamMatchController.MAX_TEAM_SIZE - 1 // 3 aliados reales máx. en 4v4
        const val PING_REFRESH_MS: Long = 750L
        const val KILL_FEED_TTL_MS: Long = 4_500L
        const val KILL_FEED_FADE_MS: Long = 800L
        const val KILL_FEED_MAX_CHARS: Int = 128
        const val SKULL_EMOJI: String = "\uD83D\uDC80"
        const val NOTDEF_PROBE: String = "\uFFFF"
        const val HEADSHOT_SUFFIX_EMOJI: String = " $SKULL_EMOJI"
        const val HEADSHOT_SUFFIX_FALLBACK: String = " [HS]"
        val COLOR_KILLFEED_BG: Int = Color.argb(158, 11, 11, 10)
        val COLOR_KILLFEED_TEXT: Int = Color.rgb(226, 232, 245)

        const val BUCKET_GOOD: Int = 0
        const val BUCKET_WARN: Int = 1
        const val BUCKET_CRIT: Int = 2
        const val BUCKET_KNOCKED: Int = 3
        const val BUCKET_REVIVE: Int = 4
        const val BUCKET_SHIELD: Int = 5

        val COLOR_PING_GOOD: Int = Color.rgb(122, 232, 148)
        val COLOR_PING_WARN: Int = Color.rgb(245, 208, 97)
        val COLOR_PING_BAD: Int = Color.rgb(245, 118, 112)
        val COLOR_PING_NEUTRAL: Int = Color.rgb(168, 182, 208)

        val COLOR_HP_GOOD: Int = Color.rgb(111, 224, 141)
        val COLOR_HP_WARN: Int = Color.rgb(245, 152, 86)
        val COLOR_HP_CRIT: Int = Color.rgb(245, 108, 102)
        val COLOR_KNOCKED: Int = Color.rgb(245, 184, 86)
        val COLOR_REVIVE: Int = Color.rgb(142, 224, 255)
        val COLOR_SHIELD: Int = Color.rgb(120, 212, 255)

        const val AMMO_BUCKET_NORMAL: Int = 0
        const val AMMO_BUCKET_LOW: Int = 1
        const val AMMO_BUCKET_EMPTY: Int = 2
        const val AMMO_BUCKET_MELEE: Int = 3
        val COLOR_AMMO_NORMAL: Int = Color.rgb(238, 242, 255)
        val COLOR_AMMO_LOW: Int = Color.rgb(245, 184, 86)
        val COLOR_AMMO_EMPTY: Int = Color.rgb(255, 107, 107)
        val COLOR_AMMO_MELEE: Int = Color.rgb(176, 186, 206)

        val COLOR_SKILL_ACTIVE: Int = 0xFF80D8FF.toInt()
        val COLOR_ALERT_WARN: Int = 0xFFFFD166.toInt()
        val COLOR_ALLY_ARMOR_TRACK: Int = 0x3842A8FF.toInt()

        const val FPS_UI_REFRESH_MS: Long = 500L
        const val MAX_FPS_LABEL: Int = 120
        val FPS_LABELS: Array<String> = Array(MAX_FPS_LABEL + 1) { "$it FPS" }

        val ALLY_SHORT_TAGS: Array<String> = arrayOf(
            "#0", "#1", "#2", "#3", "#4", "#5", "#6", "#7", "#8"
        )
    }
}
