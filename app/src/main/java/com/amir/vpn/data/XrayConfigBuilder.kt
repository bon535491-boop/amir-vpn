package com.amir.vpn.data

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI

/**
 * Builds a complete V2Ray/Xray JSON config from a subscription link
 * (vless://, vmess://, trojan:// or ss://) for the libv2ray core.
 *
 * The config always uses the core's built-in TUN inbound, so all device
 * traffic flows through the selected server:
 *  - inbounds: one `tun` inbound (the core reads packets from the TUN fd
 *    the service hands it via `xray.tun.fd`).
 *  - outbounds: `proxy` (the server from the link), `direct` (freedom),
 *    `block` (blackhole).
 *  - routing: private/LAN addresses go direct, DNS (port 53) and
 *    everything else go through the proxy.
 *  - stats are enabled so the service can poll real traffic counters.
 *
 * Stream settings (transport + TLS/Reality) are taken from the link's
 * query parameters, the same way v2rayNG/v2rayN do it. Links that are
 * missing a required field (e.g. a Reality link without its public key)
 * fail here with a clear message instead of producing a broken config.
 */
object XrayConfigBuilder {

    private const val PROXY_TAG = "proxy"
    private const val DIRECT_TAG = "direct"
    private const val BLOCK_TAG = "block"

    private val gson = Gson()

