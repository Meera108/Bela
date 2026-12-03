package com.example.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

private const val TAG = "VoiceEngine"
private const val SAMPLE_RATE_HZ = 16_000
private const val SINGLE_MAX_AUDIO_MS = 10_000L
private const val CONTINUOUS_MAX_PHRASE_MS = 12_000L
private const val SILENCE_STOP_MS = 1_300L
private const val SPEECH_RMS_THRESHOLD = 420.0
private const val PRE_ROLL_MAX_BYTES = 16_000 // ~0.5s pre-roll buffer so first syllable isn't clipped

data class VoiceListenError(
    val code: Int,
    val message: String,
    val isBenignSilence: Boolean
)

class VoiceEngine(private val context: Context) {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var speechRecognizer: SpeechRecognizer? = null
    private var audioRecordJob: Job? = null
    private var isRecordingAudio = false
    private var stopRecordingRequested = false

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private var currentLocaleTag: String = "en-IN"

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    applyFemaleVoiceProfile(currentLocaleTag)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }
                    })
                } else {
                    Log.w(TAG, "TTS initialization failed with status: $status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialize TextToSpeech", e)
        }
    }

    fun setLocaleTag(localeTag: String) {
        currentLocaleTag = localeTag
        if (isTtsReady) {
            applyFemaleVoiceProfile(localeTag)
        }
    }

    private fun applyFemaleVoiceProfile(localeTag: String) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(localeTag)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }

        try {
            val availableVoices: Set<Voice>? = engine.voices
            val femaleHintKeywords = listOf(
                "female", "f00", "sfg", "ena", "hia",
                "in-x-enc", "in-x-hid", "wavenet-a", "wavenet-d"
            )
            val matchingLocaleVoices = availableVoices
                ?.filter { voice ->
                    voice.locale.language.equals(locale.language, ignoreCase = true)
                }
                .orEmpty()

            val preferredVoice = matchingLocaleVoices.firstOrNull { voice ->
                val lower = voice.name.lowercase()
                femaleHintKeywords.any { hint -> lower.contains(hint) }
            } ?: matchingLocaleVoices.firstOrNull { voice ->
                !voice.name.lowercase().contains("male") && !voice.name.lowercase().contains("m00")
            }

            if (preferredVoice != null) {
                engine.voice = preferredVoice
            }
        } catch (e: Exception) {
            Log.w(TAG, "Voice selection fallback to default locale voice", e)
        }

        engine.setPitch(1.08f)
        engine.setSpeechRate(1.0f)
    }

    fun speak(text: String) {
        if (!isTtsReady || text.isBlank()) return
        try {
            if (_isListening.value || isRecordingAudio) {
                stopListening()
            }
            val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
            if (result == TextToSpeech.SUCCESS) {
                _isSpeaking.value = true
            }
        } catch (e: Exception) {
            _isSpeaking.value = false
            Log.e(TAG, "TTS speak failed", e)
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
            _isSpeaking.value = false
        } catch (e: Exception) {
            Log.w(TAG, "TTS stop failed", e)
        }
    }

    fun hasSystemSpeechRecognizer(): Boolean {
        val classic = SpeechRecognizer.isRecognitionAvailable(context)
        val onDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        } else {
            false
        }
        return classic || onDevice
    }

    fun startListening(
        localeTag: String,
        continuousMode: Boolean = false,
        onFinalTranscript: (String) -> Unit,
        onAudioCaptured: (ByteArray) -> Unit,
        onError: (VoiceListenError) -> Unit
    ) {
        stopSpeaking()
        if (hasSystemSpeechRecognizer()) {
            startSystemSpeechRecognizer(
                localeTag = localeTag,
                continuousMode = continuousMode,
                onFinalTranscript = onFinalTranscript,
                onFallbackToAudio = {
                    startDirectAudioCapture(continuousMode, onAudioCaptured, onError)
                },
                onError = onError
            )
        } else {
            startDirectAudioCapture(continuousMode, onAudioCaptured, onError)
        }
    }

    private fun startSystemSpeechRecognizer(
        localeTag: String,
        continuousMode: Boolean,
        onFinalTranscript: (String) -> Unit,
        onFallbackToAudio: () -> Unit,
        onError: (VoiceListenError) -> Unit
    ) {
        try {
            speechRecognizer?.destroy()
            val recognizer = if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                onFallbackToAudio()
                return
            }

            speechRecognizer = recognizer.apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                        _partialTranscript.value = ""
                        _audioLevel.value = 0.15f
                    }

                    override fun onBeginningOfSpeech() {
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                        _audioLevel.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _audioLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _audioLevel.value = 0f
                        if (error == SpeechRecognizer.ERROR_CLIENT ||
                            error == SpeechRecognizer.ERROR_SERVER ||
                            error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                        ) {
                            Log.w(TAG, "System recognizer failed ($error), switching to direct Gemini audio capture")
                            onFallbackToAudio()
                            return
                        }

                        val isBenign = error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                        val message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH ->
                                if (continuousMode) "" else "Awaaz clear nahi mili. Dobara mic tap karke boliye."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                if (continuousMode) "" else "Koi voice sunai nahi di. Mic tap karke phir boliye."
                            SpeechRecognizer.ERROR_AUDIO ->
                                "Microphone audio capture nahi ho paya."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                                if (continuousMode) "" else "Voice recognizer ready ho raha hai, dubara tap karein."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission allow karein."
                            else -> "Voice capture error ($error). Dobara try karein."
                        }
                        onError(VoiceListenError(error, message, isBenign))
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _audioLevel.value = 0f
                        val matches =
                            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull().orEmpty().trim()
                        if (text.isNotEmpty()) {
                            _partialTranscript.value = text
                            onFinalTranscript(text)
                        } else {
                            onError(
                                VoiceListenError(
                                    code = SpeechRecognizer.ERROR_NO_MATCH,
                                    message = if (continuousMode) "" else "Koi command detect nahi hui.",
                                    isBenignSilence = true
                                )
                            )
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches =
                            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull().orEmpty()
                        if (partial.isNotEmpty()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "System SpeechRecognizer unavailable, falling back to direct audio", e)
            onFallbackToAudio()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startDirectAudioCapture(
        continuousMode: Boolean,
        onAudioCaptured: (ByteArray) -> Unit,
        onError: (VoiceListenError) -> Unit
    ) {
        if (isRecordingAudio) return
        stopRecordingRequested = false
        isRecordingAudio = true
        _isListening.value = true
        _partialTranscript.value = if (continuousMode) {
            ""
        } else {
            "Sun rahi hoon... boliye (tap again to send)"
        }
        _audioLevel.value = 0.14f

        audioRecordJob?.cancel()
        audioRecordJob = engineScope.launch {
            val capturedResult = withContext(Dispatchers.IO) {
                var recorder: AudioRecord? = null
                try {
                    val minBuf = AudioRecord.getMinBufferSize(
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(4096)

                    recorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )

                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        recorder.release()
                        recorder = AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            SAMPLE_RATE_HZ,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf * 2
                        )
                    }

                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        return@withContext Result.failure<ByteArray>(
                            IllegalStateException("Microphone hardware initialize nahi ho paya.")
                        )
                    }

                    recorder.startRecording()
                    val preRollBuffer = ByteArrayOutputStream()
                    val pcmOutput = ByteArrayOutputStream()
                    val shortBuf = ShortArray(minBuf / 2)
                    val startMs = System.currentTimeMillis()
                    var speechStartMs = 0L
                    var heardSpeech = false
                    var lastSpeechMs = startMs
                    var peakRms = 0.0

                    while (isActive && !stopRecordingRequested) {
                        val now = System.currentTimeMillis()
                        if (!continuousMode && (now - startMs) >= SINGLE_MAX_AUDIO_MS) break
                        if (heardSpeech && (now - speechStartMs) >= CONTINUOUS_MAX_PHRASE_MS) break

                        val readCount = recorder.read(shortBuf, 0, shortBuf.size)
                        if (readCount > 0) {
                            var sumSq = 0.0
                            val byteBuffer = ByteBuffer.allocate(readCount * 2)
                                .order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until readCount) {
                                val sample = shortBuf[i]
                                byteBuffer.putShort(sample)
                                sumSq += sample.toDouble() * sample.toDouble()
                            }
                            val chunkBytes = byteBuffer.array()
                            val rms = sqrt(sumSq / readCount)
                            if (rms > peakRms) peakRms = rms
                            val normalized = (rms / 4500.0).toFloat().coerceIn(0.08f, 1f)
                            _audioLevel.value = normalized

                            if (!heardSpeech) {
                                // Keep a rolling ~0.5s pre-roll buffer while waiting patiently in continuous mode
                                preRollBuffer.write(chunkBytes)
                                if (preRollBuffer.size() > PRE_ROLL_MAX_BYTES * 2) {
                                    val all = preRollBuffer.toByteArray()
                                    preRollBuffer.reset()
                                    preRollBuffer.write(all, all.size - PRE_ROLL_MAX_BYTES, PRE_ROLL_MAX_BYTES)
                                }
                                if (rms >= SPEECH_RMS_THRESHOLD) {
                                    heardSpeech = true
                                    speechStartMs = now
                                    lastSpeechMs = now
                                    pcmOutput.write(preRollBuffer.toByteArray())
                                    _partialTranscript.value = "Voice detected... sun rahi hoon"
                                }
                            } else {
                                pcmOutput.write(chunkBytes)
                                if (rms >= SPEECH_RMS_THRESHOLD) {
                                    lastSpeechMs = now
                                } else if ((now - lastSpeechMs) >= SILENCE_STOP_MS) {
                                    break
                                }
                            }
                        }
                    }

                    val pcmBytes = if (heardSpeech) pcmOutput.toByteArray() else ByteArray(0)
                    if (pcmBytes.size < SAMPLE_RATE_HZ / 3 || (!heardSpeech && !stopRecordingRequested)) {
                        return@withContext Result.failure<ByteArray>(
                            IllegalStateException("SILENCE_DETECTED")
                        )
                    }

                    Result.success(wrapPcmAsWav(pcmBytes, SAMPLE_RATE_HZ, 1, 16))
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    try {
                        recorder?.stop()
                    } catch (_: Exception) {
                    }
                    try {
                        recorder?.release()
                    } catch (_: Exception) {
                    }
                }
            }

            isRecordingAudio = false
            _isListening.value = false
            _audioLevel.value = 0f
            _partialTranscript.value = ""

            capturedResult.onSuccess { wavBytes ->
                onAudioCaptured(wavBytes)
            }.onFailure { err ->
                if (err.message == "SILENCE_DETECTED") {
                    onError(
                        VoiceListenError(
                            code = SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                            message = if (continuousMode) "" else "Koi awaaz record nahi hui. Mic tap karke saaf boliye.",
                            isBenignSilence = true
                        )
                    )
                } else {
                    onError(
                        VoiceListenError(
                            code = SpeechRecognizer.ERROR_AUDIO,
                            message = err.localizedMessage ?: "Microphone record nahi kar paya.",
                            isBenignSilence = true
                        )
                    )
                }
            }
        }
    }

    private fun wrapPcmAsWav(
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val totalDataLen = pcmData.size + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmData.size)
        }.array()
        return header + pcmData
    }

    fun stopListening() {
        stopRecordingRequested = true
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.w(TAG, "stopListening failed", e)
        }
        if (!isRecordingAudio) {
            _isListening.value = false
            _audioLevel.value = 0f
        }
    }

    fun destroy() {
        stopRecordingRequested = true
        audioRecordJob?.cancel()
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (e: Exception) {
            Log.w(TAG, "destroy SpeechRecognizer failed", e)
        }
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
        } catch (e: Exception) {
            Log.w(TAG, "destroy TTS failed", e)
        }
        engineScope.cancel()
    }
}
