package app.truckie

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * v0.12.0: Truckie listens in-app instead of opening the phone's voice typing pop-up.
 *
 * The pop-up gave up after a second or two of quiet and closed, which ended the whole voice session.
 * Here a quiet spell, a "didn't catch that" or a timeout just opens the mic again, so it keeps
 * listening until the driver says "done" / "stop", taps Stop, leaves Truckie, or says nothing at
 * all for [IDLE_LIMIT_MS] (1.17: 30 s; 20 s, and no note, when Start/Continue opened the mic). Each pause is also allowed to be much longer before a stop counts as
 * finished (some phones ignore the silence hints; the restart covers those).
 *
 * Needs the microphone permission; MainActivity falls back to the old pop-up without it.
 */
class VoiceListener(
    private val context: Context,
    /** Words heard; return true to keep listening. */
    private val onHeard: (String) -> Boolean,
    /** Live words while talking ("" when quiet), for the listening card. */
    private val onPartial: (String) -> Unit,
    /** The session ended; [why] is a note for the driver, or null for a normal finish. */
    private val onEnded: (why: String?) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var lastSpeechAt = 0L
    private var hardErrors = 0
    private var idleLimitMs = IDLE_LIMIT_MS
    private var quietEnd = false
    // 1.17: checks the quiet time every second, so the mic goes off on time even mid-listen.
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            if (SystemClock.elapsedRealtime() - lastSpeechAt > idleLimitMs) idleOut() else main.postDelayed(this, 1_000L)
        }
    }

    val isRunning get() = running

    /**
     * [idleLimitMs]: no words for this long turns the mic off. [quiet]: end without a note
     * (the auto-started mic after Start/Continue).
     */
    fun start(idleLimitMs: Long = IDLE_LIMIT_MS, quiet: Boolean = false) {
        if (running) return
        running = true
        hardErrors = 0
        this.idleLimitMs = idleLimitMs
        quietEnd = quiet
        lastSpeechAt = SystemClock.elapsedRealtime()
        main.postDelayed(watchdog, 1_000L)
        listenOnce()
    }

    private fun idleOut() =
        stop(if (quietEnd) null else "🎤 Mic off: nothing heard for ${idleLimitMs / 1000} seconds. Tap 🎤 to start again.")

    /** Driver tapped Stop, or Truckie went to the background. */
    fun stop(why: String? = null) {
        if (!running) return
        running = false
        main.removeCallbacksAndMessages(null)
        recognizer?.run { cancel(); destroy() }
        recognizer = null
        onPartial("")
        onEnded(why)
    }

    private fun listenOnce() {
        if (!running) return
        if (SystemClock.elapsedRealtime() - lastSpeechAt > idleLimitMs) {
            idleOut()
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Room to pause mid-address ("258 Leitchs Road … Brendale") before Truckie takes it.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, SILENCE_MS)
        try {
            r.startListening(intent)
        } catch (_: Exception) {
            retry(hard = true)
        }
    }

    /** Open the mic again shortly (a recogniser can't restart inside its own callback). */
    private fun retry(hard: Boolean, fresh: Boolean = false) {
        if (!running) return
        if (hard && ++hardErrors > 5) {
            stop("🎤 Voice stopped: the phone's speech service kept failing. Tap 🎤 to try again.")
            return
        }
        if (fresh) { recognizer?.destroy(); recognizer = null }
        main.postDelayed({ listenOnce() }, if (hard) 600L else 150L)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() { lastSpeechAt = SystemClock.elapsedRealtime() }
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val words = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!words.isNullOrBlank()) { lastSpeechAt = SystemClock.elapsedRealtime(); onPartial(words) }
        }

        override fun onResults(results: Bundle?) {
            if (!running) return
            hardErrors = 0
            onPartial("")
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (heard.isNullOrBlank()) { retry(hard = false); return }
            lastSpeechAt = SystemClock.elapsedRealtime()
            if (onHeard(heard)) retry(hard = false) else stop()
        }

        override fun onError(error: Int) {
            if (!running) return
            onPartial("")
            when (error) {
                // Quiet, or nothing it could make out: just listen again.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> retry(hard = false)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> retry(hard = true, fresh = true)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    stop("🎤 Truckie needs the microphone. Allow it in Settings > Apps > Truckie > Permissions.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    retry(hard = true, fresh = true)
                else -> retry(hard = true, fresh = true)
            }
        }
    }

    companion object {
        /** Quiet this long ends one stop (the phone may cap it lower). */
        const val SILENCE_MS = 6_000L
        /** No words at all for this long turns the mic off (1.17: was 5 minutes). */
        const val IDLE_LIMIT_MS = 30_000L
        /** 1.17: the mic Start/Continue opens by itself closes quietly after this much quiet. */
        const val AUTO_IDLE_LIMIT_MS = 20_000L

        fun available(context: Context) = SpeechRecognizer.isRecognitionAvailable(context)
    }
}
