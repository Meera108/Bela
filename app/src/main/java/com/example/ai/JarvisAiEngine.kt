package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "JarvisAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

enum class JarvisActionType(val wireValue: String) {
    TOGGLE_FLASHLIGHT("TOGGLE_FLASHLIGHT"),
    SET_VOLUME("SET_VOLUME"),
    MEDIA_CONTROL("MEDIA_CONTROL"),
    OPEN_APP("OPEN_APP"),
    MAKE_CALL("MAKE_CALL"),
    SEND_MESSAGE("SEND_MESSAGE"),
    SET_ALARM("SET_ALARM"),
    SET_TIMER("SET_TIMER"),
    OPEN_SETTINGS("OPEN_SETTINGS"),
    TOGGLE_REALTIME_DATA("TOGGLE_REALTIME_DATA"),
    READ_NOTIFICATIONS("READ_NOTIFICATIONS"),
    SLEEP_MODE("SLEEP_MODE"),
    WEB_SEARCH("WEB_SEARCH"),
    NAVIGATE("NAVIGATE"),
    TAKE_PHOTO("TAKE_PHOTO"),
    DEVICE_STATUS("DEVICE_STATUS"),
    SYSTEM_GLOBAL("SYSTEM_GLOBAL"),
    CONVERSATION("CONVERSATION");

    companion object {
        fun fromWire(value: String): JarvisActionType =
            entries.firstOrNull { it.wireValue.equals(value.trim(), ignoreCase = true) }
                ?: CONVERSATION
    }
}

data class JarvisCommandDecision(
    val action: JarvisActionType,
    val replyText: String,
    val heardTranscript: String = "",
    val target: String = "",
    val value: String = "",
    val message: String = "",
    val hour: Int? = null,
    val minute: Int? = null,
    val seconds: Int? = null
)

data class DeviceContextSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isTorchOn: Boolean,
    val mediaVolumePercent: Int,
    val ringVolumePercent: Int,
    val isWifiConnected: Boolean,
    val isMobileDataActive: Boolean,
    val networkStatusLabel: String,
    val isAccessibilityOnline: Boolean,
    val isNotificationListenerOnline: Boolean,
    val recentNotificationsSummary: List<String>,
    val installedAppNames: List<String>,
    val currentTimeFormatted: String
)

