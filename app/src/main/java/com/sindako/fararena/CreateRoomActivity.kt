package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

class CreateRoomActivity : Activity() {

    private var roundIdx: Int = 1
    private var killLimitIdx: Int = 1
    private var roundWinIdx: Int = 0
    private var currentMode: GameMode = GameMode.FFA_SKIRMISH
    private var currentMapId: MapId = MapId.ARENA_CORE

    private lateinit var roundValueView: TextView
    private lateinit var modeValueView: TextView
    private lateinit var modeDescView: TextView
    private lateinit var limitLabelView: TextView
    private lateinit var limitValueView: TextView
    private lateinit var mapNameView: TextView
    private lateinit var mapDimensionsView: TextView
    private lateinit var mapDescView: TextView
    private lateinit var mapPreviewView: MapPreviewView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_create_room)

        val roomNameInput = findViewById<EditText>(R.id.et_room_name)
        val passwordInput = findViewById<EditText>(R.id.et_room_password)
        roundValueView = findViewById(R.id.tv_round_value)
        modeValueView = findViewById(R.id.tv_mode_value)
        modeDescView = findViewById(R.id.tv_game_mode_desc)
        limitLabelView = findViewById(R.id.tv_limit_label)
        limitValueView = findViewById(R.id.tv_limit_value)
        mapNameView = findViewById(R.id.tv_map_name)
        mapDimensionsView = findViewById(R.id.tv_map_dimensions)
        mapDescView = findViewById(R.id.tv_map_desc)
        mapPreviewView = findViewById(R.id.map_preview_view)

        roomNameInput.setText(GamePrefs.getLastRoomName(this))
        currentMode = GamePrefs.getLastGameMode(this)
        currentMapId = GamePrefs.getLastMapId(this)
        killLimitIdx = indexOfOption(KILL_LIMIT_OPTIONS, GameMode.FFA_SKIRMISH.defaultKillLimit, 1)
        roundWinIdx = indexOfOption(ROUND_WIN_OPTIONS, GameMode.TEAM_DEATHMATCH.defaultKillLimit, 0)

        refreshUi()

        findViewById<Button>(R.id.btn_round_prev).setOnClickListener {
            roundIdx = wrapIndex(roundIdx - 1, ROUND_OPTIONS.size)
            refreshUi()
        }
        findViewById<Button>(R.id.btn_round_next).setOnClickListener {
            roundIdx = wrapIndex(roundIdx + 1, ROUND_OPTIONS.size)
            refreshUi()
        }

        val toggleMode = {
            currentMode = if (currentMode == GameMode.TEAM_DEATHMATCH) {
                GameMode.FFA_SKIRMISH
            } else {
                GameMode.TEAM_DEATHMATCH
            }
            refreshUi()
        }
        findViewById<Button>(R.id.btn_mode_prev).setOnClickListener { toggleMode() }
        findViewById<Button>(R.id.btn_mode_next).setOnClickListener { toggleMode() }

        findViewById<Button>(R.id.btn_limit_prev).setOnClickListener {
            if (currentMode.isRoundBased) {
                roundWinIdx = wrapIndex(roundWinIdx - 1, ROUND_WIN_OPTIONS.size)
            } else {
                killLimitIdx = wrapIndex(killLimitIdx - 1, KILL_LIMIT_OPTIONS.size)
            }
            refreshUi()
        }
        findViewById<Button>(R.id.btn_limit_next).setOnClickListener {
            if (currentMode.isRoundBased) {
                roundWinIdx = wrapIndex(roundWinIdx + 1, ROUND_WIN_OPTIONS.size)
            } else {
                killLimitIdx = wrapIndex(killLimitIdx + 1, KILL_LIMIT_OPTIONS.size)
            }
            refreshUi()
        }

        findViewById<Button>(R.id.btn_map_prev).setOnClickListener {
            currentMapId = currentMapId.stepped(-1)
            refreshUi()
        }
        findViewById<Button>(R.id.btn_map_next).setOnClickListener {
            currentMapId = currentMapId.stepped(1)
            refreshUi()
        }

        findViewById<Button>(R.id.btn_create_back).setOnClickListener {
            finish()
        }

        findViewById<Button>(R.id.btn_start_room).setOnClickListener {
            val roomName = GamePrefs.sanitizeRoomName(roomNameInput.text.toString())
            GamePrefs.setLastRoomName(this, roomName)
            GamePrefs.setLastGameMode(this, currentMode)
            GamePrefs.setLastMapId(this, currentMapId)

            val roundMinutes = ROUND_OPTIONS[roundIdx]
            val killLimit = if (currentMode.isRoundBased) {
                ROUND_WIN_OPTIONS[roundWinIdx]
            } else {
                KILL_LIMIT_OPTIONS[killLimitIdx]
            }

            val rawPassword = passwordInput.text.toString()
            val hasPassword = rawPassword.isNotEmpty()
            val passwordHash = if (hasPassword) GamePrefs.sha256Hex(rawPassword) else ""

            val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(this@CreateRoomActivity.intent, this@CreateRoomActivity)
            val skin = SkinPrefs.SkinSnapshot.fromIntent(this@CreateRoomActivity.intent, this@CreateRoomActivity)
            val intent = Intent(this, MainActivity::class.java).apply {
                putExtra(GamePrefs.EXTRA_ROLE, NetworkManager.Role.HOST.name)
                putExtra(GamePrefs.EXTRA_IS_HOST, true)
                putExtra(GamePrefs.EXTRA_HOST_PORT, NetworkManager.HOST_PORT)
                putExtra(GamePrefs.EXTRA_ROOM_NAME, roomName)
                putExtra(GamePrefs.EXTRA_ROUND_MINUTES, roundMinutes)
                putExtra(GamePrefs.EXTRA_GAME_MODE, currentMode.wireCode)
                putExtra(GamePrefs.EXTRA_KILL_LIMIT, killLimit)
                putExtra(GamePrefs.EXTRA_MAP_ID, currentMapId.wireCode)
                putExtra("mapId", currentMapId.name)
                putExtra(GamePrefs.EXTRA_HAS_PASSWORD, hasPassword)
                putExtra(GamePrefs.EXTRA_PASSWORD_HASH, passwordHash)
                putExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH, skin.resolveCustomSkinPath(this@CreateRoomActivity))
                putExtra(GamePrefs.EXTRA_LINEAR_FILTER, SettingsPrefs.isLinearTextureFilter(this@CreateRoomActivity))
            }
            weapons.writeToIntent(intent)
            skin.writeToIntent(intent)
            startActivity(intent)
        }

        applyImmersiveFullscreen()
    }

    private fun refreshUi() {
        val roundMin = ROUND_OPTIONS[roundIdx]
        roundValueView.text = "$roundMin min"
        modeValueView.text = currentMode.displayName
        modeDescView.text = currentMode.description
        if (currentMode.isRoundBased) {
            val roundsToWin = ROUND_WIN_OPTIONS[roundWinIdx]
            val bestOf = if (roundsToWin >= 3) 5 else 3
            limitLabelView.setText(R.string.label_round_format)
            limitValueView.text = "Mejor de $bestOf ($roundsToWin R)"
        } else {
            val killLimit = KILL_LIMIT_OPTIONS[killLimitIdx]
            limitLabelView.setText(R.string.label_kill_limit)
            limitValueView.text = "$killLimit bajas"
        }
        mapNameView.text = currentMapId.displayName
        mapDimensionsView.text = currentMapId.dimensionsLabel
        mapDescView.text = currentMapId.description
        mapPreviewView.setMapAndMode(currentMapId, currentMode)
    }

    private fun wrapIndex(idx: Int, size: Int): Int {
        return ((idx % size) + size) % size
    }

    private fun indexOfOption(options: IntArray, target: Int, fallback: Int): Int {
        for (i in options.indices) {
            if (options[i] == target) return i
        }
        return fallback
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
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

    companion object {
        private val ROUND_OPTIONS = intArrayOf(3, 5, 10)
        private val KILL_LIMIT_OPTIONS = intArrayOf(15, 20, 30, 40)
        private val ROUND_WIN_OPTIONS = intArrayOf(2, 3)
    }
}
