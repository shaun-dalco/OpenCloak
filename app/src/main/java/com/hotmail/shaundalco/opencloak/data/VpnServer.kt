package com.hotmail.shaundalco.opencloak.data

/** One OpenVPN server the app can connect to. */
data class VpnServer(
    val id: String,
    /** ISO 3166 two-letter code, or null for an imported config. */
    val countryCode: String?,
    val name: String,
    val config: String,
    val username: String,
    val password: String,
    /** Line speed reported by the feed, in bits per second. */
    val speedBps: Long = 0,
    /** Higher is better. */
    val score: Long = 0,
    /** People connected when the feed was made. */
    val sessions: Int = 0,
    /** When a feed last listed this server, in milliseconds since 1970. */
    val listedAt: Long = 0,
    /** Names of the [VpnGateFeed]s that have listed this server. */
    val feeds: Set<String> = emptySet(),
)

/** Something the user can pick: a country, one server in it, or one imported config. */
data class Location(
    val key: String,
    val name: String,
    val countryCode: String?,
    val position: GeoPoint?,
    /** Best server first. Later ones are tried when an earlier one does not work. */
    val servers: List<VpnServer>,
    /** True when the user picked this exact server, so no other may be used in its place. */
    val isSingle: Boolean = false,
) {
    val isCustom get() = countryCode == null
    val topSpeedBps get() = servers.maxOfOrNull { it.speedBps } ?: 0

    /** This location narrowed to one of its servers. */
    fun only(server: VpnServer) =
        copy(key = serverKey(countryCode.orEmpty(), server.id), servers = listOf(server), isSingle = true)
}

private const val COUNTRY_PREFIX = "country:"
private const val SERVER_PREFIX = "server:"

private fun serverKey(countryCode: String, id: String) = "$SERVER_PREFIX$countryCode:$id"

/**
 * Finds what [key] stands for. A picked server that is no longer listed becomes its country.
 */
fun List<Location>.findByKey(key: String?): Location? {
    if (key == null) return null
    if (!key.startsWith(SERVER_PREFIX)) return find { it.key == key }
    val (code, id) = key.removePrefix(SERVER_PREFIX).split(':', limit = 2)
    val country = find { it.key == COUNTRY_PREFIX + code } ?: return null
    return country.servers.find { it.id == id }?.let(country::only) ?: country
}

/** Groups servers by country, best server first, leaving out the ones that did not answer. */
fun groupByCountry(
    servers: List<VpnServer>,
    health: Map<String, Health>,
    now: Long,
): List<Location> {
    val best = bestFirst(health, now)
    return servers.filter { it.countryCode != null && health[it.id]?.answered == true }
        .groupBy { it.countryCode!! }
        .map { (code, inCountry) ->
            Location(
                key = COUNTRY_PREFIX + code,
                name = countryName(code) ?: inCountry.first().name,
                countryCode = code,
                position = countryPosition(code),
                servers = inCountry.sortedWith(best),
            )
        }
        .sortedWith(compareByDescending<Location> { it.servers.size }.thenBy { it.name })
}
