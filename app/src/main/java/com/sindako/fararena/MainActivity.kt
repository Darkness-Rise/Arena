package com.sindako.fararena

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var networkManager: NetworkManager
    private var gameSurfaceView: GameSurfaceView? = null
    private var hudOverlayView: HudOverlayView? = null
    private var gameRendererRef: GameRenderer? = null
    private var pauseOverlayView: View? = null
    private var hpTextView: TextView? = null
    private var ammoTextView: TextView? = null
    private var timerTextView: TextView? = null
    private var netStatusTextView: TextView? = null
    private var netDebugTextView: TextView? = null
    private var showNetDebug: Boolean = false
    private var inGameView: Boolean = false
    private var isPausedOverlayOpen: Boolean = false
    private var currentWeaponId: Int = 0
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

        val snapshot = LoadoutPrefs.LoadoutSnapshot.fromIntent(intent, this)
        val rawWeaponId = if (intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_WEAPON_ID)) {
            snapshot.weaponIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_WEAPON_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_WEAPON_ID, snapshot.weaponIndex)
        } else {
            intent.getIntExtra("weaponId", snapshot.weaponIndex)
        }
        val rawSkinId = if (intent.hasExtra(LoadoutPrefs.EXTRA_LOADOUT_SKIN_ID)) {
            snapshot.presetSkinIndex
        } else if (intent.hasExtra(GamePrefs.EXTRA_SKIN_ID)) {
            intent.getIntExtra(GamePrefs.EXTRA_SKIN_ID, snapshot.presetSkinIndex)
        } else {
            intent.getIntExtra("skinId", snapshot.presetSkinIndex)
        }
        val weaponId = rawWeaponId.coerceIn(0, GamePrefs.WEAPON_NAMES.size - 1)
        val skinId = rawSkinId.coerceIn(0, GamePrefs.SKIN_NAMES.size - 1)
        val customSkinPath = intent.getStringExtra(GamePrefs.EXTRA_CUSTOM_SKIN_PATH)
            ?.takeIf { it.isNotEmpty() }
            ?: snapshot.resolveCustomSkinPath(this)
        val armModel = snapshot.armModelCode
        val overlayEnabled = snapshot.overlayEnabled
        val linearFilter = if (intent.hasExtra(GamePrefs.EXTRA_LINEAR_FILTER)) {
            intent.getBooleanExtra(GamePrefs.EXTRA_LINEAR_FILTER, GamePrefs.isLinearSkinFilter(this))
        } else {
            GamePrefs.isLinearSkinFilter(this)
        }
        val weaponDamage = GamePrefs.WEAPON_DAMAGES[weaponId]
        val sensitivity = GamePrefs.getSensitivityRadians(this)
        val adsSensitivity = HudPrefs.getAdsSensitivityRadians(this)
        val quality = GamePrefs.getQuality(this)
        val targetFps = GamePrefs.getTargetFps(this)
        val interpDelayMs = GamePrefs.getInterpDelayMs(this).toLong()
        showNetDebug = GamePrefs.isNetDebugOverlayEnabled(this)
        currentWeaponId = weaponId
        deniedShown = false

        networkManager.setInterpDelayMs(interpDelayMs)
        networkManager.setLocalLoadout(snapshot)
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

        val hudOverlay = HudOverlayView(this).apply {
            setLookSensitivity(sensitivity)
            setAdsSensitivity(adsSensitivity)
        }
        hudOverlayView = hudOverlay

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
                secondaryWeaponIndex = snapshot.secondaryIndex
            )
        }
        gameRendererRef = renderer
        val glView = GameSurfaceView(this, renderer)
        gameSurfaceView = glView
        inGameView = true
        isPausedOverlayOpen = false

        val container = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        container.addView(
            glView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        container.addView(
            hudOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val pad = dpToPx(10f)
            setPadding(pad, pad, pad, pad)
        }

        val backButton = Button(this).apply {
            text = "PAUSA"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(195, 11, 11, 10))
            val padH = dpToPx(12f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { setPauseOverlayVisible(true) }
        }

        val hpBadge = TextView(this).apply {
            text = "HP: 100"
            setTextColor(Color.rgb(122, 232, 148))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setBackgroundColor(Color.argb(175, 11, 11, 10))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        val ammoBadge = TextView(this).apply {
            text = "30/30"
            setTextColor(Color.rgb(228, 236, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(175, 11, 11, 10))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        val timerBadge = TextView(this).apply {
            text = "05:00"
            setTextColor(Color.rgb(242, 244, 248))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setBackgroundColor(Color.argb(175, 45, 43, 140))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        val statusBadge = TextView(this).apply {
            text = networkManager.statusText
            setTextColor(Color.rgb(225, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(175, 11, 11, 10))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        hpTextView = hpBadge
        ammoTextView = ammoBadge
        timerTextView = timerBadge
        netStatusTextView = statusBadge

        topBar.addView(backButton)
        topBar.addView(
            hpBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )
        topBar.addView(
            ammoBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )
        topBar.addView(
            timerBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )
        val camToggleBtn = Button(this).apply {
            text = "1P"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(190, 45, 43, 140))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener {
                val next = !renderer.isThirdPersonView()
                renderer.setThirdPersonView(next)
                text = if (next) "3P" else "1P"
            }
        }

        topBar.addView(
            statusBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )
        topBar.addView(
            camToggleBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )

        container.addView(
            topBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        )

        val debugBadge = TextView(this).apply {
            text = ""
            setTextColor(Color.rgb(168, 224, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setBackgroundColor(Color.argb(170, 11, 11, 10))
            val padH = dpToPx(8f)
            val padV = dpToPx(4f)
            setPadding(padH, padV, padH, padV)
            visibility = if (showNetDebug) View.VISIBLE else View.GONE
        }
        netDebugTextView = debugBadge
        container.addView(
            debugBadge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dpToPx(10f)
                rightMargin = dpToPx(10f)
            }
        )

        val pauseOverlay = buildPauseOverlay()
        pauseOverlayView = pauseOverlay
        container.addView(
            pauseOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(container)
        applyImmersiveFullscreen()
        startHudUpdates()
    }

    private fun buildPauseOverlay(): View {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(190, 11, 11, 10))
            visibility = View.GONE
            isClickable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(20, 21, 28))
            val pad = dpToPx(22f)
            setPadding(pad, pad, pad, pad)
        }
        val title = TextView(this).apply {
            text = "PAUSA"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
        }
        val resumeBtn = Button(this).apply {
            text = "Reanudar"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(45, 43, 140))
            setOnClickListener { setPauseOverlayVisible(false) }
        }
        val hudBtn = Button(this).apply {
            text = "Personalizar HUD"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(34, 36, 48))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, HudEditorActivity::class.java))
            }
        }
        val exitBtn = Button(this).apply {
            text = "Salir de la partida"
            isAllCaps = false
            setTextColor(Color.rgb(245, 130, 125))
            setBackgroundColor(Color.rgb(28, 22, 24))
            setOnClickListener { exitMatchToMenu() }
        }

        val btnW = dpToPx(220f)
        val btnH = dpToPx(42f)
        val gap = dpToPx(10f)
        card.addView(title)
        card.addView(resumeBtn, LinearLayout.LayoutParams(btnW, btnH).apply { topMargin = gap + dpToPx(4f) })
        card.addView(hudBtn, LinearLayout.LayoutParams(btnW, btnH).apply { topMargin = gap })
        card.addView(exitBtn, LinearLayout.LayoutParams(btnW, btnH).apply { topMargin = gap })

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        return backdrop
    }

    private fun setPauseOverlayVisible(visible: Boolean) {
        isPausedOverlayOpen = visible
        pauseOverlayView?.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            hudOverlayView?.onHostPause()
        } else {
            hudOverlayView?.onHostResume()
            applyImmersiveFullscreen()
        }
    }

    private fun updateHudOverlay() {
        val denied = networkManager.joinDeniedMessage
        if (denied != null && !deniedShown) {
            deniedShown = true
            Toast.makeText(this, denied, Toast.LENGTH_LONG).show()
            exitMatchToMenu()
            return
        }

        val hpView = hpTextView ?: return
        val ammoView = ammoTextView
        val timerView = timerTextView ?: return
        val statusView = netStatusTextView ?: return

        val r = gameRendererRef
        if (ammoView != null && r != null) {
            if (r.hudIsReloading) {
                ammoView.text = "RECARGANDO..."
                ammoView.setTextColor(Color.rgb(168, 212, 255))
            } else {
                val slotTag = if (r.hudUsingSecondary) "S" else "P"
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
        val weaponName = GamePrefs.WEAPON_NAMES[currentWeaponId]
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

    private fun exitMatchToMenu() {
        stopHudUpdates()
        inGameView = false
        gameSurfaceView?.onPause()
        networkManager.stop()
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

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics
        ).toInt()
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
        hudOverlayView?.reloadConfig(this)
        gameSurfaceView?.onResume()
        if (inGameView) {
            if (!isPausedOverlayOpen) {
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
        hudOverlayView?.onHostPause()
        networkManager.stop()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inGameView && !isPausedOverlayOpen) {
            setPauseOverlayVisible(true)
        } else {
            exitMatchToMenu()
        }
    }

    private companion object {
        const val HUD_REFRESH_MS: Long = 150L
    }
}
