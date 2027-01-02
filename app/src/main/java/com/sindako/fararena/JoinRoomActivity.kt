package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.sindako.fararena.network.CompactWsClient
import com.sindako.fararena.network.LanProtocol
import com.sindako.fararena.network.NetTransport
import com.sindako.fararena.network.OnlineRelayTransport
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class JoinRoomActivity : Activity() {

    private enum class BrowserTab {
        ONLINE,
        LAN
    }

    private lateinit var joinBrowserPanel: LinearLayout
    private lateinit var tabOnlineBtn: Button
    private lateinit var tabLanBtn: Button
    private lateinit var sectionOnline: LinearLayout
    private lateinit var sectionLan: LinearLayout

    // Sección Online (lista, estado y acciones completamente independientes de LAN)
    private lateinit var onlineStateBadge: TextView
    private lateinit var onlineRelayLabel: TextView
    private lateinit var onlineCodeInput: EditText
    private lateinit var onlineCreatedCard: LinearLayout
    private lateinit var onlineCreatedCodeView: TextView
    private lateinit var onlineCreatedMetaView: TextView
    private lateinit var onlineListStatusView: TextView
    private lateinit var onlineRoomListView: ListView
    private lateinit var onlineAdapter: OnlineRoomAdapter
    private val onlineRooms: ArrayList<RoomInfo> = ArrayList()
    private val onlineRoomsLock: Any = Any()

    // Sección LAN (descubrimiento UDP local e IP:puerto manual intactos)
    private lateinit var lanStateBadge: TextView
    private lateinit var lanStatusView: TextView
    private lateinit var lanRoomListView: ListView
    private lateinit var lanAdapter: LanRoomAdapter
    private val lanRooms: ArrayList<RoomInfo> = ArrayList()
    private val lanRoomsLock: Any = Any()

    // Lobby de espera de cliente
    private lateinit var waitingLobbyPanel: LinearLayout
    private lateinit var waitRoomNameView: TextView
    private lateinit var waitStatusView: TextView
    private lateinit var waitOnlineCodeBar: LinearLayout
    private lateinit var waitRoomCodeView: TextView
    private lateinit var waitCopyCodeBtn: Button
    private lateinit var waitMetaView: TextView
    private lateinit var waitTeamSelector: LinearLayout
    private lateinit var waitTeamAlphaBtn: Button
    private lateinit var waitTeamBravoBtn: Button
    private lateinit var waitPlayersCountView: TextView
    private lateinit var waitPlayersListContainer: LinearLayout
    private val waitPlayerRows: ArrayList<TextView> = ArrayList(PlayerState.MAX_PLAYERS)
    private val waitSnapScratch: LanProtocol.ScoreboardSnapMessage = LanProtocol.ScoreboardSnapMessage()

    private val mainHandler: Handler = Handler(Looper.getMainLooper())
    private var activeTab: BrowserTab = BrowserTab.ONLINE

    // Estados de conexión separados por sección
    private var onlineConnState: NetTransport.ConnectionState = NetTransport.ConnectionState.DISCONNECTED
    private var onlineConnPlayerCount: Int = 0
    private var onlineConnMaxPlayers: Int = PlayerState.MAX_PLAYERS
    private var onlineConnDetail: String = ""

    private var lanConnState: NetTransport.ConnectionState = NetTransport.ConnectionState.DISCONNECTED
    private var lanConnPlayerCount: Int = 0
    private var lanConnMaxPlayers: Int = PlayerState.MAX_PLAYERS
    private var lanConnDetail: String = ""

    // Sala Online creada desde la tarjeta de Salas Online
    private var createdOnlineHost: NetworkManager? = null
    private var createdOnlineCode: String = ""
    private var handedOffCreatedOnlineHost: Boolean = false

    // Conexión WebSocket persistente del navegador de Salas Online (fuera del UI thread)
    @Volatile
    private var onlineLobbyActive: Boolean = false
    @Volatile
    private var onlineLobbyWs: CompactWsClient? = null
    @Volatile
    private var onlineLobbyThread: Thread? = null
    @Volatile
    private var onlineLobbyRefreshPending: Boolean = false
    private var onlineLobbyEndpoint: String = ""
    private var onlineLobbyGeneration: Int = 0

    // Descubrimiento UDP LAN
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile
    private var scanning: Boolean = false
    @Volatile
    private var discoverySocket: DatagramSocket? = null
    private var scanThread: Thread? = null

    // Estado de espera de cliente (LAN u Online)
    private var waitingNet: NetworkManager? = null
    private var inWaitingLobby: Boolean = false
    private var launchedMatch: Boolean = false
    private var waitingStartMs: Long = 0L
    private var waitingIsOnline: Boolean = false
    private var waitingRoomCode: String = ""
    private var waitingRelayHost: String = OnlineRelayTransport.DEFAULT_RELAY_HOST
    private var waitingRelayPort: Int = OnlineRelayTransport.DEFAULT_RELAY_PORT
    private var waitingHostIp: String = ""
    private var waitingHostPort: Int = NetworkManager.HOST_PORT
    private var waitingRoomName: String = "Sala FAR"
    private var waitingHasPassword: Boolean = false
    private var waitingPasswordHashHex: String = ""

    private val uiRefreshRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!scanning) return
            pruneStaleLanRoomsAndRefresh()
            mainHandler.postDelayed(this, UI_REFRESH_MS)
        }
    }

    private val onlineHostPollRunnable: Runnable = object : Runnable {
        override fun run() {
            val host = createdOnlineHost ?: return
            if (isFinishing || launchedMatch || handedOffCreatedOnlineHost) return
            refreshCreatedOnlineCardState(host)
            mainHandler.postDelayed(this, ONLINE_HOST_POLL_MS)
        }
    }

    private val waitingPollRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!inWaitingLobby || launchedMatch) return
            pollClientWaitingLobby()
            if (inWaitingLobby && !launchedMatch) {
                mainHandler.postDelayed(this, WAIT_POLL_MS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SoundManager.acquire(this)
        setContentView(R.layout.activity_join_room)

        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi != null) {
            multicastLock = wifi.createMulticastLock("FARArenaFPS:RoomList").apply {
                setReferenceCounted(false)
            }
        }

        joinBrowserPanel = findViewById(R.id.ll_join_browser)
        tabOnlineBtn = findViewById(R.id.btn_tab_online)
        tabLanBtn = findViewById(R.id.btn_tab_lan)
        sectionOnline = findViewById(R.id.ll_section_online)
        sectionLan = findViewById(R.id.ll_section_lan)

        onlineStateBadge = findViewById(R.id.tv_online_state_badge)
        onlineRelayLabel = findViewById(R.id.tv_online_relay_label)
        onlineCodeInput = findViewById(R.id.et_online_code)
        onlineCreatedCard = findViewById(R.id.ll_online_created_card)
        onlineCreatedCodeView = findViewById(R.id.tv_online_created_code)
        onlineCreatedMetaView = findViewById(R.id.tv_online_created_meta)
        onlineListStatusView = findViewById(R.id.tv_online_list_status)
        onlineRoomListView = findViewById(R.id.lv_online_rooms)
        onlineAdapter = OnlineRoomAdapter()
        onlineRoomListView.adapter = onlineAdapter

        lanStateBadge = findViewById(R.id.tv_lan_state_badge)
        lanStatusView = findViewById(R.id.tv_join_status)
        lanRoomListView = findViewById(R.id.lv_rooms)
        lanAdapter = LanRoomAdapter()
        lanRoomListView.adapter = lanAdapter

        waitingLobbyPanel = findViewById(R.id.ll_client_waiting_lobby)
        waitRoomNameView = findViewById(R.id.tv_wait_room_name)
        waitStatusView = findViewById(R.id.tv_wait_status)
        waitOnlineCodeBar = findViewById(R.id.ll_wait_online_code_bar)
        waitRoomCodeView = findViewById(R.id.tv_wait_room_code)
        waitCopyCodeBtn = findViewById(R.id.btn_wait_copy_code)
        waitMetaView = findViewById(R.id.tv_wait_meta)
        waitTeamSelector = findViewById(R.id.ll_wait_team_selector)
        waitTeamAlphaBtn = findViewById(R.id.btn_wait_team_alpha)
        waitTeamBravoBtn = findViewById(R.id.btn_wait_team_bravo)
        waitPlayersCountView = findViewById(R.id.tv_wait_players_count)
        waitPlayersListContainer = findViewById(R.id.ll_wait_players_list)
        buildPreallocatedWaitRows()

        // Tabs claramente separados Online / LAN
        tabOnlineBtn.setOnClickListener { SoundManager.playUiClick(); switchTab(BrowserTab.ONLINE) }
        tabLanBtn.setOnClickListener { SoundManager.playUiClick(); switchTab(BrowserTab.LAN) }
        findViewById<Button>(R.id.btn_join_back).setOnClickListener { SoundManager.playUiClick(); finish() }

        // Acciones Online
        findViewById<Button>(R.id.btn_online_relay_config).setOnClickListener {
            SoundManager.playUiClick()
            showRelayConfigDialog()
        }
        findViewById<Button>(R.id.btn_online_create_room).setOnClickListener {
            SoundManager.playUiClick()
            createOnlineRoomWithCode()
        }
        findViewById<Button>(R.id.btn_online_join_code).setOnClickListener {
            SoundManager.playUiClick()
            val raw = onlineCodeInput.text.toString()
            joinOnlineRoomByCode(raw)
        }
        findViewById<Button>(R.id.btn_online_refresh).setOnClickListener {
            SoundManager.playUiClick()
            refreshOnlineRoomsList()
        }
        findViewById<Button>(R.id.btn_online_copy_code).setOnClickListener {
            SoundManager.playUiClick()
            copyCodeToClipboard(createdOnlineCode)
        }
        findViewById<Button>(R.id.btn_online_open_lobby).setOnClickListener {
            SoundManager.playUiClick()
            openOnlineCreatedRoomConfigurator()
        }
        findViewById<Button>(R.id.btn_online_close_room).setOnClickListener {
            SoundManager.playUiClick()
            closeCreatedOnlineRoom()
        }
        onlineRoomListView.setOnItemClickListener { _, _, position, _ ->
            SoundManager.playUiClick()
            val selected = onlineAdapter.getItem(position)
            onOnlineRoomSelected(selected)
        }

        // Acciones LAN
        lanRoomListView.setOnItemClickListener { _, _, position, _ ->
            SoundManager.playUiClick()
            val selected = lanAdapter.getItem(position)
            onLanRoomSelected(selected)
        }
        findViewById<Button>(R.id.btn_lan_create_room).setOnClickListener {
            SoundManager.playUiClick()
            openLanCreateRoom()
        }
        findViewById<Button>(R.id.btn_enter_ip).setOnClickListener {
            SoundManager.playUiClick()
            showManualIpDialog()
        }
        findViewById<Button>(R.id.btn_join_refresh).setOnClickListener {
            SoundManager.playUiClick()
            synchronized(lanRoomsLock) {
                lanRooms.clear()
            }
            lanAdapter.notifyDataSetChanged()
            setLanConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
            lanStatusView.text = "Buscando salas UDP en la red local..."
        }

        // Acciones Waiting Lobby
        waitCopyCodeBtn.setOnClickListener {
            SoundManager.playUiClick()
            copyCodeToClipboard(waitingRoomCode)
        }
        findViewById<Button>(R.id.btn_wait_leave).setOnClickListener {
            SoundManager.playUiClick()
            leaveClientWaitingLobby(resumeScan = true)
        }
        waitTeamAlphaBtn.setOnClickListener {
            SoundManager.playUiClick()
            waitingNet?.requestClientTeamChange(GameMode.TEAM_ALPHA)
            refreshWaitTeamButtons(GameMode.TEAM_ALPHA)
        }
        waitTeamBravoBtn.setOnClickListener {
            SoundManager.playUiClick()
            waitingNet?.requestClientTeamChange(GameMode.TEAM_BRAVO)
            refreshWaitTeamButtons(GameMode.TEAM_BRAVO)
        }

        refreshRelayEndpointLabel()
        setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
        setLanConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")

        val startTab = if (SettingsPrefs.isOnlineNetworkMode(this)) BrowserTab.ONLINE else BrowserTab.LAN
        switchTab(startTab)

        applyImmersiveFullscreen()
    }

    override fun onStart() {
        super.onStart()
        SoundManager.onMenuActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        SoundManager.onMenuActivityResumed(this)
        refreshRelayEndpointLabel()
        if (launchedMatch) {
            launchedMatch = false
        }
        if (handedOffCreatedOnlineHost) {
            handedOffCreatedOnlineHost = false
            createdOnlineHost = null
            createdOnlineCode = ""
            onlineCreatedCard.visibility = View.GONE
            setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
        }
        if (inWaitingLobby) {
            mainHandler.removeCallbacks(waitingPollRunnable)
            mainHandler.post(waitingPollRunnable)
        } else {
            if (createdOnlineHost != null) {
                mainHandler.removeCallbacks(onlineHostPollRunnable)
                mainHandler.post(onlineHostPollRunnable)
            }
            if (activeTab == BrowserTab.LAN) {
                stopOnlineLobbySocket(resetBadge = false)
                startLanDiscovery()
            } else if (createdOnlineHost == null && OnlineRelayTransport.isHttpOrWsEndpoint(SettingsPrefs.getOnlineServerUrl(this))) {
                startOnlineLobbySocket(requestRefresh = true)
            }
        }
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        stopLanDiscovery()
        stopOnlineLobbySocket(resetBadge = false)
        mainHandler.removeCallbacks(onlineHostPollRunnable)
        mainHandler.removeCallbacks(waitingPollRunnable)
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        stopLanDiscovery()
        stopOnlineLobbySocket(resetBadge = false)
        mainHandler.removeCallbacksAndMessages(null)
        if (!launchedMatch) {
            waitingNet = null
            LanHostSession.closeClientAndClear(LanProtocol.REASON_VOLUNTARY)
        }
        if (!handedOffCreatedOnlineHost && createdOnlineHost != null) {
            createdOnlineHost = null
            LanHostSession.closeAndClear(LanProtocol.REASON_HOST_LEFT)
        }
        SoundManager.releaseRef()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inWaitingLobby) {
            leaveClientWaitingLobby(resumeScan = true)
            return
        }
        super.onBackPressed()
    }

    private fun switchTab(tab: BrowserTab) {
        activeTab = tab
        val isOnline = tab == BrowserTab.ONLINE
        sectionOnline.visibility = if (isOnline) View.VISIBLE else View.GONE
        sectionLan.visibility = if (isOnline) View.GONE else View.VISIBLE

        tabOnlineBtn.setBackgroundResource(
            if (isOnline) R.drawable.bg_settings_tab_selected else R.drawable.bg_settings_tab_normal
        )
        tabOnlineBtn.setTextColor(if (isOnline) Color.WHITE else Color.rgb(184, 194, 216))
        tabLanBtn.setBackgroundResource(
            if (!isOnline) R.drawable.bg_settings_tab_selected else R.drawable.bg_settings_tab_normal
        )
        tabLanBtn.setTextColor(if (!isOnline) Color.WHITE else Color.rgb(184, 194, 216))

        if (isOnline) {
            stopLanDiscovery()
            if (!inWaitingLobby && createdOnlineHost == null &&
                OnlineRelayTransport.isHttpOrWsEndpoint(SettingsPrefs.getOnlineServerUrl(this))
            ) {
                startOnlineLobbySocket(requestRefresh = true)
            }
        } else if (!inWaitingLobby) {
            stopOnlineLobbySocket(resetBadge = createdOnlineHost == null)
            startLanDiscovery()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Sección SALAS ONLINE
    // ─────────────────────────────────────────────────────────────────────────────

    private fun refreshRelayEndpointLabel() {
        val serverUrl = SettingsPrefs.getOnlineServerUrl(this)
        onlineRelayLabel.text = "Servidor: ${OnlineRelayTransport.displayHost(serverUrl)}"
    }

    private fun setOnlineConnectionState(
        state: NetTransport.ConnectionState,
        playerCount: Int,
        maxPlayers: Int,
        detail: String
    ) {
        onlineConnState = state
        onlineConnPlayerCount = playerCount
        onlineConnMaxPlayers = maxPlayers
        onlineConnDetail = detail
        onlineStateBadge.text = OnlineRelayTransport.formatConnectionStatus(state, playerCount, maxPlayers, detail)
        onlineStateBadge.setTextColor(colorForConnectionState(state))
    }

    private fun setLanConnectionState(
        state: NetTransport.ConnectionState,
        playerCount: Int,
        maxPlayers: Int,
        detail: String
    ) {
        lanConnState = state
        lanConnPlayerCount = playerCount
        lanConnMaxPlayers = maxPlayers
        lanConnDetail = detail
        lanStateBadge.text = OnlineRelayTransport.formatConnectionStatus(state, playerCount, maxPlayers, detail)
        lanStateBadge.setTextColor(colorForConnectionState(state))
    }

    private fun colorForConnectionState(state: NetTransport.ConnectionState): Int {
        return when (state) {
            NetTransport.ConnectionState.DISCONNECTED -> Color.rgb(156, 168, 194)
            NetTransport.ConnectionState.CONNECTING -> Color.rgb(252, 211, 77)
            NetTransport.ConnectionState.RECONNECTING -> Color.rgb(252, 211, 77)
            NetTransport.ConnectionState.IN_ROOM -> Color.rgb(110, 231, 183)
            NetTransport.ConnectionState.ERROR_TIMEOUT -> Color.rgb(248, 113, 113)
        }
    }

    private fun showRelayConfigDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 8)
        }
        val hostInput = EditText(this).apply {
            hint = "URL HTTPS/WSS o host UDP legado"
            setText(SettingsPrefs.getOnlineServerUrl(this@JoinRoomActivity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val portInput = EditText(this).apply {
            hint = "Puerto (443 HTTPS/WSS · 45460 UDP legado)"
            setText(SettingsPrefs.getOnlineRelayPort(this@JoinRoomActivity).toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        container.addView(hostInput)
        container.addView(portInput)

        AlertDialog.Builder(this)
            .setTitle("Servidor Online (Avanzado)")
            .setView(container)
            .setNeutralButton("Por defecto") { _, _ ->
                SettingsPrefs.setOnlineServerUrl(this, SettingsPrefs.DEFAULT_ONLINE_SERVER_URL)
                refreshRelayEndpointLabel()
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                val raw = hostInput.text.toString().trim()
                if (raw.startsWith("http://", ignoreCase = true) ||
                    raw.startsWith("https://", ignoreCase = true) ||
                    raw.startsWith("ws://", ignoreCase = true) ||
                    raw.startsWith("wss://", ignoreCase = true) ||
                    raw.isEmpty()
                ) {
                    SettingsPrefs.setOnlineServerUrl(this, raw.ifEmpty { SettingsPrefs.DEFAULT_ONLINE_SERVER_URL })
                } else {
                    SettingsPrefs.setOnlineRelayHost(this, raw)
                    val parsed = (portInput.text.toString().toIntOrNull()
                        ?: SettingsPrefs.DEFAULT_ONLINE_RELAY_PORT).coerceIn(80, 65535)
                    SettingsPrefs.setOnlineRelayPort(this, parsed)
                }
                refreshRelayEndpointLabel()
            }
            .show()
    }

    private fun createOnlineRoomWithCode() {
        val mode = GamePrefs.getLastGameMode(this)
        if (!mode.isPlayable) {
            Toast.makeText(this, "Battle Royale: Próximamente / Coming Soon", Toast.LENGTH_SHORT).show()
            setOnlineConnectionState(
                NetTransport.ConnectionState.DISCONNECTED,
                0,
                mode.maxPlayers,
                "Battle Royale próximamente"
            )
            return
        }
        stopOnlineLobbySocket(resetBadge = false)
        closeCreatedOnlineRoom()
        val code = OnlineRelayTransport.generateRoomCode()
        val serverUrl = SettingsPrefs.getOnlineServerUrl(this)
        val relayPort = SettingsPrefs.getOnlineRelayPort(this)
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val mapId = GamePrefs.getLastMapId(this).ensureSupportedForMode(mode)
        val roundMins = GamePrefs.DEFAULT_ROUND_MINUTES
        val roomName = GamePrefs.getLastRoomName(this)

        val hostNet = NetworkManager(applicationContext)
        hostNet.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
        hostNet.setLocalProfile(weapons, skin)
        hostNet.startHost(
            name = roomName,
            roundMins = roundMins,
            passwordHashHex = "",
            skinId = skin.presetSkinIndex,
            weaponDamage = weapons.activeWeapon().damage,
            port = NetworkManager.HOST_PORT,
            mode = mode,
            customKillLimit = mode.defaultKillLimit,
            selectedMap = mapId,
            preferredHostTeam = if (mode.allowsTeams) GameMode.TEAM_ALPHA else GameMode.TEAM_NONE,
            startWaiting = true,
            useOnlineRelay = true,
            onlineRoomCode = code,
            relayHost = serverUrl,
            relayPort = relayPort
        )
        LanHostSession.store(hostNet)
        createdOnlineHost = hostNet
        createdOnlineCode = hostNet.activeRoomCode.ifEmpty { code }
        handedOffCreatedOnlineHost = false

        onlineCreatedCard.visibility = View.VISIBLE
        onlineCreatedCodeView.text = "Código: $createdOnlineCode"
        onlineCreatedMetaView.text = "Conectando (${OnlineRelayTransport.displayHost(serverUrl)})..."
        setOnlineConnectionState(NetTransport.ConnectionState.CONNECTING, 1, mode.maxPlayers, "Creando sala $createdOnlineCode")

        mainHandler.removeCallbacks(onlineHostPollRunnable)
        mainHandler.post(onlineHostPollRunnable)
    }

    private fun refreshCreatedOnlineCardState(host: NetworkManager) {
        val code = host.activeRoomCode.ifEmpty { createdOnlineCode }
        if (code.isNotEmpty() && code != createdOnlineCode) {
            createdOnlineCode = code
            onlineCreatedCodeView.text = "Código: $createdOnlineCode"
        }
        val state = host.transportConnectionState
        val maxPlayers = host.activeMaxPlayers.coerceAtLeast(host.gameMode.maxPlayers)
        val count = host.connectedCount.coerceIn(1, maxPlayers)
        val statusMsg = OnlineRelayTransport.formatConnectionStatus(
            state = state,
            playerCount = count,
            maxPlayers = maxPlayers,
            detail = host.transportStatusDetail
        )
        setOnlineConnectionState(state, count, maxPlayers, host.transportStatusDetail)
        onlineCreatedMetaView.text = "$statusMsg · ${host.gameMode.shortLabel} · ${host.mapId.displayName}"
        onlineCreatedMetaView.setTextColor(colorForConnectionState(state))
    }

    private fun openOnlineCreatedRoomConfigurator() {
        val host = createdOnlineHost ?: return
        handedOffCreatedOnlineHost = true
        mainHandler.removeCallbacks(onlineHostPollRunnable)
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val next = Intent(this, CreateRoomActivity::class.java).apply {
            putExtra(GamePrefs.EXTRA_USE_ONLINE, true)
            putExtra(GamePrefs.EXTRA_ROOM_CODE, createdOnlineCode)
            putExtra(GamePrefs.EXTRA_RELAY_HOST, host.activeRelayHost)
            putExtra(GamePrefs.EXTRA_RELAY_PORT, host.activeRelayPort)
            putExtra(GamePrefs.EXTRA_ROOM_NAME, host.currentRoomName)
        }
        LoadoutPrefs.LoadoutSnapshot.compose(weapons, skin).writeToIntent(next)
        startActivity(next)
    }

    private fun closeCreatedOnlineRoom() {
        mainHandler.removeCallbacks(onlineHostPollRunnable)
        if (createdOnlineHost != null) {
            createdOnlineHost = null
            LanHostSession.closeAndClear(LanProtocol.REASON_HOST_LEFT)
        }
        createdOnlineCode = ""
        handedOffCreatedOnlineHost = false
        onlineCreatedCard.visibility = View.GONE
        setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
    }

    private fun copyCodeToClipboard(code: String) {
        if (code.isEmpty()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("FAR Room Code", code))
        Toast.makeText(this, "Código copiado: $code", Toast.LENGTH_SHORT).show()
    }

    private fun startOnlineLobbySocket(requestRefresh: Boolean) {
        val rawUrl = SettingsPrefs.getOnlineServerUrl(this)
        if (!OnlineRelayTransport.isHttpOrWsEndpoint(rawUrl)) {
            return
        }
        val wsUrl = OnlineRelayTransport.normalizeServerUrl(rawUrl)
        val relayPort = SettingsPrefs.getOnlineRelayPort(this)
        if (onlineLobbyActive && onlineLobbyEndpoint == wsUrl) {
            if (requestRefresh) {
                val activeWs = onlineLobbyWs
                if (activeWs != null && activeWs.isConnected) {
                    sendOnlineLobbyListRequestAsync(activeWs, wsUrl)
                } else {
                    onlineLobbyRefreshPending = true
                }
            }
            return
        }
        stopOnlineLobbySocket(resetBadge = false)
        onlineLobbyActive = true
        onlineLobbyEndpoint = wsUrl
        onlineLobbyRefreshPending = requestRefresh
        val myGen = ++onlineLobbyGeneration

        if (createdOnlineHost == null) {
            setOnlineConnectionState(NetTransport.ConnectionState.CONNECTING, 0, 0, "Conectando...")
        }
        onlineListStatusView.text = "Conectando a ${OnlineRelayTransport.displayHost(wsUrl)}..."

        val worker = Thread({
            var attempts = 0
            var lastPingMs = 0L
            while (onlineLobbyActive && myGen == onlineLobbyGeneration) {
                val client = CompactWsClient(
                    rawUrl = wsUrl,
                    connectTimeoutMs = OnlineRelayTransport.WS_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = OnlineRelayTransport.WS_READ_TIMEOUT_MS
                )
                val connected = try {
                    client.connect()
                } catch (_: Exception) {
                    false
                }
                if (!onlineLobbyActive || myGen != onlineLobbyGeneration) {
                    client.close()
                    break
                }
                if (!connected) {
                    client.close()
                    attempts++
                    val shouldRetry = attempts <= ONLINE_LOBBY_MAX_RECONNECTS
                    mainHandler.post {
                        if (isFinishing || myGen != onlineLobbyGeneration || !onlineLobbyActive) return@post
                        if (createdOnlineHost == null) {
                            if (shouldRetry) {
                                setOnlineConnectionState(
                                    NetTransport.ConnectionState.RECONNECTING,
                                    0,
                                    0,
                                    "Reconectando ($attempts/$ONLINE_LOBBY_MAX_RECONNECTS)..."
                                )
                                onlineListStatusView.text = "Reconectando a ${OnlineRelayTransport.displayHost(wsUrl)}..."
                            } else {
                                setOnlineConnectionState(
                                    NetTransport.ConnectionState.DISCONNECTED,
                                    0,
                                    0,
                                    ""
                                )
                                onlineListStatusView.text = "Desconectado de ${OnlineRelayTransport.displayHost(wsUrl)} · Pulsa Actualizar"
                            }
                        }
                    }
                    if (!shouldRetry) {
                        onlineLobbyActive = false
                        break
                    }
                    try {
                        Thread.sleep((ONLINE_LOBBY_BACKOFF_MS * attempts).coerceAtMost(4000L))
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }

                attempts = 0
                onlineLobbyWs = client
                lastPingMs = System.currentTimeMillis()
                mainHandler.post {
                    if (isFinishing || myGen != onlineLobbyGeneration || !onlineLobbyActive) return@post
                    if (createdOnlineHost == null) {
                        setOnlineConnectionState(NetTransport.ConnectionState.IN_ROOM, 0, 0, "Conectado")
                    }
                    onlineListStatusView.text = "Conectado · Consultando salas Online..."
                }

                onlineLobbyRefreshPending = false
                sendListRoomsFrame(client)

                while (onlineLobbyActive && myGen == onlineLobbyGeneration && client.isConnected) {
                    if (onlineLobbyRefreshPending) {
                        onlineLobbyRefreshPending = false
                        sendListRoomsFrame(client)
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastPingMs >= ONLINE_LOBBY_PING_MS) {
                        lastPingMs = now
                        client.sendPing()
                    }
                    val raw = client.receiveText()
                    if (raw == null) break
                    if (raw.isEmpty()) continue
                    handleOnlineLobbyWsMessage(raw, wsUrl, relayPort, myGen)
                }

                onlineLobbyWs = null
                client.close()
                if (!onlineLobbyActive || myGen != onlineLobbyGeneration) break

                attempts++
                val shouldRetry = attempts <= ONLINE_LOBBY_MAX_RECONNECTS
                mainHandler.post {
                    if (isFinishing || myGen != onlineLobbyGeneration || !onlineLobbyActive) return@post
                    if (createdOnlineHost == null) {
                        if (shouldRetry) {
                            setOnlineConnectionState(
                                NetTransport.ConnectionState.RECONNECTING,
                                0,
                                0,
                                "Reconectando ($attempts/$ONLINE_LOBBY_MAX_RECONNECTS)..."
                            )
                            onlineListStatusView.text = "Conexión perdida · Reconectando..."
                        } else {
                            setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, 0, "")
                            onlineListStatusView.text = "Desconectado · Pulsa Actualizar para reconectar"
                        }
                    }
                }
                if (!shouldRetry) {
                    onlineLobbyActive = false
                    break
                }
                try {
                    Thread.sleep((ONLINE_LOBBY_BACKOFF_MS * attempts).coerceAtMost(4000L))
                } catch (_: InterruptedException) {
                    break
                }
            }
            if (myGen == onlineLobbyGeneration) {
                onlineLobbyWs = null
                onlineLobbyThread = null
            }
        }, "FarArena-OnlineLobbyWs").apply {
            isDaemon = true
        }
        onlineLobbyThread = worker
        worker.start()
    }

    private fun stopOnlineLobbySocket(resetBadge: Boolean) {
        onlineLobbyActive = false
        onlineLobbyRefreshPending = false
        onlineLobbyGeneration++
        val ws = onlineLobbyWs
        onlineLobbyWs = null
        onlineLobbyThread = null
        if (ws != null) {
            Thread({
                try {
                    ws.close()
                } catch (_: Exception) {
                }
            }, "FarArena-OnlineLobbyClose").apply {
                isDaemon = true
                start()
            }
        }
        if (resetBadge && createdOnlineHost == null && !inWaitingLobby) {
            setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, 0, "")
        }
    }

    private fun sendListRoomsFrame(client: CompactWsClient) {
        try {
            val payload = JSONObject().apply {
                put("type", "list_rooms")
                put("t", "list_rooms")
            }
            client.sendText(payload.toString())
        } catch (_: Exception) {
        }
    }

    private fun sendOnlineLobbyListRequestAsync(client: CompactWsClient, wsUrl: String) {
        onlineListStatusView.text = "Actualizando salas en ${OnlineRelayTransport.displayHost(wsUrl)}..."
        Thread({
            if (client.isConnected) {
                sendListRoomsFrame(client)
            } else {
                onlineLobbyRefreshPending = true
            }
        }, "FarArena-OnlineListReq").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleOnlineLobbyWsMessage(raw: String, wsUrl: String, relayPort: Int, myGen: Int) {
        val obj = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        val t = obj.optString("type").ifEmpty { obj.optString("t") }.lowercase()
        if (t == "rooms" || t == "list_rooms_resp" || obj.has("rooms")) {
            val arr = obj.optJSONArray("rooms") ?: JSONArray()
            val parsed = OnlineRelayTransport.parseRoomJsonArray(arr, wsUrl, relayPort, System.currentTimeMillis())
            mainHandler.post {
                if (isFinishing || myGen != onlineLobbyGeneration) return@post
                synchronized(onlineRoomsLock) {
                    onlineRooms.clear()
                    onlineRooms.addAll(parsed)
                }
                onlineAdapter.notifyDataSetChanged()
                if (createdOnlineHost == null && onlineLobbyActive) {
                    setOnlineConnectionState(NetTransport.ConnectionState.IN_ROOM, 0, 0, "Conectado")
                }
                onlineListStatusView.text = if (parsed.isEmpty()) {
                    "No hay salas Online públicas activas · Usa Crear sala o Unirse por código"
                } else {
                    "Salas Online activas: ${parsed.size} · Toca una para unirte"
                }
            }
        }
    }

    private fun refreshOnlineRoomsList() {
        val serverUrl = SettingsPrefs.getOnlineServerUrl(this)
        val relayPort = SettingsPrefs.getOnlineRelayPort(this)
        if (OnlineRelayTransport.isHttpOrWsEndpoint(serverUrl)) {
            if (createdOnlineHost != null) {
                // Si ya tenemos una sala Online creada, consultamos sin cerrar su WS de host
                val wsUrl = OnlineRelayTransport.normalizeServerUrl(serverUrl)
                onlineListStatusView.text = "Actualizando salas en ${OnlineRelayTransport.displayHost(wsUrl)}..."
                Thread({
                    val res = OnlineRelayTransport.listActiveRooms(wsUrl, relayPort)
                    mainHandler.post {
                        if (isFinishing) return@post
                        synchronized(onlineRoomsLock) {
                            onlineRooms.clear()
                            if (res.success) onlineRooms.addAll(res.rooms)
                        }
                        onlineAdapter.notifyDataSetChanged()
                        onlineListStatusView.text = if (res.success) {
                            if (res.rooms.isEmpty()) "No hay salas Online públicas activas" else "Salas Online activas: ${res.rooms.size} · Toca una para unirte"
                        } else {
                            res.errorMessage
                        }
                    }
                }, "FarArena-OnlineList").apply {
                    isDaemon = true
                    start()
                }
                return
            }
            startOnlineLobbySocket(requestRefresh = true)
            return
        }

        // Modo UDP legado manual (Avanzado)
        setOnlineConnectionState(NetTransport.ConnectionState.CONNECTING, 0, GameMode.FFA.maxPlayers, "Consultando salas...")
        onlineListStatusView.text = "Consultando salas Online activas en ${OnlineRelayTransport.displayHost(serverUrl)}..."

        Thread({
            val res = OnlineRelayTransport.listActiveRooms(serverUrl, relayPort)
            mainHandler.post {
                if (isFinishing) return@post
                synchronized(onlineRoomsLock) {
                    onlineRooms.clear()
                    if (res.success) {
                        onlineRooms.addAll(res.rooms)
                    }
                }
                onlineAdapter.notifyDataSetChanged()

                if (res.success) {
                    if (createdOnlineHost == null) {
                        setOnlineConnectionState(
                            NetTransport.ConnectionState.DISCONNECTED,
                            0,
                            GameMode.FFA.maxPlayers,
                            ""
                        )
                    }
                    onlineListStatusView.text = if (res.rooms.isEmpty()) {
                        "No hay salas Online públicas activas · Usa Crear sala o Unirse por código"
                    } else {
                        "Salas Online activas: ${res.rooms.size} · Toca una para unirte"
                    }
                } else {
                    if (createdOnlineHost == null) {
                        setOnlineConnectionState(
                            NetTransport.ConnectionState.ERROR_TIMEOUT,
                            0,
                            GameMode.FFA.maxPlayers,
                            res.errorMessage
                        )
                    }
                    onlineListStatusView.text = res.errorMessage
                }
            }
        }, "FarArena-OnlineList").apply {
            isDaemon = true
            start()
        }
    }

    private fun joinOnlineRoomByCode(rawCode: String) {
        val cleanCode = OnlineRelayTransport.normalizeRoomCode(rawCode)
        if (!OnlineRelayTransport.isValidRoomCode(cleanCode)) {
            Toast.makeText(this, "Código inválido. Usa formato FAR-XXXX", Toast.LENGTH_SHORT).show()
            setOnlineConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, GameMode.FFA.maxPlayers, "Código inválido")
            return
        }
        onlineCodeInput.setText(cleanCode)
        val serverUrl = SettingsPrefs.getOnlineServerUrl(this)
        val relayPort = SettingsPrefs.getOnlineRelayPort(this)
        setOnlineConnectionState(NetTransport.ConnectionState.CONNECTING, 0, GameMode.FFA.maxPlayers, "Buscando $cleanCode...")
        onlineListStatusView.text = "Consultando sala $cleanCode en ${OnlineRelayTransport.displayHost(serverUrl)}..."

        Thread({
            val res = OnlineRelayTransport.queryRoomByCode(serverUrl, relayPort, cleanCode)
            mainHandler.post {
                if (isFinishing) return@post
                if (res.success && res.room != null) {
                    val room = res.room
                    if (!room.gameMode.isPlayable) {
                        setOnlineConnectionState(
                            NetTransport.ConnectionState.DISCONNECTED,
                            room.playerCount,
                            room.maxPlayers,
                            "Battle Royale próximamente"
                        )
                        Toast.makeText(this, "Battle Royale: Próximamente / Coming Soon", Toast.LENGTH_SHORT).show()
                        return@post
                    }
                    val effectiveMax = if (room.maxPlayers > 0) room.maxPlayers else room.gameMode.maxPlayers
                    if (room.playerCount >= effectiveMax) {
                        setOnlineConnectionState(
                            NetTransport.ConnectionState.ERROR_TIMEOUT,
                            room.playerCount,
                            effectiveMax,
                            "La sala está llena"
                        )
                        Toast.makeText(this, "La sala $cleanCode está llena (${room.playerCount}/$effectiveMax)", Toast.LENGTH_SHORT).show()
                        return@post
                    }
                    onOnlineRoomSelected(room)
                } else {
                    setOnlineConnectionState(
                        NetTransport.ConnectionState.ERROR_TIMEOUT,
                        0,
                        GameMode.FFA.maxPlayers,
                        res.errorMessage
                    )
                    onlineListStatusView.text = res.errorMessage
                    Toast.makeText(this, res.errorMessage, Toast.LENGTH_SHORT).show()
                }
            }
        }, "FarArena-OnlineQuery").apply {
            isDaemon = true
            start()
        }
    }

    private fun onOnlineRoomSelected(room: RoomInfo) {
        if (!room.gameMode.isPlayable) {
            Toast.makeText(this, "Battle Royale: Próximamente / Coming Soon", Toast.LENGTH_SHORT).show()
            return
        }
        val effectiveMax = if (room.maxPlayers > 0) room.maxPlayers else room.gameMode.maxPlayers
        if (room.playerCount >= effectiveMax) {
            Toast.makeText(this, "La sala está llena (${room.playerCount}/$effectiveMax)", Toast.LENGTH_SHORT).show()
            return
        }
        val code = room.roomCode.ifEmpty { OnlineRelayTransport.normalizeRoomCode(onlineCodeInput.text.toString()) }
        val relayHost = room.ip.ifEmpty { SettingsPrefs.getOnlineServerUrl(this) }
        val relayPort = if (room.port > 0) room.port else SettingsPrefs.getOnlineRelayPort(this)
        if (!room.hasPassword) {
            joinRoomAccordingToState(
                ip = relayHost,
                port = relayPort,
                roomName = room.name,
                roundMinutes = room.roundMinutes,
                hasPassword = false,
                passwordHashHex = "",
                gameMode = room.gameMode,
                mapId = room.mapId,
                matchStarted = room.matchStarted,
                isOnline = true,
                roomCode = code,
                relayHost = relayHost,
                relayPort = relayPort
            )
        } else {
            showPasswordDialog(
                ip = relayHost,
                port = relayPort,
                roomName = room.name,
                roundMinutes = room.roundMinutes,
                gameMode = room.gameMode,
                mapId = room.mapId,
                matchStarted = room.matchStarted,
                isOnline = true,
                roomCode = code,
                relayHost = relayHost,
                relayPort = relayPort
            )
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Sección SALAS LAN (intacta e independiente de Online)
    // ─────────────────────────────────────────────────────────────────────────────

    private fun openLanCreateRoom() {
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val next = Intent(this, CreateRoomActivity::class.java).apply {
            putExtra(GamePrefs.EXTRA_USE_ONLINE, false)
        }
        LoadoutPrefs.LoadoutSnapshot.compose(weapons, skin).writeToIntent(next)
        startActivity(next)
    }

    private fun startLanDiscovery() {
        stopLanDiscovery()
        multicastLock?.takeIf { !it.isHeld }?.acquire()
        scanning = true
        scanThread = Thread({ runLanDiscoveryLoop() }, "FarArena-RoomScan").apply {
            isDaemon = true
            start()
        }
        mainHandler.postDelayed(uiRefreshRunnable, UI_REFRESH_MS)
    }

    private fun stopLanDiscovery() {
        scanning = false
        mainHandler.removeCallbacks(uiRefreshRunnable)
        try {
            discoverySocket?.close()
        } catch (_: Exception) {
        }
        discoverySocket = null
        scanThread = null
        multicastLock?.takeIf { it.isHeld }?.release()
    }

    private fun runLanDiscoveryLoop() {
        val sock: DatagramSocket
        try {
            sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 100
                bind(InetSocketAddress(NetworkManager.DISCOVERY_PORT))
            }
            discoverySocket = sock
        } catch (_: Exception) {
            mainHandler.post {
                setLanConnectionState(
                    NetTransport.ConnectionState.ERROR_TIMEOUT,
                    0,
                    PlayerState.MAX_PLAYERS,
                    "Error puerto UDP ${NetworkManager.DISCOVERY_PORT}"
                )
                lanStatusView.text = "No se pudo abrir puerto UDP ${NetworkManager.DISCOVERY_PORT}"
            }
            return
        }

        val recvBuf = ByteArray(192)
        val packet = DatagramPacket(recvBuf, recvBuf.size)

        while (scanning) {
            try {
                packet.length = recvBuf.size
                sock.receive(packet)
                val ip = packet.address.hostAddress ?: continue
                val msg = String(recvBuf, 0, packet.length, Charsets.UTF_8)
                val parsed = parseLanBeacon(msg, ip, System.currentTimeMillis()) ?: continue

                synchronized(lanRoomsLock) {
                    var updated = false
                    for (i in lanRooms.indices) {
                        val existing = lanRooms[i]
                        if (existing.ip == parsed.ip && existing.port == parsed.port) {
                            existing.name = parsed.name
                            existing.playerCount = parsed.playerCount
                            existing.maxPlayers = parsed.maxPlayers
                            existing.hasPassword = parsed.hasPassword
                            existing.roundMinutes = parsed.roundMinutes
                            existing.lastSeenMs = parsed.lastSeenMs
                            existing.gameMode = parsed.gameMode
                            existing.mapId = parsed.mapId
                            existing.matchStarted = parsed.matchStarted
                            updated = true
                            break
                        }
                    }
                    if (!updated) {
                        lanRooms.add(parsed)
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (!scanning) break
            }
        }
    }

    private fun parseLanBeacon(raw: String, ip: String, nowMs: Long): RoomInfo? {
        if (!raw.startsWith(NetworkManager.BEACON_PREFIX)) return null
        val parts = raw.split("|")
        if (parts.size < 7) {
            return RoomInfo(
                name = "Sala LAN",
                ip = ip,
                port = NetworkManager.HOST_PORT,
                playerCount = 1,
                maxPlayers = PlayerState.MAX_PLAYERS,
                hasPassword = false,
                roundMinutes = GamePrefs.DEFAULT_ROUND_MINUTES,
                lastSeenMs = nowMs,
                gameMode = GameMode.FFA,
                mapId = MapId.SUN_ARENA
            )
        }
        val name = GamePrefs.sanitizeRoomName(parts[1])
        val port = parts[2].toIntOrNull() ?: NetworkManager.HOST_PORT
        val players = parts[3].toIntOrNull() ?: 1
        val maxPlayers = parts[4].toIntOrNull() ?: PlayerState.MAX_PLAYERS
        val hasPassword = parts[5] == "1"
        val roundMinutes = parts[6].toIntOrNull() ?: GamePrefs.DEFAULT_ROUND_MINUTES
        val modeCode = if (parts.size >= 8) (parts[7].toIntOrNull() ?: 0) else 0
        val gameMode = GameMode.fromCode(modeCode)
        val mapCode = if (parts.size >= 9) (parts[8].toIntOrNull() ?: 0) else 0
        val mapId = MapId.fromCode(mapCode)
        val matchStarted = if (parts.size >= 10) parts[9] == "1" else true
        return RoomInfo(name, ip, port, players, maxPlayers, hasPassword, roundMinutes, nowMs, gameMode, mapId, matchStarted)
    }

    private fun pruneStaleLanRoomsAndRefresh() {
        val now = System.currentTimeMillis()
        synchronized(lanRoomsLock) {
            val it = lanRooms.iterator()
            while (it.hasNext()) {
                if (now - it.next().lastSeenMs > ROOM_STALE_MS) {
                    it.remove()
                }
            }
            lanStatusView.text = if (lanRooms.isEmpty()) {
                "Escaneando salas UDP en la red local..."
            } else {
                "Salas LAN encontradas: ${lanRooms.size} · Toca una para unirte"
            }
        }
        lanAdapter.notifyDataSetChanged()
    }

    private fun onLanRoomSelected(room: RoomInfo) {
        if (room.playerCount >= room.maxPlayers) {
            Toast.makeText(this, "La sala está llena", Toast.LENGTH_SHORT).show()
            return
        }
        if (!room.hasPassword) {
            joinRoomAccordingToState(
                ip = room.ip,
                port = room.port,
                roomName = room.name,
                roundMinutes = room.roundMinutes,
                hasPassword = false,
                passwordHashHex = "",
                gameMode = room.gameMode,
                mapId = room.mapId,
                matchStarted = room.matchStarted,
                isOnline = false,
                roomCode = "",
                relayHost = "",
                relayPort = 0
            )
        } else {
            showPasswordDialog(
                ip = room.ip,
                port = room.port,
                roomName = room.name,
                roundMinutes = room.roundMinutes,
                gameMode = room.gameMode,
                mapId = room.mapId,
                matchStarted = room.matchStarted,
                isOnline = false,
                roomCode = "",
                relayHost = "",
                relayPort = 0
            )
        }
    }

    private fun showManualIpDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 8)
        }

        val ipInput = EditText(this).apply {
            hint = "IP del Host (ej. 192.168.43.1)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val portInput = EditText(this).apply {
            hint = "Puerto UDP"
            setText(NetworkManager.HOST_PORT.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        container.addView(ipInput)
        container.addView(portInput)

        AlertDialog.Builder(this)
            .setTitle("Ingresar IP manual (LAN)")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Conectar") { _, _ ->
                val ip = ipInput.text.toString().trim()
                val port = portInput.text.toString().toIntOrNull() ?: NetworkManager.HOST_PORT
                if (ip.isEmpty()) {
                    Toast.makeText(this, "Ingresa una IP válida", Toast.LENGTH_SHORT).show()
                } else {
                    probeLanRoomByIp(ip, port)
                }
            }
            .show()
    }

    private fun probeLanRoomByIp(ip: String, port: Int) {
        setLanConnectionState(NetTransport.ConnectionState.CONNECTING, 0, PlayerState.MAX_PLAYERS, "Consultando $ip:$port...")
        lanStatusView.text = "Consultando sala en $ip:$port..."
        Thread({
            var sock: DatagramSocket? = null
            try {
                val addr = InetAddress.getByName(ip)
                sock = DatagramSocket().apply {
                    soTimeout = PROBE_TIMEOUT_MS
                }

                val req = byteArrayOf(NetworkManager.PKT_ROOM_INFO_REQ.toByte())
                sock.send(DatagramPacket(req, 1, addr, port))

                val respBytes = ByteArray(96)
                val respPacket = DatagramPacket(respBytes, respBytes.size)
                sock.receive(respPacket)

                val bb = ByteBuffer.wrap(respBytes, 0, respPacket.length).order(ByteOrder.BIG_ENDIAN)
                val type = bb.get().toInt() and 0xFF
                if (type != NetworkManager.PKT_ROOM_INFO_RESP || respPacket.length < 6) {
                    throw IOException("Respuesta inválida")
                }

                val hasPassword = (bb.get().toInt() and 0xFF) != 0
                val players = bb.get().toInt() and 0xFF
                val maxPlayers = bb.get().toInt() and 0xFF
                val roundMins = bb.get().toInt() and 0xFF
                val nameLen = (bb.get().toInt() and 0xFF).coerceAtMost(bb.remaining())
                val name = if (nameLen > 0) {
                    val text = String(respBytes, bb.position(), nameLen, Charsets.UTF_8)
                    bb.position(bb.position() + nameLen)
                    text
                } else {
                    "Sala $ip"
                }
                val modeCode = if (bb.remaining() >= 1) (bb.get().toInt() and 0xFF) else 0
                val gameMode = GameMode.fromCode(modeCode)
                val mapCode = if (bb.remaining() >= 1) (bb.get().toInt() and 0xFF) else 0
                val mapId = MapId.fromCode(mapCode)
                val matchStarted = if (bb.remaining() >= 1) (bb.get().toInt() and 0xFF) != 0 else true

                mainHandler.post {
                    lanStatusView.text = "Sala encontrada: $name (${gameMode.shortLabel} · ${mapId.displayName})"
                    if (players >= maxPlayers) {
                        setLanConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, players, maxPlayers, "Sala llena")
                        Toast.makeText(this, "La sala está llena ($players/$maxPlayers)", Toast.LENGTH_SHORT).show()
                    } else if (!hasPassword) {
                        joinRoomAccordingToState(
                            ip = ip,
                            port = port,
                            roomName = name,
                            roundMinutes = roundMins,
                            hasPassword = false,
                            passwordHashHex = "",
                            gameMode = gameMode,
                            mapId = mapId,
                            matchStarted = matchStarted,
                            isOnline = false,
                            roomCode = "",
                            relayHost = "",
                            relayPort = 0
                        )
                    } else {
                        showPasswordDialog(
                            ip = ip,
                            port = port,
                            roomName = name,
                            roundMinutes = roundMins,
                            gameMode = gameMode,
                            mapId = mapId,
                            matchStarted = matchStarted,
                            isOnline = false,
                            roomCode = "",
                            relayHost = "",
                            relayPort = 0
                        )
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    setLanConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, PlayerState.MAX_PLAYERS, "Sin respuesta")
                    lanStatusView.text = "Sin respuesta de $ip:$port"
                    Toast.makeText(this, "No se encontró sala en $ip:$port", Toast.LENGTH_SHORT).show()
                }
            } finally {
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
            }
        }, "FarArena-Probe").apply {
            isDaemon = true
            start()
        }
    }

    private fun showPasswordDialog(
        ip: String,
        port: Int,
        roomName: String,
        roundMinutes: Int,
        gameMode: GameMode,
        mapId: MapId,
        matchStarted: Boolean,
        isOnline: Boolean,
        roomCode: String,
        relayHost: String,
        relayPort: Int
    ) {
        val passInput = EditText(this).apply {
            hint = "Contraseña de la sala"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 8)
            addView(passInput)
        }

        val targetDesc = if (isOnline) "código $roomCode" else "$ip:$port"
        AlertDialog.Builder(this)
            .setTitle("Sala privada: $roomName")
            .setMessage("Ingresa la contraseña para unirte a $targetDesc")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Entrar") { _, _ ->
                val rawPass = passInput.text.toString()
                if (rawPass.isEmpty()) {
                    Toast.makeText(this, "Ingresa la contraseña", Toast.LENGTH_SHORT).show()
                } else if (isOnline) {
                    val hashHex = GamePrefs.sha256Hex(rawPass)
                    joinRoomAccordingToState(
                        ip = ip,
                        port = port,
                        roomName = roomName,
                        roundMinutes = roundMinutes,
                        hasPassword = true,
                        passwordHashHex = hashHex,
                        gameMode = gameMode,
                        mapId = mapId,
                        matchStarted = matchStarted,
                        isOnline = true,
                        roomCode = roomCode,
                        relayHost = relayHost,
                        relayPort = relayPort
                    )
                } else {
                    verifyLanPasswordAndJoin(ip, port, roomName, roundMinutes, rawPass, gameMode, mapId, matchStarted)
                }
            }
            .show()
    }

    private fun verifyLanPasswordAndJoin(
        ip: String,
        port: Int,
        roomName: String,
        roundMinutes: Int,
        rawPassword: String,
        gameMode: GameMode,
        mapId: MapId,
        matchStarted: Boolean
    ) {
        setLanConnectionState(NetTransport.ConnectionState.CONNECTING, 0, PlayerState.MAX_PLAYERS, "Validando contraseña...")
        lanStatusView.text = "Validando contraseña..."
        val passHashBytes = GamePrefs.sha256Bytes(rawPassword)
        val passHashHex = GamePrefs.sha256Hex(rawPassword)

        Thread({
            var sock: DatagramSocket? = null
            try {
                val addr = InetAddress.getByName(ip)
                sock = DatagramSocket().apply {
                    soTimeout = PROBE_TIMEOUT_MS
                }

                val reqBytes = ByteArray(2 + passHashBytes.size)
                reqBytes[0] = NetworkManager.PKT_AUTH_CHECK_REQ.toByte()
                reqBytes[1] = passHashBytes.size.toByte()
                System.arraycopy(passHashBytes, 0, reqBytes, 2, passHashBytes.size)
                sock.send(DatagramPacket(reqBytes, reqBytes.size, addr, port))

                val respBytes = ByteArray(8)
                val respPacket = DatagramPacket(respBytes, respBytes.size)
                sock.receive(respPacket)

                val ok = respPacket.length >= 2 &&
                    (respBytes[0].toInt() and 0xFF) == NetworkManager.PKT_AUTH_CHECK_RESP &&
                    (respBytes[1].toInt() and 0xFF) == 1

                mainHandler.post {
                    if (ok) {
                        joinRoomAccordingToState(
                            ip = ip,
                            port = port,
                            roomName = roomName,
                            roundMinutes = roundMinutes,
                            hasPassword = true,
                            passwordHashHex = passHashHex,
                            gameMode = gameMode,
                            mapId = mapId,
                            matchStarted = matchStarted,
                            isOnline = false,
                            roomCode = "",
                            relayHost = "",
                            relayPort = 0
                        )
                    } else {
                        setLanConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, PlayerState.MAX_PLAYERS, "Contraseña incorrecta")
                        lanStatusView.text = "Contraseña incorrecta"
                        Toast.makeText(this, "Contraseña incorrecta", Toast.LENGTH_SHORT).show()
                        showPasswordDialog(ip, port, roomName, roundMinutes, gameMode, mapId, matchStarted, false, "", "", 0)
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    setLanConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, PlayerState.MAX_PLAYERS, "Error validando")
                    lanStatusView.text = "Error validando con $ip:$port"
                    Toast.makeText(this, "No se pudo validar con el host", Toast.LENGTH_SHORT).show()
                }
            } finally {
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
            }
        }, "FarArena-AuthCheck").apply {
            isDaemon = true
            start()
        }
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Conexión / Lobby de espera de cliente (LAN u Online por código)
    // ─────────────────────────────────────────────────────────────────────────────

    private fun joinRoomAccordingToState(
        ip: String,
        port: Int,
        roomName: String,
        roundMinutes: Int,
        hasPassword: Boolean,
        passwordHashHex: String,
        gameMode: GameMode,
        mapId: MapId,
        matchStarted: Boolean,
        isOnline: Boolean,
        roomCode: String,
        relayHost: String,
        relayPort: Int
    ) {
        if (matchStarted) {
            launchClientGame(
                ip = ip,
                port = port,
                roundMinutes = roundMinutes,
                hasPassword = hasPassword,
                passwordHashHex = passwordHashHex,
                gameMode = gameMode,
                mapId = mapId,
                isOnline = isOnline,
                roomCode = roomCode,
                relayHost = relayHost,
                relayPort = relayPort
            )
        } else {
            enterClientWaitingLobby(
                ip = ip,
                port = port,
                roomName = roomName,
                roundMinutes = roundMinutes,
                hasPassword = hasPassword,
                passwordHashHex = passwordHashHex,
                gameMode = gameMode,
                mapId = mapId,
                isOnline = isOnline,
                roomCode = roomCode,
                relayHost = relayHost,
                relayPort = relayPort
            )
        }
    }

    private fun enterClientWaitingLobby(
        ip: String,
        port: Int,
        roomName: String,
        roundMinutes: Int,
        hasPassword: Boolean,
        passwordHashHex: String,
        gameMode: GameMode,
        mapId: MapId,
        isOnline: Boolean,
        roomCode: String,
        relayHost: String,
        relayPort: Int
    ) {
        stopLanDiscovery()
        if (isOnline) {
            stopOnlineLobbySocket(resetBadge = false)
        }
        inWaitingLobby = true
        launchedMatch = false
        waitingStartMs = System.currentTimeMillis()
        waitingIsOnline = isOnline
        waitingRoomCode = roomCode
        waitingRelayHost = relayHost.ifEmpty { SettingsPrefs.getOnlineServerUrl(this) }
        waitingRelayPort = if (relayPort > 0) relayPort else SettingsPrefs.getOnlineRelayPort(this)
        waitingHostIp = ip
        waitingHostPort = port
        waitingRoomName = roomName
        waitingHasPassword = hasPassword
        waitingPasswordHashHex = passwordHashHex

        joinBrowserPanel.visibility = View.GONE
        waitingLobbyPanel.visibility = View.VISIBLE
        waitRoomNameView.text = roomName
        waitStatusView.text = if (isOnline) {
            "Conectando a sala Online $roomCode..."
        } else {
            "Conectando a sala LAN..."
        }
        if (isOnline && roomCode.isNotEmpty()) {
            waitOnlineCodeBar.visibility = View.VISIBLE
            waitRoomCodeView.text = "Código: $roomCode"
        } else {
            waitOnlineCodeBar.visibility = View.GONE
        }
        waitMetaView.text = "${gameMode.shortLabel} · ${mapId.displayName} · $roundMinutes min"
        waitPlayersCountView.text = "0/${PlayerState.MAX_PLAYERS}"
        waitTeamSelector.visibility = if (gameMode.allowsTeams) View.VISIBLE else View.GONE
        for (i in 0 until waitPlayerRows.size) {
            waitPlayerRows[i].visibility = View.GONE
        }

        if (isOnline) {
            setOnlineConnectionState(NetTransport.ConnectionState.CONNECTING, 0, PlayerState.MAX_PLAYERS, "Conectando a $roomCode...")
        } else {
            setLanConnectionState(NetTransport.ConnectionState.CONNECTING, 0, PlayerState.MAX_PLAYERS, "Conectando...")
        }

        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val net = NetworkManager(applicationContext)
        net.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
        net.setLocalProfile(weapons, skin)
        net.startClient(
            manualHostIp = if (isOnline) null else ip,
            hostPort = if (isOnline) OnlineRelayTransport.HOST_VIRTUAL_PORT else port,
            passwordHashHex = passwordHashHex,
            skinId = skin.presetSkinIndex,
            weaponDamage = weapons.activeWeapon().damage,
            mode = gameMode,
            selectedMap = mapId,
            useOnlineRelay = isOnline,
            onlineRoomCode = roomCode,
            relayHost = waitingRelayHost,
            relayPort = waitingRelayPort
        )
        LanHostSession.storeClient(net)
        waitingNet = net

        mainHandler.removeCallbacks(waitingPollRunnable)
        mainHandler.post(waitingPollRunnable)
    }

    private fun leaveClientWaitingLobby(resumeScan: Boolean, errorDetail: String = "") {
        mainHandler.removeCallbacks(waitingPollRunnable)
        val wasOnline = waitingIsOnline
        inWaitingLobby = false
        waitingNet = null
        LanHostSession.closeClientAndClear(LanProtocol.REASON_VOLUNTARY)
        waitingLobbyPanel.visibility = View.GONE
        joinBrowserPanel.visibility = View.VISIBLE

        if (wasOnline) {
            if (errorDetail.isNotEmpty()) {
                setOnlineConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, PlayerState.MAX_PLAYERS, errorDetail)
            } else if (createdOnlineHost == null) {
                setOnlineConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
            }
        } else {
            if (errorDetail.isNotEmpty()) {
                setLanConnectionState(NetTransport.ConnectionState.ERROR_TIMEOUT, 0, PlayerState.MAX_PLAYERS, errorDetail)
            } else {
                setLanConnectionState(NetTransport.ConnectionState.DISCONNECTED, 0, PlayerState.MAX_PLAYERS, "")
            }
        }

        if (resumeScan && activeTab == BrowserTab.LAN) {
            lanStatusView.text = "Escaneando salas UDP en la red local..."
            startLanDiscovery()
        }
    }

    private fun pollClientWaitingLobby() {
        val net = waitingNet
        if (net == null) {
            leaveClientWaitingLobby(resumeScan = true)
            return
        }

        val denied = net.joinDeniedMessage
        if (denied != null) {
            Toast.makeText(this, denied, Toast.LENGTH_SHORT).show()
            leaveClientWaitingLobby(resumeScan = true, errorDetail = denied)
            return
        }
        val ended = net.sessionEndedMessage
        if (ended != null) {
            Toast.makeText(this, ended, Toast.LENGTH_SHORT).show()
            leaveClientWaitingLobby(resumeScan = true, errorDetail = ended)
            return
        }

        if (!net.clientJoinConfirmed) {
            if (System.currentTimeMillis() - waitingStartMs > WAIT_CONNECT_TIMEOUT_MS) {
                val timeoutMsg = "Timeout conectando a la sala"
                Toast.makeText(this, timeoutMsg, Toast.LENGTH_SHORT).show()
                leaveClientWaitingLobby(resumeScan = true, errorDetail = timeoutMsg)
            }
            return
        }

        if (net.matchStarted) {
            launchedMatch = true
            inWaitingLobby = false
            waitingNet = null
            mainHandler.removeCallbacks(waitingPollRunnable)
            waitingLobbyPanel.visibility = View.GONE
            joinBrowserPanel.visibility = View.VISIBLE
            val mins = (net.remainingRoundSeconds / 60).coerceAtLeast(1)
            launchClientGame(
                ip = waitingHostIp,
                port = waitingHostPort,
                roundMinutes = mins,
                hasPassword = waitingHasPassword,
                passwordHashHex = waitingPasswordHashHex,
                gameMode = net.gameMode,
                mapId = net.mapId,
                isOnline = waitingIsOnline,
                roomCode = waitingRoomCode,
                relayHost = waitingRelayHost,
                relayPort = waitingRelayPort
            )
            return
        }

        val mode = net.gameMode
        val mins = (net.remainingRoundSeconds / 60).coerceAtLeast(1)
        val maxPlayers = if (waitingIsOnline) net.activeMaxPlayers else PlayerState.MAX_PLAYERS
        net.snapshotScoreboard(waitSnapScratch)
        val count = waitSnapScratch.entryCount.coerceIn(0, PlayerState.MAX_PLAYERS)
        val connState = if (waitingIsOnline) net.transportConnectionState else NetTransport.ConnectionState.IN_ROOM
        val connLabel = if (connState == NetTransport.ConnectionState.RECONNECTING) {
            "Reconectando..."
        } else {
            "En sala (jugadores $count/$maxPlayers)"
        }
        waitStatusView.text = if (waitingIsOnline) {
            "ONLINE · $waitingRoomCode · $connLabel"
        } else {
            "LAN · $connLabel · Esperando al host"
        }
        if (waitingIsOnline) {
            setOnlineConnectionState(connState, count, maxPlayers, net.transportStatusDetail)
        } else {
            setLanConnectionState(NetTransport.ConnectionState.IN_ROOM, count, PlayerState.MAX_PLAYERS, "")
        }

        waitMetaView.text = "${mode.shortLabel} · ${net.mapId.displayName} · $mins min"
        waitTeamSelector.visibility = if (mode.allowsTeams) View.VISIBLE else View.GONE
        if (mode.allowsTeams) {
            refreshWaitTeamButtons(net.localTeam)
        }

        waitPlayersCountView.text = "$count/$maxPlayers"
        val myId = net.localPlayerId
        val myNick = GamePrefs.getPlayerNickname(this)
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val tv = waitPlayerRows[i]
            if (i < count && waitSnapScratch.entries[i].active) {
                val e = waitSnapScratch.entries[i]
                val roleLabel = when {
                    e.playerId == 0 -> "J1 (Host)"
                    e.playerId == myId -> "$myNick (Tú)"
                    else -> "J${e.playerId + 1}"
                }
                if (mode.allowsTeams) {
                    val isBravo = e.team == GameMode.TEAM_BRAVO
                    val teamTag = if (isBravo) " · Equipo 2" else " · Equipo 1"
                    tv.text = "$roleLabel$teamTag"
                    tv.setTextColor(if (isBravo) Color.rgb(255, 168, 174) else Color.rgb(156, 198, 255))
                } else {
                    tv.text = roleLabel
                    tv.setTextColor(if (e.playerId == myId) Color.rgb(110, 231, 183) else Color.rgb(224, 230, 244))
                }
                tv.visibility = View.VISIBLE
            } else {
                tv.visibility = View.GONE
            }
        }
    }

    private fun buildPreallocatedWaitRows() {
        waitPlayersListContainer.removeAllViews()
        waitPlayerRows.clear()
        for (i in 0 until PlayerState.MAX_PLAYERS) {
            val tv = TextView(this).apply {
                textSize = 12f
                setTextColor(Color.rgb(224, 230, 244))
                setPadding(6, 4, 6, 4)
                isSingleLine = true
                visibility = View.GONE
            }
            waitPlayerRows.add(tv)
            waitPlayersListContainer.addView(tv)
        }
    }

    private fun refreshWaitTeamButtons(activeTeam: Int) {
        val alphaSelected = activeTeam != GameMode.TEAM_BRAVO
        waitTeamAlphaBtn.setBackgroundColor(if (alphaSelected) Color.rgb(43, 66, 120) else Color.rgb(24, 32, 52))
        waitTeamAlphaBtn.setTextColor(if (alphaSelected) Color.WHITE else Color.rgb(176, 194, 224))
        waitTeamBravoBtn.setBackgroundColor(if (!alphaSelected) Color.rgb(122, 42, 52) else Color.rgb(43, 24, 28))
        waitTeamBravoBtn.setTextColor(if (!alphaSelected) Color.WHITE else Color.rgb(220, 184, 188))
    }

    private fun launchClientGame(
        ip: String,
        port: Int,
        roundMinutes: Int,
        hasPassword: Boolean,
        passwordHashHex: String,
        gameMode: GameMode,
        mapId: MapId,
        isOnline: Boolean,
        roomCode: String,
        relayHost: String,
        relayPort: Int
    ) {
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val matchIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(GamePrefs.EXTRA_ROLE, NetworkManager.Role.CLIENT.name)
            putExtra(GamePrefs.EXTRA_IS_HOST, false)
            putExtra(GamePrefs.EXTRA_HOST_IP, ip)
            putExtra(GamePrefs.EXTRA_HOST_PORT, port)
            putExtra(GamePrefs.EXTRA_ROUND_MINUTES, roundMinutes)
            putExtra(GamePrefs.EXTRA_GAME_MODE, gameMode.wireCode)
            putExtra(GamePrefs.EXTRA_MAP_ID, mapId.wireCode)
            putExtra(GamePrefs.EXTRA_HAS_PASSWORD, hasPassword)
            putExtra(GamePrefs.EXTRA_PASSWORD_HASH, passwordHashHex)
            putExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH, skin.resolveCustomSkinPath(this@JoinRoomActivity))
            putExtra(GamePrefs.EXTRA_LINEAR_FILTER, SettingsPrefs.isLinearTextureFilter(this@JoinRoomActivity))
            putExtra(GamePrefs.EXTRA_USE_ONLINE, isOnline)
            putExtra(GamePrefs.EXTRA_ROOM_CODE, roomCode)
            putExtra(GamePrefs.EXTRA_RELAY_HOST, relayHost)
            putExtra(GamePrefs.EXTRA_RELAY_PORT, relayPort)
        }
        weapons.writeToIntent(matchIntent)
        skin.writeToIntent(matchIntent)
        startActivity(matchIntent)
    }

    private inner class OnlineRoomAdapter : BaseAdapter() {
        private val inflater: LayoutInflater = LayoutInflater.from(this@JoinRoomActivity)

        override fun getCount(): Int {
            synchronized(onlineRoomsLock) {
                return onlineRooms.size
            }
        }

        override fun getItem(position: Int): RoomInfo {
            synchronized(onlineRoomsLock) {
                return onlineRooms[position]
            }
        }

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: inflater.inflate(R.layout.item_room, parent, false)
            val room = getItem(position)
            val codeTag = if (room.roomCode.isNotEmpty()) "[${room.roomCode}] " else ""

            view.findViewById<TextView>(R.id.tv_item_room_name).text = "$codeTag${room.name}"
            view.findViewById<TextView>(R.id.tv_item_room_meta).text =
                "Online · ${room.gameMode.shortLabel} · ${room.mapId.displayName} · ${room.roundMinutes} min"
            view.findViewById<TextView>(R.id.tv_item_room_players).text =
                "${room.playerCount}/${room.maxPlayers}"

            bindRoomStateBadge(view.findViewById(R.id.tv_item_room_lock), room)
            return view
        }
    }

    private inner class LanRoomAdapter : BaseAdapter() {
        private val inflater: LayoutInflater = LayoutInflater.from(this@JoinRoomActivity)

        override fun getCount(): Int {
            synchronized(lanRoomsLock) {
                return lanRooms.size
            }
        }

        override fun getItem(position: Int): RoomInfo {
            synchronized(lanRoomsLock) {
                return lanRooms[position]
            }
        }

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: inflater.inflate(R.layout.item_room, parent, false)
            val room = getItem(position)

            view.findViewById<TextView>(R.id.tv_item_room_name).text = room.name
            view.findViewById<TextView>(R.id.tv_item_room_meta).text =
                "LAN · ${room.gameMode.shortLabel} · ${room.mapId.displayName} · ${room.ip}:${room.port} · ${room.roundMinutes} min"
            view.findViewById<TextView>(R.id.tv_item_room_players).text =
                "${room.playerCount}/${room.maxPlayers}"

            bindRoomStateBadge(view.findViewById(R.id.tv_item_room_lock), room)
            return view
        }
    }

    private fun bindRoomStateBadge(lockBadge: TextView, room: RoomInfo) {
        when {
            room.matchStarted -> {
                lockBadge.text = if (room.hasPassword) "\uD83D\uDD12 EN JUEGO" else "EN PARTIDA"
                lockBadge.setBackgroundColor(Color.rgb(122, 66, 28))
            }
            room.hasPassword -> {
                lockBadge.text = "\uD83D\uDD12 PRIVADA"
                lockBadge.setBackgroundColor(Color.rgb(45, 43, 140))
            }
            else -> {
                lockBadge.text = "EN ESPERA"
                lockBadge.setBackgroundColor(Color.rgb(34, 92, 62))
            }
        }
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
        const val UI_REFRESH_MS: Long = 500L
        const val ONLINE_HOST_POLL_MS: Long = 350L
        const val ONLINE_LOBBY_PING_MS: Long = 10000L
        const val ONLINE_LOBBY_BACKOFF_MS: Long = 1200L
        const val ONLINE_LOBBY_MAX_RECONNECTS: Int = 4
        const val WAIT_POLL_MS: Long = 250L
        const val WAIT_CONNECT_TIMEOUT_MS: Long = 6000L
        const val ROOM_STALE_MS: Long = 3500L
        const val PROBE_TIMEOUT_MS: Int = 1500
    }
}
