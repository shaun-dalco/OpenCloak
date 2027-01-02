package com.hotmail.shaundalco.opencloak.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val GITHUB = "https://raw.githubusercontent.com"
private const val VPNHUB = "https://vpnhub.me/api/mcp"
private const val RISEUP = "https://api.black.riseup.net"

/**
 * Lists of free public servers. Riseup lists its own. The others all list servers of the VPN Gate
 * project (https://www.vpngate.net), which has thousands but gives out only about 100 at a time, and
 * not the same ones to everybody. The copies on GitHub are made from other places at other times, so
 * each adds different servers. VPNHub is a directory that also keeps servers from long ago.
 *
 * The names are saved on the phone, so renaming one resets its setting.
 */
enum class ServerFeed(
    val title: String,
    val site: String,
    private val url: String,
    private val read: (String, String?) -> List<VpnServer> = ::parseCsv,
) {
    Riseup("Riseup", "riseup.net, a non-profit", RISEUP, { text, _ -> parseRiseup(text) }),
    AutoOvpn("auto-ovpn", "github.com/9xN", "$GITHUB/9xN/auto-ovpn/main/json/data.json", ::parseJson),
    ScraperApi(
        "Vpngate-Scraper-API", "github.com/fdciabdul",
        "$GITHUB/fdciabdul/Vpngate-Scraper-API/main/json/data.json", ::parseJson,
    ),
    VpngateApi("VpngateAPI", "github.com/sinspired", "$GITHUB/sinspired/VpngateAPI/main/servers.csv"),
    Cache("vpngate-cache", "github.com/thihabobo", "$GITHUB/thihabobo/vpngate-cache/main/servers.csv"),
    RainMirror(
        "vpngate-mirror", "github.com/rainsstory",
        "$GITHUB/rainsstory/vpngate-mirror/main/api/iphone/index.html",
    ),
    AbolMirror("vpngate-mirror", "github.com/AbolDev", "$GITHUB/AbolDev/vpngate-mirror/main/vpngate.csv"),
    ListMirror(
        "vpngate-list-mirror", "github.com/GeorgeXie2333",
        "$GITHUB/GeorgeXie2333/vpngate-list-mirror/main/data/vpngate.csv",
    ),

    /** Has VPN Gate servers in China and India, which the other lists hardly ever show. */
    VpnHub("VPNHub", "vpnhub.me", VPNHUB, ::parseVpnHub),

    /** Gives only addresses, so it needs the certificates from one of the lists above. */
    Pool("vpngate-pool", "github.com/svg8bit", "$GITHUB/svg8bit/vpngate-pool/main/servers.csv"),

    // Last, because its details are the newest and win over the copies.
    Official("VPN Gate", "vpngate.net", "https://www.vpngate.net/api/iphone/");

    /** Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun download(): String = when (this) {
        Riseup -> downloadRiseup()
        VpnHub -> downloadVpnHub()
        else -> download(url)
    }

    /** Whether the servers come with the certificates that all of VPN Gate's servers share. */
    val hasVpnGateCertificates get() = this != Riseup && this != VpnHub && this != Pool

    /** Reads a downloaded list. [certificates] complete the servers that come without their own. */
    fun parse(text: String, certificates: String?): List<VpnServer> =
        read(text, certificates).map { it.copy(feeds = setOf(name)) }

    companion object {
        // VPN Gate publishes this login; every server uses it.
        const val USERNAME = "vpn"
        const val PASSWORD = "vpn"
    }
}

private const val MAX_BYTES = 8 * 1024 * 1024

