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

    var publicServerNoticeAccepted: Boolean
        get() = prefs.getBoolean("public_server_notice", false)
        set(value) = prefs.edit { putBoolean("public_server_notice", value) }
}
