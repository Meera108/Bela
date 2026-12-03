package com.example.system

import com.example.ai.JarvisActionType
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedNotification(
    val key: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val timestampMillis: Long
)

data class BelaBackgroundResultEvent(
    val userCommand: String,
    val action: JarvisActionType,
    val replyText: String,
    val executionDetail: String,
    val succeeded: Boolean
)

object BelaRuntimeState {
    private val _isSleepMode = MutableStateFlow(false)
    val isSleepMode: StateFlow<Boolean> = _isSleepMode.asStateFlow()

    private val _isGuardianRunning = MutableStateFlow(false)
    val isGuardianRunning: StateFlow<Boolean> = _isGuardianRunning.asStateFlow()

    private val _isServiceListening = MutableStateFlow(false)
    val isServiceListening: StateFlow<Boolean> = _isServiceListening.asStateFlow()

    private val _serviceAudioLevel = MutableStateFlow(0f)
    val serviceAudioLevel: StateFlow<Float> = _serviceAudioLevel.asStateFlow()

    private val _servicePartialTranscript = MutableStateFlow("")
    val servicePartialTranscript: StateFlow<String> = _servicePartialTranscript.asStateFlow()

    private val _autoReadNotifications = MutableStateFlow(true)
    val autoReadNotifications: StateFlow<Boolean> = _autoReadNotifications.asStateFlow()

    private val _voiceFeedbackEnabled = MutableStateFlow(true)
    val voiceFeedbackEnabled: StateFlow<Boolean> = _voiceFeedbackEnabled.asStateFlow()

    private val _speechLocaleTag = MutableStateFlow("en-IN")
    val speechLocaleTag: StateFlow<String> = _speechLocaleTag.asStateFlow()

    private val _isNotificationListenerOnline = MutableStateFlow(false)
    val isNotificationListenerOnline: StateFlow<Boolean> =
        _isNotificationListenerOnline.asStateFlow()

    private val _capturedNotifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
    val capturedNotifications: StateFlow<List<CapturedNotification>> =
        _capturedNotifications.asStateFlow()

    private val _backgroundResultEvents = MutableSharedFlow<BelaBackgroundResultEvent>(extraBufferCapacity = 8)
    val backgroundResultEvents: SharedFlow<BelaBackgroundResultEvent> =
        _backgroundResultEvents.asSharedFlow()

    private val _newNotificationEvents = MutableSharedFlow<CapturedNotification>(extraBufferCapacity = 16)
    val newNotificationEvents: SharedFlow<CapturedNotification> = _newNotificationEvents.asSharedFlow()

    private val wakeWordPhrases = listOf(
        "sleep mode off",
        "sleep mode band",
        "sleep off",
        "exit sleep mode",
        "wake up bela",
        "wake up",
        "bela uth jao",
        "bela jag jao",
        "uth jao bela",
        "jag jao bela",
        "bela wake up"
    )

    fun isWakeFromSleepCommand(transcript: String): Boolean {
        val normalized = transcript.lowercase().trim()
        return wakeWordPhrases.any { phrase -> normalized.contains(phrase) }
    }

    fun isEnterSleepCommand(transcript: String): Boolean {
        val normalized = transcript.lowercase().trim()
        if (isWakeFromSleepCommand(normalized)) return false
        return normalized.contains("sleep mode on") ||
            normalized == "sleep mode" ||
            normalized.contains("sleep mode chalu") ||
            normalized.contains("sleep mode mein jao") ||
            normalized.contains("sleep mode pe bhej") ||
            normalized.contains("go to sleep") ||
            normalized.contains("bela so jao") ||
            normalized.contains("so jao bela")
    }

    fun setSleepMode(enabled: Boolean) {
        _isSleepMode.value = enabled
    }

    fun setGuardianRunning(running: Boolean) {
        _isGuardianRunning.value = running
        if (!running) {
            _isServiceListening.value = false
            _serviceAudioLevel.value = 0f
        }
    }

    fun updateServiceVoiceState(
        listening: Boolean,
        audioLevel: Float = _serviceAudioLevel.value,
        partial: String = _servicePartialTranscript.value
    ) {
        _isServiceListening.value = listening
        _serviceAudioLevel.value = audioLevel
        _servicePartialTranscript.value = partial
    }

    fun setAutoReadNotifications(enabled: Boolean) {
        _autoReadNotifications.value = enabled
    }

    fun setVoiceFeedbackEnabled(enabled: Boolean) {
        _voiceFeedbackEnabled.value = enabled
    }

    fun setSpeechLocaleTag(localeTag: String) {
        _speechLocaleTag.value = localeTag
    }

    fun setNotificationListenerOnline(online: Boolean) {
        _isNotificationListenerOnline.value = online
    }

    fun pushNotification(item: CapturedNotification) {
        val updated = (listOf(item) + _capturedNotifications.value)
            .distinctBy { "${it.packageName}:${it.title}:${it.text}" }
            .take(30)
        _capturedNotifications.value = updated
        _newNotificationEvents.tryEmit(item)
    }

    fun clearNotifications() {
        _capturedNotifications.value = emptyList()
    }

    fun emitBackgroundResult(event: BelaBackgroundResultEvent) {
        _backgroundResultEvents.tryEmit(event)
    }
}