@Throws(IOException::class)
private fun download(url: String, body: String? = null): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 60_000
    try {
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json, text/event-stream")
            connection.setRequestProperty("MCP-Protocol-Version", "2025-11-25")
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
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
internal fun parseCsv(csv: String, certificates: String? = null): List<VpnServer> {
    val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val header = lines.firstOrNull { it.startsWith("#") } ?: return emptyList()
    val columns = header.removePrefix("#").split(',').map { it.lowercase() }
    return lines.filterNot { it.startsWith("#") || it.startsWith("*") }.mapNotNull { line ->
        // The operator's free-text message may contain commas, so count to the config from the end.
        val fields = line.split(',')
        if (fields.size < columns.size) return@mapNotNull null
        toServer(certificates) { name ->
            val index = columns.indexOf(name)
            if (name == CONFIG) fields.getOrNull(index + fields.size - columns.size) else fields.getOrNull(index)
        }
    }
}

/** Reads auto-ovpn's JSON, which holds the same columns under lower-case names. */
internal fun parseJson(json: String, certificates: String? = null): List<VpnServer> = try {
    val servers = JSONArray(json).getJSONObject(0).getJSONArray("servers")
    (0 until servers.length()).mapNotNull { index ->
        val row = servers.getJSONObject(index)
        toServer(certificates) { name -> row.optString(name) }
    }
} catch (_: JSONException) {
    emptyList()
}

private const val CONFIG = "openvpn_configdata_base64"

/** What VPN Gate puts in every config, for lists that leave it out. */
private const val CONFIG_START = "client\ndev tun\ncipher AES-128-CBC\nauth SHA1\nnobind\npersist-key\npersist-tun\n"

private fun toServer(certificates: String?, field: (String) -> String?): VpnServer? {
    val host = field("hostname")?.takeIf { it.isNotBlank() } ?: return null
    val code = field("countryshort")?.uppercase()?.takeIf { it.matches(Regex("[A-Z]{2}")) } ?: return null
    val config = field(CONFIG)?.let(::decode)
        ?.let { if ("<ca>" in it || certificates == null) it else CONFIG_START + it + "\n" + certificates }
        ?.let { OvpnConfig.sanitise(it, askForLogin = true) }
        ?.takeIf { OvpnConfig.endpoint(it) != null }
        ?: return null
    return VpnServer(
        id = host,
        countryCode = code,
        name = field("countrylong").orEmpty().ifBlank { code },
        config = config,
        username = ServerFeed.USERNAME,
        password = ServerFeed.PASSWORD,
        speedBps = field("speed")?.toLongOrNull() ?: 0,
        score = field("score")?.toLongOrNull() ?: 0,
        sessions = field("numvpnsessions")?.toIntOrNull() ?: 0,
    )
}

private val VPNHUB_COUNTRIES = listOf("cn", "in")

/**
 * VPNHub's answers for each country, one per line. Its entries can be months old, and many machines
 * have moved to a new address since. VPN Gate keeps their names up to date, so each name is looked
 * up and its current address added as "now".
 */
@Throws(IOException::class)
private fun downloadVpnHub(): String {
    val answers = VPNHUB_COUNTRIES.map { country ->
        val arguments = JSONObject().put("country", country).put("type", "open").put("limit", 100)
        val request = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call")
            .put("params", JSONObject().put("name", "list_vpns").put("arguments", arguments))
        try {
            JSONObject(download(VPNHUB, request.toString()))
        } catch (e: JSONException) {
            throw IOException(e)
        }
    }
    val rows = answers.flatMap(::vpnHubRows)
    val names = rows.map { it.optString("hostname") }.filter { it.endsWith(".opengw.net") }.distinct()
    val lookups = Executors.newFixedThreadPool(16)
    try {
        val addresses = lookups.invokeAll(names.map { Callable { currentAddress(it) } }, 20, TimeUnit.SECONDS)
            .map { if (it.isCancelled) null else it.get() }
        val current = names.zip(addresses).toMap()
        rows.forEach { it.putOpt("now", current[it.optString("hostname")]) }
    } catch (e: InterruptedException) {
        throw IOException(e)
    } finally {
        lookups.shutdownNow()
    }
    return answers.joinToString("\n")
}

private fun currentAddress(host: String): String? = try {
    InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress
} catch (_: IOException) {
    null
}

private fun vpnHubRows(answer: JSONObject): List<JSONObject> {
    val rows = answer.optJSONObject("result")?.optJSONObject("structuredContent")?.optJSONArray("vpns")
        ?: return emptyList()
    return (0 until rows.length()).mapNotNull(rows::optJSONObject)
}

internal fun parseVpnHub(text: String, certificates: String?): List<VpnServer> = try {
    if (certificates == null) emptyList()
    else text.lines().filter { it.isNotBlank() }.flatMap { vpnHubRows(JSONObject(it)) }
        .flatMap { row -> listOf("now", "ip").mapNotNull { toVpnHubServer(row, row.optString(it), certificates) } }
        .distinctBy { it.id }
} catch (_: JSONException) {
    emptyList()
}

private fun toVpnHubServer(row: JSONObject, address: String, certificates: String): VpnServer? {
    if (!address.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))) return null
    val code = row.optString("country").uppercase().takeIf { it.matches(Regex("[A-Z]{2}")) } ?: return null
    val ports = row.optJSONObject("info")?.optJSONObject("open") ?: return null
    val protocol = listOf("tcp", "udp").find { ports.optInt(it) > 0 } ?: return null
    val config = OvpnConfig.sanitise(
        "${CONFIG_START}proto $protocol\nremote $address ${ports.optInt(protocol)}\n$certificates",
        askForLogin = true,
    )?.takeIf { OvpnConfig.endpoint(it) != null } ?: return null
    return VpnServer(
        // Machines share and change names here, so the address tells them apart.
        id = address,
        countryCode = code,
        name = code,
        config = config,
        username = ServerFeed.USERNAME,
        password = ServerFeed.PASSWORD,
        score = row.optLong("score"),
    )
}