class JarvisAiEngine {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "heardTranscript" to Schema.string(
                description = "Exact transcription of what the user said when audio input is provided."
            ),
            "action" to Schema.enumeration(
                values = JarvisActionType.entries.map { it.wireValue },
                description = "The phone control action or CONVERSATION for general AI Q&A."
            ),
            "replyText" to Schema.string(
                description = "Concise, warm, feminine spoken response as Bela matching the user's language (Hinglish, Hindi, or English)."
            ),
            "target" to Schema.string(
                description = "Primary target: app name, contact name/number, setting name, data target (mobile_data, wifi, hotspot, sync, status), volume stream (media, ring, alarm), metric (battery, storage, wifi, all), search engine (google, youtube), or system command (back, home, recents, notifications, quick_settings, screenshot, lock_screen)."
            ),
            "value" to Schema.string(
                description = "Action value: on/off/toggle/status for flashlight, data, or sleep mode; up/down/mute/max/0-100 for volume; play/pause/next/previous/stop for media; sms/whatsapp for message platform; photo/video for camera; search query or map destination."
            ),
            "message" to Schema.string(
                description = "Message body for SEND_MESSAGE or label for SET_ALARM/SET_TIMER."
            ),
            "hour" to Schema.integer(
                description = "24-hour value (0-23) for SET_ALARM.",
                nullable = true
            ),
            "minute" to Schema.integer(
                description = "Minute value (0-59) for SET_ALARM.",
                nullable = true
            ),
            "seconds" to Schema.integer(
                description = "Duration in seconds for SET_TIMER.",
                nullable = true
            )
        ),
        optionalProperties = listOf("heardTranscript", "target", "value", "message", "hour", "minute", "seconds")
    )

    private val systemPrompt = content {
        text(
            """
            You are BELA, a warm, intelligent, confident Female AI voice assistant integrated directly into the user's Android smartphone.
            Always refer to yourself as Bela using feminine Hindi/Hinglish grammar when speaking Hindi or Hinglish (e.g., "Main Bela hoon", "Main kar rahi hoon", "Maine kar diya hai", "Bataiye, main aapki kya madad karoon?"), and crisp friendly English when speaking English.
            Keep replyText short (1-2 sentences) so Text-to-Speech sounds natural and expressive.

            When audio input is attached, listen carefully to the user's Hindi, Hinglish, or English speech, fill "heardTranscript" with what they said, and map the command to one action:
            - TOGGLE_FLASHLIGHT: target="", value="on" | "off" | "toggle"
            - SET_VOLUME: target="media" | "ring" | "alarm", value="up" | "down" | "mute" | "max" | "0..100"
            - MEDIA_CONTROL: value="play" | "pause" | "next" | "previous" | "stop"
            - OPEN_APP: target="<app name from installed apps or common app>"
            - MAKE_CALL: target="<contact name or phone number>"
            - SEND_MESSAGE: target="<contact name or number>", value="sms" | "whatsapp", message="<message text>"
            - SET_ALARM: hour=0..23, minute=0..59, message="<optional label>"
            - SET_TIMER: seconds=<integer seconds>, message="<optional label>"
            - OPEN_SETTINGS: target="wifi" | "bluetooth" | "location" | "display" | "sound" | "battery" | "airplane" | "hotspot" | "dnd" | "accessibility" | "notification_access" | "main"
            - TOGGLE_REALTIME_DATA: for mobile data / internet / Wi-Fi / hotspot / data usage control or live network speed check! target="mobile_data" | "wifi" | "hotspot" | "sync" | "status", value="on" | "off" | "panel" | "status"
            - READ_NOTIFICATIONS: when user asks to read, check, or summarize notifications/messages or toggle auto-read ("meri notifications padho", "koi message aaya hai?", "notification reader on/off karo"). value="read" | "auto_on" | "auto_off" | "clear"
            - SLEEP_MODE: when user tells Bela to go into sleep mode ("sleep mode on", "so jao bela", "sleep mode pe bhej do") or wake up ("sleep mode off", "wake up bela"). value="on" | "off"
            - WEB_SEARCH: target="google" | "youtube", value="<query>"
            - NAVIGATE: value="<destination or place>"
            - TAKE_PHOTO: value="photo" | "video"
            - DEVICE_STATUS: target="battery" | "storage" | "wifi" | "all"
            - SYSTEM_GLOBAL: target="back" | "home" | "recents" | "notifications" | "quick_settings" | "screenshot" | "lock_screen"
            - CONVERSATION: for general questions, knowledge, jokes, or casual chat.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val history = mutableListOf<Content>()

    fun clearHistory() {
        history.clear()
    }

    private fun buildTelemetryPrefix(deviceContext: DeviceContextSnapshot): String = buildString {
        appendLine("[Live Device Telemetry]")
        appendLine("Time: ${deviceContext.currentTimeFormatted}")
        appendLine("Battery: ${deviceContext.batteryPercent}% (Charging: ${deviceContext.isCharging})")
        appendLine("Flashlight: ${if (deviceContext.isTorchOn) "ON" else "OFF"}")
        appendLine("Media Volume: ${deviceContext.mediaVolumePercent}%, Ring Volume: ${deviceContext.ringVolumePercent}%")
        appendLine("Realtime Network: ${deviceContext.networkStatusLabel} (Wi-Fi=${deviceContext.isWifiConnected}, MobileData=${deviceContext.isMobileDataActive})")
        appendLine("System Bridge Accessibility: ${if (deviceContext.isAccessibilityOnline) "ONLINE" else "OFFLINE"}")
        appendLine("Notification Reader Access: ${if (deviceContext.isNotificationListenerOnline) "ONLINE" else "OFFLINE"}")
        if (deviceContext.recentNotificationsSummary.isNotEmpty()) {
            appendLine("Recent Notifications: ${deviceContext.recentNotificationsSummary.take(6).joinToString(" | ")}")
        }
        if (deviceContext.installedAppNames.isNotEmpty()) {
            appendLine("Installed Apps Sample: ${deviceContext.installedAppNames.take(40).joinToString(", ")}")
        }
    }

    suspend fun interpretCommand(
        userCommand: String,
        deviceContext: DeviceContextSnapshot
    ): JarvisCommandDecision {
        val contextualPrompt = buildString {
            appendLine(buildTelemetryPrefix(deviceContext))
            appendLine()
            append("User Command: ")
            append(userCommand)
        }

        val jsonString = runWithFallback { model ->
            val chat = model.startChat(history = history.toList())
            val buffer = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        return parseAndRecordDecision(
            historyUserText = userCommand,
            jsonString = jsonString
        )
    }

    suspend fun interpretAudioCommand(
        audioWavBytes: ByteArray,
        deviceContext: DeviceContextSnapshot
    ): JarvisCommandDecision {
        val telemetryText = buildTelemetryPrefix(deviceContext)
        val audioPrompt = content {
            inlineData(audioWavBytes, "audio/wav")
            text(
                """
                $telemetryText

                Listen to the attached voice command from the user, transcribe it into "heardTranscript", and execute the appropriate phone action.
                """.trimIndent()
            )
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(audioPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        val parsed = parseAndRecordDecision(
            historyUserText = null,
            jsonString = jsonString
        )
        if (parsed.heardTranscript.isNotBlank()) {
            history.add(content("user") { text(parsed.heardTranscript) })
            history.add(content("model") { text(jsonString) })
            while (history.size > 12) {
                history.removeAt(0)
            }
        }
        return parsed
    }

    private fun parseAndRecordDecision(
        historyUserText: String?,
        jsonString: String
    ): JarvisCommandDecision {
        if (jsonString.isBlank()) {
            throw IllegalStateException("Bela AI returned an empty response.")
        }

        val normalizedJson = extractJsonObject(jsonString)
        val json = try {
            JSONObject(normalizedJson)
        } catch (e: Exception) {
            history.clear()
            throw IllegalStateException("Bela AI response format error: ${e.localizedMessage}", e)
        }

        val decision = JarvisCommandDecision(
            action = JarvisActionType.fromWire(json.optString("action", "CONVERSATION")),
            replyText = json.optString("replyText", "Command complete ho gayi hai."),
            heardTranscript = json.optString("heardTranscript", ""),
            target = json.optString("target", ""),
            value = json.optString("value", ""),
            message = json.optString("message", ""),
            hour = if (json.isNull("hour")) null else json.optInt("hour"),
            minute = if (json.isNull("minute")) null else json.optInt("minute"),
            seconds = if (json.isNull("seconds")) null else json.optInt("seconds")
        )

        if (historyUserText != null) {
            history.add(content("user") { text(historyUserText) })
            history.add(content("model") { text(jsonString) })
            while (history.size > 12) {
                history.removeAt(0)
            }
        }

        return decision
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return trimmed
        }
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            trimmed.substring(start, end + 1)
        } else {
            trimmed
        }
    }
}
