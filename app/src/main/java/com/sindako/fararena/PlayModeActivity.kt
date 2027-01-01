package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView

class PlayModeActivity : Activity() {

    private lateinit var practiceModal: FrameLayout
    private lateinit var modeFfaBtn: Button
    private lateinit var mode4v4Btn: Button
    private lateinit var mapValueView: TextView
    private lateinit var botEasyBtn: Button
    private lateinit var botMediumBtn: Button
    private lateinit var botHardBtn: Button
    private lateinit var reloadValueView: TextView
    private lateinit var botFireBtn: Button
    private lateinit var botCountValueView: TextView
    private lateinit var timeValueView: TextView

    private var selectedPracticeMode: Int = SettingsPrefs.DEFAULT_PRACTICE_MODE_CODE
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
        modeFfaBtn = findViewById(R.id.btn_practice_mode_ffa)
        mode4v4Btn = findViewById(R.id.btn_practice_mode_4v4)
        mapValueView = findViewById(R.id.tv_practice_map_value)
        botEasyBtn = findViewById(R.id.btn_practice_bot_easy)
        botMediumBtn = findViewById(R.id.btn_practice_bot_medium)
        botHardBtn = findViewById(R.id.btn_practice_bot_hard)
        reloadValueView = findViewById(R.id.tv_practice_reload_value)
        botFireBtn = findViewById(R.id.btn_practice_bot_fire)
        botCountValueView = findViewById(R.id.tv_practice_bot_count_value)
        timeValueView = findViewById(R.id.tv_practice_time_value)

        // Cargar preferencias guardadas
        selectedPracticeMode = SettingsPrefs.getPracticeModeCode(this)
        selectedMapId = GamePrefs.getLastMapId(this)
        selectedBotDifficulty = SettingsPrefs.getPracticeBotDifficulty(this)
        selectedReloadMode = SettingsPrefs.getPracticeBotReloadMode(this)
        selectedBotFireEnabled = SettingsPrefs.isPracticeBotFireEnabled(this)
        selectedBotCount = SettingsPrefs.getPracticeBotCountForMode(this, selectedPracticeMode)
        selectedTimeIdx = indexOfTimeMinutes(SettingsPrefs.getPracticeTimeMinutes(this))
        refreshPracticeModalUi()

        findViewById<Button>(R.id.btn_mode_create).setOnClickListener {
            SoundManager.playUiClick()
            val isOnline = SettingsPrefs.isOnlineNetworkMode(this)
            val next = Intent(this, CreateRoomActivity::class.java).apply {
                putExtra(GamePrefs.EXTRA_USE_ONLINE, isOnline)
                if (isOnline) {
                    putExtra(GamePrefs.EXTRA_RELAY_HOST, SettingsPrefs.getOnlineRelayHost(this@PlayModeActivity))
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

        // Eventos del modal de configuración de práctica offline
        practiceModal.setOnClickListener {
            practiceModal.visibility = View.GONE
        }
        findViewById<Button>(R.id.btn_practice_cancel).setOnClickListener {
            SoundManager.playUiClick()
            practiceModal.visibility = View.GONE
        }

        modeFfaBtn.setOnClickListener {
            SoundManager.playUiClick()
            selectedPracticeMode = SettingsPrefs.PRACTICE_MODE_FFA
            val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
            if (selectedBotCount > maxBots) {
                selectedBotCount = maxBots
            }
            refreshPracticeModalUi()
        }
        mode4v4Btn.setOnClickListener {
            SoundManager.playUiClick()
            selectedPracticeMode = SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN
            val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
            if (selectedBotCount > maxBots) {
                selectedBotCount = maxBots
            }
            refreshPracticeModalUi()
        }

        findViewById<Button>(R.id.btn_practice_map_prev).setOnClickListener {
            SoundManager.playUiClick()
            selectedMapId = selectedMapId.stepped(-1)
            refreshPracticeModalUi()
        }
        findViewById<Button>(R.id.btn_practice_map_next).setOnClickListener {
            SoundManager.playUiClick()
            selectedMapId = selectedMapId.stepped(1)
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
            val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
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
            val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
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

        findViewById<Button>(R.id.btn_practice_start).setOnClickListener {
            SoundManager.playUiClick()
            launchOfflinePractice(snapshot)
        }

        applyImmersiveFullscreen()
    }

    private fun launchOfflinePractice(snapshot: LoadoutPrefs.LoadoutSnapshot) {
        val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
        val safeBots = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
        selectedBotCount = safeBots
        val chosenMinutes = TIME_OPTIONS_MIN[selectedTimeIdx]
        val unlimitedTime = chosenMinutes <= 0
        SettingsPrefs.setPracticeModeCode(this, selectedPracticeMode)
        SettingsPrefs.setPracticeBotDifficulty(this, selectedBotDifficulty)
        SettingsPrefs.setPracticeBotReloadMode(this, selectedReloadMode)
        SettingsPrefs.setPracticeBotFireEnabled(this, selectedBotFireEnabled)
        SettingsPrefs.setPracticeBotCount(this, safeBots)
        SettingsPrefs.setPracticeTimeMinutes(this, chosenMinutes)

        val selectedGameMode = when (selectedPracticeMode) {
            SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN -> GameMode.TEAM_DEATHMATCH
            else -> GameMode.FFA_SKIRMISH
        }
        val teamRespawn = false
        val killLimit = if (selectedPracticeMode == SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN) {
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

    private fun refreshPracticeModalUi() {
        applyChoiceStyle(modeFfaBtn, selectedPracticeMode == SettingsPrefs.PRACTICE_MODE_FFA)
        applyChoiceStyle(mode4v4Btn, selectedPracticeMode == SettingsPrefs.PRACTICE_MODE_4V4_NO_RESPAWN)

        mapValueView.text = selectedMapId.displayName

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

        val maxBots = SettingsPrefs.maxBotsForPracticeMode(selectedPracticeMode)
        val safeBots = selectedBotCount.coerceIn(SettingsPrefs.MIN_PRACTICE_BOTS, maxBots)
        selectedBotCount = safeBots
        botCountValueView.text = "$safeBots / $maxBots"

        val mins = TIME_OPTIONS_MIN[selectedTimeIdx.coerceIn(0, TIME_OPTIONS_MIN.size - 1)]
        timeValueView.text = if (mins <= 0) "Sin límite" else "$mins min"
    }

    private fun applyChoiceStyle(button: Button, selected: Boolean) {
        button.setBackgroundColor(if (selected) COLOR_ACCENT else COLOR_INACTIVE_BG)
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
        val COLOR_ACCENT: Int = Color.rgb(45, 43, 140)
        val COLOR_INACTIVE_BG: Int = Color.rgb(26, 29, 40)
        val COLOR_INACTIVE_TEXT: Int = Color.rgb(194, 204, 224)
        val COLOR_ACTIVE_GREEN: Int = Color.rgb(34, 92, 62)
    }
}
