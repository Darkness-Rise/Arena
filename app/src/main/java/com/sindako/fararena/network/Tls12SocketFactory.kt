package com.sindako.fararena.network

import android.os.Build
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Habilita TLS 1.2 explícitamente en Android 4.1–5.0 (API 16–21, incluido minSdk 19)
 * para conexiones HTTPS y WSS contra servidores modernos como Render.
 */
object Tls12SocketFactory {

    private val TLS_PROTOCOLS = arrayOf("TLSv1.2", "TLSv1.1", "TLSv1")

    @Volatile
    private var cachedFactory: SSLSocketFactory? = null

    fun socketFactory(): SSLSocketFactory {
        val existing = cachedFactory
        if (existing != null) return existing
        synchronized(this) {
            val again = cachedFactory
            if (again != null) return again
            val created: SSLSocketFactory = if (Build.VERSION.SDK_INT in 16..21) {
                try {
                    val ctx = SSLContext.getInstance("TLSv1.2")
                    ctx.init(null, null, null)
                    CompatTls12Factory(ctx.socketFactory)
                } catch (_: Exception) {
                    CompatTls12Factory(SSLSocketFactory.getDefault() as SSLSocketFactory)
                }
            } else {
                SSLSocketFactory.getDefault() as SSLSocketFactory
            }
            cachedFactory = created
            return created
        }
    }

    fun enableTls12(socket: Socket): Socket {
        if (socket is SSLSocket) {
            try {
                val supported = socket.supportedProtocols
                val desired = ArrayList<String>(3)
                for (p in TLS_PROTOCOLS) {
                    if (supported.contains(p)) desired.add(p)
                }
                if (desired.isNotEmpty()) {
                    socket.enabledProtocols = desired.toTypedArray()
                }
            } catch (_: Exception) {
            }
        }
        return socket
    }

    fun setSniHost(socket: Socket, host: String) {
        if (socket !is SSLSocket || host.isEmpty()) return
        try {
            val method = socket.javaClass.getMethod("setHostname", String::class.java)
            method.invoke(socket, host)
        } catch (_: Exception) {
        }
    }

    private class CompatTls12Factory(
        private val delegate: SSLSocketFactory
    ) : SSLSocketFactory() {

        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        @Throws(IOException::class)
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
            return enableTls12(delegate.createSocket(s, host, port, autoClose))
        }

        @Throws(IOException::class)
        override fun createSocket(host: String, port: Int): Socket {
            return enableTls12(delegate.createSocket(host, port))
        }

        @Throws(IOException::class)
        override fun createSocket(
            host: String,
            port: Int,
            localHost: InetAddress,
            localPort: Int
        ): Socket {
            return enableTls12(delegate.createSocket(host, port, localHost, localPort))
        }

        @Throws(IOException::class)
        override fun createSocket(host: InetAddress, port: Int): Socket {
            return enableTls12(delegate.createSocket(host, port))
        }

        @Throws(IOException::class)
        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress,
            localPort: Int
        ): Socket {
            return enableTls12(delegate.createSocket(address, port, localAddress, localPort))
        }
    }
}
