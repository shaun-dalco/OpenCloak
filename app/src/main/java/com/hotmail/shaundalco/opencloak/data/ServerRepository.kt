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
    private val feedCache = AtomicFile(File(context.filesDir, "servers.csv"))
    private val customFile = AtomicFile(File(context.filesDir, "configs.json"))

    /** The last downloaded list, or the few servers shipped with the app before the first download. */
    fun savedServers(): List<VpnServer> {
        val cached = try {
            VpnGateFeed.parse(feedCache.readFully().toString(Charsets.UTF_8))
        } catch (_: IOException) {
            emptyList()
        }
        return cached.ifEmpty { bundledServers() }
    }

    /** Downloads a fresh list. The saved copy is replaced only when the new one has servers. */
    @Throws(IOException::class)
    fun refresh(): List<VpnServer> {
        val csv = VpnGateFeed.download()
        val servers = VpnGateFeed.parse(csv)
        if (servers.isEmpty()) throw IOException("Server list had no usable servers")
        feedCache.write(csv)
        return servers
    }

    fun customServers(): List<VpnServer> {
        val array = try {
            JSONArray(customFile.readFully().toString(Charsets.UTF_8))
        } catch (_: IOException) {
            return emptyList()
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            VpnServer(
                id = item.getString("id"),
                countryCode = null,
                name = item.getString("name"),
                config = item.getString("config"),
                username = item.getString("username"),
                password = item.getString("password"),
            )
        }
    }

    @Throws(IOException::class)
    fun addCustom(name: String, config: String, username: String, password: String): VpnServer {
        val server = VpnServer(UUID.randomUUID().toString(), null, name, config, username, password)
        saveCustom(customServers() + server)
        return server
    }

    @Throws(IOException::class)
    fun removeCustom(id: String) = saveCustom(customServers().filterNot { it.id == id })

    private fun saveCustom(servers: List<VpnServer>) {
        val array = JSONArray()
        servers.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("config", it.config)
                    .put("username", it.username)
                    .put("password", it.password)
            )
        }
        customFile.write(array.toString())
    }

    private fun bundledServers(): List<VpnServer> =
        listOf("JP" to "japan.ovpn", "KR" to "korea.ovpn", "SE" to "sweden.ovpn")
            .mapNotNull { (code, asset) ->
                val raw = context.assets.open(asset).bufferedReader().use { it.readText() }
                OvpnConfig.sanitise(raw)?.let { config ->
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
