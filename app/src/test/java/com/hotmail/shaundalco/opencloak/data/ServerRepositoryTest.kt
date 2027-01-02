package com.hotmail.shaundalco.opencloak.data

import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ServerRepositoryTest {
    private val repository = ServerRepository(RuntimeEnvironment.getApplication())

    @Test
    fun remembersServersAndWhatIsKnownAboutThem() {
        assertTrue(repository.savedServers().isNotEmpty()) // The ones shipped with the app.

        val feeds = setOf("Official", "Pool")
        val a = VpnServer("a", "JP", "Japan", "auth-user-pass\nremote a 443\n<ca>\nX\n</ca>\n", "vpn", "vpn", 5, 6, 7, 8, feeds)
        val servers = listOf(a, a.copy(id = "b", config = "remote b 443\n<ca>\nY\n</ca>\n", username = "", password = ""), a.copy(id = "c"))
        repository.saveServers(servers)
        assertEquals(servers, repository.savedServers())

        val health = mapOf("a" to Health(true, 30, 1, 2), "b" to Health(false))
        repository.saveHealth(health)
        assertEquals(health, repository.savedHealth())
    }

    @Test
    fun readsTheJsonCopyOfTheList() {
        val config = Base64.getEncoder().encodeToString(
            "proto tcp\nremote 203.0.113.5 995\n<ca>\nCERT\n</ca>".toByteArray()
        )
        val servers = parseJson(
            """[{"servers":[{"hostname":"vpn1","countrylong":"Japan","countryshort":"JP","speed":"9",
                "score":"8","numvpnsessions":"7","openvpn_configdata_base64":"$config"},{"hostname":"bad"}]}]"""
        )
        assertEquals(listOf("vpn1"), servers.map { it.id })
        assertEquals(7, servers.single().sessions)
        assertTrue(parseJson("<html>").isEmpty())
    }

    @Test
    fun readsRiseupsList() {
        fun pem(type: String, body: String) = "-----BEGIN $type-----\n$body\n-----END $type-----"
        val text = JSONObject()
            .put("authority", pem("CERTIFICATE", "AUTHORITY"))
            .put("login", pem("RSA PRIVATE KEY", "KEY") + "\n" + pem("CERTIFICATE", "LOGIN"))
            .put(
                "list",
                """{"gateways":[{"host":"vpn02-par.riseup.net","ip_address":"203.0.113.7","location":"Paris"}],
                    "locations":{"Paris":{"country_code":"FR","name":"Paris"}}}""",
            )
        val server = ServerFeed.Riseup.parse(text.toString(), null).single()
        assertEquals("FR", server.countryCode)
        assertEquals(Endpoint("203.0.113.7", 1194, udp = true), OvpnConfig.endpoint(server.config))
        assertFalse("auth-user-pass" in server.config)
        listOf("ca" to "AUTHORITY", "cert" to "LOGIN", "key" to "KEY").forEach { (block, body) ->
            assertTrue(block, Regex("<$block>\\s-----BEGIN [A-Z ]+-----\\s$body\\s").containsMatchIn(server.config))
        }

        assertTrue(ServerFeed.Riseup.parse(text.put("login", "sorry").toString(), null).isEmpty())
        assertTrue(ServerFeed.Riseup.parse("<html>", null).isEmpty())
    }
}
