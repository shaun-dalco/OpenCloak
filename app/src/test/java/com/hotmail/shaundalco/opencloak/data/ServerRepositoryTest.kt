package com.hotmail.shaundalco.opencloak.data

import java.util.Base64
import org.junit.Assert.assertEquals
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

        val server = VpnServer("a", "JP", "Japan", "remote a 443\n", "vpn", "vpn", 5, 6, 7, 8)
        repository.saveServers(listOf(server))
        assertEquals(listOf(server), repository.savedServers())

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
}
