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
)

/** Something the user can pick: every server in one country, or one imported config. */
data class Location(
    val key: String,
    val name: String,
    val countryCode: String?,
    val position: GeoPoint?,
    /** Best server first. Later ones are tried when an earlier one does not answer. */
    val servers: List<VpnServer>,
) {
    val isCustom get() = countryCode == null
    val topSpeedBps get() = servers.maxOfOrNull { it.speedBps } ?: 0
}

/** Groups servers by country, with the best server in each country first. */
fun groupByCountry(servers: List<VpnServer>): List<Location> =
    servers.filter { it.countryCode != null }
        .groupBy { it.countryCode!! }
        .map { (code, inCountry) ->
            Location(
                key = "country:$code",
                name = countryName(code) ?: inCountry.first().name,
                countryCode = code,
                position = countryPosition(code),
                servers = inCountry.sortedByDescending { it.score },
            )
        }
        .sortedByDescending { it.servers.first().score }
