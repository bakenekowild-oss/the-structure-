package com.heygobi.app.voice

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.heygobi.app.HeyGobiApp
import com.heygobi.app.R
import com.heygobi.app.audio.AudioCapture
import com.heygobi.app.audio.GoogleSpeech
import com.heygobi.app.audio.VoskManager
import com.heygobi.app.control.GobiAccessibilityService
import com.heygobi.app.control.ScreenLockUnlocker
import com.heygobi.app.data.CommandLogEntity
import com.heygobi.app.security.SecureStore
import com.heygobi.app.ui.MainActivity
import com.heygobi.app.ui.PasscodeActivity
import com.heygobi.app.ui.VoiceCommandActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Always-on "The Structure" listening — voice pipeline, rebuilt clean.
 *
 * One session, one job, one explicit phase at a time:
 *
 *   IDLE -> VERIFYING -> PASSCODE -> LISTENING -> EXECUTING -> IDLE
 *
 *   1. Vosk listens for "The Structure" (tiny offline model, low CPU).
 *      "the" is a weak word Vosk often drops or reduces to "da"/"de",
 *      so the grammar also accepts "da structure" and the bare word
 *      "structure". Full listening is the recommended mode: the
 *      recognizer hears everything and the app looks for the phrase in
 *      the partial results. "structure" is a common word, so false wakes
 *      are more likely than with a made-up word — the voiceprint and
 *      passcode gates still protect the phone.
 *   2. On wake: the exact wake utterance is taken from the audio ring
 *      buffer and checked against the enrolled voiceprint (ECAPA-TDNN).
 *      A stranger saying the same words is silently ignored — nothing
 *      is spoken, nothing opens. A near-miss (close to his voice, below
 *      the threshold) falls back to the passcode instead of dying
 *      silently — a short wake utterance scores lower than the long
 *      enrolment samples.
 *   3. On voice match: the passcode screen appears over the lock screen.
 *   4. On passcode OK: the screen lock is opened with the stored lock
 *      credential (accessibility service), and one voice command is
 *      listened for and executed on the fast local path — never waiting
 *      on the big brain.
 *   5. The spoken command and its result are recorded in Chat, the
 *      result is shown, then the service goes back to listening.
 *
 * Echo safety — the bug this rebuild kills: the old pipeline spoke
 * "Cheppandi" and its own mic heard the echo, ending the session at
 * once. The old fix was a time guess ("ignore the first 2 seconds of
 * listening") which breaks when the user speaks fast and fails when
 * TTS runs long. This pipeline does it by state instead:
 *   - The "Cheppandi" prompt is NEVER spoken aloud when a screen is
 *     visible — the panel itself says it. It is spoken only when no
 *     screen could be shown at all.
 *   - Every prompt is spoken with speakAndWait: the next step starts
 *     only after TTS has actually finished.
 *   - listen() waits for real TTS silence (plus a 400 ms settle for
 *     the speaker tail / room echo) before the mic opens.
 *   - While Google's recognizer owns the mic, Vosk chunks are dropped
 *     at the router, so no recognizer ever hears the other's audio.
 *
 * Recognition order: Google en-IN first (it hears his accent far
 * better than the tiny Vosk model — Vosk once heard "hi ra yela unav"
 * as "tied around on"), Vosk offline as the fallback, with a 0.30
 * word-confidence floor so mumbled noise never ends the session as if
 * it were a command.
 *
 * Battery: the brain stays unloaded while listening; only the small
 * Vosk spotter runs. A partial wake lock is held while the service
 * runs so the phone can wake from screen-off listening — that is the
 * honest cost of "wake from anywhere". Turn the service off from the
 * notification or the app to stop listening.
 *
 * Nothing in here may crash the service: any unexpected failure is
 * logged and the listener goes back to listening instead of killing
 * the app.
 */
class WakeWordService : Service(), VoiceIO {

    companion object {
        private const val TAG = "HeyGobiWake"
        const val CHANNEL_ID = "heygobi_listening"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.heygobi.app.STOP_LISTENING"
        const val PASSCODE_TIMEOUT_MS = 30_000L
        const val COMMAND_TIMEOUT_MS = 12_000L
        // CommandEngine's yes/no confirmations listen on this window.
        const val CONFIRM_TIMEOUT_MS = 8_000L
        // A wake whose voice is CLOSE to his (score >= this) falls back
        // to the passcode instead of dying silently. Far below this it
        // is noise or a stranger and stays a silent reject. At most one
        // fallback prompt per cooldown so a TV cannot spam passcode
        // screens.
        private const val FALLBACK_MIN_SCORE = 0.40f
        private const val FALLBACK_COOLDOWN_MS = 30_000L
        // Word-level confidence floor for a Vosk command final — below
        // this, Vosk mumbled noise, not his words; keep listening.
        private const val MIN_COMMAND_CONFIDENCE = 0.30f
        // Same utterance's final + partial must not wake twice.
        private const val WAKE_DEBOUNCE_MS = 1_500L
        // Settle after TTS ends before the mic opens (speaker tail).
        private const val TTS_SETTLE_MS = 400L
        // Longest listen() waits for TTS silence; never hangs past this.
        private const val TTS_QUIET_TIMEOUT_MS = 3_000L
        // Longest Google gets inside one listen window; the rest stays
        // for the Vosk fallback.
        private const val GOOGLE_MAX_MS = 7_000L
        // How long the result stays visible before the session closes.
        private const val RESULT_SHOW_MS = 1_500L

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** True while the service is alive. Read by the setup screen. */
        @Volatile
        var isRunning: Boolean = false
            private set
    }

    /** One phase at a time; the audio router follows this, never a timer. */
    private enum class Phase { IDLE, VERIFYING, PASSCODE, LISTENING, EXECUTING, STOPPED }

    private lateinit var app: HeyGobiApp
    private lateinit var capture: AudioCapture
    private lateinit var commandEngine: CommandEngine

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var phase = Phase.IDLE

    @Volatile
    private var lastCommandText: String? = null

    private var lastWakeMs: Long = 0L
    private var lastFallbackPromptMs: Long = 0L
    private var lastLiveHeard: String? = null

    /** True while Google's recognizer owns the mic; Vosk chunks are dropped. */
    @Volatile
    private var googleActive = false

    private var voiceOverlay: VoiceOverlay? = null
    private var sessionJob: Job? = null

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        app = applicationContext as HeyGobiApp
        capture = AudioCapture(this)
        commandEngine = CommandEngine(this, app)
        // Voice confirmations ("yes") listen through this service's
        // recogniser; typed chat leaves the hook null and declines safely.
        commandEngine.listenHook = { timeoutMs -> listen(timeoutMs) }
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        else
            startForeground(NOTIFICATION_ID, buildNotification())
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HeyGobi:Listen").apply {
            acquire()
        }
        startListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        phase = Phase.STOPPED
        isRunning = false
        sessionJob?.cancel()
        sessionJob = null
        voiceOverlay?.hide()
        voiceOverlay?.release()
        voiceOverlay = null
        runCatching { capture.stop() }
        runCatching { recognizer?.close() }
        runCatching { model?.close() }
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        serviceScope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Listening
    // ------------------------------------------------------------------

    private fun startListening() {
        val vosk = app.voskManager
        if (!vosk.isModelReady()) {
            Log.e(TAG, "Vosk model not ready; service cannot listen")
            app.ttsEngine.speak("Voice model download cheyyaledhu. App lo setup complete cheyyandi.")
            stopSelf()
            return
        }
        model = vosk.createModel()
        if (model == null) {
            Log.e(TAG, "Vosk model failed to load")
            stopSelf()
            return
        }
        recognizer = vosk.createRecognizer(model!!, wakeGrammar())
        phase = Phase.IDLE
        val started = capture.start { chunk, length ->
            onAudioChunk(chunk, length)
        }
        if (!started) {
            Log.e(TAG, "Microphone could not be started (permission?)")
            stopSelf()
        }
    }

    /**
     * Grammar for wake listening. Null means the full language model
     * (full-listening mode): the recognizer hears everything and the app
     * looks for the phrase in the results. Full listening is the default:
     * "the" is a weak word that Vosk often drops or mumbles, so it is
     * the reliable mode for "The Structure".
     */
    private fun wakeGrammar(): String? {
        val mode = app.secureStore.getString(SecureStore.KEY_WAKE_MODE, "full")
        return if (mode == "full") null else VoskManager.WAKE_GRAMMAR
    }

    /** Full language graph for command listening: hear everything. */
    private fun setCommandGrammar() {
        runCatching { recognizer?.setGrammar("[]") }
    }

    /** Back to the wake grammar (or the full graph in full-listening mode). */
    private fun setWakeGrammar() {
        runCatching { recognizer?.setGrammar(wakeGrammar() ?: "[]") }
    }

    private fun feed(recognizer: Recognizer, chunk: ShortArray, length: Int): Boolean =
        runCatching { app.voskManager.feed(recognizer, chunk, length) }.getOrDefault(false)

    /**
     * The single audio router. Every chunk goes through the current
     * phase — nothing is fed on a timer, and nothing is fed while
     * Google owns the mic. The ring buffer inside AudioCapture keeps
     * recording regardless, so the wake utterance is always available
     * for speaker verification.
     */
    private fun onAudioChunk(chunk: ShortArray, length: Int) {
        if (googleActive) return
        val rec = recognizer ?: return
        val vosk = app.voskManager
        when (phase) {
            Phase.IDLE -> {
                if (feed(rec, chunk, length)) {
                    if (vosk.containsWakeWord(vosk.finalText(rec))) onWakeDetected()
                } else {
                    val partial = vosk.partialText(rec)
                    if (partial.isNotBlank() && vosk.containsWakeWord(partial)) {
                        onWakeDetected()
                    }
                }
            }
            Phase.LISTENING, Phase.EXECUTING -> {
                if (feed(rec, chunk, length)) {
                    val parsed = vosk.parseFinalResult(vosk.finalResult(rec))
                    if (parsed.avgConfidence >= MIN_COMMAND_CONFIDENCE &&
                        parsed.text.isNotBlank()
                    ) {
                        lastCommandText = parsed.text.trim()
                    }
                } else if (phase == Phase.LISTENING) {
                    // Live heard text for the panel — partials only,
                    // and only during the main command listen.
                    val partial = vosk.partialText(rec)
                    if (partial.isNotBlank() && partial != lastLiveHeard) {
                        lastLiveHeard = partial
                        SessionState.setLiveHeard(partial)
                    }
                }
            }
            else -> {
                // VERIFYING / PASSCODE: feed nothing; the ring buffer
                // still records for later use.
            }
        }
    }

    // ------------------------------------------------------------------
    // Wake -> verify -> passcode -> command
    // ------------------------------------------------------------------

    private fun onWakeDetected() {
        if (phase != Phase.IDLE) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastWakeMs < WAKE_DEBOUNCE_MS) return
        lastWakeMs = now
        phase = Phase.VERIFYING
        sessionJob = serviceScope.launch {
            try {
                runWakeSession()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Wake session failed", e)
            } finally {
                endSession()
            }
        }
    }

    /**
     * Wake -> verify -> passcode -> command. One job, straight down:
     * every exit returns, and the finally block in the caller closes
     * the session. A near-miss voice (close to his, below the
     * threshold) falls back to the passcode, so a finicky voiceprint
     * can never lock him out of his own phone. The score is written
     * into the command log so Settings shows WHY a wake was rejected
     * (e.g. "voice_rejected (0.58/0.55)").
     */
    private suspend fun runWakeSession() {
        val verifier = app.speakerVerifier
        if (!verifier.isEnrolled()) {
            app.ttsEngine.speakAndWait("Voice enrolment cheyyaledhu. App lo setup complete cheyyandi.")
            return
        }
        // The wake utterance itself is the verification sample.
        val pcm = withContext(Dispatchers.Default) { capture.recentAudio(SpeakerVerifier.VERIFY_SECONDS) }
        val score = withContext(Dispatchers.Default) { verifier.verify(pcm) }
        if (score < 0) {
            // Verification itself failed (model/audio error): the voice
            // gate cannot judge, so the passcode decides.
            Log.w(TAG, "Voice verification unavailable (score=$score)")
            if (!app.passcodeManager.hasPasscode()) {
                enterCommandSession()
            } else if (offerPasscodeFallback("Voice check avvaledhu — passcode cheppandi")) {
                enterCommandSession()
            }
            return
        }
        if (!verifier.isMatch(score)) {
            val scoreText = "%.2f".format(score) + "/" + "%.2f".format(verifier.threshold())
            Log.w(TAG, "Voice rejected (score=$score)")
            app.database.commandLogDao().insert(
                CommandLogEntity(
                    command = "wake",
                    action = "voice_rejected ($scoreText)",
                    timestamp = System.currentTimeMillis(),
                    success = false
                )
            )
            if (score >= FALLBACK_MIN_SCORE &&
                offerPasscodeFallback("Voice sarigga match kaledhu — passcode cheppandi")
            ) {
                enterCommandSession()
            }
            // Far from his voice: stranger or noise. Say nothing,
            // open nothing.
            return
        }
        Log.i(TAG, "Voice verified (score=$score)")
        // No passcode set: the gate can neither pass nor fail, so skip
        // it cleanly instead of showing a gate that can never open.
        if (!app.passcodeManager.hasPasscode()) {
            enterCommandSession()
            return
        }
        if (awaitPasscode()) enterCommandSession()
    }

    /**
     * Offers the passcode screen as a fallback when the voice gate
     * could not confirm him. Returns true only when he enters the
     * correct passcode in time. At most one prompt per cooldown, so a
     * TV or a noisy room cannot spam passcode screens.
     */
    private suspend fun offerPasscodeFallback(spoken: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFallbackPromptMs < FALLBACK_COOLDOWN_MS) return false
        lastFallbackPromptMs = now
        if (!app.passcodeManager.hasPasscode()) return false
        return awaitPasscode(spoken)
    }

    /**
     * Shows the passcode screen and waits for the result. True only on
     * a correct passcode; false on a wrong one, timeout, or any failure
     * to open the screen.
     *
     * The prompt is spoken with speakAndWait BEFORE the screen opens:
     * no TTS may be running when the screen appears, so the spoken
     * prompt can never leak into a microphone that is listening.
     */
    private suspend fun awaitPasscode(prompt: String = "Passcode cheppandi"): Boolean {
        phase = Phase.PASSCODE
        SessionState.resetPasscodeResult()
        app.ttsEngine.speakAndWait(prompt)
        val passIntent = Intent(this, PasscodeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(passIntent) }
            .onFailure { e ->
                Log.e(TAG, "Could not open passcode screen", e)
                return false
            }
        val result = withTimeoutOrNull(PASSCODE_TIMEOUT_MS) {
            SessionState.passcodeResult.first { it != null }
        }
        return when (result) {
            SessionState.PasscodeResult.OK -> true
            SessionState.PasscodeResult.FAILED -> {
                app.ttsEngine.speakAndWait("Passcode thappu")
                false
            }
            else -> false // timeout or null
        }
    }

    /**
     * Passcode passed: unlock the screen lock, show the command UI,
     * listen once, run it, record it, show the result. Returns when
     * the session is over; the caller's finally block closes it.
     */
    private suspend fun enterCommandSession() {
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (keyguard.isKeyguardLocked) {
            val acc = GobiAccessibilityService.instance
            if (acc == null) {
                app.ttsEngine.speakAndWait("Accessibility service off ga undhi. Settings lo The Structure on cheyyandi.")
                return
            }
            // A missing credential is a clean false, never a crash:
            // the unlocker returns false and the user unlocks by hand.
            val unlocked = withContext(Dispatchers.Default) {
                runCatching { ScreenLockUnlocker.unlock(acc, app.secureStore) }.getOrDefault(false)
            }
            if (!unlocked) {
                app.ttsEngine.speakAndWait("Screen lock open avvaledhu. Meere unlock cheyyandi.")
                return
            }
        }
        phase = Phase.LISTENING
        SessionState.resetSession()
        SessionState.setCommandListening(true)
        lastLiveHeard = null
        // The voice panel floats OVER whatever app he is using (the
        // overlay permission, Setup step 12) — no full-screen takeover.
        // If the overlay is not allowed, fall back to the full-screen
        // voice-command activity.
        val overlay = VoiceOverlay(this)
        val uiShown = if (overlay.isAvailable()) {
            overlay.show()
            voiceOverlay = overlay
            true
        } else {
            runCatching {
                startActivity(Intent(this, VoiceCommandActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                true
            }.onFailure { e ->
                Log.e(TAG, "Could not open voice-command screen", e)
                false
            }.getOrDefault(false)
        }
        // The panel itself says "Cheppandi, Guruvu garu" — speaking it
        // aloud too only feeds the mic its own echo. Speak it only when
        // nothing could be shown at all.
        if (!uiShown) app.ttsEngine.speakAndWait("Cheppandi")
        val text = listen(COMMAND_TIMEOUT_MS)
        if (text.isNullOrBlank()) return
        phase = Phase.EXECUTING
        SessionState.setCommandHeard(text)
        SessionState.setLiveHeard(null)
        val resultText = try {
            withContext(Dispatchers.Default) {
                commandEngine.handleWithResult(text)
            }
        } catch (e: Exception) {
            Log.e(TAG, "command failed", e)
            "Sorry, aa pani cheyyalekapoyanu."
        }
        // The spoken command and its result are recorded in Chat — the
        // chat is the record of what the voice assistant did.
        runCatching { app.chatRepository.recordVoiceExchange(text, resultText) }
            .onFailure { e -> Log.e(TAG, "Could not record voice exchange in chat", e) }
        SessionState.setCommandResult(resultText.take(140))
        // Let him see the result before the panel closes.
        delay(RESULT_SHOW_MS)
    }

    /**
     * Closes the session and returns to wake listening. Idempotent:
     * safe to call twice (the caller's finally block always calls it).
     */
    private fun endSession() {
        phase = Phase.IDLE
        lastCommandText = null
        lastLiveHeard = null
        voiceOverlay?.hide()
        voiceOverlay = null
        SessionState.setCommandListening(false)
        SessionState.setLiveHeard(null)
        setWakeGrammar()
    }

    // ------------------------------------------------------------------
    // VoiceIO (used by the command engine for confirmations)
    // ------------------------------------------------------------------

    /**
     * Waits for one spoken utterance and returns the recognised text,
     * or null on timeout.
     *
     * Order of operations, and why:
     *   1. Echo gate: wait for real TTS silence (plus a 400 ms settle)
     *      before the mic opens. Nothing recognised here can be the
     *      app's own voice, because the app is not speaking.
     *   2. Google en-IN first — it hears his accent far better than
     *      the tiny Vosk model. Google gets a capped share of the
     *      window so a slow network cannot eat the whole listen.
     *   3. Vosk offline fallback for the rest of the window, with the
     *      0.30 confidence floor: mumbled noise never ends the session
     *      as if it were his command.
     * Works from any phase: the command engine's yes/no confirmations
     * call this while EXECUTING, and they get the same echo gate.
     */
    override suspend fun listen(timeoutMs: Long): String? {
        lastCommandText = null
        lastLiveHeard = null
        SessionState.setLiveHeard(null)
        app.ttsEngine.awaitQuiet(TTS_SETTLE_MS, TTS_QUIET_TIMEOUT_MS)
        val deadline = System.currentTimeMillis() + timeoutMs
        val googleBudget = minOf(GOOGLE_MAX_MS, (timeoutMs - 3_000L).coerceAtLeast(2_000L))
        val googleText = listenGoogleOnce(googleBudget)
        if (!googleText.isNullOrBlank()) return googleText
        setCommandGrammar()
        try {
            while (System.currentTimeMillis() < deadline) {
                val text = lastCommandText
                if (!text.isNullOrBlank()) {
                    lastCommandText = null
                    return text
                }
                delay(100)
            }
        } finally {
            setWakeGrammar()
            SessionState.setLiveHeard(null)
        }
        lastCommandText = null
        return null
    }

    /**
     * One-shot Google listen. Google's recognizer opens the mic itself,
     * so our own capture is stopped first and restarted afterwards —
     * the wake listener resumes either way. Never throws except on
     * cancellation.
     */
    private suspend fun listenGoogleOnce(budgetMs: Long): String? {
        if (budgetMs <= 1_000L) return null
        googleActive = true
        runCatching { capture.stop() }
        try {
            // NOTE: inside withTimeoutOrNull, `this` is the CoroutineScope,
            // never the Service — the explicit service receiver is used.
            return withTimeoutOrNull(budgetMs) { GoogleSpeech.listenOnce(this@WakeWordService) }
        } finally {
            googleActive = false
            if (phase != Phase.STOPPED) {
                runCatching { capture.start { chunk, length -> onAudioChunk(chunk, length) } }
                    .onFailure { Log.e(TAG, "Could not restart mic capture after Google listen") }
            }
        }
    }

    override fun speak(text: String) {
        app.ttsEngine.speak(text)
    }

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "The Structure listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows while The Structure listens for the wake word"
                setShowBadge(false)
            }
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("The Structure is listening")
            .setContentText("Say \"The Structure\" from anywhere — even the lock screen")
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_mic, "Open", openIntent)
            .addAction(R.drawable.ic_mic, "Stop listening", stopIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }
}
