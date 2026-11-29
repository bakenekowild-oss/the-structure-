package com.heygobi.app.brain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.heygobi.app.security.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemini cloud brain (v1.5.0 — merged from the Termux Jarvis).
 *
 * The Termux Jarvis used Google's Gemini (gemini-2.5-flash, free key from
 * Google AI Studio) as one of its three brains. This is the same brain,
 * ported to Kotlin: same model, same endpoint, same key header.
 *
 * Fallback order for every cloud question is Groq first, then Gemini,
 * then the on-device Gemma brain (see ChatRepository.askCloudBrain).
 * Gemini is tried only when Groq has no key or Groq fails — Groq
 * behaviour is unchanged when its key is present and working.
 *
 * The key is the user's own free key from Google AI Studio
 * (aistudio.google.com). It is stored encrypted in SecureStore, never
 * logged, and sent only to generativelanguage.googleapis.com in the
 * x-goog-api-key header. No key is ever hardcoded here.
 *
 * Uses plain HttpURLConnection + org.json, the same as GroqClient —
 * no new dependency.
 */
class GeminiClient(private val context: Context, private val secureStore: SecureStore) {

    companion object {
        const val ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

        /** Free-tier model, same as the Termux Jarvis used. */
        const val MODEL = "gemini-2.5-flash"

        /** Short replies: fast, and Jarvis-like. */
        const val MAX_TOKENS = 256
        const val TEMPERATURE = 0.7

        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
    }

    enum class TestResult { OK, NO_KEY, NO_NETWORK, BAD_KEY, FAILED }

    /** One HTTP attempt: the reply text (null on failure) and the HTTP code (-1 = no response). */
    private data class Attempt(val text: String?, val httpCode: Int)

    fun hasKey(): Boolean = savedKey() != null

    fun savedKey(): String? =
        secureStore.getString(SecureStore.KEY_GEMINI_API_KEY)?.takeIf { it.isNotBlank() }

    fun saveKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) {
            secureStore.remove(SecureStore.KEY_GEMINI_API_KEY)
        } else {
            secureStore.putString(SecureStore.KEY_GEMINI_API_KEY, clean)
        }
    }

    fun clearKey() {
        secureStore.remove(SecureStore.KEY_GEMINI_API_KEY)
    }

    /**
     * Asks Gemini for one reply to [messages] (system + history + user).
     * Returns the reply text, or null on any failure — no key, offline,
     * timeout, 429, bad response. The caller falls back to the local brain.
     */
    suspend fun chat(messages: List<ChatRepository.Message>): String? {
        val key = savedKey() ?: return null
        if (!isOnline()) return null
        return postOnce(key, messages).text
    }

    /**
     * Probes a key (the field value, or the saved key) with one tiny call.
     * Used by the Test button in Settings. Returns whether the key works.
     */
    suspend fun test(key: String): TestResult {
        val clean = key.trim()
        if (clean.isEmpty()) return TestResult.NO_KEY
        if (!isOnline()) return TestResult.NO_NETWORK
        val probe = listOf(
            ChatRepository.Message("system", SystemPrompt.JARVIS_TEXT),
            ChatRepository.Message("user", "Say OK.")
        )
        val attempt = postOnce(clean, probe)
        return when {
            attempt.text != null -> TestResult.OK
            attempt.httpCode == HttpURLConnection.HTTP_BAD_REQUEST -> TestResult.BAD_KEY
            else -> TestResult.FAILED
        }
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** One POST to the Gemini generateContent endpoint. Never throws except on cancellation. */
    private suspend fun postOnce(
        key: String,
        messages: List<ChatRepository.Message>
    ): Attempt = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val body = buildBody(messages)
            conn = URL(ENDPOINT).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.doOutput = true
            conn.setRequestProperty("x-goog-api-key", key)
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) return@withContext Attempt(null, code)
            val response = conn.inputStream.bufferedReader().readText()
            val text = JSONObject(response)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
            if (text.isNullOrEmpty()) Attempt(null, code) else Attempt(text, code)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Attempt(null, -1)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Gemini request body. The system message becomes systemInstruction;
     * the rest become contents with roles "user" / "model" (Gemini's
     * name for the assistant). Leading model turns are dropped and
     * consecutive same-role turns are merged, because Gemini rejects
     * both — the chat history here always alternates, so this only
     * guards against a trimmed history starting mid-turn.
     */
    private fun buildBody(messages: List<ChatRepository.Message>): String {
        var systemText = SystemPrompt.JARVIS_TEXT
        val turns = mutableListOf<Pair<String, String>>()
        for (msg in messages) {
            when (msg.role) {
                "system" -> systemText = msg.content
                "assistant" -> turns.add("model" to msg.content)
                else -> turns.add("user" to msg.content)
            }
        }
        while (turns.isNotEmpty() && turns.first().first == "model") turns.removeAt(0)
        val merged = mutableListOf<Pair<String, String>>()
        for ((role, text) in turns) {
            val last = merged.lastOrNull()
            if (last != null && last.first == role) {
                merged[merged.lastIndex] = role to (last.second + "\n" + text)
            } else {
                merged.add(role to text)
            }
        }
        val contents = JSONArray()
        for ((role, text) in merged) {
            contents.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }
        return JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemText))
                )
            )
            put("contents", contents)
            put(
                "generationConfig",
                JSONObject().apply {
                    put("maxOutputTokens", MAX_TOKENS)
                    put("temperature", TEMPERATURE)
                }
            )
        }.toString()
    }
}
