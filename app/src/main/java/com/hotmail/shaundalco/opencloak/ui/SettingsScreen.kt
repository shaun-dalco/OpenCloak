package com.hotmail.shaundalco.opencloak.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.blinkt.openvpn.core.LogItem
import de.blinkt.openvpn.core.VpnStatus
import com.hotmail.shaundalco.opencloak.AppState
import com.hotmail.shaundalco.opencloak.ListStatus
import com.hotmail.shaundalco.opencloak.R
import com.hotmail.shaundalco.opencloak.data.ThemeChoice
import com.hotmail.shaundalco.opencloak.data.ServerFeed
import kotlinx.coroutines.launch

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack) {
            Icon(painterResource(R.drawable.ic_back), "Back", tint = MaterialTheme.colorScheme.onBackground)
        }
        Text(
            title,
            Modifier.padding(start = 4.dp).weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        actions()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    onTheme: (ThemeChoice) -> Unit,
    feedsOn: Int,
    onFeeds: () -> Unit,
    onImport: () -> Unit,
    onAlwaysOn: () -> Unit,
    onLog: () -> Unit,
    onAbout: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenHeader("Settings", onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 16.dp)
        ) {
            Text(
                "Appearance",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            SingleChoiceSegmentedButtonRow(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)
            ) {
                ThemeChoice.entries.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = theme == choice,
                        onClick = { onTheme(choice) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeChoice.entries.size),
                        icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primary,
                            activeContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Text(choice.name) }
                }
            }
            SettingRow("Server lists", "$feedsOn of ${ServerFeed.entries.size} on", onFeeds)
            SettingRow("Import a config", "Add your own .ovpn file", onImport)
            SettingRow("Always-on VPN", "Block traffic when the VPN drops, in Android settings", onAlwaysOn)
            SettingRow("Connection log", "See why a connection failed", onLog)
            SettingRow("About OpenCloak", "Version, server source and licences", onAbout)
        }
    }
}

/** Turns the lists that public servers come from on and off. */
@Composable
fun FeedsScreen(app: AppState, onToggle: (ServerFeed, Boolean) -> Unit, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(colors.background)) {
        ScreenHeader("Server lists", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                "Riseup has its own servers. The other lists each show a different part of VPN Gate, so " +
                    "more lists mean more servers. Turning one off hides the servers that only it has.",
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            // The official list first, then Riseup and the copies.
            ServerFeed.entries.sortedBy { it != ServerFeed.Official }.forEach { feed ->
                FeedRow(feed, app, on = feed.name !in app.disabledFeeds) { onToggle(feed, it) }
            }
        }
    }
}

@Composable
private fun FeedRow(feed: ServerFeed, app: AppState, on: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val listed = app.servers.filter { feed.name in it.feeds }
    val answered = listed.count { app.health[it.id]?.answered == true }
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, role = Role.Switch, onValueChange = onToggle)
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(feed.title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            Text(feed.site, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(
                when {
                    !on -> "Off"
                    listed.isNotEmpty() -> "$answered of ${listed.size} servers answered"
                    app.listStatus == ListStatus.Loading -> "Downloading"
                    else -> "Couldn't download this list"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Switch(on, onCheckedChange = null)
    }
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.outlineVariant)
}

@Composable
private fun SettingRow(title: String, detail: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onBackground)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp), colors.onSurfaceVariant)
    }
}

@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<LogItem>>(emptyList()) }
    DisposableEffect(Unit) {
        val listener = VpnStatus.LogListener {
            scope.launch { entries = VpnStatus.getlogbuffer().asList().asReversed() }
        }
        entries = VpnStatus.getlogbuffer().asList().asReversed()
        VpnStatus.addLogListener(listener)
        onDispose { VpnStatus.removeLogListener(listener) }
    }
    val time = remember { DateFormat.getTimeFormat(context) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        ScreenHeader("Connection log", onBack)
        if (entries.isEmpty()) {
            Text(
                "Nothing yet. Connect to a server and its messages appear here.",
                Modifier.padding(20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                items(entries) { entry ->
                    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            time.format(entry.logtime),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            entry.getString(context).orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (entry.logLevel == VpnStatus.LogLevel.ERROR) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                        )
                    }
                }
            }
        }
    }
}
