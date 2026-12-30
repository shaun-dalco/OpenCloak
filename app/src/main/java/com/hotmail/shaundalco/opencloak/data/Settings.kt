package com.hotmail.shaundalco.opencloak.data

import android.content.Context
import androidx.core.content.edit

enum class ThemeChoice { System, Dark, Light }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("opencloak", Context.MODE_PRIVATE)

    var theme: ThemeChoice
        get() = ThemeChoice.entries.find { it.name == prefs.getString("theme", null) }
            ?: ThemeChoice.Dark
        set(value) = prefs.edit { putString("theme", value.name) }

    var favourites: Set<String>
        get() = prefs.getStringSet("favourites", null)?.toSet().orEmpty()
        set(value) = prefs.edit { putStringSet("favourites", value) }

    var selectedKey: String?
        get() = prefs.getString("selected", null)
        set(value) = prefs.edit { putString("selected", value) }

    /** Kept as the lists that are off, so that lists added in an update start out on. */
    var disabledFeeds: Set<String>
        get() = prefs.getStringSet("disabled_feeds", null)?.toSet().orEmpty()
        set(value) = prefs.edit { putStringSet("disabled_feeds", value) }

    /** When a list was last downloaded, in milliseconds since 1970, or 0. */
    fun loadedAt(feed: VpnGateFeed): Long = prefs.getLong("loaded_${feed.name}", 0)

    fun setLoadedAt(feed: VpnGateFeed, time: Long) = prefs.edit { putLong("loaded_${feed.name}", time) }

    var publicServerNoticeAccepted: Boolean
        get() = prefs.getBoolean("public_server_notice", false)
        set(value) = prefs.edit { putBoolean("public_server_notice", value) }
}
