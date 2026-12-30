package com.hotmail.shaundalco.opencloak.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException

/**
 * The public server list of the VPN Gate project (https://www.vpngate.net). VPN Gate has thousands
 * of servers but gives out only about 100 at a time, and not the same ones to everybody. Two public
 * copies on GitHub, made from other places at other times, each add about 90 different servers.
 */
enum class VpnGateFeed(private val url: String, private val read: (String) -> List<VpnServer>) {
    AutoOvpn("https://raw.githubusercontent.com/9xN/auto-ovpn/main/json/data.json", ::parseJson),
    Mirror("https://raw.githubusercontent.com/AbolDev/vpngate-mirror/main/vpngate.csv", ::parseCsv),

    // Last, because its details are the newest and win over the copies.
    Official("https://www.vpngate.net/api/iphone/", ::parseCsv);

    /** Downloads the list. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun load(): List<VpnServer> = read(download(url))

    companion object {
        // VPN Gate publishes this login; every server uses it.
        const val USERNAME = "vpn"
        const val PASSWORD = "vpn"
    }
}

private const val MAX_BYTES = 8 * 1024 * 1024

@Throws(IOException::class)
private fun download(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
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

/** Reads VPN Gate's CSV, skipping servers without a usable OpenVPN config. */
internal fun parseCsv(csv: String): List<VpnServer> {
    val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val header = lines.firstOrNull { it.startsWith("#") } ?: return emptyList()
    val columns = header.removePrefix("#").split(',').map { it.lowercase() }
    return lines.filterNot { it.startsWith("#") || it.startsWith("*") }.mapNotNull { line ->
        // The operator's free-text message may contain commas, so take the config from the end.
        val fields = line.split(',')
        if (fields.size < columns.size) return@mapNotNull null
        toServer { name -> if (name == CONFIG) fields.last() else fields.getOrNull(columns.indexOf(name)) }
    }
}

/** Reads auto-ovpn's JSON, which holds the same columns under lower-case names. */
internal fun parseJson(json: String): List<VpnServer> = try {
    val servers = JSONArray(json).getJSONObject(0).getJSONArray("servers")
    (0 until servers.length()).mapNotNull { index ->
        val row = servers.getJSONObject(index)
        toServer { name -> row.optString(name) }
    }
} catch (_: JSONException) {
    emptyList()
}

private const val CONFIG = "openvpn_configdata_base64"

private fun toServer(field: (String) -> String?): VpnServer? {
    val host = field("hostname")?.takeIf { it.isNotBlank() } ?: return null
    val code = field("countryshort")?.uppercase()?.takeIf { it.matches(Regex("[A-Z]{2}")) } ?: return null
    val config = field(CONFIG)?.let(::decode)
        ?.let { OvpnConfig.sanitise(it, askForLogin = true) }
        ?.takeIf { OvpnConfig.endpoint(it) != null }
        ?: return null
    return VpnServer(
        id = host,
        countryCode = code,
        name = field("countrylong").orEmpty().ifBlank { code },
        config = config,
        username = VpnGateFeed.USERNAME,
        password = VpnGateFeed.PASSWORD,
        speedBps = field("speed")?.toLongOrNull() ?: 0,
        score = field("score")?.toLongOrNull() ?: 0,
        sessions = field("numvpnsessions")?.toIntOrNull() ?: 0,
    )
}

private fun decode(base64: String): String? = try {
    String(Base64.getDecoder().decode(base64), Charsets.UTF_8)
} catch (_: IllegalArgumentException) {
    null
}