private fun decode(base64: String): String? = try {
    // Some copies keep the line break that ends each row.
    String(Base64.getDecoder().decode(base64.trim()), Charsets.UTF_8)
} catch (_: IllegalArgumentException) {
    null
}

/**
 * Riseup's list, the authority that signs its servers, and a login certificate. Riseup gives a new
 * certificate to anyone who asks, without an account. It is valid for about a month.
 */
@Throws(IOException::class)
private fun downloadRiseup(): String = JSONObject()
    .put("list", download("$RISEUP/3/config/eip-service.json"))
    .put("authority", download("$RISEUP/ca.crt"))
    .put("login", download("$RISEUP/3/cert"))
    .toString()

internal fun parseRiseup(text: String): List<VpnServer> = try {
    val parts = JSONObject(text)
    val list = JSONObject(parts.getString("list"))
    val locations = list.getJSONObject("locations")
    val authority = pem(parts.getString("authority"), "CERTIFICATE")
    val certificate = pem(parts.getString("login"), "CERTIFICATE")
    val key = pem(parts.getString("login"), "(?:RSA |EC )?PRIVATE KEY")
    val gateways = list.getJSONArray("gateways")
    (0 until gateways.length()).mapNotNull { index ->
        val gateway = gateways.getJSONObject(index)
        val host = gateway.getString("host")
        val location = locations.getJSONObject(gateway.getString("location"))
        // Every server listens on the same ports. The rest follows Riseup's openvpn_configuration.
        val config = OvpnConfig.sanitise(
            """
            client
            dev tun
            proto udp
            remote ${gateway.getString("ip_address")} 1194
            remote-cert-tls server
            cipher AES-256-GCM
            auth SHA512
            tls-version-min 1.2
            keepalive 10 30
            nobind
            persist-key
            """.trimIndent() + "\n<ca>\n$authority\n</ca>\n<cert>\n$certificate\n</cert>\n<key>\n$key\n</key>"
        )?.takeIf { OvpnConfig.endpoint(it) != null } ?: return@mapNotNull null
        val code = location.getString("country_code")
        VpnServer(id = host, countryCode = code, name = code, config = config, username = "", password = "")
    }
} catch (_: JSONException) {
    emptyList()
} catch (_: NoSuchElementException) {
    emptyList()
}

/** Picks out the one PEM block of this type. The downloads can hold others, and text around them. */
private fun pem(text: String, type: String): String =
    Regex("-----BEGIN ($type)-----[A-Za-z0-9+/=\\s]+-----END \\1-----").findAll(text).first().value
