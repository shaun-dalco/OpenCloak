package com.hotmail.shaundalco.opencloak

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hotmail.shaundalco.opencloak.data.Endpoint
import com.hotmail.shaundalco.opencloak.data.Health
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.data.OvpnConfig
import com.hotmail.shaundalco.opencloak.data.ServerCheck
import com.hotmail.shaundalco.opencloak.data.ServerRepository
import com.hotmail.shaundalco.opencloak.data.Settings
import com.hotmail.shaundalco.opencloak.data.ThemeChoice
import com.hotmail.shaundalco.opencloak.data.ServerFeed
import com.hotmail.shaundalco.opencloak.data.VpnServer
import com.hotmail.shaundalco.opencloak.data.findByKey
import com.hotmail.shaundalco.opencloak.data.forgetOld
import com.hotmail.shaundalco.opencloak.data.groupByCountry
import com.hotmail.shaundalco.opencloak.data.mergeServers
import com.hotmail.shaundalco.opencloak.vpn.ServerResults
import com.hotmail.shaundalco.opencloak.vpn.VpnController
import com.hotmail.shaundalco.opencloak.vpn.VpnState
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ListStatus { Loading, Ready, Failed }

/** How far the check of which servers answer has come. */
data class CheckProgress(val done: Int = 0, val total: Int = 0, val answered: Int = 0)

/** An imported file waiting for the login its server needs. */
data class PendingImport(val name: String, val config: String)

