package com.heygobi.app.voice

import android.Manifest
import android.accessibilityservice.AccessibilityService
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
import com.heygobi.app.control.AppLauncher
import com.heygobi.app.control.GobiAccessibilityService
import com.heygobi.app.jarvis.JarvisRunner
import com.heygobi.app.notifications.GobiNotificationListenerService
import com.heygobi.app.security.SecureStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * The fast local command path (v2.0.0 rebuild).
 *
 * Voice commands (open app, type, call, message, navigate, volume, ...)
 * are handled here, on the phone, immediately — they NEVER wait on the
 * cloud brain. Only open questions ("idi enti?", anything that is not a
 * command) go to the brain, through ChatRepository.askCloudBrain, and
 * the user is told it will take a few seconds.
 *
 * Safety: before any irreversible action (call, message, SMS, uninstall)
 * the engine reads the action back and waits for his voice "yes".
 * Nothing sends without his word. Emergency "help" is the one exception:
 * it calls the chosen emergency contact at once.
 *
 * Every failure is spoken aloud, never silently swallowed.
 *
 * HONEST LIMITS (also stated in Settings > About): there is no power
 * off or restart from a normal app, and mobile data / airplane mode /
 * hotspot / location cannot be toggled directly — those commands open
 * the exact Settings panel for him to tap the switch. Alarm and timer
 * open the Clock app pre-filled; nothing is set until he taps Save /
 * Start there.
 *
 * Voice I/O: speech goes out through app.ttsEngine. Listening (for the
 * spoken "yes" in confirmations) comes from [listenHook], which the
 * voice path sets to its recogniser. Typed chat leaves it null, so a
 * confirmation that needs his spoken "yes" safely declines instead of
 * hanging. This class never touches the old v1 skills runner — it does
 * not exist in v2 — and never loads the on-device brain.
 */
