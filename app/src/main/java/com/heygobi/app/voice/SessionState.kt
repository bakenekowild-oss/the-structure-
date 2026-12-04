package com.heygobi.app.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process session state shared by the WakeWordService, the
 * PasscodeActivity and the voice UI (same process, so a plain object is
 * enough). The passcode result is consumed once by the service.
 *
 * The service publishes the command session (listening / live heard text
 * / heard text / result) and the overlay and the full-screen activity
 * render it — so after the passcode the user SEES the app listening
 * instead of staring at a Setup screen.
 *
 * [liveHeard] is the running partial recognition while listening: the
 * panel shows what the mic hears as it hears it, and replaces it with
 * the final text once the utterance is complete.
 */
object SessionState {

    enum class PasscodeResult { OK, FAILED, TIMEOUT }

    private val _passcodeResult = MutableStateFlow<PasscodeResult?>(null)
    val passcodeResult: StateFlow<PasscodeResult?> = _passcodeResult.asStateFlow()

    fun setPasscodeResult(result: PasscodeResult) {
        _passcodeResult.value = result
    }

    fun resetPasscodeResult() {
        _passcodeResult.value = null
    }

    // --- Voice-command session ---

    private val _commandListening = MutableStateFlow(false)
    val commandListening: StateFlow<Boolean> = _commandListening.asStateFlow()

    /** Running partial recognition while listening (live heard text). */
    private val _liveHeard = MutableStateFlow<String?>(null)
    val liveHeard: StateFlow<String?> = _liveHeard.asStateFlow()

    /** Final recognised command text. */
    private val _commandHeard = MutableStateFlow<String?>(null)
    val commandHeard: StateFlow<String?> = _commandHeard.asStateFlow()

    /** Human-readable result of the executed command. */
    private val _commandResult = MutableStateFlow<String?>(null)
    val commandResult: StateFlow<String?> = _commandResult.asStateFlow()

    fun setCommandListening(listening: Boolean) {
        _commandListening.value = listening
    }

    fun setLiveHeard(text: String?) {
        _liveHeard.value = text
    }

    fun setCommandHeard(text: String?) {
        _commandHeard.value = text
    }

    fun setCommandResult(text: String?) {
        _commandResult.value = text
    }

    /** Clears every command-UI field at once for a fresh session. */
    fun resetSession() {
        _commandHeard.value = null
        _commandResult.value = null
        _liveHeard.value = null
    }
}
