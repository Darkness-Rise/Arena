package com.sindako.fararena

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.sindako.fararena.network.LanProtocol
import com.sindako.fararena.network.NetTransport
import com.sindako.fararena.network.OnlineRelayTransport

class CreateRoomActivity : Activity() {

    private var roundIdx: Int = 1
    private var killLimitIdx: Int = 1
    private var roundWinIdx: Int = 0
    private var currentMode: GameMode = GameMode.FFA
    private var currentMapId: MapId = MapId.SUN_ARENA
    private var selectedHostTeam: Int = GameMode.TEAM_ALPHA

    private var useOnlineMode: Boolean = false
    private var onlineRoomCode: String = ""
    private var onlineRelayHost: String = OnlineRelayTransport.DEFAULT_RELAY_HOST
    private var onlineRelayPort: Int = OnlineRelayTransport.DEFAULT_RELAY_PORT

    private lateinit var titleView: TextView
    private lateinit var onlineCodeBar: View
    private lateinit var onlineCodeView: TextView
    private lateinit var copyCodeBtn: Button
    private lateinit var roomNameInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var roundValueView: TextView
    private lateinit var modeValueView: TextView
    private lateinit var modeDescView: TextView
    private lateinit var limitLabelView: TextView
    private lateinit var limitValueView: TextView
    private lateinit var mapNameView: TextView
    private lateinit var mapDimensionsView: TextView
    private lateinit var mapDescView: TextView
    private lateinit var mapPreviewView: MapPreviewView
    private lateinit var teamSelectorContainer: View
    private lateinit var teamAlphaBtn: Button
    private lateinit var teamBravoBtn: Button
    private lateinit var passwordCol: View
    private lateinit var roundRow: View
    private lateinit var limitRow: View
    private lateinit var brNoticeView: TextView
    private lateinit var mapPrevBtn: Button
    private lateinit var mapNextBtn: Button
    private lateinit var liveStatusView: TextView
    private lateinit var playersCountView: TextView
    private lateinit var playersListContainer: LinearLayout

    private var lobbyNet: NetworkManager? = null
    private var launchedMatch: Boolean = false
    private var closedExplicitly: Boolean = false
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
    private val snapScratch: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()
    private val playerRows: ArrayList<TextView> = ArrayList(PlayerState.MAX_PLAYERS)

    private val syncConfigRunnable: Runnable = Runnable {
        pushConfigToLiveHost()
    }

