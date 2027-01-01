package com.sindako.fararena

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

class MenuActivity : Activity() {

    private var characterPreview: MenuCharacterPreviewView? = null
    private var skinTagView: TextView? = null
    private var versionView: TextView? = null
    private var nicknameView: TextView? = null
    private var lanStatusView: TextView? = null
    private var appVersionName: String = "0.1.0"
    private var isPreviewResumed: Boolean = false

    // Escáner LAN ligero en hilo de fondo (cero asignaciones en render/GL)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lanLock = Any()
    private val discoveredRooms = HashMap<String, Long>(8)
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile
    private var lanScanning: Boolean = false
    @Volatile
    private var lanSocketUnavailable: Boolean = false
    private var lanSocket: DatagramSocket? = null
    private var lanScanThread: Thread? = null

    private val lanRefreshRunnable = object : Runnable {
        override fun run() {
            if (!lanScanning) return
            updateLanStatusPill()
            mainHandler.postDelayed(this, LAN_UI_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        SkinRepository.ensureInitialized(this)
        SoundManager.acquire(this)
        setContentView(R.layout.activity_menu)
        characterPreview = findViewById(R.id.menu_character_preview)
        skinTagView = findViewById(R.id.tv_menu_skin_tag)
        versionView = findViewById(R.id.tv_menu_version)
        nicknameView = findViewById(R.id.tv_menu_nickname)
        lanStatusView = findViewById(R.id.tv_menu_lan_status)
        appVersionName = resolveAppVersionName()

        refreshNicknameLabel()
        lanStatusView?.text = "LAN · Buscando"

        nicknameView?.setOnClickListener {
            SoundManager.playUiClick()
            showNicknameDialog()
        }
        lanStatusView?.setOnClickListener {
            SoundManager.playUiClick()
            openJoinRoomDirect()
        }

        findViewById<Button>(R.id.btnPlay).setOnClickListener {
            SoundManager.playUiClick()
            val playIntent = Intent(this, PlayModeActivity::class.java)
            LoadoutPrefs.loadWeaponsSnapshot(this).writeToIntent(playIntent)
            SkinPrefs.loadSnapshot(this).writeToIntent(playIntent)
            startActivity(playIntent)
        }
        findViewById<Button>(R.id.btnLoadout).setOnClickListener {
            SoundManager.playUiClick()
            startActivity(Intent(this, LoadoutActivity::class.java))
        }
        findViewById<Button>(R.id.btnSkin).setOnClickListener {
            SoundManager.playUiClick()
            startActivity(Intent(this, SkinActivity::class.java))
        }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            SoundManager.playUiClick()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btnExit).setOnClickListener {
            SoundManager.playUiClick()
            showExitConfirmationDialog()
        }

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

        val weapons = LoadoutPrefs.loadWeaponsSnapshot(this)
        val skin = SkinPrefs.loadSnapshot(this)
        val customPath = if (skin.isCustomSkin) skin.resolveCustomSkinPath(this) else ""
        val fps = SettingsPrefs.getTargetFps(this)
        val useLinear = GamePrefs.isLinearSkinFilter(this)

        characterPreview?.updateConfig(
            customSkinPath = customPath,
            fallbackSkinId = skin.presetSkinIndex,
            armModelCode = skin.armModelCode,
            overlayEnabled = skin.overlayEnabled,
            weaponId = weapons.activeWeaponId(),
            useLinearFiltering = useLinear
        )
        if (!isPreviewResumed) {
            characterPreview?.onResume()
            isPreviewResumed = true
        }

        refreshNicknameLabel()
        skinTagView?.text = buildCompactSkinTag(skin, customPath)
        versionView?.text = "v$appVersionName · $fps FPS"
        startLanDiscovery()
    }

    override fun onPause() {
        SoundManager.onMenuActivityPaused()
        stopLanDiscovery()
        if (isPreviewResumed) {
            characterPreview?.onPause()
            isPreviewResumed = false
        }
        super.onPause()
    }

    override fun onStop() {
        SoundManager.onMenuActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        stopLanDiscovery()
        characterPreview?.releaseResources()
        characterPreview = null
        SoundManager.releaseRef()
        super.onDestroy()
    }

    private fun openJoinRoomDirect() {
        val joinIntent = Intent(this, JoinRoomActivity::class.java)
        LoadoutPrefs.loadWeaponsSnapshot(this).writeToIntent(joinIntent)
        SkinPrefs.loadSnapshot(this).writeToIntent(joinIntent)
        startActivity(joinIntent)
    }

    private fun refreshNicknameLabel() {
        nicknameView?.text = GamePrefs.getPlayerNickname(this)
    }

    private fun showNicknameDialog() {
        if (isFinishing) return
        val current = GamePrefs.getPlayerNickname(this)
        val input = EditText(this).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(GamePrefs.MAX_PLAYER_NICKNAME_LENGTH))
            hint = GamePrefs.DEFAULT_PLAYER_NICKNAME
            setText(current)
            setSelection(current.length)
        }
        val padPx = (16f * resources.displayMetrics.density).toInt()
        val container = android.widget.FrameLayout(this).apply {
            setPadding(padPx, padPx / 2, padPx, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Apodo de jugador")
            .setMessage("Se muestra en salas LAN y listas de jugadores.")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar") { _, _ ->
                GamePrefs.setPlayerNickname(this, input.text.toString())
                refreshNicknameLabel()
            }
            .show()
    }

