package com.hotmail.shaundalco.opencloak.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotmail.shaundalco.opencloak.AppState
import com.hotmail.shaundalco.opencloak.ListStatus
import com.hotmail.shaundalco.opencloak.R
import com.hotmail.shaundalco.opencloak.data.Location

private enum class Filter(val label: String) {
    All("All"), Favourites("Favourites"), Mine("My configs")
}

@Composable
fun ServersScreen(
    app: AppState,
    onSelect: (Location) -> Unit,
    onToggleFavourite: (String) -> Unit,
    onRemove: (Location) -> Unit,
    onRefresh: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    val everything = app.custom + app.locations
    val shown = everything.filter {
        it.name.contains(query.trim(), ignoreCase = true) && when (filter) {
            Filter.All -> true
            Filter.Favourites -> it.key in app.favourites
            Filter.Mine -> it.isCustom
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenHeader("Servers", onBack) {
            if (app.listStatus == ListStatus.Loading) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else {
                IconButton(onRefresh) {
                    Icon(painterResource(R.drawable.ic_refresh), "Update server list")
                }
            }
        }
        TextField(
            query,
            { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            placeholder = { Text("Search countries") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach {
                FilterChip(
                    selected = filter == it,
                    onClick = { filter = it },
                    label = { Text(it.label, Modifier.padding(vertical = 8.dp)) },
                    shape = RoundedCornerShape(14.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        if (app.listStatus == ListStatus.Failed) {
            Text(
                "Couldn't update the list. These are the last servers saved on this phone.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            items(shown, key = { it.key }) { location ->
                LocationRow(
                    location,
                    selected = location.key == app.selected?.key,
                    favourite = location.key in app.favourites,
                    onClick = { onSelect(location) },
                    onToggleFavourite = { onToggleFavourite(location.key) },
                    onRemove = if (location.isCustom && filter == Filter.Mine) ({ onRemove(location) }) else null,
                )
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            query.isNotBlank() -> "Nothing matches “${query.trim()}”."
                            filter == Filter.Mine -> "Add your own .ovpn file to connect with another provider."
                            filter == Filter.Favourites -> "Tap a star to keep a server here."
                            else -> "No servers yet. Check your internet connection, then update the list."
                        },
                        Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (filter == Filter.Mine) {
                item {
                    TextButton(onImport, Modifier.padding(horizontal = 8.dp)) { Text("Import a config") }
                }
            }
        }
    }
}

@Composable
private fun LocationRow(
    location: Location,
    selected: Boolean,
    favourite: Boolean,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).background(
                if (selected) colors.primary else colors.surfaceContainer, RoundedCornerShape(14.dp)
            ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                location.countryCode ?: location.name.take(2).uppercase(),
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) colors.onPrimary else colors.onSurface,
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                location.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(describe(location), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (onRemove != null) {
            IconButton(onRemove) {
                Icon(painterResource(R.drawable.ic_close), "Remove ${location.name}", tint = colors.onSurfaceVariant)
            }
        }
        IconButton(onToggleFavourite) {
            Icon(
                painterResource(if (favourite) R.drawable.ic_star_filled else R.drawable.ic_star),
                if (favourite) "Remove ${location.name} from favourites" else "Add ${location.name} to favourites",
                tint = if (favourite) colors.primary else colors.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = colors.outlineVariant)
}

private fun describe(location: Location): String {
    if (location.isCustom) return "Imported config"
    val count = if (location.servers.size == 1) "1 server" else "${location.servers.size} servers"
    val mbps = location.topSpeedBps / 1_000_000
    return if (mbps > 0) "$count, up to $mbps Mbps" else count
}
