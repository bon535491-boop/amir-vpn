package com.amir.vpn

import android.util.Base64
import com.amir.vpn.data.SubscriptionImporter
import com.amir.vpn.model.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the subscription-link parser (plain JVM, no device needed). */
class SubscriptionImporterTest {

    @Test
    fun parseVlessLink() {
        val server = SubscriptionImporter.parseLink(
            "vless://550e8400-e29b-41d4-a716-446655440000@203.0.113.10:443" +
                "?encryption=none&security=tls&type=ws#Germany%20Free"
        )
        assertNotNull(server)
        assertEquals(Protocol.VLESS, server!!.protocol)
        assertEquals("203.0.113.10", server.host)
        assertEquals(443, server.port)
        assertEquals("Germany Free", server.name)
        assertTrue(server.isConnectable)
    }

    @Test
    fun parseTrojanLink() {
        val server = SubscriptionImporter.parseLink(
            "trojan://my-password@203.0.113.20:443#Trojan%20NL"
        )
        assertNotNull(server)
        assertEquals(Protocol.TROJAN, server!!.protocol)
        assertEquals("203.0.113.20", server.host)
        assertEquals("Trojan NL", server.name)
    }

    @Test
    fun parseVmessLink() {
        val json = """{"v":"2","ps":"VMess Test","add":"203.0.113.30","port":"8443","id":"550e8400-e29b-41d4-a716-446655440000","aid":"0","net":"tcp","type":"none","host":"","tls":""}"""
        val encoded = Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val server = SubscriptionImporter.parseLink("vmess://$encoded")
        assertNotNull(server)
        assertEquals(Protocol.VMESS, server!!.protocol)
        assertEquals("203.0.113.30", server.host)
        assertEquals(8443, server.port)
        assertEquals("VMess Test", server.name)
    }

    @Test
    fun parseShadowsocksLink() {
        val plain = "aes-256-gcm:secret@203.0.113.40:8388"
        val encoded = Base64.encodeToString(
            plain.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP
        )
        val server = SubscriptionImporter.parseLink("ss://$encoded#SS%20Test")
        assertNotNull(server)
        assertEquals(Protocol.SHADOWSOCKS, server!!.protocol)
        assertEquals("203.0.113.40", server.host)
        assertEquals(8388, server.port)
    }

    @Test
    fun invalidLinkReturnsNull() {
        assertNull(SubscriptionImporter.parseLink("not a link"))
        assertNull(SubscriptionImporter.parseLink("vless://"))
        assertNull(SubscriptionImporter.parseLink("https://example.com"))
    }

    @Test
    fun parseSubscriptionSkipsCommentsAndBlankLines() {
        val text = """
            # my subscription
            vless://550e8400-e29b-41d4-a716-446655440000@203.0.113.10:443#One

            trojan://pw@203.0.113.20:443#Two
        """.trimIndent()
        val servers = SubscriptionImporter.parseSubscription(text)
        assertEquals(2, servers.size)
        assertEquals("One", servers[0].name)
        assertEquals("Two", servers[1].name)
    }
}
