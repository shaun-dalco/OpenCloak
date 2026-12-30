package com.hotmail.shaundalco.opencloak.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.RemoteException
import android.os.SystemClock
import de.blinkt.openvpn.OpenVpnApi
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.VpnStatus
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.data.ServerCheck
import com.hotmail.shaundalco.opencloak.data.VpnServer
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface VpnState {
    data object Off : VpnState

    /** [attempt] is 0 while the app is still finding out which servers answer. */
    data class Connecting(val attempt: Int, val total: Int) : VpnState

    /**
     * [since] is on the [SystemClock.elapsedRealtime] clock. [server] is null when the connection was
     * already running as the app started.
     */
    data class On(val since: Long, val server: VpnServer? = null) : VpnState
    data class Failed(val reason: FailReason) : VpnState
}

enum class FailReason { NoAnswer, NoInternet, WrongLogin, BadConfig }

data class Traffic(val down: Long = 0, val up: Long = 0)

/** Hears what a connection attempt finds out about each server. Called on the main thread. */
interface ServerResults {
    fun onPing(pings: Map<VpnServer, Int?>)
    fun onTried(server: VpnServer, worked: Boolean)
}

/** Starts and stops the OpenVPN service, and reports what it is doing. */
object VpnController : VpnStatus.StateListener, VpnStatus.ByteCountListener {
    private const val ANSWER_TIMEOUT_MS = 20_000L

    // Used while there is another server to move on to.
    private const val SHORT_ANSWER_TIMEOUT_MS = 12_000L
    private const val INTERNET_TIMEOUT_MS = 10_000L
    private const val SOCKET_TIMEOUT_MS = 3_000

    // Android itself looks up this host to see whether a new network has internet.
    private const val INTERNET_HOST = "www.gstatic.com"

    // Longer than the service waits before it ends the OpenVPN process by force.
    private const val STOP_TIMEOUT_MS = 6_000L
    private const val MAX_ATTEMPTS = 6
    private const val PING_BATCH = 8
    private const val MAX_PINGS = 48

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attempts: Job? = null
    private var listening = false

    /** OpenVPN's own name for what it is doing, and the library's grouping of those names. */
    private data class Status(val name: String?, val level: ConnectionStatus)

    private val status = MutableStateFlow(Status(null, ConnectionStatus.LEVEL_NOTCONNECTED))
    private val _state = MutableStateFlow<VpnState>(VpnState.Off)
    val state: StateFlow<VpnState> = _state.asStateFlow()
    private val _traffic = MutableStateFlow(Traffic())
    val traffic: StateFlow<Traffic> = _traffic.asStateFlow()

    /** Call once the app starts. Picks up a connection that is already running. */
    fun listen() {
        if (listening) return
        listening = true
        VpnStatus.addStateListener(this)
        VpnStatus.addByteCountListener(this)
    }

    /**
     * Connects to the first server in [location] that works. Permission must already be granted.
     * Public servers are asked to answer first, and only count as working once they carry traffic.
     */
    fun connect(context: Context, location: Location, results: ServerResults) {
        val app = context.applicationContext
        val previous = attempts
        attempts = scope.launch {
            previous?.cancelAndJoin()
            _traffic.value = Traffic()
            _state.value = VpnState.Connecting(0, 0)
            stopAndWait(app)
            val candidates =
                if (location.isCustom || location.isSingle) location.servers
                else findAnswering(location.servers, results)
            var reason = FailReason.NoAnswer
            candidates.forEachIndexed { index, server ->
                _state.value = VpnState.Connecting(index + 1, candidates.size)
                stopAndWait(app)
                val failure = tryServer(app, server, isLast = index == candidates.lastIndex)
                    // An imported config may lead to a private network without internet.
                    ?: if (location.isCustom || reachesInternet(app)) null else FailReason.NoInternet
                results.onTried(server, worked = failure == null)
                if (failure == null) {
                    _state.value = VpnState.On(SystemClock.elapsedRealtime(), server)
                    return@launch
                }
                reason = failure
            }
            stopAndWait(app)
            _state.value = VpnState.Failed(reason)
        }
    }

    /** Asks servers a few at a time, in order, until enough of them have answered. */
    private suspend fun findAnswering(servers: List<VpnServer>, results: ServerResults): List<VpnServer> {
        val pings = LinkedHashMap<VpnServer, Int?>()
        for (batch in servers.take(MAX_PINGS).chunked(PING_BATCH)) {
            pings += batch.map { scope.async { it to ServerCheck.ping(it) } }.awaitAll()
            if (pings.values.count { it != null } >= MAX_ATTEMPTS) break
        }
        results.onPing(pings)
        return pings.filterValues { it != null }.keys.take(MAX_ATTEMPTS)
    }

