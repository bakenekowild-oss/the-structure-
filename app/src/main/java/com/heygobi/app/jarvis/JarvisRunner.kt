package com.heygobi.app.jarvis

import com.heygobi.app.HeyGobiApp
import com.heygobi.app.brain.ChatRepository
import com.heygobi.app.notifications.GobiNotificationListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * JARVIS OS runner (v2.0.0 rebuild) — the phone port of the launch plan's
 * loop: SPEAK. ROUTE. REMEMBER. REPEAT.
 *
 *   SPEAK    — the user talks (wake word, voice screen, chat mic, dashboard mic).
 *   ROUTE    — CommandEngine routes: a matching SKILL.md runs here, a phone
 *              command runs in CommandEngine, anything else goes to the brain
 *              (Groq -> Gemini -> Gemma).
 *   REMEMBER — every completed skill/brain result lands as markdown in the
 *              vault outputs/, and every voice result is appended to the
 *              daily raw/ voice log. A failed vault save never fails the
 *              command that produced the result.
 *   REPEAT   — the wake-word service goes back to listening (unchanged).
 *
 * The runner owns its own MemoryVault and SkillRepository, built from the
 * application context. Both hold only folder paths, so constructing them
 * does no file IO; the vault folders and the built-in skills are created
 * lazily by [ensureReady] on first use.
 *
 * Fast Stop — saying "Stop" / "Aapu", or tapping Aapu on the voice screen
 * or Stop on the dashboard, stops speech and stops the on-device brain
 * (ttsEngine.stop() + chatRepository.stopReply()). A cloud answer already
 * in flight is discarded, not interrupted, because the job that would
 * have spoken it is gone. No time is claimed for the stop, and while a
 * command is running the service is not listening, so a spoken Stop
 * mid-command is only heard on the next turn.
 */
data class DashboardSnapshot(
    val skills: List<Skill>,
    val recentOutputs: List<VaultEntry>,
    val planLines: List<String>,
    val running: Boolean,
    val lastResult: String?
)

class JarvisRunner(private val app: HeyGobiApp) {

    private val vault = MemoryVault(app.applicationContext)
    private val skillRepo = SkillRepository(app.applicationContext)

    // Independent scope: a skill runs here, not in the caller's scope, so
    // a later stop can cancel it while the original caller is still
    // waiting on the result.
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @Volatile
    private var currentJob: Job? = null

    @Volatile
    private var ready = false

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _lastResult = MutableStateFlow<String?>(null)
    val lastResult: StateFlow<String?> = _lastResult.asStateFlow()

    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private suspend fun ensureReady() {
        if (ready) return
        try {
            vault.init()
        } catch (_: Exception) {
        }
        try {
            skillRepo.ensureDefaults()
        } catch (_: Exception) {
        }
        try {
            skillRepo.loadAll()
        } catch (_: Exception) {
        }
        ready = true
    }

    /** The skill for normalised text, or null — fall back to phone/brain. */
    suspend fun findSkill(normalized: String): Skill? {
        ensureReady()
        return skillRepo.findFor(normalized)
    }

    /** Forget the cache and reload from disk (dashboard Refresh). */
    suspend fun refreshSkills(): List<Skill> {
        ensureReady()
        return try {
            skillRepo.refresh()
        } catch (_: Exception) {
            skillRepo.cachedSkills()
        }
    }

