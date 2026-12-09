package com.amir.vpn.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Latency estimate by TCP connect time to host:port.
 *
 * Plain ICMP ping is not usable from an Android app (it needs root or a
 * special socket), so this measures what the user actually feels: how long a
 * TCP handshake to the server takes. Returns null on timeout / unreachable.
 */
object PingTester {

    suspend fun measureTcpPing(host: String, port: Int, timeoutMs: Int = 3000): Int? =
        withContext(Dispatchers.IO) {
            if (host.isBlank() || port <= 0) return@withContext null
            try {
                val start = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                ((System.nanoTime() - start) / 1_000_000).toInt()
            } catch (_: Exception) {
                null
            }
        }
}
