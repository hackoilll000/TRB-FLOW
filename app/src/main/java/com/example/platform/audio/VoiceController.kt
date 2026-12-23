package com.example.platform.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.logging.SanitizedLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Native Android voice controller wrapping SpeechRecognizer (user-initiated) and TextToSpeech.
 * Supports English, Hindi, and Bengali BCP-47 tags without continuous background recording.
 */
class VoiceController(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun startListening(
        languageTag: String,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        startListeningInternal(languageTag, preferOffline = false, onFinalResult, onError)
    }

    private fun startListeningInternal(
        languageTag: String,
        preferOffline: Boolean,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            val msg = "Android SpeechRecognizer unavailable. Enable Offline Voice Control in Models tab (works with zero Google services)."
            _lastError.value = msg
            onError(msg)
            return
        }
        runOnMain {
            cancelAndDestroyRecognizer()
            _partialText.value = ""
            _lastError.value = null

            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _isListening.value = false
                }
                override fun onError(error: Int) {
                    _isListening.value = false
                    cancelAndDestroyRecognizer()
                    if (!preferOffline && (
                            error == SpeechRecognizer.ERROR_NETWORK ||
                                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                                error == SpeechRecognizer.ERROR_SERVER
                            )
                    ) {
                        startListeningInternal(languageTag, preferOffline = true, onFinalResult, onError)
                        return
                    }
                    val msg = mapRecognizerError(error)
                    _lastError.value = msg
                    onError(msg)
                }
                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    val fallback = text.ifEmpty { _partialText.value.trim() }
                    _partialText.value = fallback
                    cancelAndDestroyRecognizer()
                    if (fallback.isNotEmpty()) {
                        _lastError.value = null
                        onFinalResult(fallback)
                    } else {
                        val msg = "No speech recognized. Try again."
                        _lastError.value = msg
                        onError(msg)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) _partialText.value = text
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            runCatching {
                sr.startListening(intent)
                _isListening.value = true
            }.onFailure { e ->
                _isListening.value = false
                cancelAndDestroyRecognizer()
                val msg = "Could not start voice recognition: ${e.message}"
                _lastError.value = msg
                onError(msg)
            }
        }
    }

    /** Stops recording cleanly so Android finalizes and delivers onResults() instead of discarding speech. */
    fun stopListening() {
        runOnMain {
            runCatching { recognizer?.stopListening() }
            _isListening.value = false
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    private fun cancelAndDestroyRecognizer() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        _isListening.value = false
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    fun ensureTtsInitialized(onReady: (() -> Unit)? = null) {
        if (tts != null) {
            if (ttsReady) onReady?.invoke()
            return
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { _isSpeaking.value = true }
                    override fun onDone(utteranceId: String?) { _isSpeaking.value = false }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { _isSpeaking.value = false }
                    override fun onError(utteranceId: String?, errorCode: Int) { _isSpeaking.value = false }
                })
                onReady?.invoke()
            } else {
                SanitizedLogger.w("Voice", "TextToSpeech initialization failed with status=$status")
            }
        }
    }

    fun speak(text: String, languageTag: String, speed: Float, volume: Float) {
        if (text.isBlank()) return
        ensureTtsInitialized {
            val engine = tts ?: return@ensureTtsInitialized
            val locale = Locale.forLanguageTag(languageTag)
            engine.language = locale
            engine.setSpeechRate(speed.coerceIn(0.6f, 2.0f))
            val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0.1f, 1.0f)) }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    /** Immediately cancels and destroys the active recognizer (used by emergency stop / lifecycle cleanup). */
    fun cancelListening() {
        runOnMain { cancelAndDestroyRecognizer() }
    }

    fun release() {
        cancelListening()
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private fun mapRecognizerError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_CLIENT -> "Speech client stopped."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine is busy."
        SpeechRecognizer.ERROR_SERVER -> "Speech server error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        else -> "Speech recognition error ($code)."
    }

    companion object {
        val SUPPORTED_LANGUAGES = listOf(
            "en-US" to "English (US)",
            "en-IN" to "English (India)",
            "hi-IN" to "हिन्दी (Hindi)",
            "bn-BD" to "বাংলা (Bengali)",
        )
    }
}
