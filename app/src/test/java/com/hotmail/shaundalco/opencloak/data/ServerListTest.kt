package com.hotmail.shaundalco.opencloak.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerListTest {
    private val hour = 60 * 60 * 1000L
    private val now = 1000 * hour

    private fun server(id: String, code: String = "JP", score: Long = 0, listedAt: Long = 0) = VpnServer(
        id, code, code, "remote $id 443 tcp\n", "vpn", "vpn",
        speedBps = 50_000_000, score = score, listedAt = listedAt,
    )

    @Test
    fun hidesServersThatDidNotAnswer() {
        val servers = listOf(server("up"), server("down"), server("unchecked"), server("gone", "KR"))
        val health = mapOf("up" to Health(true), "down" to Health(false), "gone" to Health(false))
        val locations = groupByCountry(servers, health, now)
        assertEquals(listOf("JP"), locations.map { it.countryCode })
        assertEquals(listOf("up"), locations.single().servers.map { it.id })
    }

    @Test
    fun putsServersThatWorkedFirstAndFailuresLast() {
        val health = mapOf(
            "failed" to Health(true, 10, failedAt = now - hour),
            "far" to Health(true, 400),
            "near" to Health(true, 20),
            "worked" to Health(true, 300, workedAt = now - hour),
            "forgiven" to Health(true, 25, failedAt = now - 7 * hour),
        )
        val servers = listOf(
            server("failed", score = 99), server("far", score = 50), server("near", score = 1),
            server("worked"), server("forgiven", score = 2),
        )
        assertEquals(
            listOf("worked", "forgiven", "near", "far", "failed"),
            groupByCountry(servers, health, now).single().servers.map { it.id },
        )
    }

    @Test
    fun aPickedServerStaysPickedUntilItIsGone() {
        val servers = listOf(server("a"), server("b"))
        val both = groupByCountry(servers, servers.associate { it.id to Health(true) }, now)
        val picked = both.single().only(servers[1])
        assertEquals(picked, both.findByKey(picked.key))

        val onlyA = groupByCountry(servers, mapOf("a" to Health(true)), now)
        assertEquals("country:JP", onlyA.findByKey(picked.key)!!.key)
        assertNull(emptyList<Location>().findByKey(picked.key))
        assertNull(both.findByKey(null))
    }

    @Test
    fun keepsServersFromEarlierListsForAFewDays() {
        val known = listOf(
            server("recent", listedAt = now - 5 * hour),
            server("old", listedAt = now - 100 * hour),
            server("again", listedAt = now - 5 * hour),
        )
        val merged = mergeServers(known, listOf(server("new"), server("again", score = 7)), now)
        assertEquals(setOf("recent", "new", "again"), merged.map { it.id }.toSet())
        assertEquals(7, merged.single { it.id == "again" }.score)
    }

    @Test
    fun listsARenamedServerOnce() {
        val old = server("same", listedAt = now - hour)
        val merged = mergeServers(listOf(old), listOf(old.copy(id = "renamed")), now)
        assertEquals(listOf("renamed"), merged.map { it.id })
        assertTrue(merged.single().listedAt == now)
    }
}
