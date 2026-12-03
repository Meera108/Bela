package com.example.ui

import android.app.Application
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ai.JarvisActionType
import com.example.ai.JarvisAiEngine
import com.example.data.CommandLogEntity
import com.example.data.JarvisDatabase
import com.example.data.JarvisPreferences
import com.example.data.JarvisRepository
import com.example.data.JarvisSettings
import com.example.system.BelaForegroundService
import com.example.system.BelaNotificationListenerService
import com.example.system.BelaRuntimeState
import com.example.system.CapturedNotification
import com.example.system.InstalledAppInfo
import com.example.system.JarvisAccessibilityService
import com.example.system.PhoneController
import com.example.system.RealtimeDataInfo
import com.example.system.RemoteLockManager
import com.example.system.RemoteLockState
import com.example.system.RemoteVersionStatus
import com.example.system.VoiceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "JarvisViewModel"

sealed interface JarvisUiState {
    data object Idle : JarvisUiState
    data class Listening(val partialTranscript: String) : JarvisUiState
    data class Processing(val userCommand: String) : JarvisUiState
    data class Success(
        val userCommand: String,
        val action: JarvisActionType,
        val replyText: String,
        val executionDetail: String,
        val actionSucceeded: Boolean,
        val missingPermission: String? = null,
        val openAccessibilityPrompt: Boolean = false,
        val openNotificationListenerPrompt: Boolean = false
    ) : JarvisUiState

    data class Error(
        val userCommand: String,
        val message: String
    ) : JarvisUiState
}

