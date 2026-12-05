package com.heygobi.app

import android.app.Application
import com.heygobi.app.audio.TtsEngine
import com.heygobi.app.audio.VoskManager
import com.heygobi.app.brain.ChatRepository
import com.heygobi.app.brain.GeminiClient
import com.heygobi.app.brain.GroqClient
import com.heygobi.app.brain.LlamaBridge
import com.heygobi.app.data.AppDatabase
import com.heygobi.app.security.PasscodeManager
import com.heygobi.app.security.SecureStore
import com.heygobi.app.voice.CommandEngine
import com.heygobi.app.voice.SpeakerVerifier

/**
 * The Structure — application entry point (v2.0.0 rebuild).
 *
 * Every shared singleton is created here exactly once and handed to the
 * UI, the wake-word service and the accessibility service. Creation order
 * follows the dependency order: storage first, then the clients that read
 * keys from it, then the repository that wires them together.
 *
 * The on-device brain (llama.cpp) is never loaded at startup. With a Groq
 * or Gemini key saved it stays unloaded until both cloud brains fail;
 * without a key it loads on first chat. That keeps the app opening fast
 * and keeps the 2.8 GB model out of RAM until it is actually needed.
 */
class HeyGobiApp : Application() {

    lateinit var secureStore: SecureStore
        private set
    lateinit var passcodeManager: PasscodeManager
        private set
    lateinit var database: AppDatabase
        private set
    lateinit var llamaBridge: LlamaBridge
        private set
    lateinit var groqClient: GroqClient
        private set
    lateinit var geminiClient: GeminiClient
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var voskManager: VoskManager
        private set
    lateinit var speakerVerifier: SpeakerVerifier
        private set
    lateinit var ttsEngine: TtsEngine
        private set

    /**
     * The command engine for TYPED chat. It is the same engine as the
     * voice path, but its listenHook stays null: confirmations speak aloud
     * via TTS (like voice), while a confirmation that needs a spoken "yes"
     * safely declines instead of hanging. Created lazily on the first
     * typed command.
     */
    val chatCommandEngine: CommandEngine by lazy { CommandEngine(this, this) }

    override fun onCreate() {
        super.onCreate()
        secureStore = SecureStore(this)
        passcodeManager = PasscodeManager(secureStore)
        database = AppDatabase.get(this)
        llamaBridge = LlamaBridge(this)
        groqClient = GroqClient(this, secureStore)
        geminiClient = GeminiClient(this, secureStore)
        chatRepository = ChatRepository(
            database.chatDao(),
            llamaBridge,
            groqClient,
            geminiClient,
            secureStore
        ) { chatCommandEngine }
        voskManager = VoskManager(this)
        speakerVerifier = SpeakerVerifier(this, secureStore)
        ttsEngine = TtsEngine(this)
    }

    override fun onTerminate() {
        super.onTerminate()
        if (::ttsEngine.isInitialized) {
            ttsEngine.shutdown()
        }
    }
}
