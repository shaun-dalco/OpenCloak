package com.hotmail.shaundalco.opencloak.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** The public server list published by the VPN Gate project (https://www.vpngate.net). */
object VpnGateFeed {
    private const val FEED_URL = "https://www.vpngate.net/api/iphone/"
    private const val MAX_BYTES = 8 * 1024 * 1024

    // VPN Gate publishes this login; every server uses it.
    const val USERNAME = "vpn"
    const val PASSWORD = "vpn"

    /** Downloads the feed. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun download(): String {
        val connection = URL(FEED_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Server list returned HTTP ${connection.responseCode}")
            }
            val bytes = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_BYTES) throw IOException("Server list is too large")
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    /** Reads the feed's CSV, skipping servers without a usable OpenVPN config. */
    fun parse(csv: String): List<VpnServer> {
        val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val header = lines.firstOrNull { it.startsWith("#") } ?: return emptyList()
        val columns = header.removePrefix("#").split(',')
        val host = columns.indexOf("HostName")
        val ip = columns.indexOf("IP")
        val score = columns.indexOf("Score")
        val speed = columns.indexOf("Speed")
        val country = columns.indexOf("CountryLong")
        val code = columns.indexOf("CountryShort")
        if (listOf(host, ip, score, speed, country, code).any { it < 0 }) return emptyList()

        return lines.filterNot { it.startsWith("#") || it.startsWith("*") }.mapNotNull { line ->
            // The operator's free-text message may contain commas, so take the config from the end.
            val fields = line.split(',')
            if (fields.size < columns.size) return@mapNotNull null
            val config = decode(fields.last())?.let(OvpnConfig::sanitise) ?: return@mapNotNull null
            val countryCode = fields[code].uppercase()
            if (countryCode.length != 2) return@mapNotNull null
            VpnServer(
                id = "${fields[host]}/${fields[ip]}",
                countryCode = countryCode,
                name = fields[country],
                config = config,
                username = USERNAME,
                password = PASSWORD,
                speedBps = fields[speed].toLongOrNull() ?: 0,
                score = fields[score].toLongOrNull() ?: 0,
            )
        }
    }

    private fun decode(base64: String): String? = try {
        String(Base64.getDecoder().decode(base64), Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        null
    }
}
