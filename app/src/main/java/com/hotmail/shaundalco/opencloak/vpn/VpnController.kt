package com.hotmail.shaundalco.opencloak.vpn

import android.content.Context
import android.content.Intent
import android.os.RemoteException
import android.os.SystemClock
import de.blinkt.openvpn.OpenVpnApi
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.OpenVPNService
import de.blinkt.openvpn.core.VpnStatus
import com.hotmail.shaundalco.opencloak.data.VpnServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface VpnState {
    data object Off : VpnState
    data class Connecting(val attempt: Int, val total: Int) : VpnState

    /** [since] is on the [SystemClock.elapsedRealtime] clock. */
    data class On(val since: Long) : VpnState
    data class Failed(val reason: FailReason) : VpnState
}

enum class FailReason { NoAnswer, WrongLogin, BadConfig }

data class Traffic(val down: Long = 0, val up: Long = 0)

/** Starts and stops the OpenVPN service, and reports what it is doing. */
object VpnController : VpnStatus.StateListener, VpnStatus.ByteCountListener {
    private const val ANSWER_TIMEOUT_MS = 20_000L
    private const val STOP_TIMEOUT_MS = 4_000L
    private const val MAX_ATTEMPTS = 5

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attempts: Job? = null
    private var listening = false

    private val level = MutableStateFlow(ConnectionStatus.LEVEL_NOTCONNECTED)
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

    /** Tries [servers] in order until one connects. Permission must already be granted. */
    fun connect(context: Context, servers: List<VpnServer>) {
        val app = context.applicationContext
        val candidates = servers.take(MAX_ATTEMPTS)
        val previous = attempts
        attempts = scope.launch {
            previous?.cancelAndJoin()
            _traffic.value = Traffic()
            var reason = FailReason.NoAnswer
            candidates.forEachIndexed { index, server ->
                _state.value = VpnState.Connecting(index + 1, candidates.size)
                stopAndWait(app)
                val failure = tryServer(app, server)
                if (failure == null) {
                    _state.value = VpnState.On(SystemClock.elapsedRealtime())
                    return@launch
                }
                reason = failure
            }
            stopAndWait(app)
            _state.value = VpnState.Failed(reason)
        }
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
    private suspend fun tryServer(context: Context, server: VpnServer): FailReason? {
        level.value = ConnectionStatus.LEVEL_START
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
        val outcome = withTimeoutOrNull(ANSWER_TIMEOUT_MS) {
            level.first {
                it == ConnectionStatus.LEVEL_CONNECTED ||
                    it == ConnectionStatus.LEVEL_AUTH_FAILED ||
                    it == ConnectionStatus.LEVEL_NOTCONNECTED
            }
        }
        return when (outcome) {
            ConnectionStatus.LEVEL_CONNECTED -> null
            ConnectionStatus.LEVEL_AUTH_FAILED -> FailReason.WrongLogin
            else -> FailReason.NoAnswer
        }
    }

    private suspend fun stopAndWait(context: Context) {
        val current = level.value
        if (current == ConnectionStatus.LEVEL_NOTCONNECTED) return
        context.startService(
            Intent(context, OpenVPNService::class.java).setAction(OpenVPNService.DISCONNECT_VPN)
        )
        withTimeoutOrNull(STOP_TIMEOUT_MS) {
            level.first { it == ConnectionStatus.LEVEL_NOTCONNECTED }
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
            this@VpnController.level.value = level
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