    fun disconnect(context: Context) {
        val app = context.applicationContext
        val previous = attempts
        attempts = scope.launch {
            previous?.cancelAndJoin()
            stopAndWait(app)
            _state.value = VpnState.Off
        }
    }

    /** Returns null once connected, or why this server did not work. */
    private suspend fun tryServer(context: Context, server: VpnServer, isLast: Boolean): FailReason? {
        status.value = Status(null, ConnectionStatus.LEVEL_START)
        try {
            withContext(Dispatchers.IO) {
                OpenVpnApi.startVpn(
                    context, server.config, server.name, server.username, server.password
                )
            }
        } catch (e: RemoteException) {
            VpnStatus.logError(e.message ?: "The config could not be read")
            return FailReason.BadConfig
        }
        val outcome = withTimeoutOrNull(if (isLast) ANSWER_TIMEOUT_MS else SHORT_ANSWER_TIMEOUT_MS) {
            status.first {
                it.level == ConnectionStatus.LEVEL_CONNECTED ||
                    it.level == ConnectionStatus.LEVEL_AUTH_FAILED ||
                    it.level == ConnectionStatus.LEVEL_NOTCONNECTED ||
                    // The server hung up. OpenVPN would keep asking it, but the next one is a better bet.
                    (!isLast && it.name == "RECONNECTING")
            }
        }
        return when (outcome?.level) {
            ConnectionStatus.LEVEL_CONNECTED -> null
            ConnectionStatus.LEVEL_AUTH_FAILED -> FailReason.WrongLogin
            else -> FailReason.NoAnswer
        }
    }

    /** Whether a site can be looked up and reached through the VPN. */
    private suspend fun reachesInternet(context: Context): Boolean {
        val works = withTimeoutOrNull(INTERNET_TIMEOUT_MS) {
            // A lookup cannot be interrupted, so it runs apart from the wait for it.
            while (!scope.async(Dispatchers.IO) { openSocketThroughVpn(context) }.await()) delay(500)
            true
        }
        return works == true
    }

    private fun openSocketThroughVpn(context: Context): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION") // The replacement reports changes, but only the current state matters here.
        val vpn = connectivity.allNetworks.find {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        } ?: return false
        return try {
            vpn.socketFactory.createSocket().use {
                it.connect(InetSocketAddress(vpn.getByName(INTERNET_HOST), 443), SOCKET_TIMEOUT_MS)
            }
            true
        } catch (_: IOException) {
            false
        }
    }

    private suspend fun stopAndWait(context: Context) {
        if (status.value.level == ConnectionStatus.LEVEL_NOTCONNECTED) return
        OpenVpnApi.stopVpn(context)
        withTimeoutOrNull(STOP_TIMEOUT_MS) {
            status.first { it.level == ConnectionStatus.LEVEL_NOTCONNECTED }
        }
    }

    override fun updateState(
        state: String?,
        logmessage: String?,
        localizedResId: Int,
        level: ConnectionStatus,
        intent: Intent?,
    ) {
        scope.launch {
            status.value = Status(state, level)
            if (attempts?.isActive != true) follow(level)
        }
    }

    /** Tracks changes the user did not start here: a drop, a reconnect, or the notification. */
    private fun follow(level: ConnectionStatus) {
        val current = _state.value
        _state.value = when (level) {
            ConnectionStatus.LEVEL_CONNECTED ->
                current as? VpnState.On ?: VpnState.On(SystemClock.elapsedRealtime())

            ConnectionStatus.LEVEL_NOTCONNECTED, ConnectionStatus.LEVEL_VPNPAUSED ->
                current as? VpnState.Failed ?: VpnState.Off

            ConnectionStatus.LEVEL_AUTH_FAILED -> VpnState.Failed(FailReason.WrongLogin)
            ConnectionStatus.UNKNOWN_LEVEL -> current
            else -> VpnState.Connecting(1, 1)
        }
    }

    override fun setConnectedVPN(uuid: String?) = Unit

    override fun updateByteCount(received: Long, sent: Long, diffIn: Long, diffOut: Long) {
        _traffic.value = Traffic(down = received, up = sent)
    }
}
