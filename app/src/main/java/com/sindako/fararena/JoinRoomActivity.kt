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
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class JoinRoomActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var roomListView: ListView
    private lateinit var adapter: RoomAdapter

    private val rooms: ArrayList<RoomInfo> = ArrayList()
    private val roomsLock: Any = Any()
    private val mainHandler: Handler = Handler(Looper.getMainLooper())

    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile
    private var scanning: Boolean = false
    @Volatile
    private var discoverySocket: DatagramSocket? = null
    private var scanThread: Thread? = null

    private val uiRefreshRunnable: Runnable = object : Runnable {
        override fun run() {
            if (!scanning) return
            pruneStaleRoomsAndRefresh()
            mainHandler.postDelayed(this, UI_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(R.layout.activity_join_room)

        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi != null) {
            multicastLock = wifi.createMulticastLock("FARArenaFPS:RoomList").apply {
                setReferenceCounted(false)
            }
        }

        statusView = findViewById(R.id.tv_join_status)
        roomListView = findViewById(R.id.lv_rooms)
        adapter = RoomAdapter()
        roomListView.adapter = adapter

        roomListView.setOnItemClickListener { _, _, position, _ ->
            val selected = adapter.getItem(position)
            onRoomSelected(selected)
        }

        findViewById<Button>(R.id.btn_enter_ip).setOnClickListener {
            showManualIpDialog()
        }
        findViewById<Button>(R.id.btn_join_refresh).setOnClickListener {
            synchronized(roomsLock) {
                rooms.clear()
            }
            adapter.notifyDataSetChanged()
            statusView.text = "Buscando salas UDP en la red local..."
        }
        findViewById<Button>(R.id.btn_join_back).setOnClickListener {
            finish()
        }

        applyImmersiveFullscreen()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        startDiscovery()
    }

    override fun onPause() {
        stopDiscovery()
        super.onPause()
    }

    override fun onDestroy() {
        stopDiscovery()
        super.onDestroy()
    }

    private fun startDiscovery() {
        stopDiscovery()
        multicastLock?.takeIf { !it.isHeld }?.acquire()
        scanning = true
        scanThread = Thread({ runDiscoveryLoop() }, "FarArena-RoomScan").apply {
            isDaemon = true
            start()
        }
        mainHandler.postDelayed(uiRefreshRunnable, UI_REFRESH_MS)
    }

    private fun stopDiscovery() {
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

    private fun runDiscoveryLoop() {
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
                statusView.text = "No se pudo abrir puerto UDP ${NetworkManager.DISCOVERY_PORT}"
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
                val parsed = parseBeacon(msg, ip, System.currentTimeMillis()) ?: continue

                synchronized(roomsLock) {
                    var updated = false
                    for (i in rooms.indices) {
                        val existing = rooms[i]
                        if (existing.ip == parsed.ip && existing.port == parsed.port) {
                            existing.name = parsed.name
                            existing.playerCount = parsed.playerCount
                            existing.maxPlayers = parsed.maxPlayers
                            existing.hasPassword = parsed.hasPassword
                            existing.roundMinutes = parsed.roundMinutes
                            existing.lastSeenMs = parsed.lastSeenMs
                            existing.gameMode = parsed.gameMode
                            existing.mapId = parsed.mapId
                            updated = true
                            break
                        }
                    }
                    if (!updated) {
                        rooms.add(parsed)
                    }
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
                if (!scanning) break
            }
        }
    }

    private fun parseBeacon(raw: String, ip: String, nowMs: Long): RoomInfo? {
        if (!raw.startsWith(NetworkManager.BEACON_PREFIX)) return null
        val parts = raw.split("|")
        if (parts.size < 7) {
            // Backwards compatibility with minimal "LAN_ARENA_ROOM" beacon
            return RoomInfo(
                name = "Sala LAN",
                ip = ip,
                port = NetworkManager.HOST_PORT,
                playerCount = 1,
                maxPlayers = PlayerState.MAX_PLAYERS,
                hasPassword = false,
                roundMinutes = GamePrefs.DEFAULT_ROUND_MINUTES,
                lastSeenMs = nowMs,
                gameMode = GameMode.FFA_SKIRMISH,
                mapId = MapId.ARENA_CORE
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
        return RoomInfo(name, ip, port, players, maxPlayers, hasPassword, roundMinutes, nowMs, gameMode, mapId)
    }

    private fun pruneStaleRoomsAndRefresh() {
        val now = System.currentTimeMillis()
        synchronized(roomsLock) {
            val it = rooms.iterator()
            while (it.hasNext()) {
                if (now - it.next().lastSeenMs > ROOM_STALE_MS) {
                    it.remove()
                }
            }
            statusView.text = if (rooms.isEmpty()) {
                "Escaneando salas UDP en la red local..."
            } else {
                "Salas encontradas: ${rooms.size} · Toca una para unirte"
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun onRoomSelected(room: RoomInfo) {
        if (room.playerCount >= room.maxPlayers) {
            Toast.makeText(this, "La sala está llena", Toast.LENGTH_SHORT).show()
            return
        }
        if (!room.hasPassword) {
            launchClientGame(room.ip, room.port, room.roundMinutes, false, "", room.gameMode, room.mapId)
        } else {
            showPasswordDialog(room.ip, room.port, room.name, room.roundMinutes, room.gameMode, room.mapId)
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
            .setTitle("Ingresar IP manual")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Conectar") { _, _ ->
                val ip = ipInput.text.toString().trim()
                val port = portInput.text.toString().toIntOrNull() ?: NetworkManager.HOST_PORT
                if (ip.isEmpty()) {
                    Toast.makeText(this, "Ingresa una IP válida", Toast.LENGTH_SHORT).show()
                } else {
                    probeRoomByIp(ip, port)
                }
            }
            .show()
    }

    private fun probeRoomByIp(ip: String, port: Int) {
        statusView.text = "Consultando sala en $ip:$port..."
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

                mainHandler.post {
                    statusView.text = "Sala encontrada: $name (${gameMode.shortLabel} · ${mapId.displayName})"
                    if (players >= maxPlayers) {
                        Toast.makeText(this, "La sala está llena ($players/$maxPlayers)", Toast.LENGTH_SHORT).show()
                    } else if (!hasPassword) {
                        launchClientGame(ip, port, roundMins, false, "", gameMode, mapId)
                    } else {
                        showPasswordDialog(ip, port, name, roundMins, gameMode, mapId)
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    statusView.text = "Sin respuesta de $ip:$port"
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
        mapId: MapId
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

        AlertDialog.Builder(this)
            .setTitle("Sala privada: $roomName")
            .setMessage("Ingresa la contraseña para unirte a $ip:$port")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Entrar") { _, _ ->
                val rawPass = passInput.text.toString()
                if (rawPass.isEmpty()) {
                    Toast.makeText(this, "Ingresa la contraseña", Toast.LENGTH_SHORT).show()
                } else {
                    verifyPasswordAndJoin(ip, port, roomName, roundMinutes, rawPass, gameMode, mapId)
                }
            }
            .show()
    }

    private fun verifyPasswordAndJoin(
        ip: String,
        port: Int,
        roomName: String,
        roundMinutes: Int,
        rawPassword: String,
        gameMode: GameMode,
        mapId: MapId
    ) {
        statusView.text = "Validando contraseña..."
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
                        launchClientGame(ip, port, roundMinutes, true, passHashHex, gameMode, mapId)
                    } else {
                        statusView.text = "Contraseña incorrecta"
                        Toast.makeText(this, "Contraseña incorrecta", Toast.LENGTH_SHORT).show()
                        showPasswordDialog(ip, port, roomName, roundMinutes, gameMode, mapId)
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    statusView.text = "Error validando con $ip:$port"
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

    private fun launchClientGame(
        ip: String,
        port: Int,
        roundMinutes: Int,
        hasPassword: Boolean,
        passwordHashHex: String,
        gameMode: GameMode,
        mapId: MapId
    ) {
        val weapons = LoadoutPrefs.WeaponsSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val skin = SkinPrefs.SkinSnapshot.fromIntent(this@JoinRoomActivity.intent, this@JoinRoomActivity)
        val intent = Intent(this, MainActivity::class.java).apply {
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
        }
        weapons.writeToIntent(intent)
        skin.writeToIntent(intent)
        startActivity(intent)
    }

    private inner class RoomAdapter : BaseAdapter() {
        private val inflater: LayoutInflater = LayoutInflater.from(this@JoinRoomActivity)

        override fun getCount(): Int {
            synchronized(roomsLock) {
                return rooms.size
            }
        }

        override fun getItem(position: Int): RoomInfo {
            synchronized(roomsLock) {
                return rooms[position]
            }
        }

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: inflater.inflate(R.layout.item_room, parent, false)
            val room = getItem(position)

            view.findViewById<TextView>(R.id.tv_item_room_name).text = room.name
            view.findViewById<TextView>(R.id.tv_item_room_meta).text =
                "${room.gameMode.shortLabel} · ${room.mapId.displayName} · ${room.ip}:${room.port} · ${room.roundMinutes} min"
            view.findViewById<TextView>(R.id.tv_item_room_players).text =
                "${room.playerCount}/${room.maxPlayers}"

            val lockBadge = view.findViewById<TextView>(R.id.tv_item_room_lock)
            if (room.hasPassword) {
                lockBadge.text = "\uD83D\uDD12 PRIVADA"
                lockBadge.setBackgroundColor(Color.rgb(45, 43, 140))
            } else {
                lockBadge.text = "ABIERTA"
                lockBadge.setBackgroundColor(Color.rgb(34, 92, 62))
            }
            return view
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
        const val ROOM_STALE_MS: Long = 3500L
        const val PROBE_TIMEOUT_MS: Int = 1500
    }
}
