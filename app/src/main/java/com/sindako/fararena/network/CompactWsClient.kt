package com.sindako.fararena.network

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket

/**
 * Cliente WebSocket RFC 6455 ligero sin dependencias externas.
 * Compatible con Android 4.4.2 (API 19) y TLS 1.2 (`wss://`).
 */
class CompactWsClient(
    private val rawUrl: String,
    private val connectTimeoutMs: Int = 6000,
    private val readTimeoutMs: Int = 150
) {
    private val sendLock = Any()
    private val recvLock = Any()
    private val random = SecureRandom()

    @Volatile
    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var lastCloseCode: Int = 0
        private set

    @Volatile
    var lastCloseReason: String = ""
        private set

    private val maskScratch = ByteArray(4)
    private val frameHeaderScratch = ByteArray(14)
    private val fragmentBuf = ByteArrayOutputStream(1024)
    private var fragmentActive = false

    fun connect(): Boolean {
        close()
        lastCloseCode = 0
        lastCloseReason = ""
        fragmentBuf.reset()
        fragmentActive = false

        val wsUri = toWebSocketUri(rawUrl) ?: return false
        val scheme = wsUri.scheme?.lowercase() ?: return false
        val secure = scheme == "wss"
        val host = wsUri.host ?: return false
        val port = if (wsUri.port > 0) wsUri.port else if (secure) 443 else 80
        val path = buildString {
            append(wsUri.rawPath.takeIf { !it.isNullOrEmpty() } ?: "/")
            if (!wsUri.rawQuery.isNullOrEmpty()) {
                append('?').append(wsUri.rawQuery)
            }
        }

        val plain = Socket()
        return try {
            plain.tcpNoDelay = true
            plain.connect(InetSocketAddress(host, port), connectTimeoutMs)
            plain.soTimeout = connectTimeoutMs

            val activeSock: Socket = if (secure) {
                val ssl = Tls12SocketFactory.socketFactory().createSocket(plain, host, port, true) as SSLSocket
                Tls12SocketFactory.enableTls12(ssl)
                Tls12SocketFactory.setSniHost(ssl, host)
                ssl.startHandshake()
                val hv = HttpsURLConnection.getDefaultHostnameVerifier()
                if (!hv.verify(host, ssl.session)) {
                    ssl.close()
                    return false
                }
                ssl
            } else {
                plain
            }

            val inStream = BufferedInputStream(activeSock.getInputStream(), 8192)
            val outStream = activeSock.getOutputStream()

            val keyBytes = ByteArray(16)
            random.nextBytes(keyBytes)
            val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)

            val hostHeader = if ((secure && port == 443) || (!secure && port == 80)) host else "$host:$port"
            val req = "GET $path HTTP/1.1\r\n" +
                "Host: $hostHeader\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $wsKey\r\n" +
                "Sec-WebSocket-Version: 13\r\n" +
                "User-Agent: FarArenaAndroid/1.0\r\n\r\n"
            outStream.write(req.toByteArray(Charsets.US_ASCII))
            outStream.flush()

            val responseHeader = readHttpHeaders(inStream) ?: run {
                activeSock.close()
                return false
            }
            val lines = responseHeader.split("\r\n")
            if (lines.isEmpty() || !lines[0].contains(" 101")) {
                activeSock.close()
                return false
            }

            val expectedAccept = computeAcceptKey(wsKey)
            var acceptOk = false
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase()
                    if (name == "sec-websocket-accept") {
                        val value = line.substring(colon + 1).trim()
                        acceptOk = value == expectedAccept
                        break
                    }
                }
            }
            if (!acceptOk) {
                activeSock.close()
                return false
            }

            activeSock.soTimeout = readTimeoutMs
            socket = activeSock
            input = inStream
            output = outStream
            isConnected = true
            true
        } catch (_: Exception) {
            try {
                plain.close()
            } catch (_: Exception) {
            }
            close()
            false
        }
    }

    fun sendText(text: String): Boolean {
        val payload = text.toByteArray(Charsets.UTF_8)
        return sendFrame(OPCODE_TEXT, payload, 0, payload.size)
    }

    fun sendPing(): Boolean {
        return sendFrame(OPCODE_PING, EMPTY_BYTES, 0, 0)
    }

    /**
     * Lee el siguiente mensaje de texto completo del WebSocket.
     *
     * @return texto recibido, `""` si expiró el timeout o fue frame de control, o `null` si se cerró.
     */
    fun receiveText(): String? {
        val inStream = input ?: return null
        if (!isConnected) return null
        synchronized(recvLock) {
            return try {
                val b0 = inStream.read()
                if (b0 < 0) {
                    isConnected = false
                    return null
                }
                val b1 = inStream.read()
                if (b1 < 0) {
                    isConnected = false
                    return null
                }
                val fin = (b0 and 0x80) != 0
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                when (len) {
                    126L -> {
                        val hi = readExactByte(inStream)
                        val lo = readExactByte(inStream)
                        len = ((hi shl 8) or lo).toLong()
                    }
                    127L -> {
                        var v = 0L
                        for (i in 0 until 8) {
                            v = (v shl 8) or readExactByte(inStream).toLong()
                        }
                        len = v
                    }
                }
                if (len < 0L || len > MAX_FRAME_BYTES) {
                    isConnected = false
                    return null
                }
                val mask = if (masked) {
                    val m = ByteArray(4)
                    readFully(inStream, m, 0, 4)
                    m
                } else {
                    null
                }
                val bodyLen = len.toInt()
                val body = if (bodyLen > 0) {
                    val buf = ByteArray(bodyLen)
                    readFully(inStream, buf, 0, bodyLen)
                    if (mask != null) {
                        for (i in 0 until bodyLen) {
                            buf[i] = (buf[i].toInt() xor mask[i and 3].toInt()).toByte()
                        }
                    }
                    buf
                } else {
                    EMPTY_BYTES
                }

                when (opcode) {
                    OPCODE_TEXT -> {
                        if (fin && !fragmentActive) {
                            String(body, Charsets.UTF_8)
                        } else {
                            fragmentBuf.reset()
                            fragmentBuf.write(body)
                            fragmentActive = !fin
                            if (fin) {
                                val full = String(fragmentBuf.toByteArray(), Charsets.UTF_8)
                                fragmentBuf.reset()
                                full
                            } else {
                                ""
                            }
                        }
                    }
                    OPCODE_CONT -> {
                        if (fragmentActive) {
                            fragmentBuf.write(body)
                            if (fin) {
                                fragmentActive = false
                                val full = String(fragmentBuf.toByteArray(), Charsets.UTF_8)
                                fragmentBuf.reset()
                                full
                            } else {
                                ""
                            }
                        } else {
                            ""
                        }
                    }
                    OPCODE_PING -> {
                        sendFrame(OPCODE_PONG, body, 0, body.size)
                        ""
                    }
                    OPCODE_PONG -> ""
                    OPCODE_CLOSE -> {
                        if (body.size >= 2) {
                            lastCloseCode = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                            if (body.size > 2) {
                                lastCloseReason = String(body, 2, body.size - 2, Charsets.UTF_8)
                            }
                        }
                        isConnected = false
                        null
                    }
                    else -> ""
                }
            } catch (_: SocketTimeoutException) {
                ""
            } catch (_: EOFException) {
                isConnected = false
                null
            } catch (_: IOException) {
                isConnected = false
                null
            }
        }
    }

    private fun sendFrame(opcode: Int, payload: ByteArray, offset: Int, length: Int): Boolean {
        val outStream = output ?: return false
        if (!isConnected && opcode != OPCODE_CLOSE) return false
        synchronized(sendLock) {
            return try {
                random.nextBytes(maskScratch)
                var h = 0
                frameHeaderScratch[h++] = (0x80 or (opcode and 0x0F)).toByte()
                when {
                    length < 126 -> {
                        frameHeaderScratch[h++] = (0x80 or length).toByte()
                    }
                    length <= 65535 -> {
                        frameHeaderScratch[h++] = (0x80 or 126).toByte()
                        frameHeaderScratch[h++] = ((length ushr 8) and 0xFF).toByte()
                        frameHeaderScratch[h++] = (length and 0xFF).toByte()
                    }
                    else -> {
                        frameHeaderScratch[h++] = (0x80 or 127).toByte()
                        val l = length.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            frameHeaderScratch[h++] = ((l ushr shift) and 0xFFL).toByte()
                        }
                    }
                }
                for (i in 0 until 4) {
                    frameHeaderScratch[h++] = maskScratch[i]
                }
                outStream.write(frameHeaderScratch, 0, h)
                if (length > 0) {
                    val masked = ByteArray(length)
                    for (i in 0 until length) {
                        masked[i] = (payload[offset + i].toInt() xor maskScratch[i and 3].toInt()).toByte()
                    }
                    outStream.write(masked, 0, length)
                }
                outStream.flush()
                true
            } catch (_: IOException) {
                isConnected = false
                false
            }
        }
    }

    fun close() {
        val wasConnected = isConnected
        isConnected = false
        if (wasConnected) {
            try {
                sendFrame(OPCODE_CLOSE, CLOSE_NORMAL_PAYLOAD, 0, CLOSE_NORMAL_PAYLOAD.size)
            } catch (_: Exception) {
            }
        }
        val s = socket
        socket = null
        input = null
        output = null
        if (s != null) {
            try {
                s.close()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val OPCODE_CONT: Int = 0x0
        private const val OPCODE_TEXT: Int = 0x1
        private const val OPCODE_CLOSE: Int = 0x8
        private const val OPCODE_PING: Int = 0x9
        private const val OPCODE_PONG: Int = 0xA
        private const val MAX_FRAME_BYTES: Long = 512 * 1024L
        private const val WS_GUID: String = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private val EMPTY_BYTES = ByteArray(0)
        private val CLOSE_NORMAL_PAYLOAD = byteArrayOf(0x03.toByte(), 0xE8.toByte())

        fun toWebSocketUri(raw: String): URI? {
            return try {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return null
                val converted = when {
                    trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.substring(8)
                    trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.substring(7)
                    trimmed.startsWith("wss://", ignoreCase = true) || trimmed.startsWith("ws://", ignoreCase = true) -> trimmed
                    else -> "wss://$trimmed"
                }
                URI(converted)
            } catch (_: Exception) {
                null
            }
        }

        private fun computeAcceptKey(wsKey: String): String {
            val sha1 = MessageDigest.getInstance("SHA-1")
            val digest = sha1.digest((wsKey + WS_GUID).toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.NO_WRAP)
        }

        private fun readHttpHeaders(inStream: BufferedInputStream): String? {
            val baos = ByteArrayOutputStream(256)
            var state = 0
            while (baos.size() < 8192) {
                val b = inStream.read()
                if (b < 0) return null
                baos.write(b)
                state = when {
                    state == 0 && b == '\r'.code -> 1
                    state == 1 && b == '\n'.code -> 2
                    state == 2 && b == '\r'.code -> 3
                    state == 3 && b == '\n'.code -> return String(baos.toByteArray(), Charsets.US_ASCII)
                    b == '\r'.code -> 1
                    else -> 0
                }
            }
            return null
        }

        private fun readExactByte(inStream: BufferedInputStream): Int {
            val b = inStream.read()
            if (b < 0) throw EOFException()
            return b and 0xFF
        }

        private fun readFully(inStream: BufferedInputStream, dst: ByteArray, offset: Int, len: Int) {
            var read = 0
            while (read < len) {
                val n = inStream.read(dst, offset + read, len - read)
                if (n < 0) throw EOFException()
                read += n
            }
        }
    }
}
