package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.sindako.fararena.network.LanProtocol

class MainActivity : Activity() {

    private lateinit var networkManager: NetworkManager
    private var gameSurfaceView: GameSurfaceView? = null
    private var hudOverlayView: HudOverlayView? = null
    private var gameRendererRef: GameRenderer? = null
    private var pauseMenuController: PauseMenuController? = null
    private var hpTextView: TextView? = null
    private var ammoTextView: TextView? = null
    private var timerTextView: TextView? = null
    private var netStatusTextView: TextView? = null
    private var netDebugTextView: TextView? = null
    private var showNetDebug: Boolean = false
    private var inGameView: Boolean = false
    private var currentWeaponId: Int = 0
    private val slotDisplayNames: Array<String> = arrayOf("", "", "")
    private var deniedShown: Boolean = false

    private val hudHandler: Handler = Handler(Looper.getMainLooper())
    private val hudRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!inGameView) return
            updateHudOverlay()
            hudHandler.postDelayed(this, HUD_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        networkManager = NetworkManager(this)
        startMatchFromIntent()
    }

    private fun startMatchFromIntent() {
        val roleName = intent.getStringExtra(GamePrefs.EXTRA_ROLE)
            ?: intent.getStringExtra("role")
        val isHostExtra = intent.getBooleanExtra(GamePrefs.EXTRA_IS_HOST, false)
        val role = when {
            roleName == NetworkManager.Role.HOST.name || isHostExtra -> NetworkManager.Role.HOST
            roleName == NetworkManager.Role.CLIENT.name -> NetworkManager.Role.CLIENT
            else -> NetworkManager.Role.OFFLINE
        }

        val hostIp = intent.getStringExtra(GamePrefs.EXTRA_HOST_IP)
            ?: intent.getStringExtra("hostIp")
        val hostPort = intent.getIntExtra(GamePrefs.EXTRA_HOST_PORT, GamePrefs.DEFAULT_HOST_PORT)
        val roomName = intent.getStringExtra(GamePrefs.EXTRA_ROOM_NAME) ?: "Sala FAR"
        val roundMinutes = if (intent.hasExtra(GamePrefs.EXTRA_ROUND_MINUTES)) {
            intent.getIntExtra(GamePrefs.EXTRA_ROUND_MINUTES, GamePrefs.DEFAULT_ROUND_MINUTES)
        } else {
            intent.getIntExtra("roundMinutes", GamePrefs.DEFAULT_ROUND_MINUTES)
        }
        val passwordHash = intent.getStringExtra(GamePrefs.EXTRA_PASSWORD_HASH) ?: ""

        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(intent, this)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(intent, this)
        val snapshot = LoadoutPrefs.LoadoutSnapshot.compose(weapons, skin)
        val rawWeaponId = if (intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_WEAPON_ID)) {
            weapons.weaponIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_WEAPON_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_WEAPON_ID, weapons.weaponIndex)
        } else {
            intent.getIntExtra("weaponId", weapons.weaponIndex)
        }
        val rawSkinId = if (intent.hasExtra(SkinPrefs.EXTRA_SKIN_ID) || intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_ID)) {
            skin.presetSkinIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_SKIN_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_SKIN_ID, skin.presetSkinIndex)
        } else {
            intent.getIntExtra("skinId", skin.presetSkinIndex)
        }
        val weaponId = rawWeaponId.coerceIn(0, GamePrefs.WEAPON_NAMES.size - 1)
        val skinId = rawSkinId.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        val customSkinPath = intent.getStringExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH)
            ?.takeIf { it.isNotEmpty() }
            ?: skin.resolveCustomSkinPath(this)
        val armModel = skin.armModelCode
        val overlayEnabled = if (intent.hasExtra(SkinPrefs.EXTRA_SKIN_OVERLAY) || intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_OVERLAY)) {
            skin.overlayEnabled
        } else {
            SettingsPrefs.isOverlayEnabled(this)
        }
        val linearFilter = if (intent.hasExtra(GamePrefs.EXTRA_LINEAR_FILTER)) {
            intent.getBooleanExtra(GamePrefs.EXTRA_LINEAR_FILTER, SettingsPrefs.isLinearTextureFilter(this))
        } else {
            SettingsPrefs.isLinearTextureFilter(this)
        }
        val weaponDamage = weapons.activeWeapon().damage
        slotDisplayNames[0] = weapons.weaponForSlot(0).displayName
        slotDisplayNames[1] = weapons.weaponForSlot(1).displayName
        slotDisplayNames[2] = weapons.weaponForSlot(2).displayName
        val sensitivity = SettingsPrefs.getGeneralSensitivityRadians(this)
        val adsSensitivity = SettingsPrefs.getAdsSensitivityRadians(this)
        val quality = SettingsPrefs.getQuality(this)
        val targetFps = SettingsPrefs.getTargetFps(this)
        val interpDelayMs = SettingsPrefs.getInterpDelayMs(this).toLong()
        showNetDebug = SettingsPrefs.isNetStatsOverlayEnabled(this)
        currentWeaponId = weaponId
        deniedShown = false

        networkManager.setInterpDelayMs(interpDelayMs)
        networkManager.setLocalProfile(weapons, skin)
        when (role) {
            NetworkManager.Role.HOST -> networkManager.startHost(
                name = roomName,
                roundMins = roundMinutes,
                passwordHashHex = passwordHash,
                skinId = skinId,
                weaponDamage = weaponDamage,
                port = hostPort
            )
            NetworkManager.Role.CLIENT -> networkManager.startClient(
                manualHostIp = hostIp,
                hostPort = hostPort,
                passwordHashHex = passwordHash,
                skinId = skinId,
                weaponDamage = weaponDamage
            )
            NetworkManager.Role.OFFLINE -> networkManager.startOffline(
                skinId = skinId,
                weaponDamage = weaponDamage,
                roundMins = roundMinutes
            )
        }

        setContentView(R.layout.activity_game)

        val glContainer = findViewById<FrameLayout>(R.id.game_gl_container)
        val hudOverlay = HudOverlayView(this).apply {
            setLookSensitivity(sensitivity)
            setAdsSensitivity(adsSensitivity)
        }
        hudOverlayView = hudOverlay

        val debugHitboxes = SettingsPrefs.isHitboxDebugWireframeEnabled(this)
        val renderer = GameRenderer(networkManager, hudOverlay).apply {
            configure(
                weaponId = weaponId,
                skinId = skinId,
                quality = quality,
                targetFps = targetFps,
                customSkinPath = customSkinPath,
                armModelCode = armModel,
                overlayEnabled = overlayEnabled,
                linearSkinFilter = linearFilter,
                secondaryWeaponIndex = snapshot.secondaryIndex,
                debugHitboxes = debugHitboxes,
                primaryWeaponIdStr = weapons.primaryWeaponId,
                secondaryWeaponIdStr = weapons.secondaryWeaponId,
                meleeOrPistolIdStr = weapons.meleeOrPistolId,
                initialActiveSlot = weapons.activeSlot
            )
        }
        gameRendererRef = renderer
        val glView = GameSurfaceView(this, renderer)
        gameSurfaceView = glView
        inGameView = true

        glContainer.addView(
            glView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        glContainer.addView(
            hudOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        hpTextView = findViewById(R.id.tv_hud_hp)
        ammoTextView = findViewById(R.id.tv_hud_ammo)
        timerTextView = findViewById(R.id.tv_hud_timer)
        netStatusTextView = findViewById(R.id.tv_hud_status)
        netStatusTextView?.text = networkManager.statusText

        val debugBadge = findViewById<TextView>(R.id.tv_hud_net_debug)
        debugBadge.visibility = if (showNetDebug) View.VISIBLE else View.GONE
        netDebugTextView = debugBadge

        val pauseOverlay = findViewById<View>(R.id.pause_menu_overlay)
        pauseMenuController = PauseMenuController(
            activity = this,
            overlayView = pauseOverlay,
            onResume = {
                hudOverlayView?.onHostResume()
                applyImmersiveFullscreen()
            },
            onOpenSettings = {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            },
            onOpenHudEditor = {
                startActivity(Intent(this@MainActivity, HudEditorActivity::class.java))
            },
            onConfirmExit = {
                exitMatchToMenu()
            }
        )

        findViewById<Button>(R.id.btn_game_pause).setOnClickListener {
            openPauseMenu()
        }

        val camToggleBtn = findViewById<Button>(R.id.btn_game_cam)
        camToggleBtn.setOnClickListener {
            val next = !renderer.isThirdPersonView()
            renderer.setThirdPersonView(next)
            camToggleBtn.text = if (next) "3P" else "1P"
        }

        applyImmersiveFullscreen()
        startHudUpdates()
    }

    private fun openPauseMenu() {
        pauseMenuController?.show()
        hudOverlayView?.onHostPause()
    }

    /**
     * Recarga en vivo los valores de [SettingsPrefs] al volver de Ajustes o del Editor de HUD
     * sin destruir ni recrear el `GLSurfaceView`.
     */
    private fun applyLiveSettingsFromPrefs() {
        hudOverlayView?.reloadConfig(this)
        networkManager.setInterpDelayMs(SettingsPrefs.getInterpDelayMs(this).toLong())
        showNetDebug = SettingsPrefs.isNetStatsOverlayEnabled(this)
        netDebugTextView?.visibility = if (showNetDebug) View.VISIBLE else View.GONE
        gameRendererRef?.applyLiveSettings(
            quality = SettingsPrefs.getQuality(this),
            targetFps = SettingsPrefs.getTargetFps(this),
            overlayEnabled = SettingsPrefs.isOverlayEnabled(this),
            linearSkinFilter = SettingsPrefs.isLinearTextureFilter(this),
            debugHitboxes = SettingsPrefs.isHitboxDebugWireframeEnabled(this)
        )
    }

    private fun updateHudOverlay() {
        val endedMsg = networkManager.sessionEndedMessage ?: networkManager.joinDeniedMessage
        if (endedMsg != null && !deniedShown) {
            deniedShown = true
            gameRendererRef?.stopNetworkSnapshots()
            Toast.makeText(this, endedMsg, Toast.LENGTH_LONG).show()
            exitMatchToMenu(LanProtocol.REASON_TIMEOUT)
            return
        }

        val hpView = hpTextView ?: return
        val ammoView = ammoTextView
        val timerView = timerTextView ?: return
        val statusView = netStatusTextView ?: return

        val r = gameRendererRef
        if (ammoView != null && r != null) {
            val slotTag = WeaponSlot.fromIndex(r.hudActiveSlot).shortTag
            if (r.hudIsMelee) {
                ammoView.text = "$slotTag · MELEE"
                ammoView.setTextColor(Color.rgb(168, 178, 255))
            } else if (r.hudIsReloading) {
                ammoView.text = "RECARGANDO..."
                ammoView.setTextColor(Color.rgb(168, 212, 255))
            } else {
                ammoView.text = "$slotTag · ${r.hudAmmoCurrent}/${r.hudAmmoMax}"
                ammoView.setTextColor(
                    if (r.hudAmmoCurrent <= 4) Color.rgb(245, 152, 86) else Color.rgb(228, 236, 255)
                )
            }
        }

        val hp = networkManager.localHp
        if (hp <= 0) {
            hpView.text = "HP: 0 (Respawn...)"
            hpView.setTextColor(Color.rgb(245, 108, 102))
        } else {
            hpView.text = "HP: $hp"
            hpView.setTextColor(
                if (hp <= 25) Color.rgb(245, 152, 86) else Color.rgb(122, 232, 148)
            )
        }

        val totalSec = networkManager.remainingRoundSeconds.coerceAtLeast(0)
        val mins = totalSec / 60
        val secs = totalSec % 60
        val secStr = if (secs < 10) "0$secs" else "$secs"
        val minStr = if (mins < 10) "0$mins" else "$mins"
        timerView.text = "$minStr:$secStr"

        val roleLabel = when (networkManager.role) {
            NetworkManager.Role.HOST -> "HOST"
            NetworkManager.Role.CLIENT -> "CLIENT"
            NetworkManager.Role.OFFLINE -> "OFFLINE"
        }
        val activeSlotIdx = (r?.hudActiveSlot ?: 0).coerceIn(0, 2)
        val weaponName = slotDisplayNames[activeSlotIdx].ifEmpty { WeaponCatalog.defaultForSlot(WeaponSlot.fromIndex(activeSlotIdx)).displayName }
        val playersText = "${networkManager.connectedCount}/${PlayerState.MAX_PLAYERS}"
        statusView.text = "$roleLabel · ${networkManager.statusText} · $weaponName · $playersText"

        val dbgView = netDebugTextView
        if (dbgView != null && showNetDebug) {
            val jitterInt = networkManager.jitterMs.toInt()
            val jitterDec = ((networkManager.jitterMs - jitterInt) * 10f).toInt().coerceIn(0, 9)
            dbgView.text =
                "RTT: ${networkManager.rttMs} ms · Jitter: $jitterInt.$jitterDec ms · " +
                "Drop: ${networkManager.droppedPackets} · OoO: ${networkManager.outOfOrderPackets} · " +
                "Interp: ${networkManager.getInterpDelayMs()} ms"
        }
    }

    private fun exitMatchToMenu(
        reason: Int = if (networkManager.role == NetworkManager.Role.HOST) {
            LanProtocol.REASON_HOST_LEFT
        } else {
            LanProtocol.REASON_VOLUNTARY
        }
    ) {
        stopHudUpdates()
        inGameView = false
        gameRendererRef?.stopNetworkSnapshots()
        hudOverlayView?.onHostPause()
        gameSurfaceView?.onPause()
        networkManager.closeSession(reason)
        finish()
    }

    private fun startHudUpdates() {
        stopHudUpdates()
        updateHudOverlay()
        hudHandler.postDelayed(hudRunnable, HUD_REFRESH_MS)
    }

    private fun stopHudUpdates() {
        hudHandler.removeCallbacks(hudRunnable)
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

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        applyLiveSettingsFromPrefs()
        gameSurfaceView?.onResume()
        if (inGameView) {
            if (pauseMenuController?.isVisible != true) {
                hudOverlayView?.onHostResume()
            }
            startHudUpdates()
        }
    }

    override fun onPause() {
        stopHudUpdates()
        hudOverlayView?.onHostPause()
        gameSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        stopHudUpdates()
        inGameView = false
        gameRendererRef?.stopNetworkSnapshots()
        hudOverlayView?.onHostPause()
        val reason = if (networkManager.role == NetworkManager.Role.HOST) {
            LanProtocol.REASON_HOST_LEFT
        } else {
            LanProtocol.REASON_VOLUNTARY
        }
        networkManager.closeSession(reason)
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val controller = pauseMenuController
        if (inGameView && controller != null) {
            if (!controller.isVisible) {
                openPauseMenu()
            } else {
                controller.showExitMatchConfirmation()
            }
        } else {
            exitMatchToMenu()
        }
    }

    private companion object {
        const val HUD_REFRESH_MS: Long = 150L
    }
}