    private fun startLanDiscovery() {
        if (lanScanning) return
        lanScanning = true
        lanSocketUnavailable = false
        synchronized(lanLock) {
            discoveredRooms.clear()
        }
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifi != null) {
                if (multicastLock == null) {
                    multicastLock = wifi.createMulticastLock("FARArenaFPS:MenuLanPeek").apply {
                        setReferenceCounted(false)
                    }
                }
                if (multicastLock?.isHeld != true) {
                    multicastLock?.acquire()
                }
            }
        } catch (_: Exception) {
        }

        val worker = Thread({
            runLanDiscoveryLoop()
        }, "MenuLanPeek").apply {
            isDaemon = true
        }
        lanScanThread = worker
        worker.start()

        mainHandler.removeCallbacks(lanRefreshRunnable)
        updateLanStatusPill()
        mainHandler.postDelayed(lanRefreshRunnable, LAN_UI_REFRESH_MS)
    }

    private fun stopLanDiscovery() {
        lanScanning = false
        mainHandler.removeCallbacks(lanRefreshRunnable)
        val sock = lanSocket
        lanSocket = null
        try {
            sock?.close()
        } catch (_: Exception) {
        }
        val thread = lanScanThread
        lanScanThread = null
        if (thread != null && thread !== Thread.currentThread()) {
            thread.interrupt()
        }
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun runLanDiscoveryLoop() {
        val sock: DatagramSocket
        try {
            sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 200
                bind(InetSocketAddress(NetworkManager.DISCOVERY_PORT))
            }
            if (!lanScanning) {
                try {
                    sock.close()
                } catch (_: Exception) {
                }
                return
            }
            lanSocket = sock
        } catch (_: Exception) {
            lanSocketUnavailable = true
            return
        }

        val recvBuf = ByteArray(192)
        val packet = DatagramPacket(recvBuf, recvBuf.size)
        while (lanScanning) {
            try {
                packet.length = recvBuf.size
                sock.receive(packet)
                val ip = packet.address?.hostAddress ?: continue
                val msg = String(recvBuf, 0, packet.length, Charsets.UTF_8)
                if (!msg.startsWith(NetworkManager.BEACON_PREFIX)) continue
                val parts = msg.split("|")
                val port = if (parts.size >= 3) {
                    parts[2].toIntOrNull() ?: NetworkManager.HOST_PORT
                } else {
                    NetworkManager.HOST_PORT
                }
                val key = "$ip:$port"
                val now = System.currentTimeMillis()
                synchronized(lanLock) {
                    discoveredRooms[key] = now
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (!lanScanning) break
            } catch (_: Exception) {
                if (!lanScanning) break
            }
        }
        try {
            sock.close()
        } catch (_: Exception) {
        }
    }

    private fun updateLanStatusPill() {
        val tv = lanStatusView ?: return
        if (lanSocketUnavailable) {
            tv.text = "LAN · Disponible"
            tv.setTextColor(Color.rgb(208, 214, 228))
            return
        }
        val now = System.currentTimeMillis()
        val count: Int
        synchronized(lanLock) {
            val it = discoveredRooms.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (now - entry.value > LAN_ROOM_STALE_MS) {
                    it.remove()
                }
            }
            count = discoveredRooms.size
        }
        when (count) {
            0 -> {
                tv.text = "LAN · Buscando"
                tv.setTextColor(Color.rgb(208, 214, 228))
            }
            1 -> {
                tv.text = "LAN · 1 sala"
                tv.setTextColor(Color.rgb(110, 231, 183))
            }
            else -> {
                tv.text = "LAN · $count salas"
                tv.setTextColor(Color.rgb(110, 231, 183))
            }
        }
    }

    private fun buildCompactSkinTag(skin: SkinPrefs.SkinSnapshot, customPath: String): String {
        if (skin.isCustomSkin && customPath.isNotEmpty()) {
            val dims = SkinRepository.readPngDimensions(customPath)
            return if (dims != null && dims.size >= 2) {
                "${dims[0]}×${dims[1]}"
            } else {
                "Custom"
            }
        }
        val idx = skin.presetSkinIndex
        val name = GamePrefs.SKIN_NAMES[idx]
        val res = if (idx == SkinPrefs.SKIN_INDEX_ARTEM && SkinPrefs.isSkinUnlocked(this, SkinPrefs.SKIN_INDEX_ARTEM)) {
            "512×512"
        } else {
            SkinRepository.getBuiltInResolutionLabel(idx)
        }
        return "$name · $res"
    }

    @Suppress("DEPRECATION")
    private fun resolveAppVersionName(): String {
        return try {
            val info = packageManager.getPackageInfo(packageName, 0)
            val name = info.versionName
            if (!name.isNullOrEmpty()) name else "0.1.0"
        } catch (_: Exception) {
            "0.1.0"
        }
    }

    private fun showExitConfirmationDialog() {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Salir de FAR: Arena FPS")
            .setMessage("¿Seguro que quieres cerrar la aplicación?")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salir") { _, _ ->
                finishAffinity()
            }
            .show()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        showExitConfirmationDialog()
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
        private const val LAN_UI_REFRESH_MS: Long = 1000L
        private const val LAN_ROOM_STALE_MS: Long = 3500L
    }
}