    private val playersRefreshRunnable: Runnable = object : Runnable {
        override fun run() {
            if (closedExplicitly || launchedMatch || isFinishing) return
            refreshConnectedPlayersUi()
            mainHandler.postDelayed(this, PLAYERS_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_create_room)

        titleView = findViewById(R.id.tv_create_room_title)
        onlineCodeBar = findViewById(R.id.ll_create_online_code_bar)
        onlineCodeView = findViewById(R.id.tv_create_room_code)
        copyCodeBtn = findViewById(R.id.btn_create_copy_code)
        roomNameInput = findViewById(R.id.et_room_name)
        passwordInput = findViewById(R.id.et_room_password)
        roundValueView = findViewById(R.id.tv_round_value)
        modeValueView = findViewById(R.id.tv_mode_value)
        modeDescView = findViewById(R.id.tv_game_mode_desc)
        limitLabelView = findViewById(R.id.tv_limit_label)
        limitValueView = findViewById(R.id.tv_limit_value)
        mapNameView = findViewById(R.id.tv_map_name)
        mapDimensionsView = findViewById(R.id.tv_map_dimensions)
        mapDescView = findViewById(R.id.tv_map_desc)
        mapPreviewView = findViewById(R.id.map_preview_view)
        teamSelectorContainer = findViewById(R.id.ll_create_team_selector)
        teamAlphaBtn = findViewById(R.id.btn_create_team_alpha)
        teamBravoBtn = findViewById(R.id.btn_create_team_bravo)
        passwordCol = findViewById(R.id.ll_create_password_col)
        roundRow = findViewById(R.id.ll_create_round_row)
        limitRow = findViewById(R.id.ll_create_limit_row)
        brNoticeView = findViewById(R.id.tv_create_br_notice)
        mapPrevBtn = findViewById(R.id.btn_map_prev)
        mapNextBtn = findViewById(R.id.btn_map_next)
        liveStatusView = findViewById(R.id.tv_lobby_live_status)
        playersCountView = findViewById(R.id.tv_create_players_count)
        playersListContainer = findViewById(R.id.ll_create_players_list)

        useOnlineMode = intent.getBooleanExtra(GamePrefs.EXTRA_USE_ONLINE, false)
        onlineRelayHost = intent.getStringExtra(GamePrefs.EXTRA_RELAY_HOST)
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: SettingsPrefs.getOnlineServerUrl(this)
        onlineRelayPort = intent.getIntExtra(
            GamePrefs.EXTRA_RELAY_PORT,
            SettingsPrefs.getOnlineRelayPort(this)
        ).coerceIn(80, 65535)
        val requestedCode = OnlineRelayTransport.normalizeRoomCode(intent.getStringExtra(GamePrefs.EXTRA_ROOM_CODE))
        onlineRoomCode = if (useOnlineMode) {
            requestedCode.ifEmpty { OnlineRelayTransport.generateRoomCode() }
        } else {
            ""
        }
        if (useOnlineMode) {
            titleView.text = "Crear sala Online"
            onlineCodeBar.visibility = View.VISIBLE
            onlineCodeView.text = "Código: $onlineRoomCode"
        } else {
            titleView.setText(R.string.title_create_room)
            onlineCodeBar.visibility = View.GONE
        }

        buildPreallocatedPlayerRows()

        roomNameInput.setText(intent.getStringExtra(GamePrefs.EXTRA_ROOM_NAME) ?: GamePrefs.getLastRoomName(this))
        val loadedMode = GamePrefs.getLastGameMode(this)
        currentMode = if (!loadedMode.isPlayable) GameMode.FFA else loadedMode
        currentMapId = GamePrefs.getLastMapId(this).ensureSupportedForMode(currentMode)
        killLimitIdx = indexOfOption(KILL_LIMIT_OPTIONS, GameMode.FFA.defaultKillLimit, 1)
        roundWinIdx = indexOfOption(ROUND_WIN_OPTIONS, GameMode.TDM.defaultKillLimit, 0)
        selectedHostTeam = if (intent.getIntExtra(GamePrefs.EXTRA_HOST_TEAM_ID, GameMode.TEAM_ALPHA) == GameMode.TEAM_BRAVO) {
            GameMode.TEAM_BRAVO
        } else {
            GameMode.TEAM_ALPHA
        }

        copyCodeBtn.setOnClickListener {
            SoundManager.playUiClick()
            if (onlineRoomCode.isNotEmpty()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("FAR Room Code", onlineRoomCode))
                Toast.makeText(this, "Código copiado: $onlineRoomCode", Toast.LENGTH_SHORT).show()
            }
        }

        // Abre inmediatamente el servidor/anuncio LAN u Online en estado de espera
        openLiveHostLobby()
        refreshUi()
        refreshConnectedPlayersUi()

        val configWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                mainHandler.removeCallbacks(syncConfigRunnable)
                mainHandler.postDelayed(syncConfigRunnable, TEXT_SYNC_DEBOUNCE_MS)
            }
        }
        roomNameInput.addTextChangedListener(configWatcher)
        passwordInput.addTextChangedListener(configWatcher)

        findViewById<Button>(R.id.btn_round_prev).setOnClickListener {
            SoundManager.playUiClick()
            roundIdx = wrapIndex(roundIdx - 1, ROUND_OPTIONS.size)
            refreshUi()
            pushConfigToLiveHost()
        }
        findViewById<Button>(R.id.btn_round_next).setOnClickListener {
            SoundManager.playUiClick()
            roundIdx = wrapIndex(roundIdx + 1, ROUND_OPTIONS.size)
            refreshUi()
            pushConfigToLiveHost()
        }

        val cycleMode: (Int) -> Unit = { dir ->
            SoundManager.playUiClick()
            val modes = GameMode.values()
            val nextIdx = wrapIndex(currentMode.ordinal + dir, modes.size)
            currentMode = modes[nextIdx]
            currentMapId = currentMapId.ensureSupportedForMode(currentMode)
            refreshUi()
            if (currentMode.isPlayable) {
                pushConfigToLiveHost()
            }
            refreshConnectedPlayersUi()
        }
        findViewById<Button>(R.id.btn_mode_prev).setOnClickListener { cycleMode(-1) }
        findViewById<Button>(R.id.btn_mode_next).setOnClickListener { cycleMode(1) }

        findViewById<Button>(R.id.btn_limit_prev).setOnClickListener {
            SoundManager.playUiClick()
            if (currentMode.isRoundBased) {
                roundWinIdx = wrapIndex(roundWinIdx - 1, ROUND_WIN_OPTIONS.size)
            } else {
                killLimitIdx = wrapIndex(killLimitIdx - 1, KILL_LIMIT_OPTIONS.size)
            }
            refreshUi()
            pushConfigToLiveHost()
        }
        findViewById<Button>(R.id.btn_limit_next).setOnClickListener {
            SoundManager.playUiClick()
            if (currentMode.isRoundBased) {
                roundWinIdx = wrapIndex(roundWinIdx + 1, ROUND_WIN_OPTIONS.size)
            } else {
                killLimitIdx = wrapIndex(killLimitIdx + 1, KILL_LIMIT_OPTIONS.size)
            }
            refreshUi()
            pushConfigToLiveHost()
        }

        mapPrevBtn.setOnClickListener {
            SoundManager.playUiClick()
            currentMapId = currentMapId.steppedForMode(currentMode, -1)
            refreshUi()
            pushConfigToLiveHost()
        }
        mapNextBtn.setOnClickListener {
            SoundManager.playUiClick()
            currentMapId = currentMapId.steppedForMode(currentMode, 1)
            refreshUi()
            pushConfigToLiveHost()
        }

        teamAlphaBtn.setOnClickListener {
            SoundManager.playUiClick()
            if (selectedHostTeam != GameMode.TEAM_ALPHA) {
                selectedHostTeam = GameMode.TEAM_ALPHA
                refreshTeamButtons()
                pushConfigToLiveHost()
                refreshConnectedPlayersUi()
            }
        }
        teamBravoBtn.setOnClickListener {
            SoundManager.playUiClick()
            if (selectedHostTeam != GameMode.TEAM_BRAVO) {
                selectedHostTeam = GameMode.TEAM_BRAVO
                refreshTeamButtons()
                pushConfigToLiveHost()
                refreshConnectedPlayersUi()
            }
        }

        findViewById<Button>(R.id.btn_create_back).setOnClickListener {
            SoundManager.playUiClick()
            cancelAndCloseLobby()
        }

        findViewById<Button>(R.id.btn_start_room).setOnClickListener {
            SoundManager.playUiClick()
            launchMatchFromLiveLobby()
        }

        applyImmersiveFullscreen()
    }

    private fun openLiveHostLobby() {
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val roomName = GamePrefs.sanitizeRoomName(roomNameInput.text.toString())
        val rawPassword = passwordInput.text.toString()
        val passwordHash = if (rawPassword.isNotEmpty()) GamePrefs.sha256Hex(rawPassword) else ""
        val roundMinutes = ROUND_OPTIONS[roundIdx]
        val killLimit = currentLimitValue()
        val hostTeam = if (currentMode.allowsTeams) selectedHostTeam else GameMode.TEAM_NONE

        val existing = if (useOnlineMode) LanHostSession.consume() else null
        if (existing != null &&
            existing.isOnlineMode &&
            existing.role == NetworkManager.Role.HOST &&
            !existing.isSessionClosed
        ) {
            onlineRoomCode = existing.activeRoomCode.ifEmpty { onlineRoomCode }
            onlineRelayHost = existing.activeRelayHost.ifEmpty { onlineRelayHost }
            onlineRelayPort = existing.activeRelayPort
            onlineCodeView.text = "Código: $onlineRoomCode"
            existing.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
            existing.setLocalProfile(weapons, skin)
            existing.updateHostLobbyConfig(
                name = roomName,
                passwordHashHex = passwordHash,
                roundMins = roundMinutes,
                mode = currentMode,
                customKillLimit = killLimit,
                selectedMap = currentMapId,
                preferredHostTeam = hostTeam
            )
            lobbyNet = existing
            LanHostSession.store(existing)
            return
        }
        existing?.closeSession(LanProtocol.REASON_HOST_LEFT)

        val net = NetworkManager(applicationContext)
        net.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
        net.setLocalProfile(weapons, skin)

        net.startHost(
            name = roomName,
            roundMins = roundMinutes,
            passwordHashHex = passwordHash,
            skinId = skin.presetSkinIndex,
            weaponDamage = weapons.activeWeapon().damage,
            port = NetworkManager.HOST_PORT,
            mode = currentMode,
            customKillLimit = killLimit,
            selectedMap = currentMapId,
            preferredHostTeam = hostTeam,
            startWaiting = true,
            useOnlineRelay = useOnlineMode,
            onlineRoomCode = onlineRoomCode,
            relayHost = onlineRelayHost,
            relayPort = onlineRelayPort
        )
        if (useOnlineMode && net.activeRoomCode.isNotEmpty()) {
            onlineRoomCode = net.activeRoomCode
            onlineCodeView.text = "Código: $onlineRoomCode"
        }
        lobbyNet = net
        LanHostSession.store(net)
    }

    private fun pushConfigToLiveHost() {
        val net = lobbyNet ?: return
        if (!currentMode.isPlayable) return
        val roomName = GamePrefs.sanitizeRoomName(roomNameInput.text.toString())
        val rawPassword = passwordInput.text.toString()
        val passwordHash = if (rawPassword.isNotEmpty()) GamePrefs.sha256Hex(rawPassword) else ""
        net.updateHostLobbyConfig(
            name = roomName,
            passwordHashHex = passwordHash,
            roundMins = ROUND_OPTIONS[roundIdx],
            mode = currentMode,
            customKillLimit = currentLimitValue(),
            selectedMap = currentMapId,
            preferredHostTeam = if (currentMode.allowsTeams) selectedHostTeam else GameMode.TEAM_NONE
        )
    }

    private fun launchMatchFromLiveLobby() {
        if (launchedMatch || closedExplicitly) return
        if (!currentMode.isPlayable) {
            Toast.makeText(this, "${currentMode.displayName}: Próximamente / Coming Soon", Toast.LENGTH_SHORT).show()
            return
        }
        launchedMatch = true
        mainHandler.removeCallbacksAndMessages(null)

        val roomName = GamePrefs.sanitizeRoomName(roomNameInput.text.toString())
        GamePrefs.setLastRoomName(this, roomName)
        GamePrefs.setLastGameMode(this, currentMode)
        GamePrefs.setLastMapId(this, currentMapId)

        val roundMinutes = ROUND_OPTIONS[roundIdx]
        val killLimit = currentLimitValue()
        val rawPassword = passwordInput.text.toString()
        val hasPassword = rawPassword.isNotEmpty()
        val passwordHash = if (hasPassword) GamePrefs.sha256Hex(rawPassword) else ""
        val selectedTeam = if (currentMode.allowsTeams) selectedHostTeam else GameMode.TEAM_NONE

        lobbyNet?.beginMatchFromHostLobby(
            name = roomName,
            passwordHashHex = passwordHash,
            roundMins = roundMinutes,
            mode = currentMode,
            customKillLimit = killLimit,
            selectedMap = currentMapId,
            preferredHostTeam = selectedTeam
        )

        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val matchIntent = Intent(this, MainActivity::class.java).apply {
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
            putExtra(GamePrefs.EXTRA_HOST_TEAM_ID, selectedTeam)
            putExtra(GamePrefs.EXTRA_USE_ONLINE, useOnlineMode)
            putExtra(GamePrefs.EXTRA_ROOM_CODE, onlineRoomCode)
            putExtra(GamePrefs.EXTRA_RELAY_HOST, onlineRelayHost)
            putExtra(GamePrefs.EXTRA_RELAY_PORT, onlineRelayPort)
        }
        weapons.writeToIntent(matchIntent)
        skin.writeToIntent(matchIntent)
        startActivity(matchIntent)
        finish()
    }

    private fun cancelAndCloseLobby() {
        if (closedExplicitly) return
        closedExplicitly = true
        mainHandler.removeCallbacksAndMessages(null)
        lobbyNet = null
        LanHostSession.closeAndClear(LanProtocol.REASON_HOST_LEFT)
        finish()
    }

    private fun buildPreallocatedPlayerRows() {
        playersListContainer.removeAllViews()
        playerRows.clear()
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val tv = TextView(this).apply {
                textSize = 11f
                setTextColor(Color.rgb(224, 230, 244))
                setPadding(4, 2, 4, 2)
                isSingleLine = true
                visibility = View.GONE
            }
            playerRows.add(tv)
            playersListContainer.addView(tv)
        }
    }

    private fun refreshConnectedPlayersUi() {
        val net = lobbyNet ?: return
        net.snapshotScoreboard(snapScratch)
        val count = snapScratch.entryCount.coerceIn(0, PlayerState.MAX_PLAYERS)
        val maxCap = if (useOnlineMode) net.activeMaxPlayers.coerceAtLeast(currentMode.maxPlayers) else PlayerState.MAX_PLAYERS
        playersCountView.text = "$count/$maxCap"

        if (useOnlineMode) {
            if (net.activeRoomCode.isNotEmpty() && net.activeRoomCode != onlineRoomCode) {
                onlineRoomCode = net.activeRoomCode
                onlineCodeView.text = "Código: $onlineRoomCode"
            }
            val cState = net.transportConnectionState
            val stateLabel = OnlineRelayTransport.formatConnectionStatus(
                state = cState,
                playerCount = count,
                maxPlayers = maxCap,
                detail = net.transportStatusDetail
            )
            liveStatusView.text = "ONLINE · $onlineRoomCode · $stateLabel"
            liveStatusView.setTextColor(
                when (cState) {
                    NetTransport.ConnectionState.IN_ROOM -> COLOR_STATUS_GREEN
                    NetTransport.ConnectionState.CONNECTING,
                    NetTransport.ConnectionState.RECONNECTING -> COLOR_STATUS_WARN
                    NetTransport.ConnectionState.ERROR_TIMEOUT -> COLOR_STATUS_ERR
                    NetTransport.ConnectionState.DISCONNECTED -> COLOR_STATUS_MUTED
                }
            )
        } else {
            val ipText = net.hostIpText
            liveStatusView.text = if (ipText.isNotEmpty() && ipText != "-") {
                "SALA ABIERTA LAN · $ipText:${NetworkManager.HOST_PORT}"
            } else {
                "SALA ABIERTA LAN · Esperando jugadores..."
            }
            liveStatusView.setTextColor(COLOR_STATUS_GREEN)
        }
        val showTeams = currentMode.allowsTeams
        val hostNick = GamePrefs.getPlayerNickname(this)

        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val tv = playerRows[i]
            if (i < count && snapScratch.entries[i].active) {
                val e = snapScratch.entries[i]
                val roleLabel = if (e.playerId == 0) "$hostNick (Host)" else "J${e.playerId + 1}"
                if (showTeams) {
                    val isBravo = e.team == GameMode.TEAM_BRAVO
                    val teamTag = if (isBravo) " · Equipo 2" else " · Equipo 1"
                    tv.text = "$roleLabel$teamTag"
                    tv.setTextColor(if (isBravo) Color.rgb(255, 168, 174) else Color.rgb(156, 198, 255))
                } else {
                    tv.text = roleLabel
                    tv.setTextColor(if (e.playerId == 0) Color.rgb(242, 244, 248) else Color.rgb(200, 210, 232))
                }
                tv.visibility = View.VISIBLE
            } else {
                tv.visibility = View.GONE
            }
        }
    }

    private fun refreshUi() {
        val isBr = currentMode == GameMode.BR
        val roundMin = ROUND_OPTIONS[roundIdx]
        roundValueView.text = "$roundMin min"
        modeValueView.text = if (currentMode.isPlayable) {
            currentMode.displayName
        } else {
            "${currentMode.displayName} (Soon)"
        }
        modeDescView.text = currentMode.description

        passwordCol.visibility = if (isBr) View.GONE else View.VISIBLE
        roundRow.visibility = if (isBr) View.GONE else View.VISIBLE
        limitRow.visibility = if (isBr) View.GONE else View.VISIBLE
        brNoticeView.visibility = if (isBr) View.VISIBLE else View.GONE
        if (isBr) {
            brNoticeView.text = if (currentMode.isPlayable) {
                "Battle Royale · Hasta ${GameMode.BR.maxPlayers} jugadores · Sin límite de bajas"
            } else {
                "Battle Royale · Mapa exclusivo Nexterra Basin · Próximamente / Coming Soon"
            }
        }

        if (!currentMode.isPlayable) {
            limitLabelView.text = "Estado"
            limitValueView.text = "Próximamente"
        } else if (currentMode.isRoundBased) {
            val roundsToWin = ROUND_WIN_OPTIONS[roundWinIdx]
            limitLabelView.setText(R.string.label_round_format)
            limitValueView.text = "Primero a $roundsToWin R"
        } else {
            val killLimit = KILL_LIMIT_OPTIONS[killLimitIdx]
            limitLabelView.setText(R.string.label_kill_limit)
            limitValueView.text = "$killLimit bajas"
        }

        currentMapId = currentMapId.ensureSupportedForMode(currentMode)
        val availableMaps = MapId.forMode(currentMode)
        val canCycleMaps = availableMaps.size > 1
        mapPrevBtn.isEnabled = canCycleMaps
        mapNextBtn.isEnabled = canCycleMaps
        mapPrevBtn.alpha = if (canCycleMaps) 1f else 0.35f
        mapNextBtn.alpha = if (canCycleMaps) 1f else 0.35f

        mapNameView.text = currentMapId.displayName
        mapDimensionsView.text = currentMapId.dimensionsLabel
        mapDescView.text = currentMapId.description
        mapPreviewView.setMapAndMode(currentMapId, currentMode)

        teamSelectorContainer.visibility = if (!isBr && currentMode.allowsTeams && currentMode.isPlayable) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.btn_start_room).apply {
            isEnabled = currentMode.isPlayable
            alpha = if (currentMode.isPlayable) 1f else 0.45f
            text = if (currentMode.isPlayable) "Iniciar partida" else "Coming Soon"
        }
        refreshTeamButtons()
    }

    private fun refreshTeamButtons() {
        val alphaSelected = selectedHostTeam == GameMode.TEAM_ALPHA
        teamAlphaBtn.setBackgroundColor(if (alphaSelected) Color.rgb(43, 66, 120) else Color.rgb(24, 32, 52))
        teamAlphaBtn.setTextColor(if (alphaSelected) Color.WHITE else Color.rgb(176, 194, 224))
        teamBravoBtn.setBackgroundColor(if (!alphaSelected) Color.rgb(122, 42, 52) else Color.rgb(43, 24, 28))
        teamBravoBtn.setTextColor(if (!alphaSelected) Color.WHITE else Color.rgb(220, 184, 188))
    }

    private fun currentLimitValue(): Int {
        return if (currentMode.isRoundBased) {
            ROUND_WIN_OPTIONS[roundWinIdx]
        } else {
            KILL_LIMIT_OPTIONS[killLimitIdx]
        }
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

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        if (!closedExplicitly && !launchedMatch) {
            mainHandler.removeCallbacks(playersRefreshRunnable)
            mainHandler.post(playersRefreshRunnable)
        }
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        mainHandler.removeCallbacks(playersRefreshRunnable)
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (!launchedMatch) {
            lobbyNet = null
            LanHostSession.closeAndClear(LanProtocol.REASON_HOST_LEFT)
        }
        SoundManager.releaseRef()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        cancelAndCloseLobby()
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
        private val ROUND_WIN_OPTIONS = intArrayOf(TeamMatchController.TARGET_ROUND_WINS, 3, 5)
        private const val PLAYERS_REFRESH_MS: Long = 350L
        private const val TEXT_SYNC_DEBOUNCE_MS: Long = 250L
        private val COLOR_STATUS_GREEN: Int = Color.rgb(127, 211, 155)
        private val COLOR_STATUS_WARN: Int = Color.rgb(252, 211, 77)
        private val COLOR_STATUS_ERR: Int = Color.rgb(248, 113, 113)
        private val COLOR_STATUS_MUTED: Int = Color.rgb(156, 168, 194)
    }
}
