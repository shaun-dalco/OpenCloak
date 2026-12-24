package com.hotmail.shaundalco.opencloak

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.data.OvpnConfig
import com.hotmail.shaundalco.opencloak.data.ServerRepository
import com.hotmail.shaundalco.opencloak.data.Settings
import com.hotmail.shaundalco.opencloak.data.ThemeChoice
import com.hotmail.shaundalco.opencloak.data.VpnServer
import com.hotmail.shaundalco.opencloak.data.groupByCountry
import com.hotmail.shaundalco.opencloak.vpn.VpnController
import com.hotmail.shaundalco.opencloak.vpn.VpnState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ListStatus { Loading, Ready, Failed }

/** An imported file waiting for the login its server needs. */
data class PendingImport(val name: String, val config: String)

data class AppState(
    val locations: List<Location> = emptyList(),
    val custom: List<Location> = emptyList(),
    val selectedKey: String? = null,
    val favourites: Set<String> = emptySet(),
    val theme: ThemeChoice = ThemeChoice.Dark,
    val listStatus: ListStatus = ListStatus.Loading,
    val pendingImport: PendingImport? = null,
    val message: String? = null,
) {
    val selected: Location?
        get() = (custom + locations).find { it.key == selectedKey } ?: locations.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ServerRepository(application)
    private val settings = Settings(application)

    private val _state = MutableStateFlow(
        AppState(
            selectedKey = settings.selectedKey,
            favourites = settings.favourites,
            theme = settings.theme,
        )
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    val noticeAccepted get() = settings.publicServerNoticeAccepted

    init {
        VpnController.listen()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { repository.savedServers() }
            val custom = withContext(Dispatchers.IO) { repository.customServers() }
            _state.update { it.copy(locations = groupByCountry(saved), custom = custom.toLocations()) }
            loadServers()
        }
    }

    fun refresh() {
        if (_state.value.listStatus == ListStatus.Loading) return
        viewModelScope.launch { loadServers() }
    }

    private suspend fun loadServers() {
        _state.update { it.copy(listStatus = ListStatus.Loading) }
        try {
            val servers = withContext(Dispatchers.IO) { repository.refresh() }
            _state.update {
                it.copy(locations = groupByCountry(servers), listStatus = ListStatus.Ready)
            }
        } catch (_: IOException) {
            _state.update { it.copy(listStatus = ListStatus.Failed) }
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
        VpnController.connect(getApplication(), location.servers)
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
    }
}
