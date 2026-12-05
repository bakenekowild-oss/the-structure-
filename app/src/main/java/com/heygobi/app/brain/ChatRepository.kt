package com.heygobi.app.brain

import com.heygobi.app.data.ChatDao
import com.heygobi.app.data.ChatMessageEntity
import com.heygobi.app.security.SecureStore
import com.heygobi.app.voice.CommandEngine
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Chat with the brain.
 *
 * Keeps the conversation in Room, trims history so the prompt always fits
 * the context window, and streams the local reply token by token into the UI.
 * A saved Groq key is tried first: Groq answers in seconds, and any Groq
 * failure falls back silently to Gemini, then to the on-device Gemma brain.
 * The local brain is slow on this phone (a few seconds per reply) — that is
 * an honest limit, and it only affects chat answers: voice commands never
 * wait on the brain (see CommandEngine).
 *
 * The local brain is loaded LAZILY: with a cloud key saved it is not loaded
 * when chat opens — loading the 2.8 GB model on every open ran the phone
 * out of memory and killed the app. It is loaded here, on demand, only
 * when both cloud brains fail (or no key is saved at all).
 *
 * Typed chat runs through the CommandEngine first: a typed command
 * ("open youtube") executes on the phone instead of asking the brain for
 * a link. Only plain chat goes to the brain.
 */
