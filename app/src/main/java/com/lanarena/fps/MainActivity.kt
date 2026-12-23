package com.lanarena.fps

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Bundle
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
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

class MainActivity : Activity() {

    private enum class SessionMode(val label: String) {
        OFFLINE("Práctica local"),
        HOST("HOST activo"),
        JOIN("JOIN buscando sala")
    }

    private var gameSurfaceView: GameSurfaceView? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var currentMode: SessionMode = SessionMode.OFFLINE
    private var inGameView: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager != null) {
            multicastLock = wifiManager.createMulticastLock("LanArenaFPS:Multicast").apply {
                setReferenceCounted(false)
            }
        }

        applyImmersiveFullscreen()
        showMenuScreen()
    }

    private fun showMenuScreen() {
        gameSurfaceView?.onPause()
        gameSurfaceView = null
        inGameView = false
        releaseMulticastLock()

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
            val localIp = resolveLocalIpv4()
            text = "LAN Offline · OpenGL ES 2.0 · IP: $localIp"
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
            enterGame(SessionMode.HOST)
        }

        val joinButton = createMenuButton(
            label = "JOIN (Buscar Sala)",
            bgColor = Color.rgb(44, 102, 168)
        ) {
            enterGame(SessionMode.JOIN)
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

        val enterArenaButton = createMenuButton(
            label = "ENTRAR A LA ARENA",
            bgColor = Color.rgb(176, 62, 52)
        ) {
            enterGame(SessionMode.OFFLINE)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(buttonRow)
        root.addView(
            enterArenaButton,
            LinearLayout.LayoutParams(rowBtnWidth * 2 + buttonGap, btnHeight).apply {
                topMargin = dpToPx(14f)
            }
        )

        setContentView(root)
        applyImmersiveFullscreen()
    }

    private fun enterGame(mode: SessionMode) {
        currentMode = mode
        if (mode == SessionMode.HOST || mode == SessionMode.JOIN) {
            acquireMulticastLock()
        } else {
            releaseMulticastLock()
        }

        val glView = GameSurfaceView(this)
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

        val hudRow = LinearLayout(this).apply {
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
            setBackgroundColor(Color.argb(175, 24, 30, 40))
            val padH = dpToPx(12f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { showMenuScreen() }
        }

        val statusBadge = TextView(this).apply {
            text = "${currentMode.label}  ·  Arrastra para mirar"
            setTextColor(Color.rgb(225, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Color.argb(145, 24, 30, 40))
            val padH = dpToPx(10f)
            val padV = dpToPx(6f)
            setPadding(padH, padV, padH, padV)
        }

        hudRow.addView(backButton)
        hudRow.addView(
            statusBadge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dpToPx(8f)
            }
        )

        container.addView(
            hudRow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        )

        setContentView(container)
        applyImmersiveFullscreen()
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

    private fun acquireMulticastLock() {
        val lock = multicastLock ?: return
        if (!lock.isHeld) {
            lock.acquire()
        }
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        if (lock.isHeld) {
            lock.release()
        }
    }

    private fun resolveLocalIpv4(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "Sin red LAN"
            while (interfaces.hasMoreElements()) {
                val netIf = interfaces.nextElement()
                if (!netIf.isUp || netIf.isLoopback) continue
                val addresses = netIf.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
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
    }

    override fun onPause() {
        gameSurfaceView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        releaseMulticastLock()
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
}
