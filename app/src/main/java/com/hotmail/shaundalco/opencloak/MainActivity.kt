package com.hotmail.shaundalco.opencloak

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hotmail.shaundalco.opencloak.data.ThemeChoice
import com.hotmail.shaundalco.opencloak.ui.OpenCloakApp
import com.hotmail.shaundalco.opencloak.ui.theme.OpenCloakTheme

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val app by model.state.collectAsStateWithLifecycle()
            val dark = when (app.theme) {
                ThemeChoice.System -> isSystemInDarkTheme()
                ThemeChoice.Dark -> true
                ThemeChoice.Light -> false
            }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            OpenCloakTheme(dark) { OpenCloakApp(model) }
        }
    }
}