    /**
     * Runs one skill by id, speaking the result through the system TTS.
     * Used by callers that only know the id (for example a dashboard
     * button wired straight to the runner). Returns the same action
     * string as [runSkill]: "jarvis:skill:<id>" on success, a
     * "fail:<reason>" string otherwise. Unknown ids report
     * "fail:skill_not_found" and speak nothing.
     */
    suspend fun runSkill(id: String): String {
        ensureReady()
        val skill = skillRepo.cachedSkills().firstOrNull { it.id == id }
            ?: skillRepo.loadAll().firstOrNull { it.id == id }
        if (skill == null) return "fail:skill_not_found"
        return runSkill(skill, "run $id") { text ->
            try {
                app.ttsEngine.speak(text)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Runs one skill as a cancellable job in the runner's own scope and
     * waits for it. Returns an action string for CommandEngine.humanizeAction.
     * A cancel (Fast Stop) is caught here and reported as "jarvis:stopped"
     * instead of a failure — stopping is a success, not an error.
     */
    suspend fun runSkill(skill: Skill, heardText: String, speak: (String) -> Unit): String {
        val deferred = scope.async { doRunSkill(skill, heardText, speak) }
        currentJob = deferred
        _isRunning.value = true
        return try {
            deferred.await()
        } catch (_: CancellationException) {
            try {
                speak("Aapesanu")
            } catch (_: Exception) {
            }
            "jarvis:stopped"
        } finally {
            if (currentJob === deferred) currentJob = null
            _isRunning.value = false
        }
    }

    private suspend fun doRunSkill(skill: Skill, heardText: String, speak: (String) -> Unit): String {
        return when (skill.id) {
            "inbox-brief" -> runInboxBrief(speak)
            "plan-tomorrow" -> runPlanTomorrow(speak)
            else -> runFileSkill(skill, heardText, speak)
        }
    }

    /**
     * Built-in skill: Inbox Brief. Reads only the notifications already
     * kept in memory by the notification listener (last 30, newest first
     * — nothing is read from disk and nothing is uploaded). The brief is
     * saved to the vault and the short summary is spoken.
     */
    private suspend fun runInboxBrief(speak: (String) -> Unit): String {
        val context = app.applicationContext
        if (!GobiNotificationListenerService.isEnabled(context)) {
            val note = "Notification access is off. Turn it on in Setup, " +
                "then run Inbox Brief again — the brief can only summarise " +
                "notifications the app was allowed to hear."
            vault.saveOutput("inbox-brief-no-access", note, skillRepo.cachedSkills())
            speak("Notification access off ga undhi. Setup lo on cheyyandi.")
            return "fail:no_notification_access"
        }
        val all = GobiNotificationListenerService.recentNotifications()
        val items = all.take(10)
        val summary = GobiNotificationListenerService.summaryText()
        val body = StringBuilder()
        body.append("Notifications in memory: ${items.size} shown, of ${all.size} kept.\n\n")
        for (item in items) {
            val who = if (item.title.isNotBlank() && item.title != item.text) "${item.title} — " else ""
            body.append("- ${item.appLabel}: $who${item.text.take(200)}\n")
        }
        if (items.isEmpty()) {
            body.append("No new notifications in memory.\n")
        }
        vault.saveOutput("inbox-brief", body.toString(), skillRepo.cachedSkills())
        _lastResult.value = "Inbox Brief: ${items.size} notifications summarised."
        speak(summary)
        return "jarvis:skill:inbox-brief"
    }

    /**
     * Built-in skill: Plan Tomorrow. Builds tomorrow's plan ONLY from
     * what is on the phone: vault wiki notes that mention tomorrow, recent
     * vault outputs about tomorrow, and saved routines. There is no
     * calendar connected and none is read — the saved file says so, so
     * the plan never pretends to know calendar events.
     */
    private suspend fun runPlanTomorrow(speak: (String) -> Unit): String {
        val tomorrow = dayFormat.format(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
        val notes = vault.listWikiNotes().filter { (_, text) ->
            text.contains("tomorrow", ignoreCase = true) ||
                text.contains("repu", ignoreCase = true)
        }
        val recentAboutTomorrow = vault.recentOutputs(20).filter { entry ->
            entry.title.contains("tomorrow", ignoreCase = true) ||
                entry.preview.contains("tomorrow", ignoreCase = true)
        }
        val routines = try {
            app.database.routineDao().getAll().first()
        } catch (_: Exception) {
            emptyList()
        }
        val body = StringBuilder()
        body.append("Plan for $tomorrow. Built only from the vault and saved routines — ")
        body.append("no calendar is connected, so no calendar events are in this plan.\n\n")
        body.append("## From vault notes\n\n")
        if (notes.isEmpty()) {
            body.append("No vault notes mention tomorrow.\n\n")
        } else {
            for ((name, text) in notes) {
                body.append("- $name: ${text.trim().replace(Regex("\\s+"), " ").take(200)}\n")
            }
            body.append("\n")
        }
        body.append("## From recent outputs\n\n")
        if (recentAboutTomorrow.isEmpty()) {
            body.append("No recent outputs mention tomorrow.\n\n")
        } else {
            for (entry in recentAboutTomorrow) {
                body.append("- ${entry.fileName}: ${entry.preview.take(160)}\n")
            }
            body.append("\n")
        }
        body.append("## Routines\n\n")
        if (routines.isEmpty()) {
            body.append("No routines saved yet. Say \"routine create\" to save one.\n")
        } else {
            for (routine in routines) {
                body.append("- ${routine.name}\n")
            }
        }
        vault.saveOutput("plan-tomorrow-$tomorrow", body.toString(), skillRepo.cachedSkills())
        val spoken = "Repu plan ready — ${notes.size} notes, ${routines.size} routines. Vault lo save chesa."
        _lastResult.value = "Plan Tomorrow for $tomorrow: ${notes.size} notes, ${routines.size} routines."
        speak(spoken)
        return "jarvis:skill:plan-tomorrow"
    }

    /**
     * A user-added SKILL.md: the file itself is the instruction. It runs
     * through the existing brain chain (Groq -> Gemini -> Gemma) with the
     * SKILL.md as the system prompt and what was heard as the user text,
     * and the answer is saved to the vault. This is a real execution path,
     * not a button that pretends to run.
     */
    private suspend fun runFileSkill(skill: Skill, heardText: String, speak: (String) -> Unit): String {
        val instruction = try {
            skill.sourceFile?.readText().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (instruction.isBlank()) {
            speak("Skill file empty ga undhi.")
            return "fail:skill_empty"
        }
        val answer = try {
            app.chatRepository.askCloudBrain(
                listOf(
                    ChatRepository.Message("system", instruction),
                    ChatRepository.Message("user", heardText)
                )
            )
        } catch (_: Exception) {
            null
        }
        if (answer.isNullOrBlank()) {
            speak("Brain answer raaledhu — network leka local brain kuda ready ga ledu.")
            return "fail:brain_empty"
        }
        vault.saveOutput(
            skill.id,
            "Heard: $heardText\n\n$answer",
            skillRepo.cachedSkills()
        )
        _lastResult.value = "${skill.name}: saved to vault."
        speak(answer.take(500))
        return "jarvis:skill:${skill.id}"
    }

    /**
     * REMEMBER step: every voice result is appended to the daily raw/
     * voice log. Best effort — a failed write never fails the command.
     */
    suspend fun rememberVoiceResult(heard: String, result: String) {
        try {
            vault.appendRawLog("$heard -> $result")
        } catch (_: Exception) {
        }
    }

    /**
     * Cancels the running skill, stops speech and stops local generation.
     * Stopping is ttsEngine.stop() + chatRepository.stopReply(); a cloud
     * answer already in flight is discarded, not interrupted.
     */
    fun cancelCurrent() {
        try {
            currentJob?.cancel()
        } catch (_: Exception) {
        }
        try {
            app.ttsEngine.stop()
        } catch (_: Exception) {
        }
        try {
            app.chatRepository.stopReply()
        } catch (_: Exception) {
        }
    }

    /** Dashboard data: skills, recent vault outputs, tomorrow plan lines. */
    suspend fun dashboardSnapshot(): DashboardSnapshot {
        ensureReady()
        val skills = try {
            skillRepo.refresh()
        } catch (_: Exception) {
            skillRepo.cachedSkills()
        }
        val outputs = try {
            vault.recentOutputs(8)
        } catch (_: Exception) {
            emptyList()
        }
        val notes = try {
            vault.listWikiNotes()
        } catch (_: Exception) {
            emptyList()
        }
        val tomorrowNotes = notes.filter { (_, text) ->
            text.contains("tomorrow", ignoreCase = true) ||
                text.contains("repu", ignoreCase = true)
        }
        val routines = try {
            app.database.routineDao().getAll().first()
        } catch (_: Exception) {
            emptyList()
        }
        val planLines = mutableListOf<String>()
        planLines.add("Vault notes about tomorrow: ${tomorrowNotes.size}")
        planLines.add("Saved routines: ${routines.size}")
        planLines.add("Recent vault outputs: ${outputs.size}")
        for ((name, text) in tomorrowNotes.take(3)) {
            planLines.add("$name: ${text.trim().replace(Regex("\\s+"), " ").take(100)}")
        }
        if (tomorrowNotes.isEmpty() && routines.isEmpty()) {
            planLines.add("Repu plan kosam vault lo notes levu — \"run plan tomorrow\" chepthe empty plan file vasthundi.")
        }
        return DashboardSnapshot(
            skills = skills,
            recentOutputs = outputs,
            planLines = planLines,
            running = _isRunning.value,
            lastResult = _lastResult.value
        )
    }
}