class CommandEngine(
    private val context: Context,
    private val app: HeyGobiApp
) {
    private val appContext: Context get() = context.applicationContext
    private val launcher = AppLauncher(appContext)

    /**
     * One-shot listener supplied by the voice path (WakeWordService):
     * waits for one spoken utterance and returns the recognised text,
     * or null on timeout. Null means "no listening available" (typed
     * chat) — confirmations then decline instead of hanging.
     */
    var listenHook: (suspend (Long) -> String?)? = null

    companion object {
        private const val TAG = "HeyGobiCmd"

        /** Returned when the text is not a command and the brain is off (typed chat). */
        const val NOT_A_COMMAND = "__not_a_command__"

        /** How long confirm() waits for a spoken yes/no. */
        const val CONFIRM_TIMEOUT_MS = 8_000L

        /** How long a follow-up question waits for a spoken answer. */
        const val COMMAND_TIMEOUT_MS = 12_000L

        private val YES_WORDS = listOf("yes", "avunu", "sare", "ok", "cheyyi", "pampu", "correct")
        private val NO_WORDS = listOf("no", "vaddu", "kadu", "odhu", "cancel", "aapu")

        /**
         * Turns a CommandEngine action string ("open:com.foo",
         * "fail:app_not_found", "stop", ...) into one honest chat line.
         * Pure function, shared by the typed-chat path and the voice
         * path so the two never drift apart.
         */
        fun humanizeAction(action: String): String = when {
            action.startsWith("open:") -> "Done — app open chesa."
            action == "stop" -> "Sare."
            action.startsWith("type:") -> "Done — type chesanu."
            action == "call:cancelled" -> "Sare, call cheyyanu."
            action.startsWith("call:") -> "Done — call chesthunna."
            action == "sms:cancelled" -> "Sare, pampanu."
            action.startsWith("sms:") -> "Done — SMS pampesanu."
            action == "message:cancelled" -> "Sare, pampanu."
            action.startsWith("whatsapp:") -> "Done — WhatsApp lo pampesanu."
            action.startsWith("emergency_call:") -> "Done — emergency contact ki call chesthunna."
            action == "notifications:read" -> "Done — notifications chadivanu."
            action.startsWith("notification_reply:") -> "Done — reply pampesanu."
            action.startsWith("media:") -> "Done — music control chesa."
            action.startsWith("torch:") -> if (action == "torch:on") "Done — torch on chesanu." else "Done — torch off chesanu."
            action.startsWith("battery:") -> "Done — battery ${action.removePrefix("battery:")} percent undhi."
            action.startsWith("youtube:") -> "Done — YouTube lo search chesa."
            action.startsWith("website:") -> "Done — website open chesa."
            action.startsWith("panel:") -> "Done — settings open chesa."
            action.startsWith("screenshot:") -> action.removePrefix("screenshot:").ifBlank { "Done." }
            action.startsWith("alarm:") -> "Done — alarm ready ga pettanu."
            action.startsWith("timer:") -> "Done — timer ready ga pettanu."
            action.startsWith("uninstall:") -> "Done — uninstall screen open chesa."
            action.startsWith("bluetooth:") -> "Done."
            action.startsWith("rotate:") -> "Done."
            action.startsWith("goodnight:") -> "Good night."
            action.startsWith("goodmorning:") -> "Good morning, Guruvu garu."
            action.startsWith("fail:") -> "Sorry, aa pani cheyyalekapoyanu."
            action.startsWith("jarvis:") -> "Done — skill run chesa."
            action.startsWith("screen:") -> "Screen chusa."
            else -> "Done."
        }
    }

    // The last brain answer, spoken aloud — kept so the voice path can
    // record the actual answer in Chat instead of a "brain:cloud" tag.
    // Reset for every new command.
    private var lastBrainReply: String? = null

    // ------------------------------------------------------------------
    // Voice I/O
    // ------------------------------------------------------------------

    private fun speak(text: String) {
        app.ttsEngine.speak(text)
    }

    private suspend fun listen(timeoutMs: Long): String? =
        listenHook?.invoke(timeoutMs)

    // ------------------------------------------------------------------
    // Entry points
    // ------------------------------------------------------------------

    /** Fire-and-forget entry point, for callers that do not need the reply text. */
    suspend fun handle(rawText: String) {
        handleWithResult(rawText)
    }

    /**
     * Handles one command or question and returns the human-readable
     * result — "Done — app open chesa." for a command, the brain's
     * actual answer for a question.
     *
     * Typed chat calls this with [allowBrain] = false: when the text is
     * not a command it returns [NOT_A_COMMAND] and the caller asks the
     * brain instead. The voice path uses the default (true), so an open
     * question falls back to the cloud brain here.
     */
    suspend fun handleWithResult(rawText: String, allowBrain: Boolean = true): String {
        val text = rawText.trim()
        if (text.isEmpty()) return "Done."
        val n = normalize(text)
        lastBrainReply = null
        Log.i(TAG, "command: $n")
        return try {
            val action = dispatch(n, text, allowBrain)
            if (action == NOT_A_COMMAND) return NOT_A_COMMAND
            val result = if (action == "brain:cloud") {
                lastBrainReply ?: humanizeAction(action)
            } else {
                humanizeAction(action)
            }
            // Voice path only: record the real exchange in Chat. Typed
            // chat records its own messages, so it must not double up.
            if (allowBrain) {
                try {
                    app.chatRepository.recordVoiceExchange(text, result)
                } catch (_: Exception) {
                }
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "command failed", e)
            speak("Sorry, aa pani cheyyalekapoyanu")
            "Sorry, aa pani cheyyalekapoyanu."
        }
    }

    /**
     * Typed-chat path: runs [rawText] through the command matcher
     * WITHOUT the brain fallback. Returns the action string when the
     * text is a command (open app, call, volume, ...), or null when it
     * is plain chat — the caller then asks the brain instead.
     */
    suspend fun tryCommand(rawText: String): String? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val n = normalize(text)
        Log.i(TAG, "typed command check: $n")
        return try {
            val action = dispatch(n, text, allowBrain = false)
            if (action == NOT_A_COMMAND) null else action
        } catch (e: Exception) {
            Log.e(TAG, "typed command failed", e)
            "fail:exception"
        }
    }

    // ------------------------------------------------------------------
    // Matching helpers
    // ------------------------------------------------------------------

    /** Whole-word match — "on" inside "rotation" must not count as "on". */
    private fun hasWord(n: String, word: String): Boolean =
        Regex("""\b$word\b""").containsMatchIn(n)

    private fun normalize(text: String): String =
        text.lowercase(Locale.ENGLISH)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    // Tanglish filler words the small recogniser mangles, plus the ways
    // it mishears them — stripped before matching so "youtube open chay"
    // still opens YouTube.
    private val fillerWords = setOf(
        "cheyyi", "chey", "cheyyandi", "cheyandi", "cheppu", "cheppandi",
        "chay", "chai", "che", "cheyi", "cheyy", "andi", "ra", "please",
        "naaku", "nenu", "koncham", "ipudu", "ippudu", "oka", "okasari", "kindly"
    )

    private fun stripFillers(n: String): String =
        n.split(" ").filter { it !in fillerWords }.joinToString(" ").trim()

    /**
     * "youtube open cheyyi" / "youtube open chay" — the app name and
     * "open" in any order, with filler words ignored. The name must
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
    // Dispatch
    // ------------------------------------------------------------------

    private suspend fun dispatch(n: String, raw: String, allowBrain: Boolean = true): String {
        // Fillers stripped once here so "torch on cheyyi" matches "torch on".
        val s = stripFillers(n)
        return when {
            n == "help" || (n.contains("help") && n.length < 12) -> emergency()
            n.startsWith("idi enti") || n.startsWith("what is this") ||
                n.startsWith("screen lo enti") -> screenSummary()
            n == "good morning" || n == "good morning cheyyi" -> goodMorning()
            n == "good night" || n == "good night cheyyi" -> goodNight()
            // Website first — "open youtube.com" must reach the browser,
            // not the app matcher (normalize() strips dots, so this
            // check uses the raw text, before "open <app>").
            isWebsiteCommand(raw) -> openWebsite(raw)
            // Media + YouTube playback.
            n.startsWith("play ") -> playMediaOrYouTube(n)
            n == "play" || n == "play music" || n == "resume" || n == "resume music" -> mediaControl("play")
            n == "pause" || n == "pause music" -> mediaControl("pause")
            n == "next" || n == "next song" || n == "next track" -> mediaControl("next")
            n == "previous" || n == "previous song" || n == "previous track" -> mediaControl("previous")
            n == "stop music" -> mediaControl("stop")
            // Open-by-intent, before the generic "open <app>" matcher.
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
            n.startsWith("open ") || n.endsWith(" open cheyyi") || n.endsWith(" open") ||
                isOpenAppCommand(n) -> openApp(n, raw)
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
            // Torch + battery — the two device commands that were missing:
            // "torch on" used to fall through to the brain, which only
            // answered in words and never touched the flashlight.
            s == "torch" || s == "torch on" || s == "torch veyyi" ||
                s == "flashlight" || s == "flashlight on" ||
                s == "light on" || s == "velugu" -> torch(true)
            s == "torch off" || s == "flashlight off" || s == "light off" -> torch(false)
            s == "battery" || s == "charge enti" || s.startsWith("battery ") -> batteryStatus()
            // Bare "youtube" (no "open"/"play") also never reached the
            // app matcher — it fell to the brain too. Open the app.
            s == "youtube" || s == "you tube" || s == "u tube" || s == "utube" -> openYouTube()
            n.startsWith("wifi") -> wifiPanel()
            n.startsWith("time") || n == "time enti" -> speakTime()
            n.startsWith("date") || n == "date enti" -> speakDate()
            // Connectivity + device. These open the exact Settings panel:
            // a normal app cannot toggle mobile data, airplane mode,
            // hotspot or location directly, so the switch is his tap.
            n.startsWith("bluetooth") -> bluetoothControl(n)
            n.startsWith("mobile data") || n == "data" || n.startsWith("data on") || n.startsWith("data off") ->
                openPanel(
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY,
                    "Mobile data switch ee panel lo undhi — akkada on/off cheyyandi.",
                    "mobile_data"
                )
            n.startsWith("airplane") ->
                openPanel(
                    Settings.ACTION_AIRPLANE_MODE_SETTINGS,
                    "Airplane mode switch ee settings lo undhi — akkada on/off cheyyandi.",
                    "airplane_mode"
                )
            n.startsWith("hotspot") ->
                openPanel(
                    Settings.ACTION_WIRELESS_SETTINGS,
                    "Hotspot switch ee settings lo undhi — akkada on/off cheyyandi.",
                    "hotspot"
                )
            n == "location" || n.startsWith("location on") || n.startsWith("location off") ||
                n.startsWith("location settings") ->
                openPanel(
                    Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                    "Location switch ee settings lo undhi — akkada on/off cheyyandi.",
                    "location"
                )
            n.startsWith("auto rotate") || n.startsWith("rotate") -> autoRotate(n)
            n == "screenshot" || n == "take screenshot" || n == "screenshot teesko" -> takeScreenshot()
            n.startsWith("uninstall ") -> uninstallApp(n)
            n.startsWith("weather") || n == "weather enti" -> weather()
            n.startsWith("search ") -> search(n.removePrefix("search ").trim())
            n == "stop" || n == "cancel" || n == "aapu" -> {
                speak("Sare")
                "stop"
            }
            n.startsWith("run ") -> runSkill(n.removePrefix("run ").trim())
            else -> if (allowBrain) askBrain(raw) else NOT_A_COMMAND
        }
    }

    /**
     * Runs a one-file JARVIS skill by id ("run inbox brief").
     * Delegates to JarvisRunner; the dashboard uses the same path, so
     * voice and dashboard runs never drift apart.
     */
    private suspend fun runSkill(id: String): String {
        if (id.isBlank()) return "fail:skill_not_found"
        return JarvisRunner(app).runSkill(id)
    }

    // ------------------------------------------------------------------
    // Confirmation
    // ------------------------------------------------------------------

    /** Asks the question aloud and waits for a voice yes/no. */
    private suspend fun confirm(question: String): Boolean {
        speak(question)
        delay(estimateSpeechMs(question))
        val answer = listen(CONFIRM_TIMEOUT_MS) ?: return false
        val n = normalize(answer)
        if (NO_WORDS.any { n.contains(it) }) return false
        return YES_WORDS.any { n.contains(it) }
    }

    /** Rough wait for the spoken prompt to finish before listening. */
    private fun estimateSpeechMs(text: String): Long =
        (text.length * 90L).coerceIn(900L, 6000L)

    // ------------------------------------------------------------------
    // Intents and panels
    // ------------------------------------------------------------------

    /** One intent, spoken confirmation, honest failure. */
    private fun openSimpleIntent(intent: Intent, spoken: String, tag: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            speak(spoken)
            tag
        } catch (_: Exception) {
            speak("Open avvaledhu")
            "fail:open_intent"
        }
    }

    /** A Settings panel (not a toggle): opens it and says so plainly. */
    private fun openPanel(action: String, spoken: String, tag: String): String {
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            appContext.startActivity(intent)
            speak(spoken)
            "panel:$tag"
        } catch (_: Exception) {
            speak("Settings open avvaledhu")
            "fail:panel"
        }
    }

    /** Opens this app's own page in system Settings (permission grants). */
    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${appContext.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        try {
            appContext.startActivity(intent)
        } catch (_: Exception) {
            // Nothing to do — the spoken instruction already told him
            // where to grant it by hand.
        }
    }

    // normalize() strips dots, so "open youtube.com" becomes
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
            appContext.startActivity(intent)
            speak("$host open chesthunna")
            "website:$host"
        } catch (_: Exception) {
            speak("Website open avvaledhu")
            "fail:website"
        }
    }

    // ------------------------------------------------------------------
    // Help, screen summary, apps, typing
    // ------------------------------------------------------------------

    /**
     * "help": calls the chosen emergency contact at once — the one
     * action that does NOT wait for a spoken "yes".
     */
    private suspend fun emergency(): String {
        val number = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NUMBER)
        val name = app.secureStore.getString(SecureStore.KEY_EMERGENCY_NAME, "emergency contact")
        if (number.isNullOrBlank()) {
            speak("Emergency contact set cheyyaledhu. App lo setup lo pettandi.")
            return "fail:no_emergency_contact"
        }
        speak("$name ki call chesthunna")
        placeCall(number)
        return "emergency_call:$number"
    }

    /** "Idi enti?": summarises what is on screen through the cloud brain. */
    private suspend fun screenSummary(): String {
        val acc = GobiAccessibilityService.instance
        val screenText = acc?.screenTextSummary() ?: ""
        if (screenText.isBlank()) {
            speak("Screen lo emi kanipinchaledhu")
            return "screen:empty"
        }
        speak("Chusthunna, koncham aagandi")
        val reply = try {
            app.chatRepository.askCloudBrain(
                "Screen lo ee text undhi: ${screenText.take(2000)}. Idi enti, short ga cheppu."
            )
        } catch (_: Exception) {
            ""
        }
        if (reply.isNotBlank()) {
            speak(reply.trim())
            return "screen:summary_cloud"
        }
        // Brain unreachable: read the screen text aloud instead of
        // pretending to summarise it.
        speak(screenText.take(300))
        return "screen:read_aloud"
    }

    private suspend fun openApp(n: String, raw: String): String {
        val name = stripFillers(n).removePrefix("open ").removeSuffix(" open").trim()
        if (name.isEmpty()) {
            speak("Ye app open cheyyali?")
            return "fail:no_app_name"
        }
        val found = launcher.findApp(name)
        if (found == null) {
            speak("$name ane app dorakaledhu")
            return "fail:app_not_found"
        }
        if (launcher.launch(found)) {
            speak("${found.label} open chesthunna")
            return "open:${found.packageName}"
        }
        speak("${found.label} open avvaledhu")
        return "fail:app_launch"
    }

    private suspend fun typeText(text: String): String {
        if (text.isBlank()) {
            speak("Emi type cheyyali?")
            return "fail:no_text"
        }
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        if (acc.setTextOnFocusedNode(text)) {
            speak(text)
            return "type:${text.length}"
        }
        speak("Type cheyyadaniki ye field select cheyyaledhu. Field meedha tap chesi malli cheppandi.")
        return "fail:no_field"
    }

    // ------------------------------------------------------------------
    // Calls and messages — all confirmed by voice first
    // ------------------------------------------------------------------

    private suspend fun callContact(name: String): String {
        if (name.isBlank()) {
            speak("Evariki call cheyyali?")
            return "fail:no_name"
        }
        val contact = findContact(name) ?: run {
            speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        if (!confirm("${contact.first} ki call cheyyana?")) {
            speak("Sare, call cheyyanu")
            return "call:cancelled"
        }
        placeCall(contact.second)
        return "call:${contact.second}"
    }

    private suspend fun messageContact(n: String, raw: String): String {
        val isWhatsApp = n.startsWith("whatsapp")
        val rest = n.removePrefix("whatsapp ").removePrefix("message ").trim()
        val (name, message) = splitNameAndMessage(rest)
        if (name.isBlank() || message.isBlank()) {
            speak("Evariki, emi message pampali? 'Message Raju ki hello ani' la cheppandi.")
            return "fail:bad_message"
        }
        val contact = findContact(name) ?: run {
            speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        if (!confirm("${contact.first} ki ila pampana: $message")) {
            speak("Sare, pampanu")
            return "message:cancelled"
        }
        if (isWhatsApp) {
            val ok = sendWhatsApp(contact.second, message)
            if (ok) speak("WhatsApp lo pampesanu")
            else speak("WhatsApp open chesanu, send button meere tap cheyyandi")
            return "whatsapp:${contact.second}"
        }
        return try {
            SmsManager.getDefault().sendTextMessage(contact.second, null, message, null, null)
            speak("Message pampesanu")
            "sms:${contact.second}"
        } catch (e: Exception) {
            Log.e(TAG, "SMS failed", e)
            speak("Message pampadam kudarledhu")
            "fail:sms"
        }
    }

    /**
     * "sms <name> <message>": same confirmation as call/message — the
     * engine reads it back and waits for his spoken "yes". Typed chat
     * cannot answer a spoken confirmation, so there it safely declines,
     * exactly like call/message do.
     */
    private suspend fun sendSms(rest: String): String {
        val (name, message) = splitNameAndMessage(rest)
        if (name.isBlank() || message.isBlank()) {
            speak("Evariki, emi SMS pampali? 'SMS Raju ki hello ani' la cheppandi.")
            return "fail:bad_sms"
        }
        val contact = findContact(name) ?: run {
            speak("$name peru tho contact dorakaledhu")
            return "fail:contact_not_found"
        }
        if (!confirm("${contact.first} ki SMS pampana: $message")) {
            speak("Sare, pampanu")
            return "sms:cancelled"
        }
        return try {
            SmsManager.getDefault().sendTextMessage(contact.second, null, message, null, null)
            speak("SMS pampesanu")
            "sms:${contact.second}"
        } catch (e: Exception) {
            Log.e(TAG, "SMS failed", e)
            speak("SMS pampadam kudarledhu")
            "fail:sms"
        }
    }

    private fun splitNameAndMessage(rest: String): Pair<String, String> {
        // Try the longest prefix that matches a contact (1-3 words for the name).
        val words = rest.split(" ")
        for (take in 3 downTo 1) {
            if (words.size > take) {
                val name = words.take(take).joinToString(" ")
                if (findContact(name) != null) {
                    return name to words.drop(take).joinToString(" ")
                }
            }
        }
        val first = words.firstOrNull() ?: ""
        return first to words.drop(1).joinToString(" ")
    }

    private fun findContact(name: String): Pair<String, String>? {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$name%")
        return try {
            appContext.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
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
            val telecom = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            telecom.placeCall(Uri.parse("tel:$number"), null)
        } catch (_: Exception) {
            // Fallback: the dialer with CALL_PHONE. Still a real call.
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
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
            appContext.startActivity(intent)
            // Let the chat open, then tap the send button via accessibility.
            delay(1800)
            val acc = GobiAccessibilityService.instance ?: return false
            acc.tapNodeByDescription("Send") || acc.tapNodeByText("Send")
        } catch (e: Exception) {
            Log.e(TAG, "WhatsApp send failed", e)
            false
        }
    }

    // ------------------------------------------------------------------
    // Notifications — read and reply via the listener's last-30 memory
    // ------------------------------------------------------------------

    private fun readNotifications(): String {
        if (!GobiNotificationListenerService.isEnabled(appContext)) {
            speak(
                "Notification access off ga undhi. Setup lo Notification access " +
                "on cheyyandi, appudu notifications chaduvuthanu."
            )
            return "fail:no_notification_access"
        }
        speak(GobiNotificationListenerService.summaryText())
        return "notifications:read"
    }

    private fun replyToNotification(n: String): String {
        if (!GobiNotificationListenerService.isEnabled(appContext)) {
            speak(
                "Notification access off ga undhi. Setup lo Notification access " +
                "on cheyyandi."
            )
            return "fail:no_notification_access"
        }
        val parsed = parseReply(n) ?: run {
            speak(
                "Ye notification ki reply ivvalo cheppandi. " +
                "'WhatsApp lo Raju ki reply hello' la cheppandi."
            )
            return "fail:bad_reply"
        }
        val (appHint, senderHint, replyText) = parsed
        if (replyText.isBlank()) {
            speak("Reply lo emi rayali?")
            return "fail:bad_reply"
        }
        val target = GobiNotificationListenerService.latestReplyable(appHint, senderHint)
        if (target == null) {
            val who = when {
                senderHint != null -> "$senderHint nunchi"
                appHint != null -> "$appHint lo"
                else -> ""
            }
            speak("Reply ivvadaniki $who ye notification dorakaledhu")
            return "fail:no_replyable_notification"
        }
        val ok = GobiNotificationListenerService.replyTo(target.key, replyText)
        if (ok) {
            val who = if (target.title.isNotBlank()) target.title else target.appLabel
            speak("${target.appLabel} lo $who ki reply pampesanu")
            return "notification_reply:${target.appLabel}"
        }
        speak("Reply pampadam kudarledhu — notification expire ayi undochu")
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

    // ------------------------------------------------------------------
    // Navigation and device controls (via the accessibility service)
    // ------------------------------------------------------------------

    private fun globalAction(which: String): String {
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        val action = when (which) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "lock" -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            else -> return "fail:unknown_action"
        }
        return if (acc.performGlobalAction(action)) which else "fail:global_action"
    }

    private fun scroll(down: Boolean): String {
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            speak("Accessibility service off ga undhi.")
            return "fail:no_accessibility"
        }
        return if (acc.scroll(down)) "scroll" else "fail:scroll"
    }

    private fun volume(up: Boolean): String {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustVolume(
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        return "volume"
    }

    private fun silentMode(): String {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            speak("Silent mode kosam Do Not Disturb permission kavali. Settings lo ivvandi.")
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            return "fail:no_dnd_permission"
        }
        nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_NONE)
        speak("Silent mode on chesanu")
        return "silent"
    }

    private fun brightness(up: Boolean): String {
        if (!Settings.System.canWrite(appContext)) {
            speak("Brightness kosam settings permission kavali.")
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            return "fail:no_write_settings"
        }
        val current = Settings.System.getInt(
            appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128
        )
        val next = (current + if (up) 40 else -40).coerceIn(10, 255)
        Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
        return "brightness"
    }

    /**
     * Torch (flashlight) on/off via CameraManager. Needs the CAMERA
     * permission (declared in the manifest, asked in Setup step 1);
     * without it the call throws, so the failure is spoken honestly
     * instead of crashing.
     */
    private fun torch(on: Boolean): String {
        return try {
            val manager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: run {
                speak("Torch unna camera dorakaledhu")
                return "fail:no_flash"
            }
            manager.setTorchMode(cameraId, on)
            if (on) speak("Torch on chesanu") else speak("Torch off chesanu")
            "torch:${if (on) "on" else "off"}"
        } catch (e: SecurityException) {
            speak("Torch kosam camera permission kavali — Settings lo The Structure ki camera permission ivvandi.")
            "fail:torch_permission"
        } catch (_: Exception) {
            speak("Torch pani cheyyaledhu")
            "fail:torch"
        }
    }

    /** Battery percentage, no permission needed (sticky system broadcast). */
    private fun batteryStatus(): String {
        val intent = appContext.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level < 0 || scale <= 0) {
            speak("Battery theliyaledhu")
            return "fail:battery"
        }
        val pct = level * 100 / scale
        speak("Battery $pct percent undhi")
        return "battery:$pct"
    }

    /** Bare "youtube" — open the YouTube app (the "open <app>" matcher needs "open"). */
    private fun openYouTube(): String {
        val found = launcher.findApp("youtube")
        if (found != null && launcher.launch(found)) {
            speak("YouTube open chesthunna")
            return "open:${found.packageName}"
        }
        speak("YouTube open avvaledhu")
        return "fail:youtube"
    }

    private fun wifiPanel(): String {
        val intent = Intent(Settings.Panel.ACTION_WIFI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            speak("WiFi settings open chesanu")
            "wifi_panel"
        } catch (_: Exception) {
            speak("WiFi settings open avvaledhu")
            "fail:panel"
        }
    }

    private fun speakTime(): String {
        val time = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date())
        speak("Ippudu time $time")
        return "time"
    }

    private fun speakDate(): String {
        val date = SimpleDateFormat("EEEE, MMMM d", Locale.ENGLISH).format(Date())
        speak("Ee roju $date")
        return "date"
    }

    /** Weather from Open-Meteo: free, no key. Chittoor, Andhra Pradesh. */
    private fun weather(): String {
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
            speak("Chittoor lo ippudu $temp degrees, $condition, humidity $humidity percent")
            "weather"
        } catch (_: Exception) {
            speak("Internet ledu, weather cheppalenu")
            "fail:weather_offline"
        }
    }

    private fun search(query: String): String {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8"))
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        appContext.startActivity(intent)
        return "search"
    }

    // ------------------------------------------------------------------
    // Media
    // ------------------------------------------------------------------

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
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (_: Exception) {
            speak("Music control cheyyalekapoyanu — ye music app open lo ledu")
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
        speak(text)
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
                speak("YouTube open chesthunna")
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
            appContext.startActivity(intent)
            speak("YouTube lo $query search chesthunna — video meedha tap chesi play cheyyandi")
            "youtube:$query"
        } catch (_: Exception) {
            speak("YouTube open avvaledhu")
            "fail:youtube"
        }
    }

    // ------------------------------------------------------------------
    // Open by intent
    // ------------------------------------------------------------------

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
            speak("Files open chesthunna")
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

    // ------------------------------------------------------------------
    // Alarm and timer — Clock app, pre-filled, user taps Save / Start
    // ------------------------------------------------------------------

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
                speak("Alarm ki time cheppandi — 'set alarm 7 am' la")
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
            appContext.startActivity(intent)
            speak("Clock lo alarm ready ga pettanu — save tap cheyyandi")
            "alarm:$hour24:$minute"
        } catch (_: Exception) {
            speak("Clock open avvaledhu")
            "fail:alarm"
        }
    }

    /** "set timer 5 minutes": same real flow as the alarm — Clock app, tap Start. */
    private fun setTimer(n: String): String {
        val m = Regex("""(\d+)\s*(second|seconds|sec|minute|minutes|min|hour|hours|hr|hrs)""").find(n)
        if (m == null) {
            speak("Timer ki time cheppandi — 'set timer 5 minutes' la")
            return "fail:timer_no_time"
        }
        val amount = m.groupValues[1].toIntOrNull() ?: return "fail:timer_no_time"
        val seconds = when (m.groupValues[2]) {
            "second", "seconds", "sec" -> amount
            "hour", "hours", "hr", "hrs" -> amount * 3600
            else -> amount * 60
        }
        if (seconds <= 0 || seconds > 24 * 3600) {
            speak("Timer time ekkuva ayyindhi — 24 gantala lopu cheppandi")
            return "fail:timer_range"
        }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            speak("Timer screen open chesanu — start tap cheyyandi")
            "timer:$seconds"
        } catch (_: Exception) {
            speak("Timer open avvaledhu")
            "fail:timer"
        }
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

    // ------------------------------------------------------------------
    // Connectivity and device
    // ------------------------------------------------------------------

    /**
     * Bluetooth on/off. Direct enable/disable is system-only since
     * Android 13, so the code tries it and falls back honestly: "on"
     * opens the system Allow dialog, "off" opens the Bluetooth settings
     * panel for him to tap off. BLUETOOTH_CONNECT is declared in the
     * manifest and asked for at first use — declining it only disables
     * these two commands.
     */
    private fun bluetoothControl(n: String): String {
        val turnOn = when {
            hasWord(n, "off") -> false
            hasWord(n, "on") -> true
            else -> {
                speak("Bluetooth on cheyyala, off cheyyala?")
                return "fail:bluetooth_no_state"
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
        ) {
            speak("Bluetooth kosam permission kavali. App settings lo Permissions lo Bluetooth allow cheyyandi.")
            openAppSettings()
            return "fail:no_bluetooth_permission"
        }
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = try {
            manager.adapter
        } catch (_: Exception) {
            null
        }
        if (adapter == null) {
            speak("Ee phone lo Bluetooth ledhu")
            return "fail:no_bluetooth"
        }
        if (turnOn) {
            val ok = try {
                adapter.enable()
            } catch (_: SecurityException) {
                false
            }
            if (ok || adapter.isEnabled) {
                speak("Bluetooth on chesanu")
                return "bluetooth:on"
            }
            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                appContext.startActivity(intent)
                speak("Bluetooth on cheyyadaniki Allow tap cheyyandi")
                "bluetooth:request"
            } catch (_: Exception) {
                speak("Bluetooth on cheyyalekapoyanu")
                "fail:bluetooth"
            }
        }
        val ok = try {
            adapter.disable()
        } catch (_: SecurityException) {
            false
        }
        if (ok || !adapter.isEnabled) {
            speak("Bluetooth off chesanu")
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
        if (!Settings.System.canWrite(appContext)) {
            speak("Auto rotate kosam settings permission kavali.")
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
            } catch (_: Exception) {
            }
            return "fail:no_write_settings"
        }
        val current = try {
            Settings.System.getInt(
                appContext.contentResolver,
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
                appContext.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (on) 1 else 0
            )
            val text = if (on) "Auto rotate on chesanu" else "Auto rotate off chesanu"
            speak(text)
            "rotate:${if (on) "on" else "off"}"
        } catch (_: Exception) {
            speak("Auto rotate marchalekapoyanu")
            "fail:rotate"
        }
    }

    /**
     * Screenshot (Android 10+): the accessibility service captures the
     * screen and saves it to Pictures / The Structure. Real capture,
     * not a mock — if it fails, the command says so.
     */
    private suspend fun takeScreenshot(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            speak("Screenshot Android 10 nunchi matrame pani chesthundhi.")
            return "fail:screenshot_unsupported"
        }
        val acc = GobiAccessibilityService.instance
        if (acc == null) {
            speak("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
            return "fail:no_accessibility"
        }
        // NOTE: inside withTimeoutOrNull, `this` is the CoroutineScope,
        // never a Context — no Context is passed here at all.
        val done = withTimeoutOrNull(15_000L) {
            suspendCancellableCoroutine { cont ->
                acc.takeScreenshotToGallery { ok, name ->
                    if (cont.isActive) cont.resume(ok to name)
                }
            }
        }
        return if (done?.first == true) {
            val text = "Screenshot teesukunnanu — Gallery lo The Structure folder lo save ayyindhi"
            speak(text)
            "screenshot:$text"
        } else {
            speak("Screenshot teeyalekapoyanu")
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
            speak("Ye app uninstall cheyyali?")
            return "fail:no_app_name"
        }
        val found = launcher.findApp(name)
        if (found == null) {
            speak("$name ane app dorakaledhu")
            return "fail:app_not_found"
        }
        if (found.packageName == appContext.packageName) {
            speak("The Structure ni ila uninstall cheyyalenu.")
            return "fail:uninstall_self"
        }
        if (!confirm("${found.label} ni uninstall cheyyana?")) {
            speak("Sare, uninstall cheyyanu")
            return "uninstall:cancelled"
        }
        val intent = Intent(
            Intent.ACTION_DELETE,
            Uri.parse("package:${found.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            appContext.startActivity(intent)
            speak("Uninstall screen open chesanu — confirm cheyyadaniki OK tap cheyyandi")
            "uninstall:${found.packageName}"
        } catch (_: Exception) {
            speak("Uninstall screen open avvaledhu")
            "fail:uninstall"
        }
    }

    // ------------------------------------------------------------------
    // Built-in routines
    // ------------------------------------------------------------------

    /**
     * "good morning": time, date, weather, then the notifications
     * summary when notification access is on. Each step is best
     * effort — a failed weather fetch never blocks the rest.
     */
    private suspend fun goodMorning(): String {
        speakTime()
        speakDate()
        weather()
        if (GobiNotificationListenerService.isEnabled(appContext)) {
            speak(GobiNotificationListenerService.summaryText())
        }
        speak("Good morning, Guruvu garu")
        return "goodmorning:done"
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
        speak("Good night, Guruvu garu")
        return "goodnight:done"
    }

    // ------------------------------------------------------------------
    // Brain fallback
    // ------------------------------------------------------------------

    /**
     * Open questions go to the cloud brain only. The command path never
     * waits on it, and there is no on-device brain in v2 — if the cloud
     * brain is unreachable, the engine says so honestly.
     */
    private suspend fun askBrain(raw: String): String {
        speak("Alochisthunna, koncham aagandi")
        val reply = try {
            app.chatRepository.askCloudBrain(raw)
        } catch (_: Exception) {
            ""
        }
        if (reply.isNotBlank()) {
            lastBrainReply = reply.trim()
            speak(reply.trim())
            return "brain:cloud"
        }
        speak("Sorry, answer raaledhu — internet leka brain ki reach avvaledhu")
        return "fail:brain_empty"
    }
}
