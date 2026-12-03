package com.example.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.ai.DeviceContextSnapshot
import com.example.ai.JarvisActionType
import com.example.ai.JarvisCommandDecision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val TAG = "PhoneController"

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class RealtimeDataInfo(
    val isWifiConnected: Boolean,
    val isMobileDataActive: Boolean,
    val statusLabel: String,
    val speedLabel: String
)

data class ActionExecutionResult(
    val succeeded: Boolean,
    val detail: String,
    val spokenOverride: String? = null,
    val missingPermission: String? = null,
    val openAccessibilityPrompt: Boolean = false,
    val openNotificationListenerPrompt: Boolean = false
)

class PhoneController(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    private val _mediaVolumePercent = MutableStateFlow(readVolumePercent(AudioManager.STREAM_MUSIC))
    val mediaVolumePercent: StateFlow<Int> = _mediaVolumePercent.asStateFlow()

    private val _ringVolumePercent = MutableStateFlow(readVolumePercent(AudioManager.STREAM_RING))
    val ringVolumePercent: StateFlow<Int> = _ringVolumePercent.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            super.onTorchModeChanged(cameraId, enabled)
            if (cameraId == primaryFlashCameraId) {
                _isTorchOn.value = enabled
            }
        }
    }

    private val primaryFlashCameraId: String? by lazy {
        try {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager?.cameraIdList?.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect camera flash units", e)
            null
        }
    }

    init {
        try {
            cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.w(TAG, "Torch callback registration failed", e)
        }
    }

    fun release() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Torch callback unregister failed", e)
        }
    }

    fun refreshVolumeTelemetry() {
        _mediaVolumePercent.value = readVolumePercent(AudioManager.STREAM_MUSIC)
        _ringVolumePercent.value = readVolumePercent(AudioManager.STREAM_RING)
    }

    fun readVolumePercent(streamType: Int): Int {
        val am = audioManager ?: return 0
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val current = am.getStreamVolume(streamType)
        return ((current.toFloat() / max.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun setVolumePercent(streamType: Int, percent: Int): Boolean {
        val am = audioManager ?: return false
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val targetIndex = ((percent.coerceIn(0, 100) / 100f) * max).roundToInt().coerceIn(0, max)
        am.setStreamVolume(streamType, targetIndex, AudioManager.FLAG_SHOW_UI)
        refreshVolumeTelemetry()
        return true
    }

    fun getBatteryInfo(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) {
            ((level.toFloat() / scale.toFloat()) * 100f).roundToInt()
        } else {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100)
                ?: 0
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return percent to isCharging
    }

    fun isWifiConnected(): Boolean {
        val cm = connectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun getRealtimeDataInfo(): RealtimeDataInfo {
        val cm = connectivityManager
        val network = cm?.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val downMbps = ((caps?.linkDownstreamBandwidthKbps ?: 0) / 1000.0)
        val speedLabel = if (downMbps >= 1.0) {
            String.format(Locale.US, "%.1f Mbps", downMbps)
        } else if (caps != null) {
            "${caps.linkDownstreamBandwidthKbps} Kbps"
        } else {
            "Offline"
        }
        val statusLabel = when {
            wifi -> "WI-FI ACTIVE"
            cellular -> "MOBILE DATA"
            else -> "OFFLINE"
        }
        return RealtimeDataInfo(
            isWifiConnected = wifi,
            isMobileDataActive = cellular,
            statusLabel = statusLabel,
            speedLabel = speedLabel
        )
    }

    fun getStorageSummary(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalGb = (stat.totalBytes / (1024.0 * 1024.0 * 1024.0))
            val freeGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
            String.format(Locale.US, "%.1f GB free of %.1f GB", freeGb, totalGb)
        } catch (e: Exception) {
            "Storage telemetry unavailable"
        }
    }

    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }
        return resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                InstalledAppInfo(
                    label = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun buildDeviceContextSnapshot(): DeviceContextSnapshot {
        refreshVolumeTelemetry()
        val (battery, charging) = getBatteryInfo()
        val dataInfo = getRealtimeDataInfo()
        val timeFmt = SimpleDateFormat("hh:mm a, EEE dd MMM", Locale.getDefault()).format(Date())
        val notifs = BelaRuntimeState.capturedNotifications.value
            .take(6)
            .map { "${it.appName}: ${it.title} - ${it.text}" }
        return DeviceContextSnapshot(
            batteryPercent = battery,
            isCharging = charging,
            isTorchOn = _isTorchOn.value,
            mediaVolumePercent = _mediaVolumePercent.value,
            ringVolumePercent = _ringVolumePercent.value,
            isWifiConnected = dataInfo.isWifiConnected,
            isMobileDataActive = dataInfo.isMobileDataActive,
            networkStatusLabel = "${dataInfo.statusLabel} (${dataInfo.speedLabel})",
            isAccessibilityOnline = JarvisAccessibilityService.isConnected.value,
            isNotificationListenerOnline = BelaRuntimeState.isNotificationListenerOnline.value,
            recentNotificationsSummary = notifs,
            installedAppNames = getInstalledApps().map { it.label },
            currentTimeFormatted = timeFmt
        )
    }

    fun toggleFlashlight(mode: String): ActionExecutionResult {
        val cm = cameraManager
        val cameraId = primaryFlashCameraId
        if (cm == null || cameraId == null) {
            return ActionExecutionResult(
                succeeded = false,
                detail = "No camera flash hardware detected on this device.",
                spokenOverride = "Is device par flashlight hardware available nahi hai."
            )
        }
        val targetState = when (mode.lowercase().trim()) {
            "on", "true", "enable" -> true
            "off", "false", "disable" -> false
            else -> !_isTorchOn.value
        }
        return try {
            cm.setTorchMode(cameraId, targetState)
            _isTorchOn.value = targetState
            ActionExecutionResult(
                succeeded = true,
                detail = "Flashlight ${if (targetState) "ON" else "OFF"}"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle flashlight", e)
            ActionExecutionResult(
                succeeded = false,
                detail = "Flashlight control failed: ${e.localizedMessage ?: "hardware busy"}"
            )
        }
    }

    fun dispatchMediaKey(command: String): ActionExecutionResult {
        val am = audioManager ?: return ActionExecutionResult(false, "Audio service unavailable")
        val keyCode = when (command.lowercase().trim()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play_pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val eventTime = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        return ActionExecutionResult(
            succeeded = true,
            detail = "Media key sent: ${command.uppercase()}"
        )
    }

    fun openSettingPanel(settingType: String): ActionExecutionResult {
        val action = when (settingType.lowercase().trim()) {
            "wifi", "internet", "mobile_data", "data" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
            }
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_VOLUME
                } else {
                    Settings.ACTION_SOUND_SETTINGS
                }
            }
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "airplane", "flight" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "hotspot", "tethering" -> Settings.ACTION_WIRELESS_SETTINGS
            "dnd" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "notification_access", "notifications" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchIntentSafely(
            Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            successDetail = "Opened ${settingType.ifBlank { "system" }} settings"
        )
    }

    fun launchAppByName(query: String): ActionExecutionResult {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) {
            return ActionExecutionResult(false, "No app name specified.")
        }
        val apps = getInstalledApps()
        val exact = apps.firstOrNull { it.label.equals(cleaned, ignoreCase = true) }
        val startsWith = apps.firstOrNull { it.label.startsWith(cleaned, ignoreCase = true) }
        val contains = apps.firstOrNull { it.label.contains(cleaned, ignoreCase = true) }
        val match = exact ?: startsWith ?: contains

        if (match != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return launchIntentSafely(launchIntent, "Launched ${match.label}")
            }
        }

        val fallbackIntent = when {
            cleaned.contains("camera", ignoreCase = true) ->
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            cleaned.contains("setting", ignoreCase = true) ->
                Intent(Settings.ACTION_SETTINGS)
            cleaned.contains("dialer", ignoreCase = true) || cleaned.contains("phone", ignoreCase = true) ->
                Intent(Intent.ACTION_DIAL)
            else -> null
        }
        if (fallbackIntent != null) {
            fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIntentSafely(fallbackIntent, "Opened $cleaned")
        }

        return ActionExecutionResult(
            succeeded = false,
            detail = "App '$cleaned' not found on device.",
            spokenOverride = "Mujhe phone mein $cleaned app nahi mili."
        )
    }

    fun executeDecision(decision: JarvisCommandDecision): ActionExecutionResult {
        return when (decision.action) {
            JarvisActionType.TOGGLE_FLASHLIGHT -> toggleFlashlight(decision.value)

            JarvisActionType.SET_VOLUME -> executeVolumeCommand(decision.target, decision.value)

            JarvisActionType.MEDIA_CONTROL -> dispatchMediaKey(decision.value)

            JarvisActionType.OPEN_APP -> launchAppByName(decision.target.ifBlank { decision.value })

            JarvisActionType.MAKE_CALL -> executeCall(decision.target.ifBlank { decision.value })

            JarvisActionType.SEND_MESSAGE -> executeSendMessage(
                recipient = decision.target,
                platform = decision.value,
                body = decision.message
            )

            JarvisActionType.SET_ALARM -> executeSetAlarm(
                hour = decision.hour,
                minute = decision.minute,
                label = decision.message
            )

            JarvisActionType.SET_TIMER -> executeSetTimer(
                seconds = decision.seconds,
                label = decision.message
            )

            JarvisActionType.OPEN_SETTINGS -> openSettingPanel(decision.target.ifBlank { decision.value })

            JarvisActionType.TOGGLE_REALTIME_DATA -> executeRealtimeDataCommand(
                targetRaw = decision.target,
                valueRaw = decision.value
            )

            JarvisActionType.READ_NOTIFICATIONS -> executeNotificationsCommand(decision.value)

            JarvisActionType.SLEEP_MODE -> {
                val turnOn = !decision.value.equals("off", ignoreCase = true)
                BelaRuntimeState.setSleepMode(turnOn)
                ActionExecutionResult(
                    succeeded = true,
                    detail = if (turnOn) "Bela entered Sleep Mode" else "Bela woke up"
                )
            }

            JarvisActionType.WEB_SEARCH -> executeWebSearch(
                engine = decision.target,
                query = decision.value.ifBlank { decision.message }
            )

            JarvisActionType.NAVIGATE -> executeNavigate(decision.value.ifBlank { decision.target })

            JarvisActionType.TAKE_PHOTO -> {
                val action = if (decision.value.equals("video", ignoreCase = true)) {
                    MediaStore.INTENT_ACTION_VIDEO_CAMERA
                } else {
                    MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
                }
                launchIntentSafely(
                    Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    "Opened Camera"
                )
            }

            JarvisActionType.DEVICE_STATUS -> {
                val (battery, charging) = getBatteryInfo()
                val storage = getStorageSummary()
                val dataInfo = getRealtimeDataInfo()
                val detail = "Battery $battery%${if (charging) " (Charging)" else ""} • ${dataInfo.statusLabel} (${dataInfo.speedLabel}) • $storage"
                ActionExecutionResult(
                    succeeded = true,
                    detail = detail
                )
            }

            JarvisActionType.SYSTEM_GLOBAL -> {
                val service = JarvisAccessibilityService.instance
                if (service == null) {
                    ActionExecutionResult(
                        succeeded = false,
                        detail = "Bela System Bridge Accessibility Service is offline.",
                        spokenOverride = "System navigation control ke liye Bela System Bridge Accessibility service on karni hogi.",
                        openAccessibilityPrompt = true
                    )
                } else {
                    val cmd = decision.target.ifBlank { decision.value }
                    val (ok, detail) = service.executeGlobalCommand(cmd)
                    ActionExecutionResult(succeeded = ok, detail = detail)
                }
            }

            JarvisActionType.CONVERSATION -> ActionExecutionResult(
                succeeded = true,
                detail = "Bela AI Conversation"
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun executeRealtimeDataCommand(targetRaw: String, valueRaw: String): ActionExecutionResult {
        val target = targetRaw.lowercase().trim()
        val value = valueRaw.lowercase().trim()
        val dataInfo = getRealtimeDataInfo()

        if (value == "status" || target == "status") {
            val spoken = when {
                dataInfo.isWifiConnected ->
                    "Abhi Wi-Fi connected hai aur live speed ${dataInfo.speedLabel} hai."
                dataInfo.isMobileDataActive ->
                    "Abhi Mobile Data active hai aur live speed ${dataInfo.speedLabel} hai."
                else ->
                    "Abhi koi internet connection active nahi hai. Kya main data panel khol doon?"
            }
            return ActionExecutionResult(
                succeeded = true,
                detail = "${dataInfo.statusLabel} • ${dataInfo.speedLabel}",
                spokenOverride = spoken
            )
        }

        if (target == "wifi" && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && wifiManager != null) {
            val enable = value != "off" && value != "false"
            wifiManager.isWifiEnabled = enable
            return ActionExecutionResult(
                succeeded = true,
                detail = "Wi-Fi ${if (enable) "ON" else "OFF"}"
            )
        }

        if (target == "hotspot") {
            return launchIntentSafely(
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                "Opened Hotspot & Wireless Settings"
            )
        }

        if (target == "sync") {
            return launchIntentSafely(
                Intent(Settings.ACTION_SYNC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                "Opened Auto-Sync Data Settings"
            )
        }

        // Android 10+ live Internet/Mobile Data & Wi-Fi floating quick panel
        val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return launchIntentSafely(
            panelIntent,
            "Opened Live Internet & Mobile Data Panel (${dataInfo.statusLabel})"
        )
    }

    private fun executeNotificationsCommand(valueRaw: String): ActionExecutionResult {
        val value = valueRaw.lowercase().trim()
        when (value) {
            "auto_on" -> {
                BelaRuntimeState.setAutoReadNotifications(true)
                return ActionExecutionResult(
                    succeeded = true,
                    detail = "Auto-read notifications enabled",
                    spokenOverride = "Theek hai, ab koi bhi nayi notification aayegi toh main turant read karke bataungi."
                )
            }
            "auto_off" -> {
                BelaRuntimeState.setAutoReadNotifications(false)
                return ActionExecutionResult(
                    succeeded = true,
                    detail = "Auto-read notifications paused",
                    spokenOverride = "Okay, maine automatic notification reading pause kar di hai."
                )
            }
            "clear" -> {
                BelaRuntimeState.clearNotifications()
                return ActionExecutionResult(
                    succeeded = true,
                    detail = "Cleared captured notification buffer",
                    spokenOverride = "Maine captured notifications clear kar di hain."
                )
            }
        }

        if (!BelaRuntimeState.isNotificationListenerOnline.value) {
            return ActionExecutionResult(
                succeeded = false,
                detail = "Notification Listener permission required",
                spokenOverride = "Notifications padhne ke liye pehle Bela Notification Reader permission allow kijiye.",
                openNotificationListenerPrompt = true
            )
        }

        val captured = BelaRuntimeState.capturedNotifications.value
        if (captured.isEmpty()) {
            return ActionExecutionResult(
                succeeded = true,
                detail = "0 unread captured notifications",
                spokenOverride = "Abhi tak koi nayi notification capture nahi hui hai."
            )
        }

        val summary = captured.take(3).joinToString(" ... ") { item ->
            val msg = item.text.ifBlank { "new alert" }
            "${item.appName} se ${item.title}: $msg"
        }
        return ActionExecutionResult(
            succeeded = true,
            detail = "Read ${captured.take(3).size} latest notifications",
            spokenOverride = "Aapki latest notifications hain: $summary"
        )
    }

    private fun executeVolumeCommand(streamRaw: String, valueRaw: String): ActionExecutionResult {
        val am = audioManager ?: return ActionExecutionResult(false, "AudioManager unavailable")
        val stream = when (streamRaw.lowercase().trim()) {
            "ring", "ringer", "call" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val value = valueRaw.lowercase().trim()
        val numeric = value.replace("%", "").toIntOrNull()
        when {
            numeric != null -> setVolumePercent(stream, numeric)
            value == "up" || value == "increase" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            value == "down" || value == "decrease" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
            value == "mute" || value == "silent" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            }
            value == "max" || value == "full" -> {
                setVolumePercent(stream, 100)
            }
            else -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
        }
        refreshVolumeTelemetry()
        val updatedPercent = readVolumePercent(stream)
        return ActionExecutionResult(
            succeeded = true,
            detail = "${streamRaw.ifBlank { "Media" }} volume set to $updatedPercent%"
        )
    }

    private fun executeCall(targetRaw: String): ActionExecutionResult {
        val target = targetRaw.trim()
        if (target.isEmpty()) {
            return launchIntentSafely(
                Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                "Opened Phone Dialer"
            )
        }

        val isDigits = target.all { it.isDigit() || it in setOf('+', '-', ' ', '(', ')') } &&
            target.any { it.isDigit() }

        val resolvedNumber: String? = if (isDigits) {
            target
        } else {
            val hasContacts = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasContacts) {
                return ActionExecutionResult(
                    succeeded = false,
                    detail = "Contacts permission needed to call '$target'.",
                    spokenOverride = "$target ko call karne ke liye Contacts permission allow kijiye.",
                    missingPermission = Manifest.permission.READ_CONTACTS
                )
            }
            lookupContactNumber(target)
        }

        if (resolvedNumber.isNullOrBlank()) {
            return ActionExecutionResult(
                succeeded = false,
                detail = "No phone number found for '$target'.",
                spokenOverride = "Contacts mein $target ka number nahi mila."
            )
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intent = if (hasCallPermission) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(resolvedNumber)}"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(resolvedNumber)}"))
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val label = if (hasCallPermission) "Calling $target" else "Dialing $target"
        return launchIntentSafely(intent, label)
    }

    private fun lookupContactNumber(nameQuery: String): String? {
        return try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("%$nameQuery%")
            context.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx =
                        cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    if (numberIdx >= 0) cursor.getString(numberIdx) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Contact lookup failed", e)
            null
        }
    }

    private fun executeSendMessage(
        recipient: String,
        platform: String,
        body: String
    ): ActionExecutionResult {
        val textBody = body.ifBlank { "" }
        if (platform.equals("whatsapp", ignoreCase = true)) {
            val waIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = "com.whatsapp"
                putExtra(Intent.EXTRA_TEXT, textBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val result = launchIntentSafely(waIntent, "Opened WhatsApp message composer")
            if (result.succeeded) return result
        }

        val number = if (recipient.isNotBlank() && recipient.any { it.isDigit() }) {
            recipient
        } else if (recipient.isNotBlank() && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            lookupContactNumber(recipient).orEmpty()
        } else {
            ""
        }

        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
            putExtra("sms_body", textBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(smsIntent, "Opened Messages composer")
    }

    private fun executeSetAlarm(hour: Int?, minute: Int?, label: String): ActionExecutionResult {
        val h = (hour ?: 7).coerceIn(0, 23)
        val m = (minute ?: 0).coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Bela Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(
            intent,
            String.format(Locale.getDefault(), "Alarm set for %02d:%02d", h, m)
        )
    }

    private fun executeSetTimer(seconds: Int?, label: String): ActionExecutionResult {
        val duration = (seconds ?: 60).coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, duration)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Bela Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(intent, "Timer set for ${duration}s")
    }

    private fun executeWebSearch(engine: String, query: String): ActionExecutionResult {
        val q = query.trim()
        if (q.isEmpty()) {
            return ActionExecutionResult(false, "Search query was empty.")
        }
        val intent = if (engine.equals("youtube", ignoreCase = true)) {
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")
            )
        } else {
            Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra("query", q)
            }
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntentSafely(intent, "Searching '$q'")
    }

    private fun executeNavigate(destination: String): ActionExecutionResult {
        val dest = destination.trim()
        if (dest.isEmpty()) {
            return ActionExecutionResult(false, "No destination provided.")
        }
        val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(dest)}")
        val intent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntentSafely(intent, "Navigating to $dest")
    }

    private fun launchIntentSafely(intent: Intent, successDetail: String): ActionExecutionResult {
        return try {
            context.startActivity(intent)
            ActionExecutionResult(succeeded = true, detail = successDetail)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start activity for intent: $intent", e)
            ActionExecutionResult(
                succeeded = false,
                detail = "No handler found on this device for that action."
            )
        }
    }
}
