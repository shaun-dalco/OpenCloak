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
    fun savedServers(): List<VpnServer> = readArray(poolFile) { item ->
        VpnServer(
            id = item.getString("id"),
            countryCode = item.getString("country"),
            name = item.getString("name"),
            config = item.getString("config"),
            username = VpnGateFeed.USERNAME,
            password = VpnGateFeed.PASSWORD,
            speedBps = item.getLong("speed"),
            score = item.getLong("score"),
            sessions = item.getInt("sessions"),
            listedAt = item.getLong("listed"),
        )
    }.ifEmpty { bundledServers() }

    @Throws(IOException::class)
    fun saveServers(servers: List<VpnServer>) = saveArray(poolFile, servers) {
        JSONObject()
            .put("id", it.id)
            .put("country", it.countryCode)
            .put("name", it.name)
            .put("config", it.config)
            .put("speed", it.speedBps)
            .put("score", it.score)
            .put("sessions", it.sessions)
            .put("listed", it.listedAt)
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
        val array = JSONArray(file.readFully().toString(Charsets.UTF_8))
        (0 until array.length()).map { read(array.getJSONObject(it)) }
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }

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
                        username = VpnGateFeed.USERNAME,
                        password = VpnGateFeed.PASSWORD,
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

private const val KEEP_MS = 3 * 24 * 60 * 60 * 1000L
private const val MAX_SERVERS = 1_000

/**
 * Adds newly listed servers to the ones already known. Servers stay for a few days after a feed last
 * named them, because each download shows only a part of what VPN Gate has.
 */
fun mergeServers(known: List<VpnServer>, listed: List<VpnServer>, now: Long): List<VpnServer> =
    (known.filter { now - it.listedAt < KEEP_MS } + listed.map { it.copy(listedAt = now) })
        .associateBy { it.id }.values
        // One machine can appear under an old and a new name.
        .sortedByDescending { it.listedAt }
        .distinctBy { OvpnConfig.endpoint(it.config) }
        .take(MAX_SERVERS)
