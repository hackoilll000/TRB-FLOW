package io.github.hackoilll000.trbflow.platform.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import io.github.hackoilll000.trbflow.core.logging.SanitizedLogger
import io.github.hackoilll000.trbflow.domain.voice.OfflineVoiceModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import org.vosk.android.RecognitionListener as VoskRecognitionListener

data class VoiceUiState(
    val isListening: Boolean = false,
    val usingOfflineVosk: Boolean = false,
    val partialTranscript: String = "",
    val lastCommandTranscript: String = "",
    val statusText: String = "Tap mic to speak a command",
    val errorText: String? = null,
)

class VoiceController(
    private val context: Context,
    private val voiceModelManager: OfflineVoiceModelManager,
) {
    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionSeq = AtomicLong(0L)

    @Volatile
    private var voskModel: Model? = null
    @Volatile
    private var voskSpeechService: SpeechService? = null
    @Volatile
    private var androidRecognizer: SpeechRecognizer? = null

    private var wakeWords: List<String> = listOf("fire", "ops", "trb", "teddy")
    private var wakeWordRequired: Boolean = false
    private var languageTag: String = "en-US"
    private var onCommandDispatched: ((String) -> Unit)? = null
    private var onHudUpdate: ((String) -> Unit)? = null

    private var partialFlushJob: Job? = null
    private var voskInitJob: Job? = null
    @Volatile
    private var latestPartialText: String = ""
    @Volatile
    private var currentContinuous: Boolean = false
    private var lastDispatchedText: String = ""
    private var lastDispatchedAtMs: Long = 0L

    fun configure(
        wakeWordsList: List<String>,
        requireWakeWord: Boolean,
        voiceLanguageTag: String,
        onHudMessage: (String) -> Unit,
        onCommand: (String) -> Unit,
    ) {
        wakeWords = wakeWordsList
        wakeWordRequired = requireWakeWord
        languageTag = voiceLanguageTag.ifBlank { "en-US" }
        onHudUpdate = onHudMessage
        onCommandDispatched = onCommand
    }

    fun startListening(preferredPackId: String = "", continuous: Boolean = true) {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            _state.value = VoiceUiState(errorText = "Microphone permission is required for voice commands.")
            return
        }

        stopListeningInternal(resetUi = false)
        currentContinuous = continuous
        val mySession = sessionSeq.incrementAndGet()

        val modelDir = voiceModelManager.resolveActiveModelDirectory(preferredPackId)
        if (modelDir != null && modelDir.exists()) {
            startVoskListening(modelDir, continuous, mySession)
        } else {
            startAndroidSpeechListening(continuous, mySession)
        }
    }

    fun stopListening() {
        stopListeningInternal(resetUi = true)
    }

    private fun stopListeningInternal(resetUi: Boolean) {
        sessionSeq.incrementAndGet()
        voskInitJob?.cancel()
        voskInitJob = null
        partialFlushJob?.cancel()
        partialFlushJob = null
        latestPartialText = ""

        val svc = voskSpeechService
        voskSpeechService = null
        val mdl = voskModel
        voskModel = null

        if (svc != null || mdl != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    svc?.stop()
                    svc?.shutdown()
                }
                runCatching { mdl?.close() }
            }
        }

        mainHandler.post {
            val sr = androidRecognizer
            androidRecognizer = null
            runCatching {
                sr?.cancel()
                sr?.destroy()
            }
        }

        if (resetUi) {
            _state.value = _state.value.copy(
                isListening = false,
                partialTranscript = "",
                statusText = "Tap mic to speak a command",
            )
        }
    }

    private fun startVoskListening(modelDir: File, continuous: Boolean, sessionId: Long) {
        _state.value = _state.value.copy(
            isListening = true,
            usingOfflineVosk = true,
            errorText = null,
            partialTranscript = "",
            statusText = "Loading offline Vosk voice…",
        )
        voskInitJob = scope.launch(Dispatchers.IO) {
            try {
                val model = Model(modelDir.absolutePath)
                if (!isActive || sessionSeq.get() != sessionId) {
                    runCatching { model.close() }
                    return@launch
                }
                val recognizer = Recognizer(model, 16000.0f)
                val service = SpeechService(recognizer, 16000.0f)
                if (!isActive || sessionSeq.get() != sessionId) {
                    runCatching {
                        service.stop()
                        service.shutdown()
                    }
                    runCatching { model.close() }
                    return@launch
                }

                voskModel = model
                voskSpeechService = service

                mainHandler.post {
                    if (sessionSeq.get() != sessionId) return@post
                    _state.value = _state.value.copy(
                        isListening = true,
                        usingOfflineVosk = true,
                        statusText = if (wakeWordRequired) "Offline Voice Ready (say wake word + command)" else "Offline Voice Listening…",
                    )
                    onHudUpdate?.invoke("Offline Mic Listening…")
                }

                service.startListening(object : VoskRecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {
                        if (sessionSeq.get() != sessionId) return
                        val partial = extractVoskText(hypothesis, "partial")
                        if (partial.isBlank() || partial == "huh") return
                        mainHandler.post {
                            if (sessionSeq.get() != sessionId) return@post
                            if (partial != latestPartialText) {
                                latestPartialText = partial
                                _state.value = _state.value.copy(
                                    partialTranscript = partial,
                                    statusText = "Hearing: $partial",
                                )
                                onHudUpdate?.invoke("Hearing: ${partial.take(28)}")
                                schedulePartialAutoFlush(partial, sessionId)
                            }
                        }
                    }

                    override fun onResult(hypothesis: String?) {
                        if (sessionSeq.get() != sessionId) return
                        val text = extractVoskText(hypothesis, "text")
                        if (text.isNotBlank() && text != "huh") {
                            mainHandler.post {
                                if (sessionSeq.get() != sessionId) return@post
                                partialFlushJob?.cancel()
                                latestPartialText = ""
                                dispatchTranscript(text)
                            }
                        }
                    }

                    override fun onFinalResult(hypothesis: String?) {
                        if (sessionSeq.get() != sessionId) return
                        val text = extractVoskText(hypothesis, "text").ifBlank { latestPartialText }
                        if (text.isNotBlank() && text != "huh") {
                            mainHandler.post {
                                if (sessionSeq.get() != sessionId) return@post
                                partialFlushJob?.cancel()
                                latestPartialText = ""
                                dispatchTranscript(text)
                            }
                        }
                    }

                    override fun onError(exception: Exception?) {
                        if (sessionSeq.get() != sessionId) return
                        mainHandler.post {
                            if (sessionSeq.get() != sessionId) return@post
                            _state.value = _state.value.copy(
                                isListening = false,
                                errorText = exception?.message ?: "Vosk mic error",
                                statusText = "Offline mic paused",
                            )
                        }
                    }

                    override fun onTimeout() {
                        if (sessionSeq.get() != sessionId) return
                        val pending = latestPartialText
                        if (pending.isNotBlank()) {
                            mainHandler.post {
                                if (sessionSeq.get() != sessionId) return@post
                                latestPartialText = ""
                                dispatchTranscript(pending)
                            }
                        }
                    }
                })
            } catch (t: Throwable) {
                SanitizedLogger.e("VoiceController", "Vosk unavailable/error, switching to System SpeechRecognizer", t)
                if (sessionSeq.get() == sessionId) {
                    mainHandler.post {
                        if (sessionSeq.get() == sessionId) {
                            startAndroidSpeechListening(continuous, sessionId)
                        }
                    }
                }
            }
        }
    }

    private fun schedulePartialAutoFlush(snapshot: String, sessionId: Long) {
        partialFlushJob?.cancel()
        partialFlushJob = scope.launch {
            delay(1150L)
            if (sessionSeq.get() != sessionId) return@launch
            val current = latestPartialText.trim()
            if (current.isNotBlank() && current == snapshot.trim()) {
                latestPartialText = ""
                dispatchTranscript(current)
            }
        }
    }

    private fun startAndroidSpeechListening(continuous: Boolean, sessionId: Long) {
        mainHandler.post {
            if (sessionSeq.get() != sessionId) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _state.value = VoiceUiState(
                    isListening = false,
                    errorText = "No speech service installed. Download an offline Vosk pack in Models.",
                )
                return@post
            }
            val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
            if (sr == null) {
                _state.value = VoiceUiState(isListening = false, errorText = "Unable to initialize speech recognizer.")
                return@post
            }
            androidRecognizer = sr
            _state.value = _state.value.copy(
                isListening = true,
                usingOfflineVosk = false,
                errorText = null,
                partialTranscript = "",
                statusText = "Listening (System Speech)…",
            )
            onHudUpdate?.invoke("System Mic Listening…")

            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (sessionSeq.get() != sessionId) return
                    val pending = latestPartialText
                    if (pending.isNotBlank()) {
                        latestPartialText = ""
                        dispatchTranscript(pending)
                    } else {
                        _state.value = _state.value.copy(
                            isListening = false,
                            statusText = "Voice idle (code $error)",
                        )
                    }
                    if (continuous &&
                        sessionSeq.get() == sessionId &&
                        (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    ) {
                        mainHandler.postDelayed({
                            if (sessionSeq.get() == sessionId) {
                                startAndroidSpeechListening(true, sessionId)
                            }
                        }, 300L)
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (sessionSeq.get() != sessionId) return
                    partialFlushJob?.cancel()
                    val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (best.isNotBlank()) {
                        latestPartialText = ""
                        dispatchTranscript(best)
                    }
                    if (continuous && sessionSeq.get() == sessionId) {
                        mainHandler.postDelayed({
                            if (sessionSeq.get() == sessionId) {
                                startAndroidSpeechListening(true, sessionId)
                            }
                        }, 250L)
                    } else {
                        _state.value = _state.value.copy(isListening = false)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (sessionSeq.get() != sessionId) return
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (partial.isNotBlank() && partial != latestPartialText) {
                        latestPartialText = partial
                        _state.value = _state.value.copy(
                            partialTranscript = partial,
                            statusText = "Hearing: $partial",
                        )
                        onHudUpdate?.invoke("Hearing: ${partial.take(28)}")
                        schedulePartialAutoFlush(partial, sessionId)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            runCatching { sr.startListening(intent) }.onFailure { err ->
                _state.value = VoiceUiState(isListening = false, errorText = err.message ?: "Speech listen error")
            }
        }
    }

    private fun dispatchTranscript(rawText: String) {
        val clean = rawText.trim()
        if (clean.isBlank()) return

        val extracted = OfflineVoiceModelManager.extractCommandIfWakeWordMatches(
            transcript = clean,
            wakeWords = wakeWords,
            wakeWordRequired = wakeWordRequired,
        )

        if (extracted.isNullOrBlank()) {
            _state.value = _state.value.copy(
                partialTranscript = clean,
                statusText = "Heard \"$clean\" (waiting for wake word: ${wakeWords.firstOrNull() ?: "trb"})",
            )
            onHudUpdate?.invoke("Say wake word + command")
            return
        }

        val now = System.currentTimeMillis()
        if (extracted.equals(lastDispatchedText, ignoreCase = true) && (now - lastDispatchedAtMs) < 2500L) {
            return
        }
        lastDispatchedText = extracted
        lastDispatchedAtMs = now

        val stopAfterCommand = !currentContinuous
        _state.value = _state.value.copy(
            isListening = !stopAfterCommand,
            partialTranscript = "",
            lastCommandTranscript = extracted,
            statusText = "Executed: $extracted",
        )
        onHudUpdate?.invoke("Running: ${extracted.take(28)}")
        SanitizedLogger.i("VoiceController", "Dispatching spoken command (${extracted.length} chars)")
        onCommandDispatched?.invoke(extracted)

        if (stopAfterCommand) {
            // Stop single-shot mic cleanly without wiping statusText / lastCommandTranscript
            sessionSeq.incrementAndGet()
            voskInitJob?.cancel()
            voskInitJob = null
            partialFlushJob?.cancel()
            partialFlushJob = null
            val svc = voskSpeechService
            voskSpeechService = null
            val mdl = voskModel
            voskModel = null
            if (svc != null || mdl != null) {
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        svc?.stop()
                        svc?.shutdown()
                    }
                    runCatching { mdl?.close() }
                }
            }
            mainHandler.post {
                val sr = androidRecognizer
                androidRecognizer = null
                runCatching {
                    sr?.cancel()
                    sr?.destroy()
                }
            }
        }
    }

    private fun extractVoskText(jsonStr: String?, key: String): String {
        if (jsonStr.isNullOrBlank()) return ""
        return runCatching {
            JSONObject(jsonStr).optString(key, "").trim()
        }.getOrDefault("")
    }
}
