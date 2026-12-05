package com.heygobi.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.heygobi.app.HeyGobiApp
import com.heygobi.app.R
import com.heygobi.app.brain.GeminiClient
import com.heygobi.app.brain.GroqClient
import com.heygobi.app.data.CommandLogEntity
import com.heygobi.app.notifications.GobiNotificationListenerService
import com.heygobi.app.security.SecureStore
import com.heygobi.app.voice.WakeWordService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings (v2.0.0 rebuild): wake mode, voice-lock strictness, cloud
 * brain keys, passcode change, emergency contact, listening on/off,
 * routines, recent commands, chat history, and the honest limits of
 * the app.
 *
 * Keys are pasted in the app only and stored encrypted on the phone in
 * SecureStore — never in chat, never in the repo. The Gemini key is the
 * user's own Google AI Studio key.
 */
@Composable
fun SettingsScreen(app: HeyGobiApp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    @Suppress("UNUSED_VARIABLE")
    val unusedTick = tick
    val notificationOk = GobiNotificationListenerService.isEnabled(context)
    val listeningOn = WakeWordService.isRunning
    var wakeMode by remember {
        // Default is Full listening: "the" is a weak word that Vosk
        // often drops or mumbles, so Full is the reliable mode for
        // "The Structure". Nothing stored yet means "full".
        mutableStateOf(app.secureStore.getString(SecureStore.KEY_WAKE_MODE) ?: "full")
    }
    var threshold by remember { mutableStateOf(app.speakerVerifier.threshold()) }
    val routines by app.database.routineDao().getAll().collectAsState(initial = emptyList())
    var recent by remember { mutableStateOf<List<CommandLogEntity>>(emptyList()) }
    var cleared by remember { mutableStateOf(false) }
    var groqKey by remember { mutableStateOf(app.groqClient.savedKey() ?: "") }
    var groqOn by remember { mutableStateOf(app.groqClient.hasKey()) }
    var groqMessage by remember { mutableStateOf("") }
    var geminiKey by remember { mutableStateOf(app.geminiClient.savedKey() ?: "") }
    var geminiOn by remember { mutableStateOf(app.geminiClient.hasKey()) }
    var geminiMessage by remember { mutableStateOf("") }
    var showPasscodeDialog by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        recent = app.database.commandLogDao().getRecent(15)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "The Structure",
                        tint = Color.Unspecified,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Listening", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (listeningOn) "Listening is ON — say \"Hey Gobi\" anywhere."
                        else "Listening is OFF — the phone will not wake on voice.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = {
                        if (WakeWordService.isRunning) WakeWordService.stop(context)
                        else WakeWordService.start(context)
                        tick++
                    }) {
                        Text(if (listeningOn) "Stop listening" else "Start listening")
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Wake-word mode", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Full listening (recommended) hears everything and catches " +
                        "\"The Structure\" reliably. Grammar mode listens only for " +
                        "\"The Structure\" (fast, low battery) — but \"the\" is a weak " +
                        "word: it is often mumbled or dropped in speech, so grammar " +
                        "mode can miss the wake. Note: \"structure\" is a common word, " +
                        "so the phone may wake on other speech too — the voice check " +
                        "and passcode still protect it. Takes effect when the " +
                        "listener restarts.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    WakeModeOption(
                        label = "Grammar",
                        description = "Listens only for “The Structure”. Fast, low " +
                            "battery — but it can miss when “the” is mumbled or dropped.",
                        selected = wakeMode == "grammar",
                        onSelect = {
                            wakeMode = "grammar"
                            app.secureStore.putString(SecureStore.KEY_WAKE_MODE, "grammar")
                        }
                    )
                    WakeModeOption(
                        label = "Full listening (recommended)",
                        description = "Hears everything and catches “The Structure” " +
                            "reliably, including “da structure” and the bare word “structure”.",
                        selected = wakeMode == "full",
                        onSelect = {
                            wakeMode = "full"
                            app.secureStore.putString(SecureStore.KEY_WAKE_MODE, "full")
                        }
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Jarvis mode (Groq API key)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Free key from console.groq.com — stays on your phone, sent only to api.groq.com. " +
                        "A key baked into this build (if any) works by default; saving one here overrides it. " +
                        "Leave empty with no built-in key to use the on-device brain only. " +
                        "Groq is a cloud AI provider; it is not Grok.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (groqOn) {
                            "On — chat uses Groq first (answers in seconds) and falls back " +
                            "to the on-device brain when offline." +
                            if (app.groqClient.savedKey() == null) " Built-in key is active." else ""
                        } else {
                            "Off — chat uses the on-device brain only (slow, a few seconds per reply)."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = groqKey,
                        onValueChange = { groqKey = it; groqMessage = "" },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("gsk_…") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = {
                            app.groqClient.saveKey(groqKey)
                            groqOn = app.groqClient.hasKey()
                            groqMessage = if (groqOn) {
                                "Saved — Jarvis mode is on."
                            } else {
                                "Key removed — on-device brain only."
                            }
                        }) { Text("Save key") }
                        OutlinedButton(onClick = {
                            val keyToTest = groqKey.ifBlank { app.groqClient.effectiveKey() ?: "" }
                            groqMessage = "Testing…"
                            scope.launch {
                                groqMessage = when (app.groqClient.test(keyToTest)) {
                                    GroqClient.TestResult.OK -> "Key works — Jarvis mode is on."
                                    GroqClient.TestResult.NO_KEY -> "Paste a key first."
                                    GroqClient.TestResult.NO_NETWORK -> "No network right now."
                                    GroqClient.TestResult.BAD_KEY -> "Key not accepted — check the key at console.groq.com."
                                    GroqClient.TestResult.FAILED -> "Groq did not answer — try again later."
                                }
                            }
                        }) { Text("Test") }
                        TextButton(onClick = {
                            app.groqClient.clearKey()
                            groqKey = ""
                            groqOn = false
                            groqMessage = "Key removed — on-device brain only."
                        }) { Text("Clear") }
                    }
                    if (groqMessage.isNotEmpty()) {
                        Text(groqMessage, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gemini brain (Google AI Studio key)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Second cloud brain. Paste your own free key from Google AI " +
                        "Studio (aistudio.google.com) — it stays on your phone in " +
                        "SecureStore under ${SecureStore.KEY_GEMINI_API_KEY}, sent only to " +
                        "generativelanguage.googleapis.com. Never share it in chat. Leave " +
                        "empty to skip it. Order is always Groq first, then Gemini, then " +
                        "the on-device brain.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (geminiOn) {
                            "On — used when Groq has no key or does not answer."
                        } else {
                            "Off — Groq (if set) answers, else the on-device brain."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = { geminiKey = it; geminiMessage = "" },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("AIza…") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = {
                            app.geminiClient.saveKey(geminiKey)
                            geminiOn = app.geminiClient.hasKey()
                            geminiMessage = if (geminiOn) {
                                "Saved — Gemini is the second brain."
                            } else {
                                "Key removed — Gemini is off."
                            }
                        }) { Text("Save key") }
                        OutlinedButton(onClick = {
                            val keyToTest = geminiKey.ifBlank { app.geminiClient.savedKey() ?: "" }
                            geminiMessage = "Testing…"
                            scope.launch {
                                geminiMessage = when (app.geminiClient.test(keyToTest)) {
                                    GeminiClient.TestResult.OK -> "Key works — Gemini is ready."
                                    GeminiClient.TestResult.NO_KEY -> "Paste a key first."
                                    GeminiClient.TestResult.NO_NETWORK -> "No network right now."
                                    GeminiClient.TestResult.BAD_KEY -> "Key not accepted — check the key at aistudio.google.com."
                                    GeminiClient.TestResult.FAILED -> "Gemini did not answer — try again later."
                                }
                            }
                        }) { Text("Test") }
                        TextButton(onClick = {
                            app.geminiClient.clearKey()
                            geminiKey = ""
                            geminiOn = false
                            geminiMessage = "Key removed — Gemini is off."
                        }) { Text("Clear") }
                    }
                    if (geminiMessage.isNotEmpty()) {
                        Text(geminiMessage, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Voice-lock strictness", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "How close a voice must match yours to wake the phone. " +
                        "Higher = stricter (fewer false wakes, but your voice " +
                        "must be clear). Default 0.55, never below 0.40.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("Threshold: ${"%.2f".format(threshold)}")
                    Slider(
                        value = threshold,
                        onValueChange = { threshold = it },
                        onValueChangeFinished = { app.speakerVerifier.setThreshold(threshold) },
                        valueRange = 0.40f..0.85f,
                        steps = 8
                    )
                    OutlinedButton(onClick = {
                        app.ttsEngine.speak("The Structure ready. Nenu vinipisthunnanu.")
                    }) { Text("Test voice") }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("App passcode", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "The 4–8 digit passcode The Structure asks for after waking, " +
                        "before taking phone access. Changing it needs the current passcode.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = { showPasscodeDialog = true }) { Text("Change passcode") }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Emergency contact", style = MaterialTheme.typography.titleMedium)
                    val emergencyName = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NAME)
                    val emergencyNumber = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NUMBER)
                    Text(
                        if (emergencyNumber.isNullOrBlank()) {
                            "Not set — saying \"Help\" will not call anyone yet."
                        } else {
                            "Saying \"Help\" calls ${emergencyName ?: "Emergency"} ($emergencyNumber) at once, no confirmation."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = { showEmergencyDialog = true }) { Text("Set emergency contact") }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Notification access", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (notificationOk) {
                            val count = GobiNotificationListenerService.recentNotifications().size
                            "On — The Structure mee notifications chadivi, WhatsApp lanti " +
                            "apps lo reply ivvagalthundhi. Ippudu memory lo $count " +
                            "notifications unnayi."
                        } else {
                            "Off — notifications chadavadaniki, reply ivvadaniki " +
                            "idi on cheyyali. Setup lo kuda ee step untundhi."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }) {
                        Text(if (notificationOk) "Notification settings" else "Enable notification access")
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Routines", style = MaterialTheme.typography.titleMedium)
                    if (routines.isEmpty()) {
                        Text("No routines yet. Say \"good morning\" to use the built-in one, " +
                            "or say \"routine create cheyyi\" to make your own by voice.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    for (routine in routines) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(routine.name, style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = {
                                scope.launch {
                                    app.database.routineDao().deleteById(routine.id)
                                }
                            }) { Text("Delete") }
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recent voice commands", style = MaterialTheme.typography.titleMedium)
                    if (recent.isEmpty()) {
                        Text("Nothing yet — wake the phone and give a command.",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    for (log in recent) {
                        Text(
                            "${formatTime(log.timestamp)} — \"${log.command}\" → ${log.action} " +
                            if (log.success) "✓" else "✗",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Chat history", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        scope.launch {
                            app.chatRepository.clearHistory()
                            cleared = true
                        }
                    }) { Text("Clear chat history") }
                    if (cleared) Text("History cleared.")
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("About & honest limits", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "The Structure v2.0.0 — JARVIS OS on-device, with two optional cloud brains " +
                        "(Groq first, then Gemini — Jarvis mode). No accounts, no subscriptions, never expires. " +
                        "Brain: Gemma 3 4B Abliterated v2 (Q5_K_M) on-device.\n\n" +
                        "• JARVIS OS: skills as SKILL.md files on the phone, a markdown " +
                        "memory vault (raw/, wiki/, outputs/ + CLAUDE.md map — no database, nothing " +
                        "uploaded), and a JARVIS dashboard tab with skills as buttons, today's plan, " +
                        "a voice button and live vault data. Say \"run inbox brief\" for a summary of " +
                        "the notifications kept in memory, or \"run plan tomorrow\" for tomorrow's plan " +
                        "from vault notes and saved routines — no calendar is connected, so the plan " +
                        "never pretends to know calendar events. \"Stop\" / \"Aapu\" cancels the running " +
                        "skill, stops speech and stops the on-device brain; a cloud answer already in " +
                        "flight is discarded, not interrupted.\n\n" +
                        "• Full phone control by voice: media play/pause/next/previous/stop, " +
                        "\"play <song>\" (YouTube search — tap the video to play it), open any website " +
                        "(\"open youtube.com\"), camera, gallery, files, settings, contacts, dialer, " +
                        "clock, alarm and timer (Clock app opens pre-filled — tap Save/Start there), " +
                        "SMS by voice (spoken confirmation first), screenshot (saved to Pictures / " +
                        "The Structure), Bluetooth on/off, auto-rotate, \"good night\" (silent + " +
                        "brightness down + lock), and uninstall by voice (Android's own uninstall " +
                        "screen — tap OK there). Mobile data, airplane mode, hotspot and location " +
                        "open their exact Settings panel — a normal app cannot toggle those directly, " +
                        "so the app says so and opens the switch for you. Every command also works " +
                        "typed in Chat, through the same engine.\n\n" +
                        "• Honest limits — these are NOT possible from a normal non-root app, so " +
                        "they were not faked in: system dark mode (needs a system-only permission), " +
                        "restart / power off, and closing the current app (Back and Home are not " +
                        "Close — Recents is the way out).\n\n" +
                        "• Wake word is \"The Structure\" — say it anywhere to wake the " +
                        "phone. Full listening is recommended: \"the\" is often mumbled " +
                        "or dropped, so the app also answers to \"da structure\" and the " +
                        "bare word “structure”. \"Structure\" is a common word, so the " +
                        "phone may wake on other speech too — the voice check and " +
                        "passcode still protect it. Your voiceprint does not need " +
                        "re-enrollment: it checks your voice, not the words.\n\n" +
                        "• With a Groq or Gemini key saved, chat answers come from the cloud in seconds — " +
                        "Groq first, Gemini if Groq does not answer; without either key, the on-device " +
                        "brain answers — it is slow on this phone, a few seconds per reply. Voice commands " +
                        "never wait on the brain; only chat does.\n" +
                        "• The voice-command screen tries Google's Indian-English recognizer first and " +
                        "falls back to the on-device Vosk model when offline — the same as the chat mic. " +
                        "The first two seconds after the prompt are still ignored, so the app's own " +
                        "voice never ends the session.\n" +
                        "• Speech recognition is English (Tanglish). A Telugu speech " +
                        "model exists but is too inaccurate to use.\n" +
                        "• Voice verification is similarity matching, not a security " +
                        "proof — the passcode gate is the real lock.\n" +
                        "• Pattern unlock depends on the device and may not work; " +
                        "PIN and password are the reliable paths.\n" +
                        "• Screen-off listening needs the service running and battery " +
                        "set to Unrestricted. Android may still kill it under " +
                        "heavy memory pressure — reopen the app to restart it.\n" +
                        "• The voice you hear is the system TTS voice, not your " +
                        "cloned voice.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }

    if (showPasscodeDialog) {
        PasscodeChangeDialog(app, onDismiss = { showPasscodeDialog = false; tick++ })
    }
    if (showEmergencyDialog) {
        EmergencyContactDialog(app, onDismiss = { showEmergencyDialog = false; tick++ })
    }
}

/**
 * One wake-mode choice: a tappable card with a gold border and a gold
 * tint when selected, plain outline when not. The whole card is the
 * tap target, not just the radio button.
 */
@Composable
private fun WakeModeOption(
    label: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Card(
        onClick = onSelect,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(Modifier.padding(start = 8.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Change the app passcode: the current passcode must verify first. */
@Composable
private fun PasscodeChangeDialog(app: HeyGobiApp, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change app passcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter the current passcode, then the new 4–8 digit passcode twice.")
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it.filter(Char::isDigit).take(8) },
                    label = { Text("Current passcode") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it.filter(Char::isDigit).take(8) },
                    label = { Text("New passcode") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
                OutlinedTextField(
                    value = second,
                    onValueChange = { second = it.filter(Char::isDigit).take(8) },
                    label = { Text("Confirm new passcode") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !app.passcodeManager.verify(current) -> error = "Current passcode is wrong."
                    first.length < 4 -> error = "New passcode needs at least 4 digits."
                    first != second -> error = "New passcodes do not match."
                    else -> {
                        app.passcodeManager.setPasscode(first)
                        onDismiss()
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Emergency contact: saying "Help" calls this person at once. */
@Composable
private fun EmergencyContactDialog(app: HeyGobiApp, onDismiss: () -> Unit) {
    var name by remember {
        mutableStateOf(app.secureStore.getString(SecureStore.KEY_EMERGENCY_NAME) ?: "")
    }
    var number by remember {
        mutableStateOf(app.secureStore.getString(SecureStore.KEY_EMERGENCY_NUMBER) ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Emergency contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saying \"Help\" calls this person immediately, with no confirmation.")
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name") }
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it.filter { c -> c.isDigit() || c == '+' }.take(15) },
                    label = { Text("Phone number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (number.length < 10) {
                    error = "Enter a valid phone number."
                    return@TextButton
                }
                app.secureStore.putString(SecureStore.KEY_EMERGENCY_NAME, name.ifBlank { "Emergency" })
                app.secureStore.putString(SecureStore.KEY_EMERGENCY_NUMBER, number)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatTime(ms: Long): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
}
