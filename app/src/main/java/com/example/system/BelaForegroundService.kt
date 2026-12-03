package com.example.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.JarvisActionType
import com.example.ai.JarvisAiEngine
import com.example.data.CommandLogEntity
import com.example.data.JarvisDatabase
import com.example.data.JarvisPreferences
import com.example.data.JarvisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "BelaForegroundService"
private const val CHANNEL_ID = "bela_guardian_channel"
private const val NOTIFICATION_ID = 4201

class BelaForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var voiceLoopJob: Job? = null

    private lateinit var voiceEngine: VoiceEngine
    private lateinit var phoneController: PhoneController
    private lateinit var aiEngine: JarvisAiEngine
    private lateinit var repository: JarvisRepository

    private var isProcessingCommand = false
    private var nextListenDelayMs = 1500L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        voiceEngine = VoiceEngine(this)
        phoneController = PhoneController(this)
        aiEngine = JarvisAiEngine()
        val db = JarvisDatabase.getInstance(this)
        repository = JarvisRepository(db.commandLogDao(), JarvisPreferences(this))

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Bela::GuardianWakeLock")
        wakeLock?.acquire()

        BelaRuntimeState.setGuardianRunning(true)
        observeVoiceTelemetry()
        observeNotificationEvents()
        observeSleepModeChanges()
    }

    private fun observeVoiceTelemetry() {
        serviceScope.launch {
            voiceEngine.isListening.collect { listening ->
                BelaRuntimeState.updateServiceVoiceState(listening = listening)
            }
        }
        serviceScope.launch {
            voiceEngine.audioLevel.collect { level ->
                BelaRuntimeState.updateServiceVoiceState(
                    listening = voiceEngine.isListening.value,
                    audioLevel = level
                )
            }
        }
        serviceScope.launch {
            voiceEngine.partialTranscript.collect { partial ->
                BelaRuntimeState.updateServiceVoiceState(
                    listening = voiceEngine.isListening.value,
                    partial = partial
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopGuardianSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_SLEEP -> {
                val next = !BelaRuntimeState.isSleepMode.value
                BelaRuntimeState.setSleepMode(next)
                serviceScope.launch { repository.setSleepModeEnabled(next) }
                val msg = if (next) {
                    "Theek hai, main sleep mode mein ja rahi hoon."
                } else {
                    "Sleep mode off ho gaya hai. Bataiye kya karna hai?"
                }
                if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                    voiceEngine.speak(msg)
                }
                refreshForegroundNotification()
            }
            ACTION_TRIGGER_LISTEN -> {
                if (voiceEngine.isListening.value) {
                    voiceEngine.stopListening()
                } else if (!isProcessingCommand) {
                    launchSingleListenCycle()
                }
            }
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            Log.e(TAG, "Cannot run microphone foreground service without RECORD_AUDIO")
            stopGuardianSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startContinuousVoiceLoop()
        return START_STICKY
    }

    private fun startContinuousVoiceLoop() {
        if (voiceLoopJob?.isActive == true) return
        voiceLoopJob = serviceScope.launch {
            var wasSpeaking = false
            while (BelaRuntimeState.isGuardianRunning.value) {
                val speaking = voiceEngine.isSpeaking.value
                if (wasSpeaking && !speaking) {
                    // Acoustic tail delay so Bela never hears her own TTS echo
                    delay(500L)
                }
                wasSpeaking = speaking

                val shouldPause = isProcessingCommand ||
                    voiceEngine.isSpeaking.value ||
                    voiceEngine.isListening.value
                if (!shouldPause) {
                    launchSingleListenCycle()
                }
                delay(if (shouldPause) 300L else nextListenDelayMs)
            }
        }
    }

    private fun launchSingleListenCycle() {
        val locale = BelaRuntimeState.speechLocaleTag.value
        voiceEngine.setLocaleTag(locale)
        voiceEngine.startListening(
            localeTag = locale,
            continuousMode = true,
            onFinalTranscript = { transcript ->
                nextListenDelayMs = 450L
                handleBackgroundTranscript(transcript)
            },
            onAudioCaptured = { wavBytes ->
                nextListenDelayMs = 450L
                handleBackgroundAudio(wavBytes)
            },
            onError = { err ->
                nextListenDelayMs = when (err.code) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 450L
                    else -> 3500L
                }
            }
        )
    }

    private fun handleBackgroundAudio(wavBytes: ByteArray) {
        if (wavBytes.isEmpty()) return
        isProcessingCommand = true
        serviceScope.launch {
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
                        BelaRuntimeState.setSleepMode(false)
                        repository.setSleepModeEnabled(false)
                        val reply = "Welcome back! Sleep mode off ho gaya hai. Bataiye main kya madad karoon?"
                        if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                            voiceEngine.speak(reply)
                        }
                        repository.logCommand(
                            CommandLogEntity(
                                userInput = heard,
                                actionType = JarvisActionType.SLEEP_MODE.wireValue,
                                replyText = reply,
                                executionDetail = "Sleep mode deactivated by voice",
                                succeeded = true
                            )
                        )
                        BelaRuntimeState.emitBackgroundResult(
                            BelaBackgroundResultEvent(heard, JarvisActionType.SLEEP_MODE, reply, "Bela Awake", true)
                        )
                        refreshForegroundNotification()
                    }
                    return@launch
                }

                if (BelaRuntimeState.isEnterSleepCommand(heard)) {
                    BelaRuntimeState.setSleepMode(true)
                    repository.setSleepModeEnabled(true)
                    val reply = "Theek hai, main sleep mode mein ja rahi hoon. Jab tak aap 'Sleep mode off' nahi bolenge, main koi command nahi sunungi."
                    if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                        voiceEngine.speak(reply)
                    }
                    repository.logCommand(
                        CommandLogEntity(
                            userInput = heard,
                            actionType = JarvisActionType.SLEEP_MODE.wireValue,
                            replyText = reply,
                            executionDetail = "Sleep mode activated",
                            succeeded = true
                        )
                    )
                    BelaRuntimeState.emitBackgroundResult(
                        BelaBackgroundResultEvent(heard, JarvisActionType.SLEEP_MODE, reply, "Sleep Mode ON", true)
                    )
                    refreshForegroundNotification()
                    return@launch
                }

                val result = phoneController.executeDecision(decision)
                val reply = result.spokenOverride ?: decision.replyText
                if (decision.action == JarvisActionType.SLEEP_MODE) {
                    repository.setSleepModeEnabled(BelaRuntimeState.isSleepMode.value)
                    refreshForegroundNotification()
                }
                if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                    voiceEngine.speak(reply)
                }
                repository.logCommand(
                    CommandLogEntity(
                        userInput = heard,
                        actionType = decision.action.wireValue,
                        replyText = reply,
                        executionDetail = result.detail,
                        succeeded = result.succeeded
                    )
                )
                BelaRuntimeState.emitBackgroundResult(
                    BelaBackgroundResultEvent(heard, decision.action, reply, result.detail, result.succeeded)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Background audio execution failed", e)
            } finally {
                isProcessingCommand = false
            }
        }
    }

    private fun handleBackgroundTranscript(transcript: String) {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return

        if (BelaRuntimeState.isSleepMode.value) {
            if (BelaRuntimeState.isWakeFromSleepCommand(cleaned)) {
                BelaRuntimeState.setSleepMode(false)
                serviceScope.launch {
                    repository.setSleepModeEnabled(false)
                    val reply = "Welcome back! Sleep mode off ho gaya hai. Bataiye main kya madad karoon?"
                    if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                        voiceEngine.speak(reply)
                    }
                    repository.logCommand(
                        CommandLogEntity(
                            userInput = cleaned,
                            actionType = JarvisActionType.SLEEP_MODE.wireValue,
                            replyText = reply,
                            executionDetail = "Sleep mode deactivated by voice",
                            succeeded = true
                        )
                    )
                    BelaRuntimeState.emitBackgroundResult(
                        BelaBackgroundResultEvent(
                            userCommand = cleaned,
                            action = JarvisActionType.SLEEP_MODE,
                            replyText = reply,
                            executionDetail = "Bela Awake",
                            succeeded = true
                        )
                    )
                }
                refreshForegroundNotification()
            } else {
                Log.d(TAG, "Sleep mode active — ignored command: $cleaned")
            }
            return
        }

        if (BelaRuntimeState.isEnterSleepCommand(cleaned)) {
            BelaRuntimeState.setSleepMode(true)
            serviceScope.launch {
                repository.setSleepModeEnabled(true)
                val reply = "Theek hai, main sleep mode mein ja rahi hoon. Jab tak aap 'Sleep mode off' nahi bolenge, main koi command nahi sunungi."
                if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                    voiceEngine.speak(reply)
                }
                repository.logCommand(
                    CommandLogEntity(
                        userInput = cleaned,
                        actionType = JarvisActionType.SLEEP_MODE.wireValue,
                        replyText = reply,
                        executionDetail = "Sleep mode activated",
                        succeeded = true
                    )
                )
                BelaRuntimeState.emitBackgroundResult(
                    BelaBackgroundResultEvent(
                        userCommand = cleaned,
                        action = JarvisActionType.SLEEP_MODE,
                        replyText = reply,
                        executionDetail = "Sleep Mode ON",
                        succeeded = true
                    )
                )
            }
            refreshForegroundNotification()
            return
        }

        isProcessingCommand = true
        serviceScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    phoneController.buildDeviceContextSnapshot()
                }
                val decision = aiEngine.interpretCommand(cleaned, snapshot)
                val result = phoneController.executeDecision(decision)
                val reply = result.spokenOverride ?: decision.replyText

                if (decision.action == JarvisActionType.SLEEP_MODE) {
                    repository.setSleepModeEnabled(BelaRuntimeState.isSleepMode.value)
                    refreshForegroundNotification()
                }

                if (BelaRuntimeState.voiceFeedbackEnabled.value) {
                    voiceEngine.speak(reply)
                }

                repository.logCommand(
                    CommandLogEntity(
                        userInput = cleaned,
                        actionType = decision.action.wireValue,
                        replyText = reply,
                        executionDetail = result.detail,
                        succeeded = result.succeeded
                    )
                )
                BelaRuntimeState.emitBackgroundResult(
                    BelaBackgroundResultEvent(
                        userCommand = cleaned,
                        action = decision.action,
                        replyText = reply,
                        executionDetail = result.detail,
                        succeeded = result.succeeded
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Background command execution failed", e)
            } finally {
                isProcessingCommand = false
            }
        }
    }

    private fun observeNotificationEvents() {
        serviceScope.launch {
            BelaRuntimeState.newNotificationEvents.collect { notif ->
                if (!BelaRuntimeState.isSleepMode.value &&
                    BelaRuntimeState.autoReadNotifications.value &&
                    BelaRuntimeState.voiceFeedbackEnabled.value
                ) {
                    voiceEngine.stopListening()
                    val bodyPart = if (notif.text.isNotBlank()) ". ${notif.text}" else ""
                    val spoken = "Nayi notification ${notif.appName} se aayi hai: ${notif.title}$bodyPart"
                    voiceEngine.speak(spoken)
                }
            }
        }
    }

    private fun observeSleepModeChanges() {
        serviceScope.launch {
            BelaRuntimeState.isSleepMode.collect {
                refreshForegroundNotification()
            }
        }
    }

    private fun refreshForegroundNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BelaForegroundService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val sleepToggleIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, BelaForegroundService::class.java).apply { action = ACTION_TOGGLE_SLEEP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val isSleep = BelaRuntimeState.isSleepMode.value
        val contentText = if (isSleep) {
            "Sleep Mode active — Sirf 'Sleep mode off' command sun rahi hoon"
        } else {
            "24x7 Active — Lock screen par bhi voice aur notifications monitor ho rahe hain"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bela_notification)
            .setContentTitle(if (isSleep) "Bela • Sleep Mode" else "Bela • Active Guardian")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                if (isSleep) "Wake Up" else "Sleep Mode",
                sleepToggleIntent
            )
            .addAction(0, "Stop Bela", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bela 24x7 Voice Guardian",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Bela active on lock screen until you choose to stop her."
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    private fun stopGuardianSelf() {
        BelaRuntimeState.setGuardianRunning(false)
        serviceScope.launch { repository.setAlwaysOnGuardianEnabled(false) }
        voiceLoopJob?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        BelaRuntimeState.setGuardianRunning(false)
        voiceLoopJob?.cancel()
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock release error", e)
        }
        voiceEngine.destroy()
        phoneController.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_BELA"
        const val ACTION_TOGGLE_SLEEP = "com.example.action.TOGGLE_SLEEP"
        const val ACTION_TRIGGER_LISTEN = "com.example.action.TRIGGER_LISTEN"

        fun start(context: Context) {
            val intent = Intent(context, BelaForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BelaForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }

        fun triggerListen(context: Context) {
            val intent = Intent(context, BelaForegroundService::class.java).apply {
                action = ACTION_TRIGGER_LISTEN
            }
            context.startService(intent)
        }
    }
}