data class DeviceTelemetryUi(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val isWifiConnected: Boolean = false,
    val realtimeDataInfo: RealtimeDataInfo = RealtimeDataInfo(false, false, "OFFLINE", "Offline"),
    val storageSummary: String = ""
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val aiEngine = JarvisAiEngine()
    val phoneController = PhoneController(application)
    val voiceEngine = VoiceEngine(application)

    private val repository: JarvisRepository by lazy {
        val db = JarvisDatabase.getInstance(application)
        JarvisRepository(db.commandLogDao(), JarvisPreferences(application))
    }

    val settings: StateFlow<JarvisSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JarvisSettings()
    )

    val commandLogs: StateFlow<List<CommandLogEntity>> = repository.recentLogs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val isTorchOn: StateFlow<Boolean> = phoneController.isTorchOn
    val mediaVolumePercent: StateFlow<Int> = phoneController.mediaVolumePercent
    val ringVolumePercent: StateFlow<Int> = phoneController.ringVolumePercent
    val isAccessibilityOnline: StateFlow<Boolean> = JarvisAccessibilityService.isConnected
    val isNotificationListenerOnline: StateFlow<Boolean> = BelaRuntimeState.isNotificationListenerOnline
    val capturedNotifications: StateFlow<List<CapturedNotification>> = BelaRuntimeState.capturedNotifications
    val isSleepMode: StateFlow<Boolean> = BelaRuntimeState.isSleepMode
    val isGuardianRunning: StateFlow<Boolean> = BelaRuntimeState.isGuardianRunning
    val isSpeaking: StateFlow<Boolean> = voiceEngine.isSpeaking

    val isListening: StateFlow<Boolean> = combine(
        voiceEngine.isListening,
        BelaRuntimeState.isServiceListening
    ) { local, service -> local || service }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false
    )

    val audioLevel: StateFlow<Float> = combine(
        voiceEngine.audioLevel,
        BelaRuntimeState.serviceAudioLevel
    ) { local, service -> maxOf(local, service) }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0f
    )

    private val _uiState = MutableStateFlow<JarvisUiState>(JarvisUiState.Idle)
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private val _voiceHint = MutableStateFlow<String?>(null)
    val voiceHint: StateFlow<String?> = _voiceHint.asStateFlow()

    private val _telemetry = MutableStateFlow(DeviceTelemetryUi())
    val telemetry: StateFlow<DeviceTelemetryUi> = _telemetry.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val remoteLockManager = RemoteLockManager(application)

    private val _remoteLockState = MutableStateFlow(RemoteLockState())
    val remoteLockState: StateFlow<RemoteLockState> = _remoteLockState.asStateFlow()

    private val _updatePromptDismissed = MutableStateFlow(false)
    val updatePromptDismissed: StateFlow<Boolean> = _updatePromptDismissed.asStateFlow()

    private var handsFreeLoopJob: Job? = null
    private var hasMicPermissionState: Boolean = false
    private var nextHandsFreeDelayMs: Long = 350L
    private var lastCheckedSource: String? = null

    init {
        refreshTelemetryAndApps()
        viewModelScope.launch {
            settings.collect { current ->
                voiceEngine.setLocaleTag(current.speechLocaleTag)
                BelaRuntimeState.setSpeechLocaleTag(current.speechLocaleTag)
                BelaRuntimeState.setVoiceFeedbackEnabled(current.voiceFeedbackEnabled)
                BelaRuntimeState.setAutoReadNotifications(current.autoReadNotifications)
                BelaRuntimeState.setSleepMode(current.sleepModeEnabled)

                if (current.cachedLockedVersionCode == BuildConfig.VERSION_CODE &&
                    !_remoteLockState.value.isLocked &&
                    _remoteLockState.value.status != RemoteVersionStatus.UP_TO_DATE
                ) {
                    applyLockedBehavior(
                        RemoteLockState(
                            status = RemoteVersionStatus.LOCKED,
                            title = current.cachedLockTitle.ifBlank { "Bela Version Locked" },
                            message = current.cachedLockMessage.ifBlank {
                                "Bela v${BuildConfig.VERSION_NAME} band kar diya gaya hai. Naya version GitHub se update karein."
                            },
                            updateUrl = current.cachedLockUpdateUrl,
                            isLocked = true,
                            hasUpdate = current.cachedLockUpdateUrl.isNotBlank()
                        )
                    )
                }

                if (current.remoteLockSource.isNotBlank() &&
                    lastCheckedSource != current.remoteLockSource
                ) {
                    lastCheckedSource = current.remoteLockSource
                    checkRemoteVersionInternal(current.remoteLockSource, showChecking = false)
                }

                reconcileHandsFreeLoop()
            }
        }
        viewModelScope.launch {
            BelaRuntimeState.isGuardianRunning.collect {
                reconcileHandsFreeLoop()
            }
        }
        viewModelScope.launch {
            voiceEngine.partialTranscript.collect { partial ->
                if (voiceEngine.isListening.value &&
                    (partial.isNotBlank() || !settings.value.alwaysListeningEnabled || _uiState.value is JarvisUiState.Idle)
                ) {
                    _uiState.value = JarvisUiState.Listening(partial)
                }
            }
        }
        viewModelScope.launch {
            BelaRuntimeState.servicePartialTranscript.collect { partial ->
                if (BelaRuntimeState.isServiceListening.value &&
                    (partial.isNotBlank() || _uiState.value is JarvisUiState.Idle)
                ) {
                    _uiState.value = JarvisUiState.Listening(partial)
                }
            }
        }
        viewModelScope.launch {
            BelaRuntimeState.backgroundResultEvents.collect { evt ->
                _voiceHint.value = null
                _uiState.value = JarvisUiState.Success(
                    userCommand = evt.userCommand,
                    action = evt.action,
                    replyText = evt.replyText,
                    executionDetail = evt.executionDetail,
                    actionSucceeded = evt.succeeded
                )
                refreshTelemetryAndApps()
            }
        }
        viewModelScope.launch {
            BelaRuntimeState.newNotificationEvents.collect { notif ->
                if (!BelaRuntimeState.isGuardianRunning.value &&
                    !BelaRuntimeState.isSleepMode.value &&
                    BelaRuntimeState.autoReadNotifications.value &&
                    BelaRuntimeState.voiceFeedbackEnabled.value
                ) {
                    val bodyPart = if (notif.text.isNotBlank()) ". ${notif.text}" else ""
                    val spoken = "Nayi notification ${notif.appName} se: ${notif.title}$bodyPart"
                    voiceEngine.speak(spoken)
                }
            }
        }
    }

    fun refreshTelemetryAndApps() {
        viewModelScope.launch {
            val (battery, charging) = phoneController.getBatteryInfo()
            val dataInfo = phoneController.getRealtimeDataInfo()
            val storage = withContext(Dispatchers.IO) { phoneController.getStorageSummary() }
            phoneController.refreshVolumeTelemetry()
            val notifEnabled = BelaNotificationListenerService.isNotificationAccessEnabled(getApplication())
            BelaRuntimeState.setNotificationListenerOnline(notifEnabled)

            _telemetry.value = DeviceTelemetryUi(
                batteryPercent = battery,
                isCharging = charging,
                isWifiConnected = dataInfo.isWifiConnected,
                realtimeDataInfo = dataInfo,
                storageSummary = storage
            )
            val apps = withContext(Dispatchers.IO) { phoneController.getInstalledApps() }
            _installedApps.value = apps
        }
    }

    fun syncHandsFreeListening(hasMicPermission: Boolean) {
        hasMicPermissionState = hasMicPermission
        reconcileHandsFreeLoop()
    }

    private fun reconcileHandsFreeLoop() {
        val shouldRun = hasMicPermissionState &&
            settings.value.alwaysListeningEnabled &&
            !BelaRuntimeState.isGuardianRunning.value &&
            !_remoteLockState.value.isLocked
        if (!shouldRun) {
            handsFreeLoopJob?.cancel()
            handsFreeLoopJob = null
            if (!BelaRuntimeState.isGuardianRunning.value &&
                !settings.value.alwaysListeningEnabled &&
                voiceEngine.isListening.value
            ) {
                voiceEngine.stopListening()
                if (_uiState.value is JarvisUiState.Listening) {
                    _uiState.value = JarvisUiState.Idle
                }
            }
            return
        }
        if (handsFreeLoopJob?.isActive == true) return
        handsFreeLoopJob = viewModelScope.launch {
            var wasSpeaking = false
            while (isActive &&
                hasMicPermissionState &&
                settings.value.alwaysListeningEnabled &&
                !BelaRuntimeState.isGuardianRunning.value
            ) {
                val speaking = voiceEngine.isSpeaking.value
                if (wasSpeaking && !speaking) {
                    // Acoustic tail delay so Bela does not hear her own TTS reply
                    delay(500L)
                }
                wasSpeaking = speaking

                val isBusy = voiceEngine.isListening.value ||
                    voiceEngine.isSpeaking.value ||
                    _uiState.value is JarvisUiState.Processing
                if (!isBusy) {
                    launchForegroundListenCycle(continuousMode = true)
                }
                delay(if (isBusy) 250L else nextHandsFreeDelayMs)
            }
        }
    }

    private fun launchForegroundListenCycle(continuousMode: Boolean) {
        _voiceHint.value = null
        if (!continuousMode || _uiState.value is JarvisUiState.Idle) {
            _uiState.value = JarvisUiState.Listening("")
        }
        voiceEngine.startListening(
            localeTag = settings.value.speechLocaleTag,
            continuousMode = continuousMode,
            onFinalTranscript = { transcript ->
                nextHandsFreeDelayMs = 350L
                _voiceHint.value = null
                submitCommand(transcript, isFromVoice = true)
            },
            onAudioCaptured = { wavBytes ->
                nextHandsFreeDelayMs = 350L
                _voiceHint.value = null
                submitAudioCommand(wavBytes)
            },
            onError = { listenError ->
                if (continuousMode) {
                    if (listenError.isBenignSilence) {
                        nextHandsFreeDelayMs = 350L
                    } else {
                        nextHandsFreeDelayMs = 2800L
                        if (listenError.message.isNotBlank()) {
                            _voiceHint.value = listenError.message
                        }
                    }
                    if (_uiState.value is JarvisUiState.Listening) {
                        _uiState.value = JarvisUiState.Idle
                    }
                } else {
                    _uiState.value = JarvisUiState.Idle
                    _voiceHint.value = listenError.message.ifBlank { null }
                }
            }
        )
    }

    fun startVoiceCapture() {
        _voiceHint.value = null
        if (BelaRuntimeState.isGuardianRunning.value) {
            BelaForegroundService.triggerListen(getApplication())
            return
        }
        launchForegroundListenCycle(continuousMode = settings.value.alwaysListeningEnabled)
    }

    fun toggleAlwaysListening(hasMicPermission: Boolean) {
        hasMicPermissionState = hasMicPermission
        viewModelScope.launch {
            val next = !settings.value.alwaysListeningEnabled
            repository.setAlwaysListeningEnabled(next)
            if (!next) {
                handsFreeLoopJob?.cancel()
                handsFreeLoopJob = null
                if (!BelaRuntimeState.isGuardianRunning.value) {
                    voiceEngine.stopListening()
                    if (_uiState.value is JarvisUiState.Listening) {
                        _uiState.value = JarvisUiState.Idle
                    }
                }
            }
        }
    }

    fun submitAudioCommand(wavBytes: ByteArray) {
        if (wavBytes.isEmpty()) return
        _voiceHint.value = null
        voiceEngine.stopSpeaking()
        _uiState.value = JarvisUiState.Processing("Voice Audio")

        viewModelScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    phoneController.buildDeviceContextSnapshot()
                }
                val decision = aiEngine.interpretAudioCommand(wavBytes, snapshot)
                val heard = decision.heardTranscript.ifBlank { "Voice Command" }

                if (BelaRuntimeState.isSleepMode.value) {
                    if (BelaRuntimeState.isWakeFromSleepCommand(heard) ||
                        (decision.action == JarvisActionType.SLEEP_MODE && decision.value.equals("off", ignoreCase = true))
                    ) {
                        exitSleepModeWithReply(heard)
                    } else {
                        _uiState.value = JarvisUiState.Idle
                    }
                    return@launch
                }

                if (BelaRuntimeState.isEnterSleepCommand(heard)) {
                    enterSleepModeWithReply(heard)
                    return@launch
                }

                val execResult = phoneController.executeDecision(decision)
                val finalReply = execResult.spokenOverride ?: decision.replyText

                if (decision.action == JarvisActionType.SLEEP_MODE) {
                    repository.setSleepModeEnabled(BelaRuntimeState.isSleepMode.value)
                }

                _uiState.value = JarvisUiState.Success(
                    userCommand = heard,
                    action = decision.action,
                    replyText = finalReply,
                    executionDetail = execResult.detail,
                    actionSucceeded = execResult.succeeded,
                    missingPermission = execResult.missingPermission,
                    openAccessibilityPrompt = execResult.openAccessibilityPrompt,
                    openNotificationListenerPrompt = execResult.openNotificationListenerPrompt
                )

                refreshTelemetryAndApps()

                if (settings.value.voiceFeedbackEnabled) {
                    voiceEngine.speak(finalReply)
                }

                repository.logCommand(
                    CommandLogEntity(
                        userInput = heard,
                        actionType = decision.action.wireValue,
                        replyText = finalReply,
                        executionDetail = execResult.detail,
                        succeeded = execResult.succeeded
                    )
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Bela audio AI request timed out", e)
                _uiState.value = JarvisUiState.Error(
                    userCommand = "Voice Audio",
                    message = "Bela neural link timed out. Internet check karke dubara try karein."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Bela audio command failed", e)
                _uiState.value = JarvisUiState.Error(
                    userCommand = "Voice Audio",
                    message = e.localizedMessage ?: "Failed to process voice audio."
                )
            }
        }
    }

    fun stopVoiceCapture() {
        if (BelaRuntimeState.isGuardianRunning.value) {
            BelaForegroundService.triggerListen(getApplication())
            return
        }
        voiceEngine.stopListening()
        if (_uiState.value is JarvisUiState.Listening) {
            _uiState.value = JarvisUiState.Idle
        }
    }

    fun submitCommand(rawCommand: String, isFromVoice: Boolean = false) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return
        _voiceHint.value = null

        if (BelaRuntimeState.isSleepMode.value) {
            if (BelaRuntimeState.isWakeFromSleepCommand(command)) {
                exitSleepModeWithReply(command)
            } else if (!isFromVoice) {
                _uiState.value = JarvisUiState.Idle
            } else {
                Log.d(TAG, "Sleep mode active — ignored voice command: $command")
                _uiState.value = JarvisUiState.Idle
            }
            return
        }

        if (BelaRuntimeState.isEnterSleepCommand(command)) {
            enterSleepModeWithReply(command)
            return
        }

        voiceEngine.stopSpeaking()
        _uiState.value = JarvisUiState.Processing(command)

        viewModelScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    phoneController.buildDeviceContextSnapshot()
                }
                val decision = aiEngine.interpretCommand(command, snapshot)
                val execResult = phoneController.executeDecision(decision)
                val finalReply = execResult.spokenOverride ?: decision.replyText

                if (decision.action == JarvisActionType.SLEEP_MODE) {
                    repository.setSleepModeEnabled(BelaRuntimeState.isSleepMode.value)
                }

                _uiState.value = JarvisUiState.Success(
                    userCommand = command,
                    action = decision.action,
                    replyText = finalReply,
                    executionDetail = execResult.detail,
                    actionSucceeded = execResult.succeeded,
                    missingPermission = execResult.missingPermission,
                    openAccessibilityPrompt = execResult.openAccessibilityPrompt,
                    openNotificationListenerPrompt = execResult.openNotificationListenerPrompt
                )

                refreshTelemetryAndApps()

                if (settings.value.voiceFeedbackEnabled) {
                    voiceEngine.speak(finalReply)
                }

                repository.logCommand(
                    CommandLogEntity(
                        userInput = command,
                        actionType = decision.action.wireValue,
                        replyText = finalReply,
                        executionDetail = execResult.detail,
                        succeeded = execResult.succeeded
                    )
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Bela AI request timed out", e)
                _uiState.value = JarvisUiState.Error(
                    userCommand = command,
                    message = "Bela neural link timed out. Internet connection check karke retry karein."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Bela command interpretation failed", e)
                _uiState.value = JarvisUiState.Error(
                    userCommand = command,
                    message = e.localizedMessage ?: "Failed to connect to Bela AI core."
                )
            }
        }
    }

    private fun enterSleepModeWithReply(command: String) {
        BelaRuntimeState.setSleepMode(true)
        val reply = "Theek hai, main sleep mode mein ja rahi hoon. Jab tak aap 'Sleep mode off' nahi bolenge, main koi command nahi sunungi."
        viewModelScope.launch {
            repository.setSleepModeEnabled(true)
            repository.logCommand(
                CommandLogEntity(
                    userInput = command,
                    actionType = JarvisActionType.SLEEP_MODE.wireValue,
                    replyText = reply,
                    executionDetail = "Sleep Mode Activated",
                    succeeded = true
                )
            )
        }
        _uiState.value = JarvisUiState.Success(
            userCommand = command,
            action = JarvisActionType.SLEEP_MODE,
            replyText = reply,
            executionDetail = "Sleep Mode ON",
            actionSucceeded = true
        )
        if (settings.value.voiceFeedbackEnabled) {
            voiceEngine.speak(reply)
        }
    }

    private fun exitSleepModeWithReply(command: String) {
        BelaRuntimeState.setSleepMode(false)
        val reply = "Welcome back! Sleep mode off ho gaya hai. Bataiye, main aapki kya madad karoon?"
        viewModelScope.launch {
            repository.setSleepModeEnabled(false)
            repository.logCommand(
                CommandLogEntity(
                    userInput = command,
                    actionType = JarvisActionType.SLEEP_MODE.wireValue,
                    replyText = reply,
                    executionDetail = "Sleep Mode Deactivated",
                    succeeded = true
                )
            )
        }
        _uiState.value = JarvisUiState.Success(
            userCommand = command,
            action = JarvisActionType.SLEEP_MODE,
            replyText = reply,
            executionDetail = "Bela Awake",
            actionSucceeded = true
        )
        if (settings.value.voiceFeedbackEnabled) {
            voiceEngine.speak(reply)
        }
    }

    fun toggleSleepModeManual() {
        if (BelaRuntimeState.isSleepMode.value) {
            exitSleepModeWithReply("Wake Up Bela")
        } else {
            enterSleepModeWithReply("Sleep Mode On")
        }
    }

    fun setGuardianServiceEnabled(enable: Boolean) {
        if (enable) {
            // Stop local foreground loop & recognizer before handing mic control to BelaForegroundService
            handsFreeLoopJob?.cancel()
            handsFreeLoopJob = null
            voiceEngine.stopListening()
        }
        viewModelScope.launch {
            repository.setAlwaysOnGuardianEnabled(enable)
        }
        if (enable) {
            BelaForegroundService.start(getApplication())
        } else {
            BelaForegroundService.stop(getApplication())
        }
    }

    fun toggleAutoReadNotifications() {
        viewModelScope.launch {
            val next = !settings.value.autoReadNotifications
            BelaRuntimeState.setAutoReadNotifications(next)
            repository.setAutoReadNotifications(next)
        }
    }

    fun readLatestNotificationsNow() {
        submitCommand("Meri latest notifications read karke batao")
    }

    fun clearCapturedNotifications() {
        BelaRuntimeState.clearNotifications()
    }

    fun toggleFlashlightDirect() {
        val result = phoneController.toggleFlashlight("toggle")
        viewModelScope.launch {
            repository.logCommand(
                CommandLogEntity(
                    userInput = "Quick Toggle: Flashlight",
                    actionType = JarvisActionType.TOGGLE_FLASHLIGHT.wireValue,
                    replyText = result.detail,
                    executionDetail = result.detail,
                    succeeded = result.succeeded
                )
            )
        }
    }

    fun setMediaVolumeDirect(percent: Int) {
        phoneController.setVolumePercent(AudioManager.STREAM_MUSIC, percent)
    }

    fun setRingVolumeDirect(percent: Int) {
        phoneController.setVolumePercent(AudioManager.STREAM_RING, percent)
    }

    fun dispatchMediaCommandDirect(cmd: String) {
        phoneController.dispatchMediaKey(cmd)
    }

    fun openSystemSettingDirect(settingType: String) {
        phoneController.openSettingPanel(settingType)
    }

    fun launchAppDirect(appName: String) {
        phoneController.launchAppByName(appName)
    }

    fun executeGlobalAccessibilityDirect(cmd: String): Boolean {
        val service = JarvisAccessibilityService.instance ?: return false
        val (ok, detail) = service.executeGlobalCommand(cmd)
        viewModelScope.launch {
            repository.logCommand(
                CommandLogEntity(
                    userInput = "System Action: ${cmd.uppercase()}",
                    actionType = JarvisActionType.SYSTEM_GLOBAL.wireValue,
                    replyText = detail,
                    executionDetail = detail,
                    succeeded = ok
                )
            )
        }
        return ok
    }

    fun toggleVoiceFeedback() {
        viewModelScope.launch {
            val next = !settings.value.voiceFeedbackEnabled
            repository.setVoiceFeedbackEnabled(next)
            if (!next) voiceEngine.stopSpeaking()
        }
    }

    fun setSpeechLocale(localeTag: String) {
        viewModelScope.launch {
            repository.setSpeechLocaleTag(localeTag)
        }
    }

    fun deleteLog(id: Long) {
        viewModelScope.launch {
            repository.deleteLog(id)
        }
    }

    fun saveRemoteLockSourceAndCheck(source: String) {
        val cleaned = source.trim()
        viewModelScope.launch {
            repository.setRemoteLockSource(cleaned)
            lastCheckedSource = cleaned
            _updatePromptDismissed.value = false
            if (cleaned.isEmpty()) {
                repository.clearCachedLockState()
                _remoteLockState.value = RemoteLockState(status = RemoteVersionStatus.NOT_CONFIGURED)
            } else {
                checkRemoteVersionInternal(cleaned, showChecking = true)
            }
        }
    }

    fun checkRemoteVersionNow() {
        val source = settings.value.remoteLockSource.trim()
        if (source.isEmpty()) {
            _remoteLockState.value = RemoteLockState(status = RemoteVersionStatus.NOT_CONFIGURED)
            return
        }
        _updatePromptDismissed.value = false
        viewModelScope.launch {
            checkRemoteVersionInternal(source, showChecking = true)
        }
    }

    fun checkRemoteVersionIfStale() {
        val source = settings.value.remoteLockSource.trim()
        if (source.isEmpty()) return
        val elapsed = System.currentTimeMillis() - _remoteLockState.value.lastCheckedAtMs
        if (elapsed < 15_000L) return
        viewModelScope.launch {
            checkRemoteVersionInternal(source, showChecking = false)
        }
    }

    private suspend fun checkRemoteVersionInternal(source: String, showChecking: Boolean) {
        if (showChecking && !_remoteLockState.value.isLocked) {
            _remoteLockState.value = _remoteLockState.value.copy(
                status = RemoteVersionStatus.CHECKING,
                errorMessage = null
            )
        }
        val result = remoteLockManager.checkRemoteStatus(source)
        if (result.status == RemoteVersionStatus.CHECK_FAILED) {
            // Preserve active lock if already locked offline; otherwise show check failure
            if (_remoteLockState.value.isLocked) {
                _remoteLockState.value = _remoteLockState.value.copy(errorMessage = result.errorMessage)
            } else {
                _remoteLockState.value = result
            }
            return
        }

        if (result.isLocked) {
            repository.saveCachedLockState(
                lockedVersionCode = BuildConfig.VERSION_CODE,
                title = result.title,
                message = result.message,
                updateUrl = result.updateUrl
            )
            applyLockedBehavior(result)
        } else {
            if (settings.value.cachedLockedVersionCode == BuildConfig.VERSION_CODE) {
                repository.clearCachedLockState()
            }
            _remoteLockState.value = result
            reconcileHandsFreeLoop()
        }
    }

    private fun applyLockedBehavior(lockedState: RemoteLockState) {
        _remoteLockState.value = lockedState
        _updatePromptDismissed.value = false
        handsFreeLoopJob?.cancel()
        handsFreeLoopJob = null
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        if (BelaRuntimeState.isGuardianRunning.value) {
            BelaForegroundService.stop(getApplication())
        }
    }

    fun triggerRemoteUpdate(): Boolean {
        val url = _remoteLockState.value.updateUrl
        return remoteLockManager.launchUpdateUrl(url)
    }

    fun dismissOptionalUpdatePrompt() {
        if (!_remoteLockState.value.isLocked) {
            _updatePromptDismissed.value = true
        }
    }

    fun shutdownForRemoteLock() {
        handsFreeLoopJob?.cancel()
        handsFreeLoopJob = null
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        if (BelaRuntimeState.isGuardianRunning.value) {
            BelaForegroundService.stop(getApplication())
        }
    }

    fun clearAllLogs() {
        viewModelScope.launch {
            repository.clearLogs()
        }
    }

    override fun onCleared() {
        super.onCleared()
        phoneController.release()
        voiceEngine.destroy()
    }
}
