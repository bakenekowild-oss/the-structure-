package com.heygobi.app.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * One-shot speech recognition through Google's on-device / cloud
 * recognizer, in Indian English ("en-IN").
 *
 * This is the single shared implementation: the wake-word service and
 * the chat mic both call it, so the two paths can never drift apart
 * again. Google is always tried first because it understands the
 * user's accent far better than the small offline Vosk model; Vosk
 * remains the offline fallback in the callers.
 *
 * Returns the best match, or null when the recognizer is unavailable,
 * offline, or heard nothing. The caller owns the timeout — this
 * function only returns when Google answers, errors, or is cancelled.
 * SpeechRecognizer needs a thread with a Looper, so the whole call
 * runs on the main thread.
 */
object GoogleSpeech {

    suspend fun listenOnce(context: Context): String? = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return@withContext null
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            var settled = false

            fun settle(value: String?) {
                if (settled) return
                settled = true
                runCatching { recognizer.destroy() }
                if (cont.isActive) cont.resume(value)
            }

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    settle(matches?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() })
                }

                override fun onError(error: Int) = settle(null)
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            runCatching { recognizer.startListening(intent) }
                .onFailure { settle(null) }
            cont.invokeOnCancellation { settle(null) }
        }
    }
}
