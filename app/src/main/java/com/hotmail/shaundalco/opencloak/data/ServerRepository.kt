package com.hotmail.shaundalco.opencloak.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Loads and stores servers. Every method does file or network work, so call off the main thread. */
class ServerRepository(private val context: Context) {
    private val poolFile = AtomicFile(File(context.filesDir, "servers.json"))
    private val healthFile = AtomicFile(File(context.filesDir, "health.json"))
    private val customFile = AtomicFile(File(context.filesDir, "configs.json"))

    /** Every public server listed lately, or the few shipped with the app before the first download. */
    fun savedServers(): List<VpnServer> = readServers().ifEmpty { bundledServers() }

    private fun readServers(): List<VpnServer> = try {
        val saved = JSONObject(poolFile.readFully().toString(Charsets.UTF_8))
        val certificates = saved.getJSONArray("certificates")
        saved.getJSONArray("servers").map { item ->
            val options = item.getString("config")
            val needsLogin = OvpnConfig.needsCredentials(options)
            VpnServer(
                id = item.getString("id"),
                countryCode = item.getString("country"),
                name = item.getString("name"),
                config = options + certificates.getString(item.getInt("certificates")),
                username = if (needsLogin) ServerFeed.USERNAME else "",
                password = if (needsLogin) ServerFeed.PASSWORD else "",
                speedBps = item.getLong("speed"),
                score = item.getLong("score"),
                sessions = item.getInt("sessions"),
                listedAt = item.getLong("listed"),
                feeds = item.getString("feeds").split(' ').toSet(),
            )
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    /** VPN Gate's servers share their certificates, so each different set is saved only once. */
    @Throws(IOException::class)
    fun saveServers(servers: List<VpnServer>) {
        val certificates = LinkedHashMap<String, Int>()
        val items = JSONArray()
        servers.forEach {
            val split = OvpnConfig.certificatesStart(it.config)
            val index = certificates.getOrPut(it.config.substring(split)) { certificates.size }
            items.put(
                JSONObject()
                    .put("id", it.id)
                    .put("country", it.countryCode)
                    .put("name", it.name)
                    .put("config", it.config.substring(0, split))
                    .put("certificates", index)
                    .put("speed", it.speedBps)
                    .put("score", it.score)
                    .put("sessions", it.sessions)
                    .put("listed", it.listedAt)
                    .put("feeds", it.feeds.joinToString(" "))
            )
        }
        val saved = JSONObject().put("certificates", JSONArray(certificates.keys)).put("servers", items)
        poolFile.write(saved.toString())
    }

    fun savedHealth(): Map<String, Health> = readArray(healthFile) { item ->
        item.getString("id") to Health(
            answered = item.getBoolean("answered"),
            pingMs = item.getInt("ping"),
            workedAt = item.getLong("worked"),
            failedAt = item.getLong("failed"),
        )
    }.toMap()

    @Throws(IOException::class)
    fun saveHealth(health: Map<String, Health>) = saveArray(healthFile, health.entries) { (id, value) ->
        JSONObject()
            .put("id", id)
            .put("answered", value.answered)
            .put("ping", value.pingMs)
            .put("worked", value.workedAt)
            .put("failed", value.failedAt)
    }

    fun customServers(): List<VpnServer> = readArray(customFile) { item ->
        VpnServer(
            id = item.getString("id"),
            countryCode = null,
            name = item.getString("name"),
            config = item.getString("config"),
            username = item.getString("username"),
            password = item.getString("password"),
        )
    }

    @Throws(IOException::class)
    fun addCustom(name: String, config: String, username: String, password: String): VpnServer {
        val server = VpnServer(UUID.randomUUID().toString(), null, name, config, username, password)
        saveCustom(customServers() + server)
        return server
    }

    @Throws(IOException::class)
    fun removeCustom(id: String) = saveCustom(customServers().filterNot { it.id == id })

    private fun saveCustom(servers: List<VpnServer>) = saveArray(customFile, servers) {
        JSONObject()
            .put("id", it.id)
            .put("name", it.name)
            .put("config", it.config)
            .put("username", it.username)
            .put("password", it.password)
    }

    private fun <T> readArray(file: AtomicFile, read: (JSONObject) -> T): List<T> = try {
        JSONArray(file.readFully().toString(Charsets.UTF_8)).map(read)
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

    private fun <T> JSONArray.map(read: (JSONObject) -> T): List<T> =
        (0 until length()).map { read(getJSONObject(it)) }

    private fun <T> saveArray(file: AtomicFile, items: Collection<T>, write: (T) -> JSONObject) {
        val array = JSONArray()
        items.forEach { array.put(write(it)) }
        file.write(array.toString())
    }

    private fun bundledServers(): List<VpnServer> =
        listOf("JP" to "japan.ovpn", "KR" to "korea.ovpn", "SE" to "sweden.ovpn")
            .mapNotNull { (code, asset) ->
                val raw = context.assets.open(asset).bufferedReader().use { it.readText() }
                OvpnConfig.sanitise(raw, askForLogin = true)?.let { config ->
                    VpnServer(
                        id = asset,
                        countryCode = code,
                        name = code,
                        config = config,
                        username = ServerFeed.USERNAME,
                        password = ServerFeed.PASSWORD,
                    )
                }
            }

    private fun AtomicFile.write(text: String) {
        val stream = startWrite()
        try {
            stream.write(text.toByteArray())
            finishWrite(stream)
        } catch (e: IOException) {
            failWrite(stream)
            throw e
        }
    }
}

private const val HOUR_MS = 60 * 60 * 1000L
private const val KEEP_MS = 3 * 24 * HOUR_MS
private const val KEEP_SILENT_MS = 6 * HOUR_MS
private const val MAX_SERVERS = 2_000

/** Adds newly listed servers to the ones already known. */
fun mergeServers(known: List<VpnServer>, listed: List<VpnServer>, now: Long): List<VpnServer> =
    (listed.map { it.copy(listedAt = now) } + known)
        .combineBy { it.id }
        // One machine can appear under an old and a new name.
        .combineBy { OvpnConfig.endpoint(it.config) }

/** Keeps the first of the servers that share a key, and notes every feed that listed one of them. */
private fun <K> List<VpnServer>.combineBy(key: (VpnServer) -> K): List<VpnServer> =
    groupBy(key).values.map { same -> same.first().copy(feeds = same.flatMap { it.feeds }.toSet()) }

/**
 * Forgets old servers. They stay for a few days after a feed last named them, because each download
 * shows only a part of what VPN Gate has, but not for long if they do not answer.
 */
fun forgetOld(servers: List<VpnServer>, health: Map<String, Health>, now: Long): List<VpnServer> =
    servers.filter {
        now - it.listedAt < if (health[it.id]?.answered == false) KEEP_SILENT_MS else KEEP_MS
    }.sortedByDescending { it.listedAt }.take(MAX_SERVERS)
