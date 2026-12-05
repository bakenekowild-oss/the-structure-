package com.heygobi.app.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Spoken replies, using the phone's built-in text-to-speech engine
 * (fully offline for installed voices — no network, no API, no cost).
 *
 * Honest note: this is the system TTS voice, not a clone of the user's
 * voice. The brain's words are Telugu Roman (Tanglish); the system
 * reads them with the best matching installed voice (Telugu if present,
 * else Indian English). A cloned-voice TTS is out of scope.
 *
 * Echo safety — the reason this engine tracks speech by state:
 * the app must NEVER listen while it is speaking, or its own voice
 * ends the session (the old "Cheppandi" echo bug: the mic heard the
 * app's own prompt and took it for the user's command). A time guess
 * ("ignore the first 2 seconds") breaks when the user speaks fast and
 * fails when TTS runs long. So every utterance is tracked here:
 * [speaking] is true from the moment speech starts until the system
 * reports it done, and [awaitQuiet] lets the voice service wait for
 * real silence — plus a short settle for the speaker tail and room
 * echo — before opening the mic.
 */
class TtsEngine(context: Context) {

    private var tts: TextToSpeech? = null

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val waiting = ConcurrentHashMap<String, CancellableContinuation<Boolean>>()

    @Volatile
    private var lastDoneAtMs: Long = 0L

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status != TextToSpeech.SUCCESS) return@TextToSpeech
            val engine = tts ?: return@TextToSpeech
            val telugu = engine.setLanguage(Locale("te", "IN"))
            if (telugu == TextToSpeech.LANG_MISSING_DATA ||
                telugu == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                val indianEnglish = engine.setLanguage(Locale("en", "IN"))
                if (indianEnglish == TextToSpeech.LANG_MISSING_DATA ||
                    indianEnglish == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    engine.language = Locale.getDefault()
                }
            }
            // Gobi voice — deep + fast (2026-12-06): pitch down, rate up.
            engine.setSpeechRate(1.25f)
            engine.setPitch(0.75f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _speaking.value = true
                }

                override fun onDone(utteranceId: String?) = completeUtterance(utteranceId)
                override fun onStop(utteranceId: String?, interrupted: Boolean) =
                    completeUtterance(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = completeUtterance(utteranceId)
            })
            _ready.value = true
        }
    }

    private fun completeUtterance(utteranceId: String?) {
        if (utteranceId != null) {
            waiting.remove(utteranceId)?.let { cont ->
                if (cont.isActive) cont.resume(true)
            }
        }
        if (waiting.isEmpty()) {
            _speaking.value = false
            lastDoneAtMs = System.currentTimeMillis()
        }
    }

    /** Speaks immediately, interrupting anything currently spoken. Fire-and-forget. */
    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val engine = tts ?: return
        _speaking.value = true
        runCatching {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }.onFailure {
            if (waiting.isEmpty()) _speaking.value = false
        }
    }

    /** Queues speech after the current utterance. Fire-and-forget. */
    fun speakQueued(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val engine = tts ?: return
        _speaking.value = true
        runCatching {
            engine.speak(clean, TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString())
        }.onFailure {
            if (waiting.isEmpty()) _speaking.value = false
        }
    }

    /**
     * Speaks and suspends until the system reports the utterance done
     * (or failed, or the timeout hits). Returns true only when the
     * utterance completed. Never hangs past [timeoutMs].
     */
    suspend fun speakAndWait(text: String, timeoutMs: Long = 30_000L): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return true
        val engine = tts ?: return false
        val utteranceId = UUID.randomUUID().toString()
        _speaking.value = true
        val done = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                waiting[utteranceId] = cont
                runCatching {
                    val rc = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                    if (rc != TextToSpeech.SUCCESS) {
                        waiting.remove(utteranceId)
                        if (cont.isActive) cont.resume(false)
                    }
                }.onFailure {
                    waiting.remove(utteranceId)
                    if (cont.isActive) cont.resume(false)
                }
                cont.invokeOnCancellation { waiting.remove(utteranceId) }
            }
        } ?: false
        if (waiting.isEmpty()) {
            _speaking.value = false
            lastDoneAtMs = System.currentTimeMillis()
        }
        return done
    }

    /**
     * Suspends until the app has not spoken for at least [settleMs] —
     * the speaker tail and room echo have died — or [timeoutMs] passes.
     * Never hangs: on timeout it simply returns and the caller proceeds.
     */
    suspend fun awaitQuiet(settleMs: Long, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!_speaking.value &&
                System.currentTimeMillis() - lastDoneAtMs >= settleMs
            ) return
            delay(50)
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        waiting.values.forEach { if (it.isActive) it.resume(false) }
        waiting.clear()
        _speaking.value = false
        lastDoneAtMs = System.currentTimeMillis()
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        _ready.value = false
    }
}
