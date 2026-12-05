package com.heygobi.app.voice

/**
 * Voice input/output used by the command engine.
 * Implemented by WakeWordService: [listen] waits for one spoken utterance
 * and returns the recognised text, or null on timeout. [speak] speaks
 * text aloud through the system TTS engine.
 */
interface VoiceIO {
    suspend fun listen(timeoutMs: Long): String?
    fun speak(text: String)
}