    /**
     * Builds the config JSON for [configUri].
     *
     * @param outboundInterface name of the physical network interface
     * (e.g. "wlan0") Xray should bind its own outbound sockets to, so its
     * traffic never loops back into the TUN. Null/blank means "auto".
     * @throws IllegalArgumentException when the link cannot be parsed.
     */
    fun buildConfig(configUri: String, outboundInterface: String?): String {
        val proxyOutbound = buildProxyOutbound(configUri.trim())
        val tunSettings = JsonObject().apply {
            addProperty("mtu", 1500)
            addProperty(
                "autoOutboundsInterface",
                outboundInterface?.takeIf { it.isNotBlank() } ?: "auto"
            )
        }
        val tunInbound = JsonObject().apply {
            addProperty("tag", "tun-in")
            addProperty("port", 0)
            addProperty("protocol", "tun")
            add("sniffing", JsonObject().apply {
                addProperty("enabled", true)
                add("destOverride", JsonArray().apply {
                    add("http")
                    add("tls")
                    add("quic")
                })
            })
            add("settings", tunSettings)
        }
        val root = JsonObject().apply {
            add("log", JsonObject().apply { addProperty("loglevel", "warning") })
            add("stats", JsonObject())
            add("policy", JsonObject().apply {
                add("levels", JsonObject().apply {
                    add("0", JsonObject().apply {
                        addProperty("statsUserUplink", true)
                        addProperty("statsUserDownlink", true)
                    })
                })
                add("system", JsonObject().apply {
                    addProperty("statsOutboundUplink", true)
                    addProperty("statsOutboundDownlink", true)
                })
            })
            add("dns", JsonObject().apply {
                add("servers", JsonArray().apply {
                    add("1.1.1.1")
                    add("8.8.8.8")
                })
            })
            add("inbounds", JsonArray().apply { add(tunInbound) })
            add("outbounds", JsonArray().apply {
                add(proxyOutbound)
                add(JsonObject().apply {
                    addProperty("tag", DIRECT_TAG)
                    addProperty("protocol", "freedom")
                })
                add(JsonObject().apply {
                    addProperty("tag", BLOCK_TAG)
                    addProperty("protocol", "blackhole")
                })
            })
            add("routing", JsonObject().apply {
                addProperty("domainStrategy", "IPIfNonMatch")
                add("rules", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        add("ip", JsonArray().apply { add("geoip:private") })
                        addProperty("outboundTag", DIRECT_TAG)
                    })
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        addProperty("port", "53")
                        addProperty("outboundTag", PROXY_TAG)
                    })
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        addProperty("outboundTag", PROXY_TAG)
                    })
                })
            })
        }
        return gson.toJson(root)
    }

    // ------------------------------------------------------------------
    // Outbound builders, one per protocol.
    // ------------------------------------------------------------------

    private fun buildProxyOutbound(link: String): JsonObject {
        return when {
            link.startsWith("vless://") -> buildVless(link)
            link.startsWith("vmess://") -> buildVmess(link)
            link.startsWith("trojan://") -> buildTrojan(link)
            link.startsWith("ss://") -> buildShadowsocks(link)
            else -> throw IllegalArgumentException(
                "Unsupported server link (need vless://, vmess://, trojan:// or ss://)"
            )
        }
    }

    private fun buildVless(link: String): JsonObject {
        val uri = parseUri(link)
        val uuid = uri.userInfo?.substringBefore("@").orEmpty()
        if (uuid.isBlank()) throw IllegalArgumentException("VLESS link has no UUID")
        val host = uri.host ?: throw IllegalArgumentException("VLESS link has no host")
        val port = if (uri.port > 0) uri.port else 443
        val q = queryParams(uri)
        val security = q["security"].orEmpty().lowercase()
        val network = q["type"].orEmpty().ifBlank { "tcp" }.lowercase()
        val user = JsonObject().apply {
            addProperty("id", uuid)
            addProperty("encryption", "none")
            // xtls-rprx-vision only works on TCP with TLS/Reality; on other
            // transports Xray rejects the config, so drop it there.
            val flow = q["flow"].orEmpty()
            if (flow == "xtls-rprx-vision" && network == "tcp" &&
                (security == "tls" || security == "reality")
            ) {
                addProperty("flow", flow)
            }
            addProperty("level", 0)
        }
        val settings = JsonObject().apply {
            add("vnext", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", host)
                    addProperty("port", port)
                    add("users", JsonArray().apply { add(user) })
                })
            })
        }
        return JsonObject().apply {
            addProperty("tag", PROXY_TAG)
            addProperty("protocol", "vless")
            add("settings", settings)
            add("streamSettings", streamSettings(network, security, q, host))
        }
    }

    private fun buildVmess(link: String): JsonObject {
        val payload = link.removePrefix("vmess://").trim()
        val json = try {
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            String(bytes, Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            try {
                val bytes = Base64.decode(payload, Base64.URL_SAFE)
                String(bytes, Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("VMess link is not valid base64 JSON")
            }
        }
        val obj = try {
            JsonParser.parseString(json).asJsonObject
        } catch (_: Exception) {
            throw IllegalArgumentException("VMess link is not valid JSON")
        }
        val host = obj.get("add")?.asString.orEmpty()
        if (host.isBlank()) throw IllegalArgumentException("VMess link has no server address")
        val port = obj.get("port")?.asInt ?: 443
        val network = obj.get("net")?.asString.orEmpty().ifBlank { "tcp" }.lowercase()
        val tlsOn = obj.get("tls")?.asString == "tls"
        val q = mutableMapOf<String, String>()
        obj.get("sni")?.asString?.takeIf { it.isNotBlank() }?.let { q["sni"] = it }
        obj.get("fp")?.asString?.takeIf { it.isNotBlank() }?.let { q["fp"] = it }
        obj.get("alpn")?.asString?.takeIf { it.isNotBlank() }?.let { q["alpn"] = it }
        obj.get("host")?.asString?.takeIf { it.isNotBlank() }?.let { q["host"] = it }
        obj.get("path")?.asString?.takeIf { it.isNotBlank() }?.let { q["path"] = it }
        obj.get("type")?.asString?.takeIf { it.isNotBlank() }?.let { q["headerType"] = it }
        obj.get("serviceName")?.asString?.takeIf { it.isNotBlank() }?.let { q["serviceName"] = it }
        val user = JsonObject().apply {
            addProperty("id", obj.get("id")?.asString.orEmpty())
            addProperty("alterId", obj.get("aid")?.asInt ?: 0)
            addProperty("security", obj.get("scy")?.asString.orEmpty().ifBlank { "auto" })
            addProperty("level", 0)
        }
        if (user.get("id").asString.isBlank()) {
            throw IllegalArgumentException("VMess link has no UUID")
        }
        val settings = JsonObject().apply {
            add("vnext", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", host)
                    addProperty("port", port)
                    add("users", JsonArray().apply { add(user) })
                })
            })
        }
        return JsonObject().apply {
            addProperty("tag", PROXY_TAG)
            addProperty("protocol", "vmess")
            add("settings", settings)
            add("streamSettings", streamSettings(network, if (tlsOn) "tls" else "none", q, host))
        }
    }

    private fun buildTrojan(link: String): JsonObject {
        val uri = parseUri(link)
        val password = uri.userInfo?.let { percentDecode(it) }.orEmpty()
        if (password.isBlank()) throw IllegalArgumentException("Trojan link has no password")
        val host = uri.host ?: throw IllegalArgumentException("Trojan link has no host")
        val port = if (uri.port > 0) uri.port else 443
        val q = queryParams(uri)
        val security = q["security"].orEmpty().ifBlank { "tls" }
        val network = q["type"].orEmpty().ifBlank { "tcp" }.lowercase()
        val settings = JsonObject().apply {
            add("servers", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", host)
                    addProperty("port", port)
                    addProperty("password", password)
                    addProperty("level", 0)
                })
            })
        }
        return JsonObject().apply {
            addProperty("tag", PROXY_TAG)
            addProperty("protocol", "trojan")
            add("settings", settings)
            add("streamSettings", streamSettings(network, security, q, host))
        }
    }

    private fun buildShadowsocks(link: String): JsonObject {
        val withoutScheme = link.removePrefix("ss://")
        val main = withoutScheme.substringBefore("#")
        // Forms: ss://BASE64(method:password@host:port) | ss://BASE64(method:password)@host:port
        // | ss://method:password@host:port (plain).
        val decoded = decodeBase64Lenient(main) ?: main
        val at = decoded.lastIndexOf('@')
        if (at < 0) throw IllegalArgumentException("Shadowsocks link has no '@' separator")
        val userInfo = decoded.substring(0, at)
        val hostPort = decoded.substring(at + 1)
        val methodAndPass = decodeBase64Lenient(userInfo) ?: userInfo
        val colon = methodAndPass.indexOf(':')
        if (colon < 0) throw IllegalArgumentException("Shadowsocks link has no method:password part")
        val method = methodAndPass.substring(0, colon)
        val password = methodAndPass.substring(colon + 1)
        val host = hostPort.substringBefore(':')
        val port = hostPort.substringAfter(':', "").toIntOrNull()
            ?: throw IllegalArgumentException("Shadowsocks link has no valid port")
        if (method.isBlank() || password.isBlank() || host.isBlank()) {
            throw IllegalArgumentException("Shadowsocks link is incomplete")
        }
        val settings = JsonObject().apply {
            add("servers", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("address", host)
                    addProperty("port", port)
                    addProperty("method", method)
                    addProperty("password", password)
                    addProperty("level", 0)
                    // UDP over TCP: needed so UDP (DNS, QUIC) works through
                    // Shadowsocks in VPN mode.
                    addProperty("uot", true)
                })
            })
        }
        return JsonObject().apply {
            addProperty("tag", PROXY_TAG)
            addProperty("protocol", "shadowsocks")
            add("settings", settings)
            add("streamSettings", JsonObject().apply {
                addProperty("network", "tcp")
            })
        }
    }

    // ------------------------------------------------------------------
    // Stream settings (transport + TLS/Reality), shared by VLESS/VMess/Trojan.
    // ------------------------------------------------------------------

    private fun streamSettings(
        network: String,
        security: String,
        q: Map<String, String>,
        host: String
    ): JsonObject {
        // Xray only accepts "none" / "tls" / "reality" here — never "".
        val net = network.ifBlank { "tcp" }
        val sec = security.ifBlank { "none" }
        val out = JsonObject().apply {
            addProperty("network", net)
            addProperty("security", sec)
        }
        when (sec.lowercase()) {
            "tls" -> out.add("tlsSettings", JsonObject().apply {
                addProperty("serverName", q["sni"].orEmpty().ifBlank { host })
                q["fp"]?.takeIf { it.isNotBlank() }?.let { addProperty("fingerprint", it) }
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                    add("alpn", JsonArray().apply {
                        alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            .forEach { add(it) }
                    })
                }
            })
            "reality" -> {
                val publicKey = q["pbk"].orEmpty()
                if (publicKey.isBlank()) {
                    throw IllegalArgumentException(
                        "Reality link is missing its public key (pbk)"
                    )
                }
                out.add("realitySettings", JsonObject().apply {
                    addProperty("serverName", q["sni"].orEmpty().ifBlank { host })
                    q["fp"]?.takeIf { it.isNotBlank() }?.let { addProperty("fingerprint", it) }
                    addProperty("publicKey", publicKey)
                    addProperty("shortId", q["sid"].orEmpty())
                    addProperty("spiderX", q["spiderX"].orEmpty())
                })
            }
        }
        when (net.lowercase()) {
            "ws" -> out.add("wsSettings", JsonObject().apply {
                addProperty("path", q["path"].orEmpty().ifBlank { "/" })
                q["host"]?.takeIf { it.isNotBlank() }?.let { wsHost ->
                    add("headers", JsonObject().apply { addProperty("Host", wsHost) })
                }
            })
            "grpc" -> out.add("grpcSettings", JsonObject().apply {
                addProperty("serviceName", q["serviceName"].orEmpty())
                addProperty("multiMode", false)
            })
            "httpupgrade" -> out.add("httpupgradeSettings", JsonObject().apply {
                addProperty("path", q["path"].orEmpty().ifBlank { "/" })
                addProperty("host", q["host"].orEmpty().ifBlank { host })
            })
            "xhttp" -> out.add("xhttpSettings", JsonObject().apply {
                addProperty("path", q["path"].orEmpty().ifBlank { "/" })
                addProperty("host", q["host"].orEmpty())
                addProperty("mode", q["mode"].orEmpty().ifBlank { "auto" })
            })
            "kcp" -> out.add("kcpSettings", JsonObject().apply {
                add("header", JsonObject().apply {
                    addProperty("type", q["headerType"].orEmpty().ifBlank { "none" })
                })
            })
            "tcp" -> {
                if (q["headerType"] == "http") {
                    out.add("tcpSettings", JsonObject().apply {
                        add("header", JsonObject().apply {
                            addProperty("type", "http")
                            add("request", JsonObject().apply {
                                add("path", JsonArray().apply {
                                    add(q["path"].orEmpty().ifBlank { "/" })
                                })
                                add("headers", JsonObject().apply {
                                    addProperty("Host", q["host"].orEmpty().ifBlank { host })
                                })
                            })
                        })
                    })
                }
            }
        }
        return out
    }

    // ------------------------------------------------------------------
    // Small parsing helpers.
    // ------------------------------------------------------------------

    private fun parseUri(link: String): URI {
        return try {
            URI(link)
        } catch (e: Exception) {
            throw IllegalArgumentException("Server link is not a valid URI: ${e.message}")
        }
    }

    /** Query parameters of a URI, percent-decoded. */
    private fun queryParams(uri: URI): Map<String, String> {
        val raw = uri.rawQuery.orEmpty()
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.split("&").forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                out[percentDecode(pair.substring(0, eq))] =
                    percentDecode(pair.substring(eq + 1))
            }
        }
        return out
    }

    /**
     * Percent-decodes %XX sequences without turning '+' into a space
     * (URLDecoder would, which corrupts base64-ish values).
     */
    private fun percentDecode(value: String): String {
        return try {
            val sb = StringBuilder()
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c == '%' && i + 2 < value.length) {
                    val hex = value.substring(i + 1, i + 3)
                    val code = hex.toIntOrNull(16)
                    if (code != null) {
                        sb.append(code.toChar())
                        i += 3
                        continue
                    }
                }
                sb.append(c)
                i++
            }
            sb.toString()
        } catch (_: Exception) {
            value
        }
    }

    /** Tries base64 (standard, then URL-safe); returns null when undecodable. */
    private fun decodeBase64Lenient(text: String): String? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        for (flags in intArrayOf(Base64.URL_SAFE or Base64.NO_WRAP, Base64.DEFAULT)) {
            try {
                val bytes = Base64.decode(clean, flags)
                val decoded = String(bytes, Charsets.UTF_8)
                if (decoded.isNotBlank()) return decoded
            } catch (_: IllegalArgumentException) {
                // Try the next variant.
            }
        }
        return null
    }
}
