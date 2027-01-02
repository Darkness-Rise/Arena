package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class PlayModeActivity : Activity() {

    private lateinit var practiceModal: LinearLayout
    private lateinit var modeValueView: TextView
    private lateinit var modeDescView: TextView
    private lateinit var mapValueView: TextView
    private lateinit var mapDimensionsView: TextView
    private lateinit var mapDescView: TextView
    private lateinit var mapPreviewView: MapPreviewView
    private lateinit var statusLabelView: TextView
    private lateinit var summaryCountView: TextView
    private lateinit var summaryDetailView: TextView
    private lateinit var startPracticeBtn: Button
    private lateinit var botEasyBtn: Button
    private lateinit var botMediumBtn: Button
    private lateinit var botHardBtn: Button
    private lateinit var reloadValueView: TextView
    private lateinit var botFireBtn: Button
    private lateinit var botCountValueView: TextView
    private lateinit var botsHintView: TextView
    private lateinit var timeRowView: View
    private lateinit var timeValueView: TextView
    private lateinit var mapPrevBtn: Button
    private lateinit var mapNextBtn: Button

    private var selectedGameMode: GameMode = GameMode.FFA
    private var selectedMapId: MapId = MapId.SUN_ARENA
    private var selectedBotDifficulty: Int = PracticeBotAi.DEFAULT_DIFFICULTY_CODE
    private var selectedReloadMode: Int = SettingsPrefs.DEFAULT_PRACTICE_BOT_RELOAD_MODE
    private var selectedBotFireEnabled: Boolean = SettingsPrefs.DEFAULT_PRACTICE_BOT_FIRE_ENABLED
    private var selectedBotCount: Int = SettingsPrefs.DEFAULT_PRACTICE_BOT_COUNT
    private var selectedTimeIdx: Int = 1 // 5 min

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_play_mode)

        val snapshot = LoadoutPrefs.LoadoutSnapshot.fromIntent(intent, this)

        practiceModal = findViewById(R.id.ll_practice_modal)
        modeValueView = findViewById(R.id.tv_practice_mode_value)
        modeDescView = findViewById(R.id.tv_practice_mode_desc)
        mapValueView = findViewById(R.id.tv_practice_map_value)
        mapDimensionsView = findViewById(R.id.tv_practice_map_dimensions)
        mapDescView = findViewById(R.id.tv_practice_map_desc)
        mapPreviewView = findViewById(R.id.practice_map_preview)
        statusLabelView = findViewById(R.id.tv_practice_status_label)
        summaryCountView = findViewById(R.id.tv_practice_summary_count)
        summaryDetailView = findViewById(R.id.tv_practice_summary_detail)
        startPracticeBtn = findViewById(R.id.btn_practice_start)
        botEasyBtn = findViewById(R.id.btn_practice_bot_easy)
        botMediumBtn = findViewById(R.id.btn_practice_bot_medium)
        botHardBtn = findViewById(R.id.btn_practice_bot_hard)
        reloadValueView = findViewById(R.id.tv_practice_reload_value)
        botFireBtn = findViewById(R.id.btn_practice_bot_fire)
        botCountValueView = findViewById(R.id.tv_practice_bot_count_value)
        botsHintView = findViewById(R.id.tv_practice_bots_hint)
        timeRowView = findViewById(R.id.ll_practice_time_row)
        timeValueView = findViewById(R.id.tv_practice_time_value)
        mapPrevBtn = findViewById(R.id.btn_practice_map_prev)
        mapNextBtn = findViewById(R.id.btn_practice_map_next)

        // Cargar preferencias guardadas
        val savedPracticeMode = SettingsPrefs.getPracticeModeCode(this)
        selectedGameMode = when (savedPracticeMode) {
            SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN -> GameMode.TDM
            else -> GameMode.FFA
        }
        selectedMapId = GamePrefs.getLastMapId(this).ensureSupportedForMode(selectedGameMode)
        selectedBotDifficulty = SettingsPrefs.getPracticeBotDifficulty(this)
        selectedReloadMode = SettingsPrefs.getPracticeBotReloadMode(this)
        selectedBotFireEnabled = SettingsPrefs.isPracticeBotFireEnabled(this)
        selectedBotCount = SettingsPrefs.getPracticeBotCountForMode(this, savedPracticeMode)
        selectedTimeIdx = indexOfTimeMinutes(SettingsPrefs.getPracticeTimeMinutes(this))
        refreshPracticeModalUi()

        findViewById<Button>(R.id.btn_mode_create).setOnClickListener {
            SoundManager.playUiClick()
            val isOnline = SettingsPrefs.isOnlineNetworkMode(this)
            val next = Intent(this, CreateRoomActivity::class.java).apply {
                putExtra(GamePrefs.EXTRA_USE_ONLINE, isOnline)
                if (isOnline) {
                    putExtra(GamePrefs.EXTRA_RELAY_HOST, SettingsPrefs.getOnlineServerUrl(this@PlayModeActivity))
                    putExtra(GamePrefs.EXTRA_RELAY_PORT, SettingsPrefs.getOnlineRelayPort(this@PlayModeActivity))
                }
            }
            snapshot.writeToIntent(next)
            startActivity(next)
        }
        findViewById<Button>(R.id.btn_mode_join).setOnClickListener {
            SoundManager.playUiClick()
            val next = Intent(this, JoinRoomActivity::class.java)
            snapshot.writeToIntent(next)
            startActivity(next)
        }
        findViewById<Button>(R.id.btn_mode_offline).setOnClickListener {
            SoundManager.playUiClick()
            refreshPracticeModalUi()
            practiceModal.visibility = View.VISIBLE
        }
        findViewById<Button>(R.id.btn_mode_back).setOnClickListener {
            SoundManager.playUiClick()
            finish()
        }

        // Volver a la pantalla anterior desde configuración de práctica offline
        findViewById<Button>(R.id.btn_practice_cancel).setOnClickListener {
            SoundManager.playUiClick()
            practiceModal.visibility = View.GONE
        }

        val cycleMode: (Int) -> Unit = { dir ->
            SoundManager.playUiClick()
            val modes = GameMode.values()
            val nextIdx = ((selectedGameMode.ordinal + dir) % modes.size + modes.size) % modes.size
            selectedGameMode = modes[nextIdx]
            selectedMapId = selectedMapId.ensureSupportedForMode(selectedGameMode)
            val maxBots = maxBotsForGameMode(selectedGameMode)
            if (selectedBotCount > maxBots) {
                selectedBotCount = maxBots
            }
            refreshPracticeModalUi()
        }
        findViewById<Button>(R.id.btn_practice_mode_prev).setOnClickListener { cycleMode(-1) }
        findViewById<Button>(R.id.btn_practice_mode_next).setOnClickListener { cycleMode(1) }

        mapPrevBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedMapId = selectedMapId.steppedForMode(selectedGameMode, -1)
            refreshPracticeModalUi()
        }
        mapNextBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedMapId = selectedMapId.steppedForMode(selectedGameMode, 1)
            refreshPracticeModalUi()
        }

        botEasyBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedBotDifficulty = PracticeBotAi.BotDifficulty.EASY.code
            refreshPracticeModalUi()
        }
        botMediumBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedBotDifficulty = PracticeBotAi.BotDifficulty.MEDIUM.code
            refreshPracticeModalUi()
        }
        botHardBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedBotDifficulty = PracticeBotAi.BotDifficulty.HARD.code
            refreshPracticeModalUi()
        }

        findViewById<Button>(R.id.btn_practice_reload_prev).setOnClickListener {
            SoundManager.playUiClick()
            selectedReloadMode = (selectedReloadMode + RELOAD_LABELS.size - 1) % RELOAD_LABELS.size
            refreshPracticeModalUi()
        }
        findViewById<Button>(R.id.btn_practice_reload_next).setOnClickListener {
            SoundManager.playUiClick()
            selectedReloadMode = (selectedReloadMode + 1) % RELOAD_LABELS.size
            refreshPracticeModalUi()
        }
        botFireBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedBotFireEnabled = !selectedBotFireEnabled
            refreshPracticeModalUi()
        }

        findViewById<Button>(R.id.btn_practice_bot_count_prev).setOnClickListener {
            SoundManager.playUiClick()
            val maxBots = maxBotsForGameMode(selectedGameMode)
            val clamped = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
            selectedBotCount = if (clamped <= SettingsPrefs.MIN_PRACTICE_BOTS) {
                maxBots
            } else {
                clamped - 1
            }
            refreshPracticeModalUi()
        }
        findViewById<Button>(R.id.btn_practice_bot_count_next).setOnClickListener {
            SoundManager.playUiClick()
            val maxBots = maxBotsForGameMode(selectedGameMode)
            val clamped = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
            selectedBotCount = if (clamped >= maxBots) {
                SettingsPrefs.MIN_PRACTICE_BOTS
            } else {
                clamped + 1
            }
            refreshPracticeModalUi()
        }

        findViewById<Button>(R.id.btn_practice_time_prev).setOnClickListener {
            SoundManager.playUiClick()
            selectedTimeIdx = (selectedTimeIdx + TIME_OPTIONS_MIN.size - 1) % TIME_OPTIONS_MIN.size
            refreshPracticeModalUi()
        }
        findViewById<Button>(R.id.btn_practice_time_next).setOnClickListener {
            SoundManager.playUiClick()
            selectedTimeIdx = (selectedTimeIdx + 1) % TIME_OPTIONS_MIN.size
            refreshPracticeModalUi()
        }

        startPracticeBtn.setOnClickListener {
            SoundManager.playUiClick()
            launchOfflinePractice(snapshot)
        }

        applyImmersiveFullscreen()
    }

    private fun launchOfflinePractice(snapshot: LoadoutPrefs.LoadoutSnapshot) {
        if (!selectedGameMode.isPlayable) {
            Toast.makeText(this, "${selectedGameMode.displayName}: Próximamente", Toast.LENGTH_SHORT).show()
            return
        }
        val practiceModeCode = if (selectedGameMode == GameMode.TDM) {
            SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN
        } else {
            SettingsPrefs.PRACTICE_MODE_FFA
        }
        val maxBots = maxBotsForGameMode(selectedGameMode)
        val safeBots = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
        selectedBotCount = safeBots
        val chosenMinutes = TIME_OPTIONS_MIN[selectedTimeIdx]
        val unlimitedTime = chosenMinutes <= 0
        SettingsPrefs.setPracticeModeCode(this, practiceModeCode)
        SettingsPrefs.setPracticeBotDifficulty(this, selectedBotDifficulty)
        SettingsPrefs.setPracticeBotReloadMode(this, selectedReloadMode)
        SettingsPrefs.setPracticeBotFireEnabled(this, selectedBotFireEnabled)
        SettingsPrefs.setPracticeBotCount(this, safeBots)
        SettingsPrefs.setPracticeTimeMinutes(this, chosenMinutes)

        val teamRespawn = false
        val killLimit = if (selectedGameMode == GameMode.TDM) {
            selectedGameMode.defaultKillLimit
        } else {
            10
        }

        GamePrefs.setLastMapId(this, selectedMapId)
        val next = Intent(this, MainActivity::class.java).apply {
            putExtra(GamePrefs.EXTRA_ROLE, NetworkManager.Role.OFFLINE.name)
            putExtra(GamePrefs.EXTRA_IS_HOST, false)
            putExtra(GamePrefs.EXTRA_ROUND_MINUTES, if (unlimitedTime) 0 else chosenMinutes)
            putExtra(GamePrefs.EXTRA_OFFLINE_TIME_UNLIMITED, unlimitedTime)
            putExtra(GamePrefs.EXTRA_OFFLINE_TEAM_RESPAWN, teamRespawn)
            putExtra(GamePrefs.EXTRA_OFFLINE_BOT_COUNT, safeBots)
            putExtra(GamePrefs.EXTRA_GAME_MODE, selectedGameMode.wireCode)
            putExtra(GamePrefs.EXTRA_MAP_ID, selectedMapId.wireCode)
            putExtra("mapId", selectedMapId.name)
            putExtra(GamePrefs.EXTRA_KILL_LIMIT, killLimit)
        }
        snapshot.writeToIntent(next)
        practiceModal.visibility = View.GONE
        startActivity(next)
    }

    private fun maxBotsForGameMode(mode: GameMode): Int {
        return when (mode) {
            GameMode.TDM -> SettingsPrefs.MAX_PRACTICE_BOTS_NO_RESPAWN
            GameMode.BR -> GameMode.BR.maxPlayers
            GameMode.FFA -> SettingsPrefs.MAX_PRACTICE_BOTS_FFA
        }
    }

    private fun refreshPracticeModalUi() {
        modeValueView.text = if (selectedGameMode.isPlayable) {
            selectedGameMode.displayName
        } else {
            "${selectedGameMode.displayName} (Soon)"
        }
        modeDescView.text = when (selectedGameMode) {
            GameMode.FFA -> "Todos contra todos táctico · Sin equipos · Respawn"
            GameMode.TDM -> "4v4 por equipos · Sin respawn · Rondas"
            GameMode.BR -> "Próximamente"
        }

        val isBr = selectedGameMode == GameMode.BR
        timeRowView.visibility = if (isBr) View.GONE else View.VISIBLE

        selectedMapId = selectedMapId.ensureSupportedForMode(selectedGameMode)
        val availableMaps = MapId.forMode(selectedGameMode)
        val canCycleMaps = availableMaps.size > 1
        mapPrevBtn.isEnabled = canCycleMaps
        mapNextBtn.isEnabled = canCycleMaps
        mapPrevBtn.alpha = if (canCycleMaps) 1f else 0.35f
        mapNextBtn.alpha = if (canCycleMaps) 1f else 0.35f

        mapValueView.text = selectedMapId.displayName
        mapDimensionsView.text = selectedMapId.dimensionsLabel
        mapDescView.text = selectedMapId.description
        mapPreviewView.setMapAndMode(selectedMapId, selectedGameMode)

        applyChoiceStyle(botEasyBtn, selectedBotDifficulty == PracticeBotAi.BotDifficulty.EASY.code)
        applyChoiceStyle(botMediumBtn, selectedBotDifficulty == PracticeBotAi.BotDifficulty.MEDIUM.code)
        applyChoiceStyle(botHardBtn, selectedBotDifficulty == PracticeBotAi.BotDifficulty.HARD.code)

        reloadValueView.text = RELOAD_LABELS[selectedReloadMode.coerceIn(0, RELOAD_LABELS.size - 1)]

        if (selectedBotFireEnabled) {
            botFireBtn.text = "Dispara: SÍ"
            botFireBtn.setBackgroundColor(COLOR_ACTIVE_GREEN)
            botFireBtn.setTextColor(Color.WHITE)
        } else {
            botFireBtn.text = "Dispara: NO"
            botFireBtn.setBackgroundColor(COLOR_INACTIVE_BG)
            botFireBtn.setTextColor(COLOR_INACTIVE_TEXT)
        }

        val maxBots = maxBotsForGameMode(selectedGameMode)
        val safeBots = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
        selectedBotCount = safeBots
        botCountValueView.text = "$safeBots / $maxBots"
        botsHintView.text = when (selectedGameMode) {
            GameMode.FFA -> "FFA · Máx. 10 bots"
            GameMode.TDM -> "TDM · 1 jugador + 7 bots = 8"
            GameMode.BR -> "BR · Próximamente (hasta 20)"
        }

        val mins = TIME_OPTIONS_MIN[selectedTimeIdx.coerceIn(0, TIME_OPTIONS_MIN.size - 1)]
        val timeLabel = if (mins <= 0) "Sin límite" else "$mins min"
        timeValueView.text = timeLabel

        val diffLabel = when (selectedBotDifficulty) {
            PracticeBotAi.BotDifficulty.EASY.code -> "EASY"
            PracticeBotAi.BotDifficulty.HARD.code -> "HARD"
            else -> "MEDIUM"
        }
        val fireLabel = if (selectedBotFireEnabled) "Disparo SÍ" else "Disparo NO"
        summaryCountView.text = if (selectedGameMode == GameMode.TDM) {
            "1 + $safeBots bots (máx. 8)"
        } else {
            "1 + $safeBots bots"
        }
        summaryDetailView.text = if (selectedGameMode.isPlayable) {
            "${selectedGameMode.shortLabel} · $diffLabel · $timeLabel · $fireLabel"
        } else {
            "${selectedGameMode.displayName} · Próximamente"
        }

        if (selectedGameMode.isPlayable) {
            statusLabelView.text = "PRÁCTICA OFFLINE · CON BOTS"
            statusLabelView.setTextColor(COLOR_STATUS_GREEN)
            startPracticeBtn.isEnabled = true
            startPracticeBtn.alpha = 1f
            startPracticeBtn.text = "Iniciar práctica"
        } else {
            statusLabelView.text = "PRÁCTICA OFFLINE · PRÓXIMAMENTE"
            statusLabelView.setTextColor(COLOR_STATUS_WARN)
            startPracticeBtn.isEnabled = false
            startPracticeBtn.alpha = 0.45f
            startPracticeBtn.text = "Próximamente"
        }
    }

    private fun applyChoiceStyle(button: Button, selected: Boolean) {
        button.setBackgroundResource(
            if (selected) R.drawable.bg_settings_tab_selected else R.drawable.bg_settings_tab_normal
        )
        button.setTextColor(if (selected) Color.WHITE else COLOR_INACTIVE_TEXT)
    }

    private fun indexOfTimeMinutes(minutes: Int): Int {
        for (i in TIME_OPTIONS_MIN.indices) {
            if (TIME_OPTIONS_MIN[i] == minutes) return i
        }
        return 1
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (practiceModal.visibility == View.VISIBLE) {
            practiceModal.visibility = View.GONE
            return
        }
        super.onBackPressed()
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        SoundManager.releaseRef()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveFullscreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private companion object {
        val TIME_OPTIONS_MIN: IntArray = intArrayOf(3, 5, 10, 0)
        val RELOAD_LABELS: Array<String> = arrayOf(
            "Lenta (1.5×)",
            "Normal (1.0×)",
            "Rápida (0.65×)"
        )
        val COLOR_INACTIVE_BG: Int = Color.rgb(26, 29, 40)
        val COLOR_INACTIVE_TEXT: Int = Color.rgb(184, 194, 216)
        val COLOR_ACTIVE_GREEN: Int = Color.rgb(34, 92, 62)
        val COLOR_STATUS_GREEN: Int = Color.rgb(127, 211, 155)
        val COLOR_STATUS_WARN: Int = Color.rgb(252, 211, 77)
    }
}
