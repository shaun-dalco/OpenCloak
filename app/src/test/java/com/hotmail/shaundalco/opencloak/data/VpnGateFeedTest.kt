package com.hotmail.shaundalco.opencloak.data

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnGateFeedTest {
    private val config = """
        # comment
        client
        dev tun
        proto udp
        remote 203.0.113.5 1194
        cipher AES-128-CBC
        <ca>
        CERT
        </ca>
    """.trimIndent()

    private fun row(host: String, score: Int, code: String, config: String, message: String = "") =
        "$host,203.0.113.5,$score,10,50000000,Somewhere,$code,1,1,1,1,2weeks,Op,$message," +
            Base64.getEncoder().encodeToString(config.toByteArray())

    private fun feed(vararg rows: String) = listOf(
        "*vpn_servers",
        "#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers," +
            "TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64",
        *rows,
        "*",
    ).joinToString("\r\n")

    @Test
    fun readsServersAndRanksThemByScore() {
        val servers = parseCsv(
            feed(row("a", 10, "JP", config), row("b", 90, "JP", config), row("c", 50, "KR", config))
        )
        val locations = groupByCountry(servers, servers.associate { it.id to Health(answered = true) }, now = 0)
        assertEquals(listOf("JP", "KR"), locations.map { it.countryCode })
        assertEquals(listOf("b", "a"), locations[0].servers.map { it.id })
        assertEquals(50_000_000L, locations[0].topSpeedBps)
    }

    @Test
    fun acceptsCommasInTheOperatorMessage() {
        assertEquals(1, parseCsv(feed(row("a", 1, "JP", config, "hi, there"))).size)
    }

    @Test
    fun skipsServersWithoutAnOpenVpnConfig() {
        assertTrue(parseCsv(feed(row("a", 1, "JP", ""))).isEmpty())
        assertTrue(parseCsv("<html>blocked</html>").isEmpty())
    }

    @Test
    fun removesSettingsThatAreNotAllowed() {
        val clean = OvpnConfig.sanitise(
            "script-security 2\nup /bin/sh\nplugin x.so\nauth-user-pass /etc/passwd\n<up>\nbad\n</up>\n$config"
        )!!
        listOf("script-security", "/bin/sh", "plugin", "passwd", "bad").forEach {
            assertFalse(it, it in clean)
        }
        assertTrue("remote 203.0.113.5 1194" in clean)
    }

    @Test
    fun listsTheOldCipherForNewerOpenVpn() {
        assertTrue(":AES-128-CBC" in OvpnConfig.sanitise(config)!!.lines().first())
    }

    @Test
    fun rejectsIncompleteConfigs() {
        assertNull(OvpnConfig.sanitise("client\nremote 203.0.113.5 1194"))
        assertNull(OvpnConfig.sanitise("remote 203.0.113.5 1194\n<ca>\nCERT"))
    }

    @Test
    fun sendsTheLoginThatVpnGateConfigsLeaveOut() {
        val server = parseCsv(feed(row("a", 1, "JP", "#auth-user-pass\n$config"))).single()
        assertEquals(1, server.config.lines().count { it == "auth-user-pass" })
        assertEquals("vpn", server.username)
        assertFalse("auth-user-pass" in OvpnConfig.sanitise(config)!!)
    }

    @Test
    fun findsWhereAServerListens() {
        assertEquals(Endpoint("203.0.113.5", 1194, udp = true), OvpnConfig.endpoint(config))
        assertEquals(Endpoint("a.example", 443, udp = false), OvpnConfig.endpoint("remote a.example 443 tcp-client"))
        assertNull(OvpnConfig.endpoint("remote a.example 99999"))
        assertNull(OvpnConfig.endpoint("client"))
    }

    @Test
    fun completesServersThatComeWithoutCertificates() {
        val certificates = OvpnConfig.certificates(OvpnConfig.sanitise(config)!!)
        assertEquals("<ca>\nCERT\n</ca>\n", certificates)
        val short = feed(row("a", 1, "JP", "proto tcp\nremote 203.0.113.9 995\n") + ",1,2")
            .replace("ConfigData_Base64", "ConfigData_Base64,FirstSeen,LastAlive")
        assertTrue(VpnGateFeed.Pool.parse(short, null).isEmpty())
        val server = VpnGateFeed.Pool.parse(short, certificates).single()
        assertEquals(Endpoint("203.0.113.9", 995, udp = false), OvpnConfig.endpoint(server.config))
        assertTrue(server.config.endsWith(certificates))
        assertEquals(setOf("Pool"), server.feeds)
    }
}
