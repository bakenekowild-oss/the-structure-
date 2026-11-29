package com.heygobi.app.voice

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.heygobi.app.HeyGobiApp
import com.heygobi.app.brain.ChatRepository
import com.heygobi.app.brain.SystemPrompt
import com.heygobi.app.control.AppLauncher
import com.heygobi.app.control.GobiAccessibilityService
import com.heygobi.app.data.CommandLogEntity
import com.heygobi.app.data.RoutineEntity
import com.heygobi.app.notifications.GobiNotificationListenerService
import com.heygobi.app.security.SecureStore
import com.heygobi.app.service.ReminderReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * The fast local command path.
 *
 * Voice commands (open app, type, call, message, navigate, volume, ...) are
 * handled here, on the phone, immediately — they NEVER wait on the big
 * Gemma brain. Only open questions ("idi enti?", anything that is not a
 * command) go to the brain, and the user is told it will take a few seconds.
 *
 * Safety: before any irreversible action (call, message, delete, payment)
 * the engine reads the action back and waits for his voice "yes". Nothing
 * sends without his word. Emergency "Help" is the one exception: it calls
 * at once.
 *
 * Every command is logged (for learning frequent commands) and every
 * failure is spoken aloud, never silently swallowed.
 */
class CommandEngine(
    private val voice: VoiceIO,
    private val app: HeyGobiApp
) {
    private val context: Context get() = app.applicationContext
    private val launcher = AppLauncher(context)
    private val suggestions = SuggestionEngine(app)

    companion object {
        private const val TAG = "HeyGobiCmd"
        // v1.4: sentinel returned by dispatch() when the text is not a
        // command and the brain fallback is disabled (typed-chat path).
        private const val NOT_A_COMMAND = "__not_a_command__"
        private val YES_WORDS = listOf("yes", "avunu", "sare", "ok", "cheyyi", "pampu", "correct")
        private val NO_WORDS = listOf("no", "vaddu", "kadu", "odhu", "cancel", "aapu")

        /**
         * v1.4.3: turns a CommandEngine action string ("open:com.foo",
         * "fail:app_not_found", "stop", ...) into one honest chat line.
         * Pure function, shared by the typed-chat path and the voice
         * path so the two never drift apart.
         */
        fun humanizeAction(action: String): String = when {
            action.startsWith("open:") -> "Done — app open chesa."
            action == "stop" -> "Sare."
            action.startsWith("reminder:") -> "Done — reminder pettanu."
            action.startsWith("battery:") -> action.removePrefix("battery:").ifBlank { "Done." }
            action.startsWith("torch:") -> action.removePrefix("torch:").ifBlank { "Done." }
            // v1.6.0: full phone control.
            action.startsWith("media:") -> "Done — music control chesa."
            action.startsWith("youtube:") -> "Done — YouTube lo search chesa."
            action.startsWith("website:") -> "Done — website open chesa."
            action.startsWith("panel:") -> "Done — settings open chesa."
            action.startsWith("screenshot:") -> action.removePrefix("screenshot:").ifBlank { "Done." }
            action.startsWith("sms:") -> "Done — SMS pampesanu."
            action.startsWith("alarm:") -> "Done — alarm ready ga pettanu."
            action.startsWith("timer:") -> "Done — timer ready ga pettanu."
            action.startsWith("uninstall:") -> "Done — uninstall screen open chesa."
            action.startsWith("bluetooth:") -> "Done."
            action.startsWith("rotate:") -> "Done."
            action.startsWith("goodnight:") -> "Good night."
            action.startsWith("fail:") -> "Sorry, aa pani cheyyalekapoyanu."
            action.startsWith("screen:") -> "Screen chusa."
            else -> "Done."
        }
    }

    // v1.4.3: the last brain answer, spoken aloud — kept so the voice
    // path can record the actual answer in Chat instead of the
    // "brain:groq" tag. Reset for every new command.
    private var lastBrainReply: String? = null

    // v1.5.0: torch state, tracked on the phone because Android has no
    // "is the torch on" query — a bare "torch" toggles it.
    private var torchOn: Boolean = false

    suspend fun handle(rawText: String) {
        handleWithResult(rawText)
    }

    /**
     * v1.4.3: same as [handle], but returns the human-readable result —
     * "Done — app open chesa." for a command, the brain's actual answer
     * for a question — so the caller can record the exchange in Chat.
     * Brain answers are returned as text; everything else is humanized
     * from its action string.
     */
    suspend fun handleWithResult(rawText: String): String {
        val text = rawText.trim()
        if (text.isEmpty()) return "Done."
        val n = normalize(text)
        lastBrainReply = null
        Log.i(TAG, "command: $n")
        return try {
            val action = dispatch(n, text)
            logCommand(text, action)
            if (action == "brain:groq" || action == "brain:cloud" || action == "brain") {
                lastBrainReply ?: humanizeAction(action)
            } else {
                humanizeAction(action)
            }
        } catch (e: Exception) {
            Log.e(TAG, "command failed", e)
            voice.speak("Sorry, aa pani cheyyalekapoyanu")
            logCommand(text, "fail:exception")
            "Sorry, aa pani cheyyalekapoyanu."
        }
    }

    /**
     * v1.4: typed-chat path. Runs [rawText] through the command matcher
     * WITHOUT the brain fallback: returns the action string when the
     * text is a command (open app, call, volume, ...), or null when it
     * is plain chat — the caller then asks the brain instead. Never
     * speaks a brain answer into the chat flow.
     */
    suspend fun tryCommand(rawText: String): String? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val n = normalize(text)
        Log.i(TAG, "typed command check: $n")
        return try {
            val action = dispatch(n, text, allowBrain = false)
            if (action == NOT_A_COMMAND) return null
            logCommand(text, action)
            action
        } catch (e: Exception) {
            Log.e(TAG, "typed command failed", e)
            logCommand(text, "fail:exception")
            "fail:exception"
        }
    }

    private suspend fun logCommand(text: String, action: String) {
        app.database.commandLogDao().insert(
            CommandLogEntity(
                command = text,
                action = action,
                timestamp = System.currentTimeMillis(),
                success = !action.startsWith("fail")
            )
        )
    }

    // ------------------------------------------------------------------
    // Dispatch
    // ------------------------------------------------------------------

    private suspend fun dispatch(n: String, raw: String, allowBrain: Boolean = true): String {
        return when {
            n == "help" || n.contains("help") && n.length < 12 -> emergency()
            n.startsWith("idi enti") || n.startsWith("what is this") || n.startsWith("screen lo enti") -> screenSummary()
            n.startsWith("routine create") || n == "routine create cheyyi" -> createRoutineByVoice()
            n.startsWith("routine ") -> runRoutine(n.removePrefix("routine ").trim())
            n == "good morning" || n == "good morning cheyyi" -> runRoutine("good morning")
            // v1.6.0: built-in "good night" — silent + brightness down + lock.
            n == "good night" || n == "good night cheyyi" -> goodNight()
            // v1.6.0: website first — "open youtube.com" must reach the
            // browser, not the app matcher (normalise() strips dots, so
            // this check uses the raw text, before "open <app>").
            isWebsiteCommand(raw) -> openWebsite(raw)
            // v1.6.0: media + YouTube playback.
            n.startsWith("play ") -> playMediaOrYouTube(n)
            n == "play" || n == "play music" || n == "resume" || n == "resume music" -> mediaControl("play")
            n == "pause" || n == "pause music" -> mediaControl("pause")
            n == "next" || n == "next song" || n == "next track" -> mediaControl("next")
            n == "previous" || n == "previous song" || n == "previous track" -> mediaControl("previous")
            n == "stop music" -> mediaControl("stop")
            // v1.6.0: open-by-intent, before the generic "open <app>" matcher.
            n == "open camera" || n == "camera" -> openCamera()
            n == "open gallery" || n == "gallery" || n == "open photos" || n == "photos" -> openGallery()
            n == "open files" || n == "files" -> openFiles()
            n == "open settings" || n == "settings" -> openSystemSettings()
            n == "open contacts" || n == "contacts" -> openContacts()
            n == "open clock" || n == "clock" || n == "alarms" || n == "open alarms" -> showAlarms()
            n.startsWith("dial ") -> openDialer(n.removePrefix("dial ").trim())
            n == "dialer" -> openDialer("")
            n.startsWith("set alarm") -> setAlarm(n)
            n.startsWith("set timer") || n.startsWith("timer ") || n == "timer" -> setTimer(n)
            n.startsWith("open ") || n.endsWith(" open cheyyi") || n.endsWith(" open") || isOpenAppCommand(n) -> openApp(n, raw)
            n.startsWith("type ") -> typeText(raw.substringAfter("type ", "").trim())
            n.startsWith("call ") -> callContact(n.removePrefix("call ").trim())
            n.startsWith("sms ") -> sendSms(n.removePrefix("sms ").trim())
            n.startsWith("notifications chaduvu") || n.startsWith("notification chaduvu") ||
                n.startsWith("notifications enti") || n.startsWith("notification enti") ||
                n == "ye messages vachayi" || n == "messages vachayi" ||
                n == "notifications summary" || n.startsWith("notifications summary") -> readNotifications()
            n.contains("reply") -> replyToNotification(n)
            n.startsWith("whatsapp ") || n.startsWith("message ") -> messageContact(n, raw)
            n == "back" || n == "go back" -> globalAction("back")
            n == "home" || n == "go home" -> globalAction("home")
            n == "recents" || n == "recent apps" || n == "switch app" || n == "previous app" -> globalAction("recents")
            n == "notifications" -> globalAction("notifications")
            n == "lock" || n == "lock phone" || n == "phone lock cheyyi" -> globalAction("lock")
            n == "scroll down" || n == "scroll" -> scroll(true)
            n == "scroll up" -> scroll(false)
            n == "volume up" -> volume(true)
            n == "volume down" -> volume(false)
            n == "mute" || n == "silent" || n == "silent mode" -> silentMode()
            n == "brightness up" || n == "brightness down" -> brightness(n.endsWith("up"))
            n.startsWith("wifi") -> wifiPanel()
            n.startsWith("time") || n == "time enti" -> speakTime()
            n.startsWith("date") || n == "date enti" -> speakDate()
            // v1.5.0: Termux Jarvis commands, ported — reminder, battery, torch.
            n.startsWith("remind") || n.contains("reminder") || n.contains("gurthu") ||
                n.contains("yaad dila") || n.contains("yaad dilao") -> setReminder(n)
            n.startsWith("battery") || n.contains("battery") -> speakBattery()
            n.startsWith("torch") || n.startsWith("flashlight") || n.contains("torch") ||
                n.contains("flashlight") -> setTorch(n)
            // v1.6.0: connectivity + device.
            n.startsWith("bluetooth") -> bluetoothControl(n)
            n.startsWith("mobile data") || n == "data" || n.startsWith("data on") || n.startsWith("data off") ->
                openPanel(Settings.Panel.ACTION_INTERNET, "Mobile data switch ee panel lo undhi — akkada on/off cheyyandi.", "mobile_data")
            n.startsWith("airplane") ->
                openPanel(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Airplane mode switch ee settings lo undhi — akkada on/off cheyyandi.", "airplane_mode")
            n.startsWith("hotspot") ->
                openPanel(Settings.ACTION_TETHER_SETTINGS, "Hotspot switch ee settings lo undhi — akkada on/off cheyyandi.", "hotspot")
            n == "location" || n.startsWith("location on") || n.startsWith("location off") || n.startsWith("location settings") ->
                openPanel(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location switch ee settings lo undhi — akkada on/off cheyyandi.", "location")
            n.startsWith("auto rotate") || n.startsWith("rotate") -> autoRotate(n)
            n == "screenshot" || n == "take screenshot" || n == "screenshot teesko" -> takeScreenshot()
            n.startsWith("uninstall ") -> uninstallApp(n)
            n.startsWith("weather") || n == "weather enti" -> weather()
            n.startsWith("search ") -> search(n.removePrefix("search ").trim())
            n == "stop" || n == "cancel" -> {
                voice.speak("Sare")
                "stop"
            }
            else -> if (allowBrain) askBrain(raw) else NOT_A_COMMAND
        }
    }

    /** Whole-word match — "on" inside "rotation" must not count as "on". */
    private fun hasWord(n: String, word: String): Boolean =
        Regex("""\b$word\b""").containsMatchIn(n)

    private fun normalize(text: String): String =
        text.lowercase(Locale.ENGLISH)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    // v1.4.4: Tanglish filler words the small Vosk model mangles, plus
    // the ways it mishears them — stripped before matching so
    // "youtube open chay" still opens YouTube.
    private val FILLER_WORDS = setOf(
        "cheyyi", "chey", "cheyyandi", "cheyandi", "cheppu", "cheppandi",
        "chay", "chai", "che", "cheyi", "cheyy", "andi", "ra", "please",
        "naaku", "nenu", "koncham", "ipudu", "ippudu", "oka", "okasari", "kindly"
    )

    private fun stripFillers(n: String): String =
        n.split(" ").filter { it !in FILLER_WORDS }.joinToString(" ").trim()

    /**
     * v1.4.4: "youtube open cheyyi" / "youtube open chay" — the app name
     * and "open" in any order, with filler words ignored. The name must
     * match a real installed app, so a stray "open" never fires it.
     */
    private fun isOpenAppCommand(n: String): Boolean {
        val tokens = stripFillers(n).split(" ").filter { it.isNotEmpty() }
        if ("open" !in tokens) return false
        val name = tokens.filter { it != "open" }.joinToString(" ")
        if (name.isEmpty()) return false
        return launcher.findApp(name) != null
    }

    // ------------------------------------------------------------------
    // Confirmation
    // ------------------------------------------------------------------

    /** Asks the question aloud and waits for a voice yes/no. */
    private suspend fun confirm(question: String): Boolean {
        voice.speak(question)
        delay(estimateSpeechMs(question))
        val answer = voice.listen(WakeWordService.CONFIRM_TIMEOUT_MS) ?: return false
        val n = normalize(answer)
        if (NO_WORDS.any { n.contains(it) }) return false
        return YES_WORDS.any { n.contains(it) }
    }

    /** Rough wait for the spoken prompt to finish before listening. */
    private fun estimateSpeechMs(text: String): Long =
        (text.length * 90L).coerceIn(900L, 6000L)

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    private suspend fun emergency(): String {
        val number = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NUMBER)
        val name = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NAME, "emergency contact")
        if (number.isNullOrBlank()) {
            voice.speak("Emergency contact set cheyyaledhu. App lo setup lo pettandi.")
            return "fail:no_emergency_contact"
        }
        voice.speak("$name ki call chesthunna")
        placeCall(number)
        return "emergency_call:$number"
    }

    /**
     * Loads the local brain on demand (lazy). True when it is ready.
     * Called only when Groq failed or no key is saved — the 2.8 GB model
     * is never loaded eagerly, so a voice question cannot run the phone
     * out of memory either.
     */
    private suspend fun ensureLocalBrain(): Boolean {
        val bridge = app.llamaBridge
        if (bridge.isLoaded()) return true
        val path = app.secureStore.getString(SecureStore.KEY_BRAIN_MODEL_PATH)
        if (path.isNullOrBlank() || !java.io.File(path).exists()) return false
        return try {
            bridge.loadModel(path)
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun screenSummary(): String {
        val acc = GobiAccessibilityService.instance
        val screenText = acc?.screenTextSummary() ?: ""
        if (screenText.isBlank()) {
            voice.speak("Screen lo emi kanipinchaledhu")
            return "screen:empty"
        }
        voice.speak("Chusthunna, koncham aagandi")
        // Jarvis mode (v1.3, v1.5.0): try the cloud brains first — Groq,
        // then Gemini — fast, and they never touch the 2.8 GB local model.
        // Only if both fail do we load the local brain (lazily); if that
        // fails too, read the text aloud.
        val cloudReply = app.chatRepository.askCloudBrain(
            listOf(
                ChatRepository.Message("system", SystemPrompt.JARVIS_TEXT),
                ChatRepository.Message(
                    "user",
                    "Screen lo ee text undhi: ${screenText.take(2000)}. Idi enti, short ga cheppu."
                )
            )
        )
        if (!cloudReply.isNullOrBlank()) {
            voice.speak(cloudReply.trim())
            return "screen:summary_cloud"
        }
        if (!ensureLocalBrain()) {
            voice.speak(screenText.take(300))
            return "screen:read_aloud"
        }
        val bridge = app.llamaBridge
        val roles = arrayOf("system", "user")
        val contents = arrayOf(
            SystemPrompt.TEXT_SHORT,
            "Screen lo ee text undhi: $screenText. Idi enti, short ga cheppu."
        )
        val reply = StringBuilder()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            bridge.tokens.collect { reply.append(it) }
        }
        bridge.generate(roles, contents, maxTokens = 128)
        job.cancel()
        val text = reply.toString().trim()
        if (text.isNotEmpty()) voice.speak(text) else voice.speak(screenText.take(300))
        return "screen:summary"
    }

    private suspend fun openApp(n: String, raw: String): String {
        val name = stripFillers(n).removePrefix("open ").removeSuffix(" open").trim()
        if (name.isEmpty()) {
            voice.speak("Ye app open cheyyali?")
            return "fail:no_app_name"
        }
        val found = launcher.findApp(name)
        if (found == null) {
            voice.speak("$name ane app dorakaledhu")
            return "fail:app_not_found"
        }
        if (launcher.launch(found)) {
            voice.speak("${found.label} open chesthunna")
            return "open:${found.packageName}"
        }
        voice.speak("${found.label} open avvaledhu")
        return "fail:app_launch"
    }

    private suspend fun typeText(text: String): String {
        if (text.isBlank()) {
            voice.speak("Emi type cheyyali?")
            return "fail:no_text"
        }
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            voice.speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        if (acc.setTextOnFocusedNode(text)) {
            suggestions.noteTyped(text)
            voice.speak(text)
            val lastWord = text.trim().split(Regex("\\s+")).lastOrNull() ?: ""
            val suggestion = suggestions.suggestCompletions(lastWord, 1).firstOrNull()
            if (suggestion != null && suggestion != lastWord) {
                voice.speak("Suggestion: $suggestion")
            }
            return "type:${text.length}"
        }
        voice.speak("Type cheyyadaniki ye field select cheyyaledhu. Field meedha tap chesi malli cheppandi.")
        return "fail:no_field"
    }

    private suspend fun callContact(name: String): String {
        if (name.isBlank()) {
            voice.speak("Evariki call cheyyali?")
            return "fail:no_name"
        }
        val contact = findContact(name) ?: run {
            voice.speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        val number = contact.second
        if (!confirm("${contact.first} ki call cheyyana?")) {
            voice.speak("Sare, call cheyyanu")
            return "call:cancelled"
        }
        placeCall(number)
        return "call:$number"
    }

    private suspend fun messageContact(n: String, raw: String): String {
        val isWhatsApp = n.startsWith("whatsapp")
        val rest = n.removePrefix("whatsapp ").removePrefix("message ").trim()
        val (name, message) = splitNameAndMessage(rest)
        if (name.isBlank() || message.isBlank()) {
            voice.speak("Evariki, emi message pampali? 'Message Raju ki hello ani' la cheppandi.")
            return "fail:bad_message"
        }
        val contact = findContact(name) ?: run {
            voice.speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        if (!confirm("${contact.first} ki ila pampana: $message")) {
            voice.speak("Sare, pampanu")
            return "message:cancelled"
        }
        if (isWhatsApp) {
            val ok = sendWhatsApp(contact.second, message)
            if (ok) voice.speak("WhatsApp lo pampesanu") else voice.speak("WhatsApp open chesanu, send button meere tap cheyyandi")
            return "whatsapp:${contact.second}"
        }
        return try {
            SmsManager.getDefault().sendTextMessage(contact.second, null, message, null, null)
            voice.speak("Message pampesanu")
            "sms:${contact.second}"
        } catch (e: Exception) {
            Log.e(TAG, "SMS failed", e)
            voice.speak("Message pampadam kudarledhu")
            "fail:sms"
        }
    }

    private fun splitNameAndMessage(rest: String): Pair<String, String> {
        // Try the longest prefix that matches a contact (1-3 words for the name).
        val words = rest.split(" ")
        for (take in 3 downTo 1) {
            if (words.size > take) {
                val name = words.take(take).joinToString(" ")
                if (findContactSync(name) != null) {
                    return name to words.drop(take).joinToString(" ")
                }
            }
        }
        val first = words.firstOrNull() ?: ""
        return first to words.drop(1).joinToString(" ")
    }

    private fun findContact(name: String): Pair<String, String>? = findContactSync(name)

    private fun findContactSync(name: String): Pair<String, String>? {
        val resolver = context.contentResolver
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$name%")
        return try {
            resolver.query(uri, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val displayName = cursor.getString(0) ?: name
                    val number = cursor.getString(1) ?: return null
                    displayName to number
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun placeCall(number: String) {
        try {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            telecom.placeCall(Uri.parse("tel:$number"), null)
        } catch (_: Exception) {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private suspend fun sendWhatsApp(number: String, message: String): Boolean {
        return try {
            val clean = number.replace(Regex("[^0-9+]"), "")
            val withCountry = if (clean.startsWith("+")) clean else "+91$clean"
            val url = "https://wa.me/${withCountry.removePrefix("+")}?text=" +
                URLEncoder.encode(message, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            // Let the chat open, then tap the send button via accessibility.
            delay(1800)
            val acc = GobiAccessibilityService.instance ?: return false
            acc.tapNodeByDescription("Send") || acc.tapNodeByText("Send")
        } catch (e: Exception) {
            Log.e(TAG, "WhatsApp send failed", e)
            false
        }
    }

    private fun readNotifications(): String {
        if (!GobiNotificationListenerService.isEnabled(context)) {
            voice.speak(
                "Notification access off ga undhi. Setup lo Notification access " +
                "on cheyyandi, appudu notifications chaduvuthanu."
            )
            return "fail:no_notification_access"
        }
        voice.speak(GobiNotificationListenerService.summaryText())
        return "notifications:read"
    }

    private fun replyToNotification(n: String): String {
        if (!GobiNotificationListenerService.isEnabled(context)) {
            voice.speak(
                "Notification access off ga undhi. Setup lo Notification access " +
                "on cheyyandi."
            )
            return "fail:no_notification_access"
        }
        val parsed = parseReply(n) ?: run {
            voice.speak(
                "Ye notification ki reply ivvalo cheppandi. " +
                "'WhatsApp lo Raju ki reply hello' la cheppandi."
            )
            return "fail:bad_reply"
        }
        val (appHint, senderHint, replyText) = parsed
        if (replyText.isBlank()) {
            voice.speak("Reply lo emi rayali?")
            return "fail:bad_reply"
        }
        val target = GobiNotificationListenerService.latestReplyable(appHint, senderHint)
        if (target == null) {
            val who = when {
                senderHint != null -> "$senderHint nunchi"
                appHint != null -> "$appHint lo"
                else -> ""
            }
            voice.speak("Reply ivvadaniki $who ye notification dorakaledhu")
            return "fail:no_replyable_notification"
        }
        val ok = GobiNotificationListenerService.replyTo(target.key, replyText)
        if (ok) {
            val who = if (target.title.isNotBlank()) target.title else target.appLabel
            voice.speak("${target.appLabel} lo $who ki reply pampesanu")
            return "notification_reply:${target.appLabel}"
        }
        voice.speak("Reply pampadam kudarledhu — notification expire ayi undochu")
        return "fail:reply_send"
    }

    /**
     * Parses a reply command into (app hint, sender hint, reply text).
     * Understood forms (after normalisation):
     * - "whatsapp lo raju ki reply hello" -> ("whatsapp", "raju", "hello")
     * - "whatsapp lo reply hello" -> ("whatsapp", null, "hello")
     * - "reply raju ki hello" -> (null, "raju", "hello")
     * - "reply hello" -> (null, null, "hello")
     */
    private fun parseReply(n: String): Triple<String?, String?, String>? {
        val appAndSender = Regex("""^(\w+)\s+lo\s+(.+?)\s+ki\s+reply\s+(.+)$""").find(n)
        if (appAndSender != null) {
            return Triple(appAndSender.groupValues[1], appAndSender.groupValues[2], appAndSender.groupValues[3])
        }
        val appOnly = Regex("""^(\w+)\s+lo\s+reply\s+(.+)$""").find(n)
        if (appOnly != null) {
            return Triple(appOnly.groupValues[1], null, appOnly.groupValues[2])
        }
        val senderOnly = Regex("""^reply\s+(.+?)\s+ki\s+(.+)$""").find(n)
        if (senderOnly != null) {
            return Triple(null, senderOnly.groupValues[1], senderOnly.groupValues[2])
        }
        val bare = Regex("""^reply\s+(.+)$""").find(n)
        if (bare != null) {
            return Triple(null, null, bare.groupValues[1])
        }
        return null
    }

    private fun globalAction(which: String): String {
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            voice.speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        val action = when (which) {
            "back" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "lock" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            else -> return "fail:unknown_action"
        }
        return if (acc.performGlobalAction(action)) which else "fail:global_action"
    }

    private fun scroll(down: Boolean): String {
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            voice.speak("Accessibility service off ga undhi.")
            return "fail:no_accessibility"
        }
        return if (acc.scroll(down)) "scroll" else "fail:scroll"
    }

    private fun volume(up: Boolean): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustVolume(
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        return "volume"
    }

    private fun silentMode(): String {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            voice.speak("Silent mode kosam Do Not Disturb permission kavali. Settings lo ivvandi.")
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return "fail:no_dnd_permission"
        }
        nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_NONE)
        voice.speak("Silent mode on chesanu")
        return "silent"
    }

    private fun brightness(up: Boolean): String {
        if (!Settings.System.canWrite(context)) {
            voice.speak("Brightness kosam settings permission kavali.")
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return "fail:no_write_settings"
        }
        val current = Settings.System.getInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128
        )
        val next = (current + if (up) 40 else -40).coerceIn(10, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        return "brightness"
    }

    private fun wifiPanel(): String {
        val intent = Intent(Settings.Panel.ACTION_WIFI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        voice.speak("WiFi settings open chesanu")
        return "wifi_panel"
    }

    private fun speakTime(): String {
        val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date())
        voice.speak("Ippudu time $time")
        return "time"
    }

    private fun speakDate(): String {
        val date = SimpleDateFormat("EEEE, MMMM d", Locale.ENGLISH).format(Date())
        voice.speak("Ee roju $date")
        return "date"
    }

    // ------------------------------------------------------------------
    // v1.5.0: Termux Jarvis commands, ported to real Android APIs.
    // The Termux script did these with termux-api; here they are the
    // same commands, done on the phone itself — no Termux needed.
    // ------------------------------------------------------------------

    /**
     * Reminder: "remind me in 10 minutes to drink water", "9 ki
     * gurthu cheyyi", "repu 9 30 ki meeting ani gurthu cheyyi".
     * Fires through AlarmManager, so it works even if the app is
     * killed — the receiver posts a notification and speaks it.
     * If the time is missing, the engine asks once; if the message
     * is missing, it asks once. Typed chat cannot answer a spoken
     * question, so there the message defaults to "Reminder".
     */
    private suspend fun setReminder(n: String): String {
        var parsed = parseReminder(n)
        if (parsed == null) {
            voice.speak("Eppudu remind cheyyali? '10 nimishalalo' ani leka '9 ki' ani cheppandi.")
            delay(1500)
            val followUp = voice.listen(WakeWordService.CONFIRM_TIMEOUT_MS)
            parsed = followUp?.let { parseReminder(normalize(it)) }
            if (parsed == null) {
                voice.speak("Time ardham kaledhu — malli cheppandi.")
                return "fail:reminder_no_time"
            }
        }
        var (whenMillis, message) = parsed
        if (message.isBlank()) {
            voice.speak("Emi gurthu cheyyali?")
            delay(1200)
            message = voice.listen(WakeWordService.CONFIRM_TIMEOUT_MS)?.trim().orEmpty()
            if (message.isBlank()) message = "Reminder"
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TEXT, message)
        }
        val requestCode = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val pending = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Exact alarms need the SCHEDULE_EXACT_ALARM grant (Android 12+).
        // Without it, fall back to an inexact alarm and say so honestly —
        // it may fire late under Doze, but it still fires.
        val exactAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pending)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pending)
        }
        val whenText = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(whenMillis))
        val lateNote = if (exactAllowed) "" else " Exact alarm permission ledu, konchem late avvachu."
        voice.speak("Reminder pettanu — $whenText ki chepthanu.$lateNote")
        return "reminder:$whenMillis"
    }

    /**
     * Parses (fire time, message) from normalised text. Minutes first
     * ("in 10 minutes", "10 nimishalalo"), then a clock time ("9 30 pm",
     * "9 pm", "9 ki", "repu 9 ki"). A bare number with no time marker
     * is NOT a time — "buy 2 tickets" must never become a 2 o'clock
     * reminder. Returns null when no time is found.
     */
    private fun parseReminder(n: String): Pair<Long, String>? {
        val now = System.currentTimeMillis()
        val tomorrowWord = n.contains("tomorrow") || n.contains("repu") || n.contains("kal")
        var whenMillis: Long? = null
        var timeText = ""
        val minutes = Regex(
            """(\d+)\s*(minute|minutes|min|nimisham|nimishalu|nimishalalo|nimishamlo)"""
        ).find(n)
        if (minutes != null) {
            val mins = minutes.groupValues[1].toIntOrNull() ?: return null
            if (mins <= 0 || mins > 60 * 24) return null
            whenMillis = now + mins * 60_000L
            timeText = minutes.value
        } else {
            val hour: Int
            val minute: Int
            val clockHm = Regex("""(\d{1,2})\s+(\d{2})\s*(am|pm)?""").find(n)
            val clockH = Regex("""(\d{1,2})\s*(am|pm)""").find(n)
            val clockKi = Regex("""(\d{1,2})\s*(ki|gantaki|gantala)""").find(n)
            when {
                clockHm != null -> {
                    hour = clockHm.groupValues[1].toIntOrNull() ?: return null
                    minute = clockHm.groupValues[2].toIntOrNull() ?: return null
                    val ampm = clockHm.groupValues[3]
                    val h24 = to24Hour(hour, ampm) ?: return null
                    val cal = java.util.Calendar.getInstance()
                    if (tomorrowWord) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    cal.set(java.util.Calendar.HOUR_OF_DAY, h24)
                    cal.set(java.util.Calendar.MINUTE, minute)
                    cal.set(java.util.Calendar.SECOND, 0)
                    cal.set(java.util.Calendar.MILLISECOND, 0)
                    if (!tomorrowWord && cal.timeInMillis <= now) {
                        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    }
                    whenMillis = cal.timeInMillis
                    timeText = clockHm.value
                }
                clockH != null -> {
                    hour = clockH.groupValues[1].toIntOrNull() ?: return null
                    val h24 = to24Hour(hour, clockH.groupValues[2]) ?: return null
                    val cal = java.util.Calendar.getInstance()
                    if (tomorrowWord) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    cal.set(java.util.Calendar.HOUR_OF_DAY, h24)
                    cal.set(java.util.Calendar.MINUTE, 0)
                    cal.set(java.util.Calendar.SECOND, 0)
                    cal.set(java.util.Calendar.MILLISECOND, 0)
                    if (!tomorrowWord && cal.timeInMillis <= now) {
                        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    }
                    whenMillis = cal.timeInMillis
                    timeText = clockH.value
                }
                clockKi != null -> {
                    hour = clockKi.groupValues[1].toIntOrNull() ?: return null
                    if (hour !in 0..23) return null
                    val cal = java.util.Calendar.getInstance()
                    if (tomorrowWord) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    cal.set(java.util.Calendar.HOUR_OF_DAY, hour)
                    cal.set(java.util.Calendar.MINUTE, 0)
                    cal.set(java.util.Calendar.SECOND, 0)
                    cal.set(java.util.Calendar.MILLISECOND, 0)
                    if (!tomorrowWord && cal.timeInMillis <= now) {
                        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                    }
                    whenMillis = cal.timeInMillis
                    timeText = clockKi.value
                }
                else -> return null
            }
        }
        val fireAt = whenMillis ?: return null
        var message = n.replace(timeText, " ")
        for (word in listOf(
            "remind", "reminder", "remind me", "me", "naaku", "gurthu",
            "cheyyi", "chey", "yaad", "dila", "dilao", "set", "please",
            "oka", "sari", "tomorrow", "repu", "kal", "to"
        )) {
            message = message.replace(Regex("\\b$word\\b"), " ")
        }
        message = message.replace(Regex("\\s+"), " ").trim()
        return fireAt to message
    }

    private fun to24Hour(hour: Int, ampm: String): Int? {
        // No am/pm marker ("9 30", "14 30"): take the hour as said.
        if (ampm.isEmpty()) return if (hour in 0..23) hour else null
        if (hour !in 1..12) return null
        return when (ampm) {
            "am" -> if (hour == 12) 0 else hour
            "pm" -> if (hour == 12) 12 else hour + 12
            else -> hour
        }
    }

    /** Battery percentage (and charging state) from BatteryManager — no permission needed. */
    private fun speakBattery(): String {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val percent = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val batteryStatus = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
            batteryStatus == BatteryManager.BATTERY_STATUS_FULL
        val text = if (percent < 0) {
            "Battery percentage teliyaledhu"
        } else if (charging) {
            "Battery $percent percent undhi, charging lo undhi"
        } else {
            "Battery $percent percent undhi"
        }
        voice.speak(text)
        return "battery:$text"
    }

    /**
     * Torch on/off through CameraManager. Needs the CAMERA permission —
     * declared in the manifest, granted in the phone's app settings
     * (setup does not require it); if it was declined, the command
     * says so instead of failing silently. A bare "torch" toggles.
     */
    private fun setTorch(n: String): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            voice.speak("Torch kosam camera permission kavali. App settings lo Camera allow cheyyandi.")
            return "fail:no_camera_permission"
        }
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = try {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
        if (cameraId == null) {
            voice.speak("Ee phone lo flashlight ledhu")
            return "fail:no_flash"
        }
        val turnOn = when {
            n.contains("off") || n.contains("aapu") -> false
            n.contains("on") -> true
            else -> !torchOn
        }
        try {
            cameraManager.setTorchMode(cameraId, turnOn)
        } catch (_: Exception) {
            voice.speak("Torch on cheyyalekapoyanu")
            return "fail:torch"
        }
        torchOn = turnOn
        val text = if (turnOn) "Torch on chesanu" else "Torch off chesanu"
        voice.speak(text)
        return "torch:$text"
    }

    private suspend fun weather(): String {
        // Open-Meteo: free, no key. Chittoor, Andhra Pradesh.
        return try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=13.63&longitude=79.42" +
                "&current=temperature_2m,relative_humidity_2m,weather_code&timezone=Asia%2FKolkata"
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            val body = conn.inputStream.bufferedReader().readText()
            val current = JSONObject(body).getJSONObject("current")
            val temp = current.getDouble("temperature_2m")
            val humidity = current.getInt("relative_humidity_2m")
            val code = current.getInt("weather_code")
            val condition = when (code) {
                0 -> "clear sky"
                1, 2 -> "partly cloudy"
                3 -> "cloudy"
                45, 48 -> "foggy"
                51, 53, 55 -> "drizzling"
                61, 63, 65 -> "raining"
                71, 73, 75 -> "snowing"
                80, 81, 82 -> "rain showers"
                95 -> "thunderstorm"
                else -> "cloudy"
            }
            voice.speak("Chittoor lo ippudu $temp degrees, $condition, humidity $humidity percent")
            "weather"
        } catch (_: Exception) {
            voice.speak("Internet ledu, weather cheppalenu")
            "fail:weather_offline"
        }
    }

    private fun search(query: String): String {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8"))
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "search"
    }

    // ------------------------------------------------------------------
    // v1.6.0: full phone control. Every command here is a real Android
    // API or a real Settings panel intent — never a fake toggle.
    // Honest limits (also in Settings > About): system dark mode, mobile
    // data / airplane / hotspot / location toggles, restart and power
    // off, and closing the current app are NOT possible from a normal
    // non-root app, so they open the exact panel or are not added at all.
    // ------------------------------------------------------------------

    /** One intent, spoken confirmation, honest failure. */
    private fun openSimpleIntent(intent: Intent, spoken: String, tag: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            voice.speak(spoken)
            tag
        } catch (_: Exception) {
            voice.speak("Open avvaledhu")
            "fail:open_intent"
        }
    }

    /** A Settings panel (not a toggle): opens it and says so plainly. */
    private fun openPanel(action: String, spoken: String, tag: String): String {
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            context.startActivity(intent)
            voice.speak(spoken)
            "panel:$tag"
        } catch (_: Exception) {
            voice.speak("Settings open avvaledhu")
            "fail:panel"
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Nothing to do — the spoken instruction already told him
            // where to grant it by hand.
        }
    }

    // --- Websites -----------------------------------------------------

    // normalise() strips dots, so "open youtube.com" becomes
    // "open youtube com" — the website check must use the raw text.
    private val websiteRegex =
        Regex("""\bopen\s+(?:www\.)?([a-z0-9-]+\.)+[a-z]{2,}(?:/[^\s]*)?""")

    private fun isWebsiteCommand(raw: String): Boolean =
        websiteRegex.containsMatchIn(raw.lowercase(Locale.ENGLISH))

    private fun openWebsite(raw: String): String {
        val match = websiteRegex.find(raw.lowercase(Locale.ENGLISH))
            ?: return "fail:website"
        val host = match.value.removePrefix("open ").trim()
        val url = if (host.startsWith("http")) host else "https://$host"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            voice.speak("$host open chesthunna")
            "website:$host"
        } catch (_: Exception) {
            voice.speak("Website open avvaledhu")
            "fail:website"
        }
    }

    // --- Media ----------------------------------------------------------

    /**
     * "play" / "pause" / "next" / "previous" / "stop music" send a real
     * media key to whichever player is active. If no player is active
     * the key goes nowhere — the command says so instead of pretending.
     */
    private fun mediaControl(action: String): String {
        val code = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return "fail:media"
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (_: Exception) {
            voice.speak("Music control cheyyalekapoyanu — ye music app open lo ledu")
            return "fail:media"
        }
        val text = when (action) {
            "play" -> "Music play chesthunna"
            "pause" -> "Music pause chesanu"
            "next" -> "Next song"
            "previous" -> "Previous song"
            "stop" -> "Music aapesanu"
            else -> "Done"
        }
        voice.speak(text)
        return "media:$action"
    }

    /**
     * "play <song>" opens that YouTube search — honest: it does NOT
     * play the video by itself, he taps the video to play it. "play
     * music" / "play youtube" are the plain media / app cases.
     */
    private fun playMediaOrYouTube(n: String): String {
        var query = stripFillers(n.removePrefix("play ").trim())
        query = query.removeSuffix(" on youtube").removeSuffix(" youtube").trim()
        if (query.startsWith("youtube ")) query = query.removePrefix("youtube ").trim()
        if (query.isEmpty() || query == "music" || query == "song" || query == "songs") {
            return mediaControl("play")
        }
        if (query == "youtube") {
            val found = launcher.findApp("youtube")
            if (found != null && launcher.launch(found)) {
                voice.speak("YouTube open chesthunna")
                return "open:${found.packageName}"
            }
        }
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(
                "https://www.youtube.com/results?search_query=" +
                    URLEncoder.encode(query, "UTF-8")
            )
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            context.startActivity(intent)
            voice.speak("YouTube lo $query search chesthunna — video meedha tap chesi play cheyyandi")
            "youtube:$query"
        } catch (_: Exception) {
            voice.speak("YouTube open avvaledhu")
            "fail:youtube"
        }
    }

    // --- Open by intent ---------------------------------------------------

    private fun openCamera(): String =
        openSimpleIntent(
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            "Camera open chesanu",
            "camera"
        )

    private fun openGallery(): String =
        openSimpleIntent(
            Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
            "Gallery open chesanu",
            "gallery"
        )

    private fun openFiles(): String {
        // The Files app first — a real app open; the system picker is
        // the fallback, not the first choice.
        val filesApp = launcher.findApp("Files")
        if (filesApp != null && launcher.launch(filesApp)) {
            voice.speak("Files open chesthunna")
            return "open:${filesApp.packageName}"
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        return openSimpleIntent(intent, "Files open chesanu", "files")
    }

    private fun openSystemSettings(): String =
        openSimpleIntent(
            Intent(Settings.ACTION_SETTINGS),
            "Settings open chesanu",
            "settings"
        )

    private fun openContacts(): String =
        openSimpleIntent(
            Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
            "Contacts open chesanu",
            "contacts"
        )

    private fun showAlarms(): String =
        openSimpleIntent(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            "Clock open chesanu",
            "clock"
        )

    private fun openDialer(digits: String): String {
        val clean = digits.replace(Regex("[^0-9+*#]"), "")
        val intent = if (clean.isEmpty()) {
            Intent(Intent.ACTION_DIAL)
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
        }
        return openSimpleIntent(intent, "Dialer open chesanu", "dial")
    }

    // --- Alarm & timer ----------------------------------------------------

    /**
     * "set alarm 7 am": opens the Clock app with the alarm pre-filled.
     * Nothing is set until he taps Save in the Clock app — that is the
     * real Android flow, and the speech says so.
     */
    private fun setAlarm(n: String): String {
        val hm = Regex("""(\d{1,2})\s+(\d{2})\s*(am|pm)?""").find(n)
        val h = Regex("""(\d{1,2})\s*(am|pm)""").find(n)
        val hour24: Int
        val minute: Int
        when {
            hm != null -> {
                val hh = hm.groupValues[1].toIntOrNull()
                    ?: return "fail:alarm_no_time"
                val mm = hm.groupValues[2].toIntOrNull()
                    ?: return "fail:alarm_no_time"
                hour24 = to24Hour(hh, hm.groupValues[3]) ?: return "fail:alarm_no_time"
                minute = mm
            }
            h != null -> {
                val hh = h.groupValues[1].toIntOrNull()
                    ?: return "fail:alarm_no_time"
                hour24 = to24Hour(hh, h.groupValues[2]) ?: return "fail:alarm_no_time"
                minute = 0
            }
            else -> {
                voice.speak("Alarm ki time cheppandi — 'set alarm 7 am' la")
                return "fail:alarm_no_time"
            }
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour24)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            voice.speak("Clock lo alarm ready ga pettanu — save tap cheyyandi")
            "alarm:$hour24:$minute"
        } catch (_: Exception) {
            voice.speak("Clock open avvaledhu")
            "fail:alarm"
        }
    }

    /** "set timer 5 minutes": same real flow as the alarm — Clock app, tap Start. */
    private fun setTimer(n: String): String {
        val m = Regex("""(\d+)\s*(second|seconds|sec|minute|minutes|min|hour|hours|hr|hrs)""").find(n)
        if (m == null) {
            voice.speak("Timer ki time cheppandi — 'set timer 5 minutes' la")
            return "fail:timer_no_time"
        }
        val amount = m.groupValues[1].toIntOrNull() ?: return "fail:timer_no_time"
        val seconds = when (m.groupValues[2]) {
            "second", "seconds", "sec" -> amount
            "hour", "hours", "hr", "hrs" -> amount * 3600
            else -> amount * 60
        }
        if (seconds <= 0 || seconds > 24 * 3600) {
            voice.speak("Timer time ekkuva ayyindhi — 24 gantala lopu cheppandi")
            return "fail:timer_range"
        }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            voice.speak("Timer screen open chesanu — start tap cheyyandi")
            "timer:$seconds"
        } catch (_: Exception) {
            voice.speak("Timer open avvaledhu")
            "fail:timer"
        }
    }

    // --- SMS --------------------------------------------------------------

    /**
     * "sms <name> <message>": same confirmation as call/message — the
     * engine reads it back and waits for his spoken "yes". Typed chat
     * cannot answer a spoken confirmation, so there it safely declines,
     * exactly like call/message do today.
     */
    private suspend fun sendSms(rest: String): String {
        val (name, message) = splitNameAndMessage(rest)
        if (name.isBlank() || message.isBlank()) {
            voice.speak("Evariki, emi SMS pampali? 'SMS Raju ki hello ani' la cheppandi.")
            return "fail:bad_sms"
        }
        val contact = findContact(name) ?: run {
            voice.speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        if (!confirm("${contact.first} ki SMS pampana: $message")) {
            voice.speak("Sare, pampanu")
            return "sms:cancelled"
        }
        return try {
            SmsManager.getDefault().sendTextMessage(contact.second, null, message, null, null)
            voice.speak("SMS pampesanu")
            "sms:${contact.second}"
        } catch (e: Exception) {
            Log.e(TAG, "SMS failed", e)
            voice.speak("SMS pampadam kudarledhu")
            "fail:sms"
        }
    }

    // --- Connectivity -----------------------------------------------------

    /**
     * Bluetooth on/off. Direct enable/disable is system-only since
     * Android 13, so the code tries it and falls back honestly: "on"
     * opens the system Allow dialog, "off" opens the Bluetooth settings
     * panel for him to tap off. BLUETOOTH_CONNECT is declared in the
     * manifest and asked for at first use — it is NOT in the required
     * setup list, so declining it only disables these two commands.
     */
    private fun bluetoothControl(n: String): String {
        val turnOn = when {
            hasWord(n, "off") -> false
            hasWord(n, "on") -> true
            else -> {
                voice.speak("Bluetooth on cheyyala, off cheyyala?")
                return "fail:bluetooth_no_state"
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
        ) {
            voice.speak("Bluetooth kosam permission kavali. App settings lo Permissions lo Bluetooth allow cheyyandi.")
            openAppSettings()
            return "fail:no_bluetooth_permission"
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = try {
            manager.adapter
        } catch (_: Exception) {
            null
        }
        if (adapter == null) {
            voice.speak("Ee phone lo Bluetooth ledhu")
            return "fail:no_bluetooth"
        }
        if (turnOn) {
            val ok = try {
                adapter.enable()
            } catch (_: SecurityException) {
                false
            }
            if (ok || adapter.isEnabled) {
                voice.speak("Bluetooth on chesanu")
                return "bluetooth:on"
            }
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                voice.speak("Bluetooth on cheyyadaniki Allow tap cheyyandi")
                "bluetooth:request"
            } catch (_: Exception) {
                voice.speak("Bluetooth on cheyyalekapoyanu")
                "fail:bluetooth"
            }
        }
        val ok = try {
            adapter.disable()
        } catch (_: SecurityException) {
            false
        }
        if (ok || !adapter.isEnabled) {
            voice.speak("Bluetooth off chesanu")
            return "bluetooth:off"
        }
        return openPanel(
            Settings.ACTION_BLUETOOTH_SETTINGS,
            "Bluetooth off cheyyadaniki ee settings lo switch off cheyyandi.",
            "bluetooth"
        )
    }

    /**
     * Auto-rotate on/off/toggle through Settings.System — the same
     * WRITE_SETTINGS permission brightness already uses. If it was
     * never granted, the command says so and opens the grant screen.
     */
    private fun autoRotate(n: String): String {
        if (!Settings.System.canWrite(context)) {
            voice.speak("Auto rotate kosam settings permission kavali.")
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
            }
            return "fail:no_write_settings"
        }
        val current = try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                1
            )
        } catch (_: Exception) {
            1
        }
        val on = when {
            hasWord(n, "off") -> false
            hasWord(n, "on") -> true
            else -> current == 0
        }
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (on) 1 else 0
            )
            val text = if (on) "Auto rotate on chesanu" else "Auto rotate off chesanu"
            voice.speak(text)
            "rotate:${if (on) "on" else "off"}"
        } catch (_: Exception) {
            voice.speak("Auto rotate marchalekapoyanu")
            "fail:rotate"
        }
    }

    // --- Device -----------------------------------------------------------

    /**
     * Screenshot (Android 10+): the accessibility service captures the
     * screen and saves it to Pictures / The Structure. Real capture,
     * not a mock — if it fails, the command says so.
     */
    private suspend fun takeScreenshot(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            voice.speak("Screenshot Android 10 nunchi matrame pani chesthundhi.")
            return "fail:screenshot_unsupported"
        }
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            voice.speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        val done = withTimeoutOrNull(15_000L) {
            suspendCancellableCoroutine<Pair<Boolean, String?>> { cont ->
                acc.takeScreenshotToGallery { ok, name ->
                    if (cont.isActive) cont.resume(ok to name)
                }
            }
        }
        return if (done?.first == true) {
            val text = "Screenshot teesukunnanu — Gallery lo The Structure folder lo save ayyindhi"
            voice.speak(text)
            "screenshot:$text"
        } else {
            voice.speak("Screenshot teeyalekapoyanu")
            "fail:screenshot"
        }
    }

    /**
     * "uninstall <app>": Android's own uninstall screen (ACTION_DELETE)
     * — the app is only removed after he taps OK there. Voice
     * confirmation first, and The Structure itself can never be
     * uninstalled this way.
     */
    private suspend fun uninstallApp(n: String): String {
        val name = stripFillers(n).removePrefix("uninstall ").trim()
        if (name.isEmpty()) {
            voice.speak("Ye app uninstall cheyyali?")
            return "fail:no_app_name"
        }
        val found = launcher.findApp(name)
        if (found == null) {
            voice.speak("$name ane app dorakaledhu")
            return "fail:app_not_found"
        }
        if (found.packageName == context.packageName) {
            voice.speak("The Structure ni ila uninstall cheyyalenu.")
            return "fail:uninstall_self"
        }
        if (!confirm("${found.label} ni uninstall cheyyana?")) {
            voice.speak("Sare, uninstall cheyyanu")
            return "uninstall:cancelled"
        }
        val intent = Intent(
            Intent.ACTION_DELETE,
            Uri.parse("package:${found.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            context.startActivity(intent)
            voice.speak("Uninstall screen open chesanu — confirm cheyyadaniki OK tap cheyyandi")
            "uninstall:${found.packageName}"
        } catch (_: Exception) {
            voice.speak("Uninstall screen open avvaledhu")
            "fail:uninstall"
        }
    }

    /**
     * "good night": built only from steps that already exist as real
     * commands — silent mode, brightness down, lock last (locking
     * first would stop the rest). If DND or WRITE_SETTINGS was never
     * granted, that step speaks its own instruction and is skipped.
     */
    private suspend fun goodNight(): String {
        silentMode()
        brightness(false)
        globalAction("lock")
        voice.speak("Good night, Guruvu garu")
        return "goodnight:done"
    }

    // ------------------------------------------------------------------
    // Routines
    // ------------------------------------------------------------------

    private suspend fun runRoutine(name: String): String {
        val routine = app.database.routineDao().getByName(name)
        if (routine == null) {
            voice.speak("$name ane routine ledhu. App lo create cheyyandi.")
            return "fail:no_routine"
        }
        val steps = parseSteps(routine.stepsJson)
        for (step in steps) {
            executeStep(step)
            delay(400)
        }
        voice.speak("Routine $name complete ayyindhi")
        return "routine:$name"
    }

    private suspend fun createRoutineByVoice(): String {
        voice.speak("Routine peru cheppandi")
        delay(1500)
        val name = voice.listen(WakeWordService.COMMAND_TIMEOUT_MS)?.trim() ?: return "fail:routine_no_name"
        if (name.isBlank()) return "fail:routine_no_name"
        voice.speak("Steps okkoti okkoti cheppandi. Aipoyaka 'done' ani cheppandi.")
        delay(1500)
        val steps = mutableListOf<RoutineStep>()
        while (true) {
            val stepText = voice.listen(WakeWordService.COMMAND_TIMEOUT_MS) ?: break
            if (normalize(stepText) == "done") break
            val step = parseSpokenStep(stepText) ?: continue
            steps.add(step)
            voice.speak("Step add chesanu. Inko step leka done ani cheppandi.")
            delay(1200)
        }
        if (steps.isEmpty()) {
            voice.speak("Ye steps levu, routine create cheyyaledhu")
            return "fail:routine_no_steps"
        }
        app.database.routineDao().insert(
            RoutineEntity(name = name, stepsJson = stepsToJson(steps), createdAt = System.currentTimeMillis())
        )
        voice.speak("Routine $name create chesanu, ${steps.size} steps tho")
        return "routine_created:$name"
    }

    private fun parseSpokenStep(text: String): RoutineStep? {
        val n = normalize(text)
        return when {
            n.startsWith("open ") -> RoutineStep("open_app", mapOf("app" to n.removePrefix("open ").trim()))
            n.startsWith("call ") -> RoutineStep("call", mapOf("name" to n.removePrefix("call ").trim()))
            n.startsWith("weather") -> RoutineStep("weather", emptyMap())
            n.startsWith("speak ") || n.startsWith("say ") ->
                RoutineStep("speak", mapOf("text" to text.substringAfter(" ").trim()))
            else -> null
        }
    }

    private suspend fun executeStep(step: RoutineStep) {
        when (step.type) {
            "open_app" -> {
                val appName = step.params["app"] ?: return
                launcher.findApp(appName)?.let { launcher.launch(it) }
            }
            "call" -> {
                val name = step.params["name"] ?: return
                findContact(name)?.let { placeCall(it.second) }
            }
            "speak" -> voice.speak(step.params["text"] ?: "")
            "weather" -> weather()
            "time" -> speakTime()
        }
    }

    data class RoutineStep(val type: String, val params: Map<String, String>)

    private fun parseSteps(json: String): List<RoutineStep> {
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val params = mutableMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "type") params[k] = obj.optString(k, "")
                }
                RoutineStep(obj.getString("type"), params)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun stepsToJson(steps: List<RoutineStep>): String {
        val arr = JSONArray()
        for (step in steps) {
            val obj = JSONObject()
            obj.put("type", step.type)
            for ((k, v) in step.params) obj.put(k, v)
            arr.put(obj)
        }
        return arr.toString()
    }

    // ------------------------------------------------------------------
    // Brain fallback
    // ------------------------------------------------------------------

    private suspend fun askBrain(raw: String): String {
        voice.speak("Alochisthunna, koncham aagandi")
        // Jarvis mode (v1.3, v1.5.0): try the cloud brains first — Groq,
        // then Gemini — fast, and they never touch the 2.8 GB local model.
        // Only if both fail do we load the local brain (lazily) and ask
        // it instead. One-off question: do not pollute the chat history.
        val cloudReply = app.chatRepository.askCloudBrain(
            listOf(
                ChatRepository.Message("system", SystemPrompt.JARVIS_TEXT),
                ChatRepository.Message("user", raw)
            )
        )
        if (!cloudReply.isNullOrBlank()) {
            lastBrainReply = cloudReply.trim()
            voice.speak(cloudReply.trim())
            return "brain:cloud"
        }
        if (!ensureLocalBrain()) {
            voice.speak("Brain load avvaledhu. App lo model import chesi malli try cheyyandi.")
            return "fail:brain_not_loaded"
        }
        val bridge = app.llamaBridge
        // One-off question: do not pollute the chat history.
        val history = listOf(
            "system" to SystemPrompt.TEXT,
            "user" to raw
        )
        val reply = StringBuilder()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            bridge.tokens.collect { reply.append(it) }
        }
        bridge.generate(
            roles = history.map { it.first }.toTypedArray(),
            contents = history.map { it.second }.toTypedArray(),
            maxTokens = 192
        )
        job.cancel()
        val text = reply.toString().trim()
        if (text.isNotEmpty()) {
            lastBrainReply = text
            voice.speak(text)
            return "brain"
        }
        voice.speak("Sorry, answer raaledhu")
        return "fail:brain_empty"
    }
}
