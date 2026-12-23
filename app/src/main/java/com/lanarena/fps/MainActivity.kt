package com.lanarena.fps

import android.app.Activity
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
import java.net.NetworkInterface
import java.net.SocketException

class MainActivity : Activity() {

    private lateinit var networkManager: NetworkManager
    private var gameSurfaceView: GameSurfaceView? = null
    private var hpTextView: TextView? = null
    private var netStatusTextView: TextView? = null
    private var inGameView: Boolean = false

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
        applyImmersiveFullscreen()
        showMenuScreen()
    }

    private fun showMenuScreen() {
        stopHudUpdates()
        gameSurfaceView?.onPause()
        gameSurfaceView = null
        hpTextView = null
        netStatusTextView = null
        inGameView = false
        networkManager.stop()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(20, 26, 36))
            val padH = dpToPx(32f)
            val padV = dpToPx(24f)
            setPadding(padH, padV, padH, padV)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val title = TextView(this).apply {
            text = "LAN ARENA FPS"
            setTextColor(Color.rgb(236, 240, 245))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Multijugador LAN UDP Offline · IP: ${resolveLocalIpv4()}"
            setTextColor(Color.rgb(156, 172, 192))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(6f), 0, dpToPx(22f))
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val hostButton = createMenuButton(
            label = "HOST (Crear Sala)",
            bgColor = Color.rgb(46, 125, 82)
        ) {
            enterGame(NetworkManager.Role.HOST)
        }

        val joinButton = createMenuButton(
            label = "JOIN (Buscar Sala)",
            bgColor = Color.rgb(44, 102, 168)
        ) {
            enterGame(NetworkManager.Role.CLIENT)
        }

        val buttonGap = dpToPx(14f)
        val rowBtnWidth = dpToPx(210f)
        val btnHeight = dpToPx(50f)

        buttonRow.addView(
            hostButton,
            LinearLayout.LayoutParams(rowBtnWidth, btnHeight).apply {
                rightMargin = buttonGap
            }
        )
        buttonRow.addView(
            joinButton,
            LinearLayout.LayoutParams(rowBtnWidth, btnHeight)
        )

        val practiceButton = createMenuButton(
            label = "ENTRAR A LA ARENA (Offline)",
            bgColor = Color.rgb(176, 62, 52)
        ) {
            enterGame(NetworkManager.Role.OFFLINE)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(buttonRow)
        root.addView(
            practiceButton,
            LinearLayout.LayoutParams(rowBtnWidth * 2 + buttonGap, btnHeight).apply {
                topMargin = dpToPx(14f)
            }
        )

        setContentView(root)
        applyImmersiveFullscreen()
    }

    private fun enterGame(role: NetworkManager.Role) {
        when (role) {
            NetworkManager.Role.HOST -> networkManager.startHost()
            NetworkManager.Role.CLIENT -> networkManager.startClient()
            NetworkManager.Role.OFFLINE -> networkManager.startOffline()
        }

        val inputController = InputController(this)
        val renderer = GameRenderer(networkManager, inputController)
        val glView = GameSurfaceView(this, renderer)
        gameSurfaceView = glView
        inGameView = true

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
            inputController,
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
            text = "MENÚ"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(185, 24, 30, 40))
            val padH = dpToPx(12f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { showMenuScreen() }
        }

        val hpBadge = TextView(this).apply {
            text = "HP: 100"
            setTextColor(Color.rgb(122, 232, 148))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setBackgroundColor(Color.argb(165, 20, 26, 36))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        val statusBadge = TextView(this).apply {
            text = networkManager.statusText
            setTextColor(Color.rgb(225, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(165, 20, 26, 36))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        hpTextView = hpBadge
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
            statusBadge,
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

        setContentView(container)
        applyImmersiveFullscreen()
        startHudUpdates()
    }

    private fun updateHudOverlay() {
        val hpView = hpTextView ?: return
        val statusView = netStatusTextView ?: return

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

        val roleLabel = when (networkManager.role) {
            NetworkManager.Role.HOST -> "HOST"
            NetworkManager.Role.CLIENT -> "CLIENT"
            NetworkManager.Role.OFFLINE -> "OFFLINE"
        }
        val playersText = "${networkManager.connectedCount}/${PlayerState.MAX_PLAYERS}"
        statusView.text = "$roleLabel · ${networkManager.statusText} · Jugadores: $playersText"
    }

    private fun startHudUpdates() {
        stopHudUpdates()
        updateHudOverlay()
        hudHandler.postDelayed(hudRunnable, HUD_REFRESH_MS)
    }

    private fun stopHudUpdates() {
        hudHandler.removeCallbacks(hudRunnable)
    }

    private fun createMenuButton(
        label: String,
        bgColor: Int,
        onClick: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setBackgroundColor(bgColor)
            setOnClickListener { onClick() }
        }
    }

    private fun resolveLocalIpv4(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "Sin red LAN"
            while (interfaces.hasMoreElements()) {
                val netIf = interfaces.nextElement()
                if (!netIf.isUp || netIf.isLoopback) continue
                val addrs = netIf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr.address.size == 4) {
                        val host = addr.hostAddress
                        if (!host.isNullOrEmpty()) return host
                    }
                }
            }
            "Sin red LAN"
        } catch (_: SocketException) {
            "No disponible"
        }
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
        gameSurfaceView?.onResume()
        if (inGameView) {
            startHudUpdates()
        }
    }

    override fun onPause() {
        stopHudUpdates()
        gameSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        stopHudUpdates()
        networkManager.stop()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inGameView) {
            showMenuScreen()
        } else {
            super.onBackPressed()
        }
    }

    private companion object {
        const val HUD_REFRESH_MS: Long = 150L
    }
}
