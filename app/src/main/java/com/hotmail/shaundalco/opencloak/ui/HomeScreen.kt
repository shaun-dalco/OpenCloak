package com.hotmail.shaundalco.opencloak.ui

import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotmail.shaundalco.opencloak.AppState
import com.hotmail.shaundalco.opencloak.ListStatus
import com.hotmail.shaundalco.opencloak.R
import com.hotmail.shaundalco.opencloak.data.Location
import com.hotmail.shaundalco.opencloak.vpn.FailReason
import com.hotmail.shaundalco.opencloak.vpn.Traffic
import com.hotmail.shaundalco.opencloak.vpn.VpnState
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    app: AppState,
    vpn: VpnState,
    traffic: Traffic,
    onSelect: (Location) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp
        val panel: @Composable (Modifier, Shape) -> Unit = { modifier, shape ->
            ConnectionPanel(app, vpn, traffic, onConnect, onDisconnect, onOpenServers, shape, modifier)
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    WorldMap(app.locations, app.selected, vpn, onSelect, 0.dp, Modifier.fillMaxSize())
                    TopBar(onOpenSettings)
                }
                panel(Modifier.width(380.dp).fillMaxHeight(), RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
            }
        } else {
            val density = LocalDensity.current
            var panelHeight by remember { mutableStateOf(360.dp) }
            WorldMap(app.locations, app.selected, vpn, onSelect, panelHeight, Modifier.fillMaxSize())
            TopBar(onOpenSettings)
            panel(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.75f)
                    .onSizeChanged { panelHeight = with(density) { it.height.toDp() } },
                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            )
        }
    }
}

@Composable
private fun TopBar(onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("OpenCloak", style = MaterialTheme.typography.titleLarge)
        IconButton(onOpenSettings) {
            Icon(painterResource(R.drawable.ic_settings), "Settings")
        }
    }
}

@Composable
private fun ConnectionPanel(
    app: AppState,
    vpn: VpnState,
    traffic: Traffic,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenServers: () -> Unit,
    shape: Shape,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val location = app.selected
    Surface(modifier, shape = shape, color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp)
                .animateContentSize()
        ) {
            val statusColor = when (vpn) {
                is VpnState.On -> colors.tertiary
                is VpnState.Connecting -> colors.primary
                is VpnState.Failed -> colors.error
                VpnState.Off -> colors.onSurfaceVariant
            }
            Row(
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).background(statusColor, CircleShape))
                Text(statusLabel(vpn), style = MaterialTheme.typography.titleSmall, color = statusColor)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                location?.name ?: "No servers yet",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                statusDetail(vpn, app),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            if (vpn is VpnState.On) {
                Spacer(Modifier.height(20.dp))
                ConnectionStats(vpn, traffic)
            }
            Spacer(Modifier.height(28.dp))
            OutlinedButton(
                onOpenServers,
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Text("Change server", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                val count = (app.locations + app.custom).sumOf { it.servers.size }
                Text(
                    "$count available",
                    Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), colors.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            val buttonModifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
            val buttonShape = RoundedCornerShape(20.dp)
            if (vpn is VpnState.On || vpn is VpnState.Connecting) {
                OutlinedButton(onDisconnect, buttonModifier, shape = buttonShape, border = BorderStroke(2.dp, colors.primary)) {
                    Text(
                        if (vpn is VpnState.On) "Disconnect" else "Cancel",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                    )
                }
            } else {
                Button(onConnect, buttonModifier, enabled = location != null, shape = buttonShape) {
                    Text(
                        if (vpn is VpnState.Failed) "Try again" else "Connect",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
    }
}

private fun statusLabel(vpn: VpnState) = when (vpn) {
    is VpnState.On -> "Connected"
    is VpnState.Connecting -> "Connecting"
    is VpnState.Failed -> "Couldn't connect"
    VpnState.Off -> "Not connected"
}

private fun statusDetail(vpn: VpnState, app: AppState) = when (vpn) {
    is VpnState.On -> {
        val server = vpn.server?.takeIf { it.countryCode != null }?.id
        if (server != null) "Your traffic goes through $server." else "Your traffic goes through this server."
    }
    is VpnState.Connecting -> when {
        vpn.attempt == 0 -> "Finding a server that answers."
        vpn.total > 1 -> "Trying server ${vpn.attempt} of ${vpn.total}."
        else -> "Waiting for the server to reply."
    }

    is VpnState.Failed -> when (vpn.reason) {
        FailReason.NoAnswer ->
            if (app.selected?.isSingle == true) "${app.selected?.servers?.first()?.id} didn't answer. Pick another server."
            else "No server here answered. Try again or pick another country."

        FailReason.NoInternet -> "The server connected but had no internet. Pick another server."
        FailReason.WrongLogin -> "The server rejected the username or password."
        FailReason.BadConfig -> "This config has a setting OpenCloak can't use. The connection log has details."
    }

    VpnState.Off -> when {
        app.selected?.isSingle == true -> "You picked ${app.selected?.servers?.first()?.id}."
        app.selected != null -> "Your own IP address is visible."
        app.listStatus == ListStatus.Loading -> "Checking which servers answer."
        else -> "Check your internet connection, then update the list in Servers."
    }
}

@Composable
private fun ConnectionStats(on: VpnState.On, traffic: Traffic) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(on) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("Time", formatDuration((now - on.since).coerceAtLeast(0) / 1000), Modifier.weight(1f))
        Stat("Download", Formatter.formatShortFileSize(context, traffic.down), Modifier.weight(1f))
        Stat("Upload", Formatter.formatShortFileSize(context, traffic.up), Modifier.weight(1f))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
}

private fun formatDuration(seconds: Long) =
    String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