data class AppState(
    /** Every known public server, including those that did not answer. */
    val servers: List<VpnServer> = emptyList(),
    val health: Map<String, Health> = emptyMap(),
    /** Names of the [ServerFeed]s the user has turned off. */
    val disabledFeeds: Set<String> = emptySet(),
    /** The public servers that answered, by country. */
    val locations: List<Location> = emptyList(),
    val custom: List<Location> = emptyList(),
    val selectedKey: String? = null,
    val favourites: Set<String> = emptySet(),
    val theme: ThemeChoice = ThemeChoice.Dark,
    val listStatus: ListStatus = ListStatus.Loading,
    val check: CheckProgress = CheckProgress(),
    val pendingImport: PendingImport? = null,
    val message: String? = null,
) {
    val selected: Location?
        get() = custom.findByKey(selectedKey) ?: locations.findByKey(selectedKey) ?: locations.firstOrNull()

    /** The public servers from the lists that are on. The ones shipped with the app have no list. */
    val enabledServers: List<VpnServer>
        get() = servers.filter { it.feeds.isEmpty() || it.feeds.any { feed -> feed !in disabledFeeds } }

    fun regrouped() = copy(locations = groupByCountry(enabledServers, health, System.currentTimeMillis()))
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ServerRepository(application)
    private val settings = Settings(application)

    private val _state = MutableStateFlow(
        AppState(
            selectedKey = settings.selectedKey,
            favourites = settings.favourites,
            theme = settings.theme,
            disabledFeeds = settings.disabledFeeds,
        )
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    private var loading: Job

    /** On the [SystemClock.elapsedRealtime] clock. */
    private var checkedAt = 0L

    val noticeAccepted get() = settings.publicServerNoticeAccepted

    init {
        VpnController.listen()
        loading = viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { repository.savedServers() }
            val health = withContext(Dispatchers.IO) { repository.savedHealth() }
            val custom = withContext(Dispatchers.IO) { repository.customServers() }
            _state.update {
                it.copy(servers = saved, health = health, custom = custom.toLocations()).regrouped()
            }
            loadServers()
        }
        // Servers cannot be checked while connected, so catch up afterwards.
        viewModelScope.launch { VpnController.state.collect { refreshIfStale() } }
    }

    /** Downloads the lists and checks every server again. */
    fun refresh() = startLoading(downloadAll = true)

    /** Call when the app comes to the front. Checks again if the last results have gone stale. */
    fun refreshIfStale() {
        if (!vpnIsBusy() && SystemClock.elapsedRealtime() - checkedAt > STALE_MS) startLoading()
    }

    private fun startLoading(downloadAll: Boolean = false) {
        if (loading.isActive) return
        loading = viewModelScope.launch { loadServers(downloadAll) }
    }

    fun setFeedEnabled(feed: ServerFeed, enabled: Boolean) {
        val disabled = settings.disabledFeeds.let { if (enabled) it - feed.name else it + feed.name }
        settings.disabledFeeds = disabled
        _state.update { it.copy(disabledFeeds = disabled).regrouped() }
        if (!enabled) return
        val previous = loading
        loading = viewModelScope.launch {
            previous.cancelAndJoin()
            loadServers()
        }
    }

    /** Lists change slowly and take data to download, so recent ones are used again. */
    private fun needsDownload(feed: ServerFeed) =
        System.currentTimeMillis() - settings.loadedAt(feed) !in 0 until DOWNLOAD_EVERY_MS ||
            _state.value.servers.none { feed.name in it.feeds }

    private suspend fun loadServers(downloadAll: Boolean = false) {
        _state.update { it.copy(listStatus = ListStatus.Loading, check = CheckProgress()) }
        val feeds = ServerFeed.entries.filter {
            it.name !in _state.value.disabledFeeds && (downloadAll || needsDownload(it))
        }
        val check = ServerRound()
        val listed = coroutineScope {
            // Known servers are checked while the lists download, so the screen fills up quickly.
            check.add(this, _state.value.enabledServers)
            feeds.map { feed -> feed to async(Dispatchers.IO) { downloadOrNull(feed) } }.count { (feed, download) ->
                val text = download.await() ?: return@count false
                val known = _state.value.servers
                val now = System.currentTimeMillis()
                val merged = withContext(Dispatchers.Default) {
                    val sources = ServerFeed.entries.filter { it.hasVpnGateCertificates }.map { it.name }
                    val certificates = known.filter { it.feeds.any(sources::contains) }
                        .maxByOrNull { it.listedAt }?.let { OvpnConfig.certificates(it.config) }
                    val servers = feed.parse(text, certificates)
                    if (servers.isEmpty()) null else mergeServers(known, servers, now)
                } ?: return@count false
                settings.setLoadedAt(feed, now)
                _state.update { it.copy(servers = merged).regrouped() }
                check.add(this, _state.value.enabledServers)
                true
            }
        }
        if (!vpnIsBusy() && _state.value.check.answered > 0) checkedAt = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(
                // Without a new list, old servers are better than none.
                servers = if (listed > 0) forgetOld(it.servers, it.health, System.currentTimeMillis()) else it.servers,
                listStatus = if (listed > 0 || feeds.isEmpty()) ListStatus.Ready else ListStatus.Failed,
            ).regrouped()
        }
        save()
    }

    private fun downloadOrNull(feed: ServerFeed): String? = try {
        feed.download()
    } catch (_: IOException) {
        null
    }

    private suspend fun save() {
        val current = _state.value
        val known = current.servers.mapTo(HashSet()) { it.id }
        try {
            withContext(Dispatchers.IO) {
                repository.saveServers(current.servers)
                repository.saveHealth(current.health.filterKeys { it in known })
            }
        } catch (_: IOException) {
            // The next start works from the previous copy.
        }
    }

    /** One check of every server. */
    private inner class ServerRound {
        private val asked = HashSet<Endpoint?>()

        /** Answers not shown yet, so that the list changes about once a second and not constantly. */
        private val waiting = HashMap<String, Int?>()
        private var show: Job? = null

        fun add(scope: CoroutineScope, servers: List<VpnServer>) {
            // Through the VPN, the answers would say nothing about this phone's own connection.
            if (vpnIsBusy()) return
            val fresh = servers.filter { asked.add(it.endpoint()) }
            _state.update { it.copy(check = it.check.copy(total = it.check.total + fresh.size)) }
            fresh.forEach { server ->
                scope.launch {
                    val ping = ServerCheck.ping(server)
                    // A newer list may have moved the server to another address by now.
                    val current = _state.value.servers.find { it.id == server.id }
                    if (vpnIsBusy() || current == null || current.endpoint() != server.endpoint()) return@launch
                    waiting[server.id] = ping
                    if (show?.isActive != true) show = scope.launch { delay(SHOW_EVERY_MS); show() }
                }
            }
        }

        private fun show() {
            val old = _state.value.check
            val answered = old.answered + waiting.count { (_, ping) -> ping != null }
            // When nothing at all answers, the phone is offline and the servers are not to blame.
            if (answered == 0) return
            val pings = waiting.toMap()
            waiting.clear()
            _state.update {
                it.copy(
                    health = it.health.withPings(pings),
                    check = old.copy(done = old.done + pings.size, answered = answered),
                ).regrouped()
            }
        }
    }

    private fun VpnServer.endpoint() = OvpnConfig.endpoint(config)

    private fun vpnIsBusy() = VpnController.state.value.let { it is VpnState.On || it is VpnState.Connecting }

    private val results = object : ServerResults {
        override fun onPing(pings: Map<VpnServer, Int?>) {
            if (pings.values.all { it == null }) return
            _state.update {
                it.copy(health = it.health.withPings(pings.mapKeys { (server, _) -> server.id })).regrouped()
            }
        }

        override fun onTried(server: VpnServer, worked: Boolean) {
            if (server.countryCode == null) return
            val now = System.currentTimeMillis()
            _state.update {
                val old = it.health[server.id] ?: Health(answered = true)
                val new = if (worked) old.copy(answered = true, workedAt = now) else old.copy(failedAt = now)
                it.copy(health = it.health + (server.id to new)).regrouped()
            }
            viewModelScope.launch { save() }
        }
    }

    fun acceptNotice() {
        settings.publicServerNoticeAccepted = true
    }

    /** Picks a location. A live connection moves to it. */
    fun select(location: Location) {
        val changed = location.key != _state.value.selected?.key
        settings.selectedKey = location.key
        _state.update { it.copy(selectedKey = location.key) }
        val live = VpnController.state.value.let { it is VpnState.On || it is VpnState.Connecting }
        if (changed && live) connect()
    }

    fun connect() {
        val location = _state.value.selected ?: return
        // Remember it, so a refreshed list cannot change what the screen says is connected.
        settings.selectedKey = location.key
        _state.update { it.copy(selectedKey = location.key) }
        VpnController.connect(getApplication(), location, results)
    }

    fun disconnect() = VpnController.disconnect(getApplication())

    fun toggleFavourite(key: String) {
        val current = _state.value.favourites
        val updated = if (key in current) current - key else current + key
        settings.favourites = updated
        _state.update { it.copy(favourites = updated) }
    }

    fun setTheme(theme: ThemeChoice) {
        settings.theme = theme
        _state.update { it.copy(theme = theme) }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { readConfig(uri) }
            when {
                file == null -> _state.update { it.copy(message = "That file isn't an OpenVPN config.") }
                OvpnConfig.needsCredentials(file.config) -> _state.update { it.copy(pendingImport = file) }
                else -> saveImport(file, "", "")
            }
        }
    }

    fun finishImport(username: String, password: String) {
        val file = _state.value.pendingImport ?: return
        _state.update { it.copy(pendingImport = null) }
        viewModelScope.launch { saveImport(file, username, password) }
    }

    fun cancelImport() = _state.update { it.copy(pendingImport = null) }

    fun removeCustom(location: Location) {
        viewModelScope.launch {
            try {
                val left = withContext(Dispatchers.IO) {
                    location.servers.forEach { repository.removeCustom(it.id) }
                    repository.customServers()
                }
                settings.favourites -= location.key
                _state.update {
                    it.copy(custom = left.toLocations(), favourites = it.favourites - location.key)
                }
            } catch (_: IOException) {
                _state.update { it.copy(message = "Couldn't remove ${location.name}.") }
            }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private suspend fun saveImport(file: PendingImport, username: String, password: String) {
        try {
            val saved = withContext(Dispatchers.IO) {
                val server = repository.addCustom(file.name, file.config, username, password)
                server to repository.customServers()
            }
            _state.update {
                it.copy(custom = saved.second.toLocations(), message = "${file.name} added.")
            }
            _state.value.custom.find { it.servers.first().id == saved.first.id }?.let(::select)
        } catch (_: IOException) {
            _state.update { it.copy(message = "Couldn't save ${file.name}.") }
        }
    }

    private fun readConfig(uri: Uri): PendingImport? = try {
        val resolver = getApplication<Application>().contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.removeSuffix(".ovpn")
            ?.takeIf { it.isNotBlank() }
            ?: "My config"
        val buffer = CharArray(MAX_CONFIG_CHARS + 1)
        var length = 0
        resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            while (length < buffer.size) {
                val read = reader.read(buffer, length, buffer.size - length)
                if (read < 0) break
                length += read
            }
        }
        String(buffer, 0, length)
            .takeIf { length <= MAX_CONFIG_CHARS && OvpnConfig.isClientConfig(it) }
            ?.let { PendingImport(name, it) }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private fun List<VpnServer>.toLocations() = map {
        Location("custom:${it.id}", it.name, countryCode = null, position = null, servers = listOf(it))
    }

    private companion object {
        const val MAX_CONFIG_CHARS = 512 * 1024
        const val STALE_MS = 15 * 60 * 1000L
        const val DOWNLOAD_EVERY_MS = 60 * 60 * 1000L
        const val SHOW_EVERY_MS = 700L
    }
}

private fun Map<String, Health>.withPings(pings: Map<String, Int?>): Map<String, Health> =
    this + pings.map { (id, ping) ->
        val old = this[id] ?: Health(answered = false)
        id to old.copy(answered = ping != null, pingMs = ping ?: old.pingMs)
    }
