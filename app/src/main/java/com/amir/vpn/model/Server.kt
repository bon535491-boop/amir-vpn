package com.amir.vpn.model

/** A VPN server / config entry shown in the UI. */
enum class Protocol {
    VLESS, VMESS, TROJAN, SHADOWSOCKS, WIREGUARD, OTHER
}

data class Server(
    val id: String,
    val name: String,
    val country: String,
    /** ISO country code, e.g. "DE" — shown as a text chip, never as an emoji flag. */
    val countryCode: String,
    val protocol: Protocol,
    /** Empty when the entry has no diallable address (e.g. a free tier that
     *  needs the user's own account first). Such entries cannot be pinged
     *  or connected until a config is imported for them. */
    val host: String,
    val port: Int,
    /** Original subscription link (vless://, vmess://, trojan://, ss://). */
    val configUri: String = "",
    val requiresAccount: Boolean = false,
    val note: String = "",
    val pingMs: Int? = null,
    val loadPercent: Int? = null,
    val isFavorite: Boolean = false
) {
    /** True only when this entry actually has somewhere to connect to. */
    val isConnectable: Boolean get() = host.isNotBlank() && port > 0
}
