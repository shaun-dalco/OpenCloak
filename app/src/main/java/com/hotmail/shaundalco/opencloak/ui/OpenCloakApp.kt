package com.hotmail.shaundalco.opencloak.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hotmail.shaundalco.opencloak.MainViewModel
import com.hotmail.shaundalco.opencloak.PendingImport
import com.hotmail.shaundalco.opencloak.data.ServerFeed
import com.hotmail.shaundalco.opencloak.vpn.VpnController

private enum class Screen { Home, Servers, Settings, Feeds, Log }

@Composable
fun OpenCloakApp(model: MainViewModel) {
    val context = LocalContext.current
    val app by model.state.collectAsStateWithLifecycle()
    val vpn by VpnController.state.collectAsStateWithLifecycle()
    val traffic by VpnController.traffic.collectAsStateWithLifecycle()

    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    var showNotice by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) model.connect()
    }
    // Android has no fixed file type for .ovpn, so every file has to be offered.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.import(uri)
    }

    fun startConnection() {
        val request = VpnService.prepare(context)
        if (request == null) model.connect() else permission.launch(request)
    }

    // The notification shows the connection and can end it. The VPN works without it, so a refusal
    // does not stop the connection. Android stops showing the prompt once it has been refused twice.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        startConnection()
    }

    fun connect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startConnection()
        }
    }

    LifecycleStartEffect(Unit) {
        model.refreshIfStale()
        onStopOrDispose { }
    }

    val back = { screen = if (screen == Screen.Log || screen == Screen.Feeds) Screen.Settings else Screen.Home }
    BackHandler(screen != Screen.Home) { back() }

    LaunchedEffect(app.message) {
        app.message?.let {
            snackbar.showSnackbar(it)
            model.messageShown()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(screen, label = "screen") { current ->
            when (current) {
                Screen.Home -> HomeScreen(
                    app = app,
                    vpn = vpn,
                    traffic = traffic,
                    onSelect = model::select,
                    onConnect = {
                        val public = app.selected?.isCustom == false
                        if (public && !model.noticeAccepted) showNotice = true else connect()
                    },
                    onDisconnect = model::disconnect,
                    onOpenServers = { screen = Screen.Servers },
                    onOpenSettings = { screen = Screen.Settings },
                )

                Screen.Servers -> ServersScreen(
                    app = app,
                    onSelect = {
                        model.select(it)
                        screen = Screen.Home
                    },
                    onToggleFavourite = model::toggleFavourite,
                    onRemove = model::removeCustom,
                    onRefresh = model::refresh,
                    onImport = { picker.launch(arrayOf("*/*")) },
                    onBack = back,
                )

                Screen.Settings -> SettingsScreen(
                    theme = app.theme,
                    onTheme = model::setTheme,
                    feedsOn = ServerFeed.entries.count { it.name !in app.disabledFeeds },
                    onFeeds = { screen = Screen.Feeds },
                    onImport = { picker.launch(arrayOf("*/*")) },
                    onAlwaysOn = { openVpnSettings(context) },
                    onLog = { screen = Screen.Log },
                    onAbout = { showAbout = true },
                    onBack = back,
                )

                Screen.Feeds -> FeedsScreen(app, model::setFeedEnabled, back)

                Screen.Log -> LogScreen(back)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (showNotice) {
        PublicServerNotice(
            onAccept = {
                showNotice = false
                model.acceptNotice()
                connect()
            },
            onDismiss = { showNotice = false },
        )
    }
    if (showAbout) AboutDialog { showAbout = false }
    app.pendingImport?.let { LoginDialog(it, model::finishImport, model::cancelImport) }
}

private fun openVpnSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

@Composable
private fun PublicServerNotice(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("These servers are public") },
        text = {
            Text(
                "Most are run by volunteers for the VPN Gate project, and a few by the non-profit Riseup. " +
                    "None are run by OpenCloak. VPN Gate keeps " +
                    "logs that include your IP address and the sites you connect to. Don't rely on them " +
                    "for anything sensitive. You can import a config from a provider you trust in Settings."
            )
        },
        confirmButton = { TextButton(onAccept) { Text("Connect") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LoginDialog(file: PendingImport, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var username by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log in to ${file.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("This server needs the username and password from your VPN provider.")
                OutlinedTextField(username, { username = it }, label = { Text("Username") }, singleLine = true)
                OutlinedSecureTextField(password, label = { Text("Password") })
            }
        },
        confirmButton = {
            TextButton({ onSave(username, password.text.toString()) }, enabled = username.isNotBlank() && password.text.isNotEmpty()) {
                Text("Save config")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("OpenCloak $version") },
        text = {
            Text(
                "Public servers come from Riseup at riseup.net, which runs on donations, and from the VPN " +
                    "Gate project at vpngate.net, partly through copies of its " +
                    "list on GitHub and at vpnhub.me. Settings has them all under Server lists.\n\n" +
                    "Connections use OpenVPN for Android by Arne Schwabe. The Archivo typeface is used " +
                    "under the SIL Open Font License. Map outlines come from Natural Earth.\n\nSource code: github.com/shaun-dalco/OpenCloak"
            )
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}