class ChatRepository(
    private val chatDao: ChatDao,
    private val bridge: LlamaBridge,
    private val groqClient: GroqClient,
    private val geminiClient: GeminiClient,
    private val secureStore: SecureStore,
    private val commandEngineProvider: (() -> CommandEngine?)? = null
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    data class Message(val role: String, val content: String)

    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = _messages.asStateFlow()

    private val _isReplying = MutableStateFlow(false)
    val isReplying: StateFlow<Boolean> = _isReplying.asStateFlow()

    /** The token-collection job of a running local generation, if any. */
    private var streamingJob: Job? = null

    init {
        scope.launch {
            chatDao.getAll().collect { entities ->
                _messages.value = entities.map { Message(it.role, it.content) }
            }
        }
    }

    /** True when a Groq key is saved — chat can then run without the local brain loaded. */
    fun hasGroqKey(): Boolean = groqClient.hasKey()

    /** True when a Gemini key is saved — same, for the second cloud brain. */
    fun hasGeminiKey(): Boolean = geminiClient.hasKey()

    /**
     * One cloud question, Groq first, then Gemini. Returns the reply text,
     * or null when neither cloud brain answered (no key, offline, timeout,
     * 429, bad response). The caller falls back to the on-device brain.
     * Shared by typed chat, the voice command engine and screen summaries
     * so all three try the same brains in the same order. Groq is tried
     * exactly as before — Gemini only runs when Groq returns null.
     */
    suspend fun askCloudBrain(messages: List<Message>): String? {
        val groqReply = groqClient.chat(messages)
        if (!groqReply.isNullOrBlank()) return groqReply.trim()
        val geminiReply = geminiClient.chat(messages)
        if (!geminiReply.isNullOrBlank()) return geminiReply.trim()
        return null
    }

    /**
     * One question through the whole brain chain — Groq, then Gemini,
     * then the on-device Gemma brain — and always returns a reply string.
     * Used by callers that need a plain answer for one line of text
     * (voice replies, screen summaries) instead of a full message list.
     * When no brain at all is available it returns an honest notice
     * instead of an empty string.
     */
    suspend fun askCloudBrain(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val cloudReply = askCloudBrain(buildHistory(trimmed, SystemPrompt.JARVIS_TEXT))
        if (!cloudReply.isNullOrBlank()) return cloudReply
        if (!ensureLocalLoaded()) {
            return "Network ledu, on-device brain kuda ready ga ledu — " +
                "konchem aagi malli try cheyyandi, Guruvu garu."
        }
        val history = buildHistory(trimmed, SystemPrompt.TEXT)
        val localReply = generateLocally(
            history.map { it.role }.toTypedArray(),
            history.map { it.content }.toTypedArray()
        )
        return localReply.ifEmpty {
            "Brain nunchi reply raledhu, Guruvu garu — malli try cheyyandi."
        }
    }

    /**
     * Loads the local brain on demand (lazy). True when it is ready.
     * Called only when the cloud brains failed or no key is saved — the
     * 2.8 GB model is never loaded eagerly, so opening chat cannot run
     * the phone out of memory. A missing or deleted model file is a
     * clean false, never a crash.
     */
    private suspend fun ensureLocalLoaded(): Boolean {
        if (bridge.isLoaded()) return true
        val path = secureStore.getString(SecureStore.KEY_BRAIN_MODEL_PATH)
        if (path.isNullOrBlank() || !File(path).exists()) return false
        return try {
            bridge.loadModel(path)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Runs one local generation and collects the streamed tokens into a
     * plain string. Returns the trimmed reply, or "" when generation
     * produced nothing. The caller owns the empty-string case.
     */
    private suspend fun generateLocally(roles: Array<String>, contents: Array<String>): String {
        val reply = StringBuilder()
        val job = scope.launch {
            bridge.tokens.collect { token -> reply.append(token) }
        }
        streamingJob = job
        val result = bridge.generate(roles, contents)
        job.cancel()
        streamingJob = null
        return if (result >= 0) reply.toString().trim() else ""
    }

    /**
     * Sends a user message and gets the brain's reply. Returns false if no
     * brain is available (no cloud key and the local brain could not be
     * loaded).
     *
     * When a cloud key is saved, the cloud answers first — Groq, then
     * Gemini — seconds instead of the local model's slow generation. Any
     * cloud failure (offline, timeout, 429) falls back silently to the
     * local Gemma brain. Without a key, the local brain is used. The
     * local reply still streams token by token.
     */
    suspend fun send(userText: String): Boolean {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return false
        chatDao.insert(ChatMessageEntity(role = "user", content = trimmed, timestamp = System.currentTimeMillis()))

        // Typed commands run on the phone first — "open youtube" opens
        // YouTube instead of asking the brain for a link. Commands never
        // need a brain, so this runs before the brain check below.
        val commandResult = try {
            commandEngineProvider?.invoke()?.tryCommand(trimmed)
        } catch (_: Exception) {
            null
        }
        if (commandResult != null) {
            val replyText = humanizeCommandResult(commandResult)
            appendAssistant(replyText)
            return true
        }

        // Capability questions get the true answer on the phone — the
        // cloud brain does not know what this app can do, and it was
        // telling him it cannot control the phone.
        val capabilityText = capabilityAnswer(trimmed)
        if (capabilityText != null) {
            appendAssistant(capabilityText)
            return true
        }

        _isReplying.value = true
        // Show an empty assistant bubble immediately so the UI feels alive.
        _messages.value = _messages.value + Message("assistant", "")

        // Try the cloud brains first (Groq, then Gemini).
        // A null reply means "fall back".
        val cloudReply = askCloudBrain(buildHistory(trimmed, SystemPrompt.JARVIS_TEXT))
        if (!cloudReply.isNullOrBlank()) {
            replaceBubble(cloudReply)
            _isReplying.value = false
            return true
        }

        if (!ensureLocalLoaded()) {
            // Both cloud brains failed (or answered blank) and the local
            // brain could not be loaded either: say so plainly instead
            // of leaving a blank bubble.
            val notice = "Network ledu, on-device brain kuda ready ga ledu — " +
                "konchem aagi malli try cheyyandi, Guruvu garu."
            replaceBubble(notice)
            _isReplying.value = false
            return false
        }

        val history = buildHistory(trimmed, SystemPrompt.TEXT)
        val roles = history.map { it.role }.toTypedArray()
        val contents = history.map { it.content }.toTypedArray()

        val reply = StringBuilder()
        val job = scope.launch {
            bridge.tokens.collect { token ->
                reply.append(token)
                val current = _messages.value
                val updated = if (current.isNotEmpty() && current.last().role == "assistant") {
                    current.dropLast(1) + Message("assistant", reply.toString())
                } else {
                    current + Message("assistant", reply.toString())
                }
                _messages.value = updated
            }
        }
        streamingJob = job
        val result = bridge.generate(roles, contents)
        job.cancel()
        streamingJob = null
        _isReplying.value = false

        val finalText = reply.toString().trim()
        if (result >= 0 && finalText.isNotEmpty()) {
            chatDao.insert(
                ChatMessageEntity(role = "assistant", content = finalText, timestamp = System.currentTimeMillis())
            )
        } else if (finalText.isEmpty()) {
            // Generation produced nothing (e.g. prompt too long): drop the
            // empty bubble so the chat does not show a blank reply.
            _messages.value = _messages.value.dropLast(1)
        }
        return result >= 0
    }

    /**
     * Cancels an in-flight reply: stops the native generation and drops
     * the token-collection job, so the UI stops updating immediately.
     * Called from VoiceCommandActivity when the user taps stop.
     */
    fun stopReply() {
        bridge.stop()
        streamingJob?.cancel()
        streamingJob = null
        _isReplying.value = false
    }

    /** Appends an assistant message to the in-memory list and to Room. */
    private suspend fun appendAssistant(text: String) {
        _messages.value = _messages.value + Message("assistant", text)
        chatDao.insert(
            ChatMessageEntity(role = "assistant", content = text, timestamp = System.currentTimeMillis())
        )
    }

    /**
     * Replaces the empty assistant bubble shown while waiting with the
     * final reply text, and stores it in Room. If the bubble is gone
     * (the Room collector re-synced the list meanwhile), the reply is
     * appended instead.
     */
    private suspend fun replaceBubble(text: String) {
        val finalText = text.trim()
        if (finalText.isEmpty()) return
        val current = _messages.value
        val withoutBubble = if (current.isNotEmpty() && current.last().role == "assistant") {
            current.dropLast(1)
        } else {
            current
        }
        _messages.value = withoutBubble + Message("assistant", finalText)
        chatDao.insert(
            ChatMessageEntity(role = "assistant", content = finalText, timestamp = System.currentTimeMillis())
        )
    }

    /**
     * Turns a CommandEngine action string ("open:com.foo",
     * "fail:app_not_found", "stop", ...) into one honest chat line.
     * The engine already speaks the full confirmation aloud.
     */
    private fun humanizeCommandResult(action: String): String =
        CommandEngine.humanizeAction(action)

    /**
     * Records a spoken voice command and its result in the chat history,
     * so Chat is the record of everything the voice assistant did.
     * Called from the wake-word service after a command runs. Writes
     * real Room rows and updates the in-memory messages flow.
     */
    suspend fun recordVoiceExchange(userText: String, assistantText: String) {
        val cleanUser = userText.trim()
        val cleanAssistant = assistantText.trim()
        if (cleanUser.isEmpty()) return
        _messages.value = _messages.value + Message("user", cleanUser)
        chatDao.insert(
            ChatMessageEntity(role = "user", content = cleanUser, timestamp = System.currentTimeMillis())
        )
        if (cleanAssistant.isNotEmpty()) {
            _messages.value = _messages.value + Message("assistant", cleanAssistant)
            chatDao.insert(
                ChatMessageEntity(role = "assistant", content = cleanAssistant, timestamp = System.currentTimeMillis())
            )
        }
    }

    /**
     * A straight answer to "can you control my phone?" and the like —
     * answered on the phone, never sent to the cloud brain, which does
     * not know what this app can do and was saying it cannot.
     */
    private fun capabilityAnswer(userText: String): String? {
        val n = userText.lowercase(Locale.ENGLISH)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val isCapabilityQuestion = n.contains("can you control") ||
            n.contains("control my phone") ||
            n.startsWith("what can you do")
        if (!isCapabilityQuestion) return null
        return "Yes, Guruvu garu — I can control this phone by your voice. " +
            "Say \"The Structure\", then tell me: open any app, call or message " +
            "anyone, type, scroll, go back or home, change volume, check your " +
            "notifications, and more. I do it on the phone itself — no Google " +
            "Assistant needed. JARVIS OS skills kuda unnayi: \"run inbox brief\" " +
            "for a summary of your notifications, \"run plan tomorrow\" for " +
            "tomorrow's plan, and the JARVIS tab shows the skills, the plan " +
            "and the vault outputs. Say \"Stop\" or \"Aapu\" to stop a running skill."
    }

    suspend fun clearHistory() {
        chatDao.clearAll()
    }

    /**
     * Builds the message list for this turn: system prompt + trimmed history
     * + the new user message. History is trimmed from the oldest turn until
     * the estimated prompt fits the context with room for the reply.
     * [systemText] is the Jarvis prompt for the cloud brains, the partner
     * prompt for the local brain.
     */
    private fun buildHistory(newUserText: String, systemText: String): List<Message> {
        val budgetChars =
            ((SystemPrompt.CONTEXT_SIZE - SystemPrompt.MAX_TOKENS - 64) * SystemPrompt.CHARS_PER_TOKEN).toInt()
        val all = _messages.value.filter { it.content.isNotEmpty() }
        val kept = ArrayDeque<Message>()
        var used = systemText.length + newUserText.length
        for (msg in all.asReversed()) {
            if (used + msg.content.length > budgetChars) break
            kept.addFirst(msg)
            used += msg.content.length
        }
        val out = mutableListOf(Message("system", systemText))
        out.addAll(kept)
        out.add(Message("user", newUserText))
        return out
    }
}
