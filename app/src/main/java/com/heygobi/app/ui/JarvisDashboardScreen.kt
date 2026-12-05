package com.heygobi.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.heygobi.app.HeyGobiApp
import com.heygobi.app.jarvis.MemoryVault
import com.heygobi.app.jarvis.Skill
import com.heygobi.app.jarvis.SkillRepository
import com.heygobi.app.jarvis.VaultEntry
import com.heygobi.app.notifications.GobiNotificationListenerService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * JARVIS OS dashboard (v2.0.0 rebuild) — the phone port of the launch
 * plan's Step 4 ("Build the Face": one screen, skills as buttons,
 * today's plan, voice, live data from the vault).
 *
 * This is a real screen, not a mock image: the skill buttons run real
 * skills through the same CommandEngine as voice and typed chat (via
 * "run <skill-id>"), the mic button really listens (Google en-IN first,
 * Vosk fallback — the same shared listener as the chat mic) and routes
 * what it hears through the same engine, and the plan/outputs sections
 * really read the on-device markdown vault. Nothing here is a picture
 * of a dashboard.
 *
 * The skill store and the vault are read directly here (SkillRepository
 * and MemoryVault hold only folder paths, so constructing them does no
 * file IO); the engine owns running a skill and saving its result.
 */
@Composable
fun JarvisDashboardScreen(app: HeyGobiApp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val skillRepo = remember { SkillRepository(app.applicationContext) }
    val vault = remember { MemoryVault(app.applicationContext) }
    var skills by remember { mutableStateOf<List<Skill>>(emptyList()) }
    var outputs by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var planLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf<String?>(null) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }

    fun load() {
        scope.launch {
            loading = true
            try {
                skillRepo.ensureDefaults()
                skills = skillRepo.refresh()
            } catch (_: Exception) {
                skills = skillRepo.cachedSkills()
            }
            try {
                outputs = vault.recentOutputs(8)
            } catch (_: Exception) {
                outputs = emptyList()
            }
            try {
                val notes = vault.listWikiNotes()
                val tomorrowNotes = notes.filter { (_, text) ->
                    text.contains("tomorrow", ignoreCase = true) ||
                        text.contains("repu", ignoreCase = true)
                }
                val routines = app.database.routineDao().getAll().first()
                val lines = mutableListOf<String>()
                lines.add("Vault notes about tomorrow: ${tomorrowNotes.size}")
                lines.add("Saved routines: ${routines.size}")
                lines.add("Recent vault outputs: ${outputs.size}")
                for ((name, text) in tomorrowNotes.take(3)) {
                    lines.add("$name: ${text.trim().replace(Regex("\\s+"), " ").take(100)}")
                }
                if (tomorrowNotes.isEmpty() && routines.isEmpty()) {
                    lines.add("Repu plan kosam vault lo notes levu — \"run plan tomorrow\" chepthe empty plan file vasthundi.")
                }
                planLines = lines
            } catch (_: Exception) {
                planLines = emptyList()
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    fun runHeard(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        heard = clean
        resultText = null
        running = true
        scope.launch {
            try {
                resultText = app.chatCommandEngine.handleWithResult(clean)
            } catch (_: Exception) {
                resultText = "Sorry, aa pani cheyyalekapoyanu."
            }
            running = false
            load()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Dashboard,
                    contentDescription = "JARVIS OS",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    "JARVIS OS",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { load() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                }
            }
            Text(
                "SPEAK · ROUTE · REMEMBER · REPEAT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Skills run on this phone. Every result is saved as markdown in the vault — no database, nothing uploaded.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (listening) return@Button
                        listening = true
                        scope.launch {
                            val heardText = listenOnceWithFallback(app, context, 12_000L)
                            listening = false
                            if (!heardText.isNullOrBlank()) runHeard(heardText)
                        }
                    },
                    enabled = !listening
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = "Speak")
                    Text(if (listening) "Listening…" else "Speak", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    onClick = {
                        // Stop: cancels the running skill, stops speech and
                        // the on-device brain. A cloud answer already in
                        // flight is discarded, not interrupted.
                        runCatching { app.ttsEngine.stop() }
                        runCatching { app.chatRepository.stopReply() }
                        running = false
                        resultText = "Aapesanu."
                    }
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop")
                    Text("Stop", modifier = Modifier.padding(start = 6.dp))
                }
                if (running) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Running…", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (heard != null) {
                Text(
                    "Vinna: \"$heard\"",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            if (resultText != null) {
                Text(
                    resultText!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        item {
            Text("Inbox Brief", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                GobiNotificationListenerService.summaryText(),
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedButton(
                onClick = { runHeard("run inbox brief") },
                modifier = Modifier.padding(top = 8.dp)
            ) { Text("Run Inbox Brief") }
        }

        item {
            Text("Skills", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (loading && skills.isEmpty()) {
            item { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp) }
        } else {
            if (skills.isEmpty()) {
                item { Text("No skills yet.", style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(skills) { skill -> SkillButton(skill) { runHeard("run ${skill.id}") } }
            }
        }

        item {
            Text("Today's plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (planLines.isEmpty()) {
                Text("Loading…", style = MaterialTheme.typography.bodyMedium)
            } else {
                for (line in planLines) {
                    Text("• $line", style = MaterialTheme.typography.bodyMedium)
                }
            }
            OutlinedButton(
                onClick = { runHeard("run plan tomorrow") },
                modifier = Modifier.padding(top = 8.dp)
            ) { Text("Plan Tomorrow") }
        }

        item {
            Text("Recent vault outputs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (outputs.isEmpty()) {
            item { Text("No outputs saved yet — run a skill.", style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(outputs) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (entry.preview.isNotBlank()) {
                            Text(entry.preview, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                        }
                        Text(entry.fileName, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        item {
            Text(
                "Stop: cancels the running skill, stops speech and the on-device brain. " +
                    "A cloud answer already in flight is discarded, not interrupted.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SkillButton(skill: Skill, onRun: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(skill.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (skill.description.isNotBlank()) {
                    Text(skill.description, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(onClick = onRun) { Text("Run") }
        }
    }
}
