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
 * Google's one-shot speech recognizer, Indian English ("en-IN").
 *
 * The single shared implementation. The voice service and the chat mic
 * used to carry two copies of this same code, which drifted apart —
 * now both call this one object.
 *
 * Google is always tried first: it hears the user's accent far better
 * than the tiny on-device Vosk model (Vosk once heard "hi ra yela unav"
 * as "tied around on"). Vosk stays as the offline fallback.
 *
 * Returns the best match, or null when the recognizer is unavailable,
 * offline, or heard nothing. Never throws except on cancellation.
 * The caller enforces the timeout (withTimeoutOrNull) — this function
 * only ends when Google answers or errors.
 *
 * SpeechRecognizer needs a thread with a Looper, so this always runs
 * on the main thread.
 */
object GoogleSpeech {

    suspend fun listenOnce(context: Context): String? = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return@withContext null
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            var finished = false
            fun finish(value: String?) {
                if (finished) return
                finished = true
                try {
                    recognizer.destroy()
                } catch (_: Exception) {
                }
                if (cont.isActive) cont.resume(value)
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    finish(matches?.firstOrNull()?.trim()?.ifEmpty { null })
                }

                override fun onError(error: Int) = finish(null)
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            try {
                recognizer.startListening(intent)
            } catch (_: Exception) {
                finish(null)
            }
            cont.invokeOnCancellation { finish(null) }
        }
    }
}
