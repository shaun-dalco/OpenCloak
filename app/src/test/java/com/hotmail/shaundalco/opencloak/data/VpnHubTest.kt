package com.hotmail.shaundalco.opencloak.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs on Robolectric, because reading VPNHub needs Android's JSON classes. */
@RunWith(RobolectricTestRunner::class)
class VpnHubTest {
    @Test
    fun readsVpnHubServersAtTheirOldAndCurrentAddresses() {
        fun row(extra: String, open: String) =
            """{"hostname":"vpn1.opengw.net","country":"in","score":7,"info":{"open":$open}$extra}"""
        val answer = """{"result":{"structuredContent":{"vpns":[""" + listOf(
            row(""","ip":"203.0.113.1","now":"203.0.113.2"""", """{"hid":"1","tcp":"995","udp":"1195"}"""),
            row(""","ip":"203.0.113.2"""", """{"udp":"1195"}"""),
            row(""","ip":"203.0.113.4\nup x"""", """{"tcp":"995"}"""),
            row(""","ip":"203.0.113.5"""", """{"hid":"1"}"""),
        ).joinToString(",") + "]}}}"
        val certificates = "<ca>\nCERT\n</ca>\n"
        val servers = ServerFeed.VpnHub.parse("$answer\n{}", certificates)
        assertEquals(listOf("203.0.113.2", "203.0.113.1"), servers.map { it.id })
        assertEquals(Endpoint("203.0.113.2", 995, udp = false), OvpnConfig.endpoint(servers[0].config))
        assertTrue(servers.all { it.countryCode == "IN" && it.username == "vpn" && "auth-user-pass" in it.config })
        assertTrue(ServerFeed.VpnHub.parse(answer, null).isEmpty())
        assertTrue(ServerFeed.VpnHub.parse("<html>", certificates).isEmpty())
    }
}
