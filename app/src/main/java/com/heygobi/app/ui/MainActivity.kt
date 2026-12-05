package com.heygobi.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.heygobi.app.HeyGobiApp

/**
 * The Structure home (v2.0.0 rebuild): four tabs — Chat (talk to the
 * brain), JARVIS (the JARVIS OS dashboard: skills as buttons, today's
 * plan, voice, live data from the vault), Setup (one-time first-run
 * checklist), Settings (wake mode, voice lock, keys, routines, history).
 *
 * Typed chat goes through the shared command engine first: a typed
 * "open youtube" opens YouTube instead of asking the brain about it.
 * That routing lives in ChatRepository.send, which tries
 * CommandEngine.tryCommand before any brain (Groq, Gemini, then the
 * on-device model). The chat mic listens with Google's Indian-English
 * recognizer first and falls back to the on-device Vosk model offline
 * (see listenOnceWithFallback in ChatScreen).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as HeyGobiApp
        setContent {
            HeyGobiTheme {
                var tab by remember { mutableStateOf(0) }
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Icon(Icons.Filled.Chat, contentDescription = "Chat") },
                                label = { Text("Chat") }
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Icon(Icons.Filled.Dashboard, contentDescription = "JARVIS") },
                                label = { Text("JARVIS") }
                            )
                            NavigationBarItem(
                                selected = tab == 2,
                                onClick = { tab = 2 },
                                icon = { Icon(Icons.Filled.Build, contentDescription = "Setup") },
                                label = { Text("Setup") }
                            )
                            NavigationBarItem(
                                selected = tab == 3,
                                onClick = { tab = 3 },
                                icon = { Icon(Icons.Filled.Settings, contentDescription = "Settings") },
                                label = { Text("Settings") }
                            )
                        }
                    }
                ) { padding ->
                    when (tab) {
                        0 -> ChatScreen(app, modifier = Modifier.padding(padding))
                        1 -> JarvisDashboardScreen(app, modifier = Modifier.padding(padding))
                        2 -> SetupScreen(app, modifier = Modifier.padding(padding))
                        else -> SettingsScreen(app, modifier = Modifier.padding(padding))
                    }
                }
            }
        }
    }
}
