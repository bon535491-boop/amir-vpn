package com.amir.vpn.data

import android.util.Base64
import com.amir.vpn.model.Protocol
import com.amir.vpn.model.Server
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Parses subscription links into [Server] entries and fetches subscription
 * URLs (one link per line). Pure parsing — no network except [fetchSubscription].
 *
 * Supported: vless://, vmess:// (base64 JSON), trojan://, ss://.
 * Anything unparseable returns null instead of crashing the import.
 */
object SubscriptionImporter {

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun parseLink(rawLink: String): Server? {
        val link = rawLink.trim()
        return when {
            link.startsWith("vless://") -> parseVless(link)
            link.startsWith("vmess://") -> parseVmess(link)
            link.startsWith("trojan://") -> parseTrojan(link)
            link.startsWith("ss://") -> parseShadowsocks(link)
            else -> null
        }
    }

    /** One link per line; blank lines and `#` comments are skipped. */
    fun parseSubscription(text: String): List<Server> =
        text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { parseLink(it) }

    /** Downloads a subscription URL and parses it. Throws on network failure. */
    suspend fun fetchSubscription(url: String): List<Server> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "AmirVPN/1.0").build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            // Some panels return the whole subscription base64-encoded.
            val decoded = tryDecodeBase64Subscription(body) ?: body
            parseSubscription(decoded)
        }
    }

    private fun tryDecodeBase64Subscription(body: String): String? {
        val trimmed = body.trim()
        if (trimmed.contains("://")) return null
        return try {
            val bytes = Base64.decode(trimmed, Base64.DEFAULT)
            String(bytes, Charsets.UTF_8).takeIf { it.contains("://") }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun parseVless(link: String): Server? {
        return try {
        val uri = URI(link)
        val uuid = uri.userInfo?.substringBefore("@").orEmpty()
        if (uuid.isBlank()) return null
        Server(
            id = "imported-" + UUID.randomUUID().toString(),
            name = uri.fragment?.let { decode(it) }?.takeIf { it.isNotBlank() } ?: (uri.host ?: "VLESS"),
            country = "",
            countryCode = "",
            protocol = Protocol.VLESS,
            host = uri.host.orEmpty(),
            port = if (uri.port > 0) uri.port else 443,
            configUri = link
        )
    } catch (_: Exception) {
        null
    }
    }

    private fun parseVmess(link: String): Server? {
        return try {
        val payload = link.removePrefix("vmess://").trim()
        val json = String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
        val obj = JsonParser.parseString(json).asJsonObject
        val host = obj.get("add")?.asString.orEmpty()
        if (host.isBlank()) return null
        Server(
            id = "imported-" + UUID.randomUUID().toString(),
            name = obj.get("ps")?.asString?.takeIf { it.isNotBlank() } ?: host,
            country = "",
            countryCode = "",
            protocol = Protocol.VMESS,
            host = host,
            port = obj.get("port")?.asInt ?: 443,
            configUri = link
        )
    } catch (_: Exception) {
        null
    }
    }

    private fun parseTrojan(link: String): Server? {
        return try {
        val uri = URI(link)
        if (uri.host.isNullOrBlank()) return null
        Server(
            id = "imported-" + UUID.randomUUID().toString(),
            name = uri.fragment?.let { decode(it) }?.takeIf { it.isNotBlank() } ?: (uri.host ?: "Trojan"),
            country = "",
            countryCode = "",
            protocol = Protocol.TROJAN,
            host = uri.host,
            port = if (uri.port > 0) uri.port else 443,
            configUri = link
        )
    } catch (_: Exception) {
        null
    }
    }

    private fun parseShadowsocks(link: String): Server? {
        return try {
        val withoutScheme = link.removePrefix("ss://")
        val main = withoutScheme.substringBefore("#")
        val name = withoutScheme.substringAfter("#", "").let { decode(it) }
        val decoded = try {
            // ss://BASE64(method:password@host:port)
            String(Base64.decode(main, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            main // already in plain method:password@host:port form
        }
        val at = decoded.lastIndexOf('@')
        if (at < 0) return null
        val hostPort = decoded.substring(at + 1)
        val host = hostPort.substringBefore(':')
        val port = hostPort.substringAfter(':', "").toIntOrNull() ?: return null
        if (host.isBlank()) return null
        Server(
            id = "imported-" + UUID.randomUUID().toString(),
            name = name.takeIf { it.isNotBlank() } ?: host,
            country = "",
            countryCode = "",
            protocol = Protocol.SHADOWSOCKS,
            host = host,
            port = port,
            configUri = link
        )
    } catch (_: Exception) {
        null
    }
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }
}
