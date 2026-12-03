package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import com.example.BuildConfig
import com.example.system.CapturedNotification
import com.example.system.InstalledAppInfo
import com.example.system.RealtimeDataInfo
import com.example.system.RemoteLockState
import com.example.system.RemoteVersionStatus
import com.example.ui.theme.AmberTelemetry
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ObsidianVoid

private data class QuickPanelSpec(
    val id: String,
    val label: String,
    val icon: ImageVector
)

private val SystemPanels = listOf(
    QuickPanelSpec("wifi", "Internet / Data", Icons.Filled.Wifi),
    QuickPanelSpec("bluetooth", "Bluetooth", Icons.Filled.Bluetooth),
    QuickPanelSpec("display", "Display", Icons.Filled.BrightnessHigh),
    QuickPanelSpec("sound", "Sound", Icons.AutoMirrored.Filled.VolumeUp),
    QuickPanelSpec("battery", "Battery", Icons.Filled.BatteryStd),
    QuickPanelSpec("location", "Location", Icons.Filled.LocationOn),
    QuickPanelSpec("airplane", "Airplane", Icons.Filled.AirplanemodeActive),
    QuickPanelSpec("dnd", "DND Mode", Icons.Filled.DoNotDisturbOn)
)

private val GlobalActions = listOf(
    QuickPanelSpec("back", "Back", Icons.AutoMirrored.Filled.ArrowBack),
    QuickPanelSpec("home", "Home", Icons.Filled.Home),
    QuickPanelSpec("recents", "Recents", Icons.Filled.ViewCarousel),
    QuickPanelSpec("notifications", "Notifs", Icons.Filled.Notifications),
    QuickPanelSpec("quick_settings", "Quick Panel", Icons.Filled.Tune),
    QuickPanelSpec("screenshot", "Screenshot", Icons.Filled.Screenshot),
    QuickPanelSpec("lock_screen", "Lock", Icons.Filled.Lock)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlsMatrixScreen(
    isTorchOn: Boolean,
    mediaVolumePercent: Int,
    ringVolumePercent: Int,
    realtimeDataInfo: RealtimeDataInfo,
    isAccessibilityOnline: Boolean,
    isNotificationListenerOnline: Boolean,
    autoReadNotifications: Boolean,
    capturedNotifications: List<CapturedNotification>,
    isGuardianRunning: Boolean,
    alwaysListeningEnabled: Boolean,
    isSleepMode: Boolean,
    remoteLockSource: String,
    remoteLockState: RemoteLockState,
    installedApps: List<InstalledAppInfo>,
    hasMicPermission: Boolean,
    hasNotifPostPermission: Boolean,
    hasContactsPermission: Boolean,
    hasCallPermission: Boolean,
    onToggleGuardian: (Boolean) -> Unit,
    onToggleAlwaysListening: () -> Unit,
    onToggleSleepMode: () -> Unit,
    onSaveRemoteLockSource: (String) -> Unit,
    onCheckRemoteVersion: () -> Unit,
    onLaunchRemoteUpdate: () -> Unit,
    onToggleAutoReadNotifications: () -> Unit,
    onReadNotificationsNow: () -> Unit,
    onClearNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onToggleTorch: () -> Unit,
    onMediaVolumeChange: (Int) -> Unit,
    onRingVolumeChange: (Int) -> Unit,
    onMediaCommand: (String) -> Unit,
    onOpenSetting: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onExecuteGlobalAction: (String) -> Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestPermission: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var appFilter by remember { mutableStateOf("") }
    var remoteSourceInput by remember(remoteLockSource) { mutableStateOf(remoteLockSource) }
    val filteredApps = remember(installedApps, appFilter) {
        if (appFilter.isBlank()) {
            installedApps.take(24)
        } else {
            installedApps.filter { it.label.contains(appFilter, ignoreCase = true) }.take(24)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "BELA CONTROL MATRIX",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "24x7 lock-screen service, realtime data, live notifications & phone hardware",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Hands-Free Listening, 24x7 Lock-Screen Guardian & Sleep Mode
            item {
                SectionCard(title = "ALWAYS-LISTENING, 24X7 GUARDIAN & SLEEP MODE") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = null,
                                tint = if (alwaysListeningEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column {
                                Text(
                                    text = "Hands-Free Always Listening",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (alwaysListeningEnabled) {
                                        "On — Bina mic button dubara tap kiye lagatar sunegi"
                                    } else {
                                        "Off — Bolne ke liye mic button tap karna hoga"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = alwaysListeningEnabled,
                            onCheckedChange = { onToggleAlwaysListening() },
                            modifier = Modifier.testTag("always_listening_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PowerSettingsNew,
                                contentDescription = null,
                                tint = if (isGuardianRunning) EmeraldOnline else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Run Across Lock Screen",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isGuardianRunning) {
                                        "Active — Band nahi hogi jab tak aap khud off na karein"
                                    } else {
                                        "Off — Tap switch to keep Bela active after screen lock"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isGuardianRunning,
                            onCheckedChange = { onToggleGuardian(it) },
                            modifier = Modifier.testTag("guardian_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NightsStay,
                                contentDescription = null,
                                tint = if (isSleepMode) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column {
                                Text(
                                    text = "Sleep Mode",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isSleepMode) {
                                        "Sleeping — Ignores all commands until 'Sleep mode off'"
                                    } else {
                                        "Awake — Listening to your commands"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isSleepMode,
                            onCheckedChange = { onToggleSleepMode() },
                            modifier = Modifier.testTag("sleep_mode_switch")
                        )
                    }
                }
            }

            // 2. Live Notification Reader
            item {
                SectionCard(title = "LIVE NOTIFICATION READER") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = if (isNotificationListenerOnline) EmeraldOnline else AmberTelemetry
                            )
                            Column {
                                Text(
                                    text = if (isNotificationListenerOnline) {
                                        "Notification Reader Online"
                                    } else {
                                        "Notification Access Required"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isNotificationListenerOnline) EmeraldOnline else AmberTelemetry
                                )
                                Text(
                                    text = "Bela incoming notifications ko real time mein read karke batayegi",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!isNotificationListenerOnline) {
                            Button(
                                onClick = onOpenNotificationSettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberTelemetry,
                                    contentColor = ObsidianVoid
                                ),
                                modifier = Modifier.testTag("enable_notif_access_btn")
                            ) {
                                Text("Allow")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Auto-Read New Notifications",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = autoReadNotifications,
                            onCheckedChange = { onToggleAutoReadNotifications() },
                            modifier = Modifier.testTag("auto_read_notifs_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onReadNotificationsNow,
                            modifier = Modifier.testTag("read_notifs_now_btn")
                        ) {
                            Text("Read Latest")
                        }
                        if (capturedNotifications.isNotEmpty()) {
                            TextButton(onClick = onClearNotifications) {
                                Text("Clear (${capturedNotifications.size})")
                            }
                        }
                    }

                    if (capturedNotifications.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        capturedNotifications.take(4).forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${item.appName} • ${item.title}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (item.text.isNotBlank()) {
                                        Text(
                                            text = item.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Realtime Data & Connectivity Control
            item {
                SectionCard(title = "REALTIME DATA & CONNECTIVITY") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = realtimeDataInfo.statusLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (realtimeDataInfo.isWifiConnected || realtimeDataInfo.isMobileDataActive) {
                                    EmeraldOnline
                                } else {
                                    AmberTelemetry
                                }
                            )
                            Text(
                                text = "Live Link Bandwidth: ${realtimeDataInfo.speedLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onOpenSetting("internet") },
                            modifier = Modifier.testTag("open_internet_panel_btn")
                        ) {
                            Text("Toggle Data")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { onOpenSetting("wifi") }) {
                            Icon(Icons.Filled.SignalCellularAlt, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Mobile Data / Wi-Fi")
                        }
                        OutlinedButton(onClick = { onOpenSetting("hotspot") }) {
                            Icon(Icons.Filled.WifiTethering, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Hotspot")
                        }
                        OutlinedButton(onClick = { onOpenSetting("airplane") }) {
                            Icon(Icons.Filled.AirplanemodeActive, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Airplane")
                        }
                        OutlinedButton(onClick = { onOpenSetting("main") }) {
                            Icon(Icons.Filled.Sync, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("System Sync")
                        }
                    }
                }
            }

            // 4. Hardware & Audio Deck
            item {
                SectionCard(title = "HARDWARE & AUDIO") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isTorchOn) {
                                    Icons.Filled.FlashlightOn
                                } else {
                                    Icons.Filled.FlashlightOff
                                },
                                contentDescription = null,
                                tint = if (isTorchOn) AmberTelemetry else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Flashlight Torch",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isTorchOn) "Active" else "Standby",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isTorchOn,
                            onCheckedChange = { onToggleTorch() },
                            modifier = Modifier.testTag("torch_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Media Volume ($mediaVolumePercent%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = mediaVolumePercent.toFloat(),
                        onValueChange = { onMediaVolumeChange(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("media_volume_slider")
                    )

                    Text(
                        text = "Ringtone Volume ($ringVolumePercent%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = ringVolumePercent.toFloat(),
                        onValueChange = { onRingVolumeChange(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.secondary,
                            activeTrackColor = MaterialTheme.colorScheme.secondary
                        ),
                        modifier = Modifier.testTag("ring_volume_slider")
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MediaActionButton(Icons.Filled.SkipPrevious, "Previous", "previous", onMediaCommand)
                        MediaActionButton(Icons.Filled.PlayArrow, "Play", "play", onMediaCommand)
                        MediaActionButton(Icons.Filled.Pause, "Pause", "pause", onMediaCommand)
                        MediaActionButton(Icons.Filled.SkipNext, "Next", "next", onMediaCommand)
                        MediaActionButton(Icons.Filled.Stop, "Stop", "stop", onMediaCommand)
                    }
                }
            }

            // 5. System Bridge (Accessibility Global Actions)
            item {
                SectionCard(title = "SYSTEM BRIDGE (VOICE NAVIGATION)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccessibilityNew,
                                contentDescription = null,
                                tint = if (isAccessibilityOnline) EmeraldOnline else AmberTelemetry
                            )
                            Column {
                                Text(
                                    text = if (isAccessibilityOnline) {
                                        "Bela System Bridge Online"
                                    } else {
                                        "Bela System Bridge Offline"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isAccessibilityOnline) EmeraldOnline else AmberTelemetry
                                )
                                Text(
                                    text = "Enables Back, Home, Screenshot & Lock by voice",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!isAccessibilityOnline) {
                            Button(
                                onClick = onOpenAccessibilitySettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberTelemetry,
                                    contentColor = ObsidianVoid
                                ),
                                modifier = Modifier.testTag("bridge_enable_button")
                            ) {
                                Text("Enable")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlobalActions.forEach { action ->
                            OutlinedButton(
                                onClick = {
                                    val ok = onExecuteGlobalAction(action.id)
                                    if (!ok) onOpenAccessibilitySettings()
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.testTag("global_action_${action.id}")
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(action.label)
                            }
                        }
                    }
                }
            }

            // 6. System Settings Panels
            item {
                SectionCard(title = "QUICK SETTINGS PANELS") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SystemPanels.forEach { panel ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenSetting(panel.id) }
                                    .testTag("panel_${panel.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = panel.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = panel.label,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Installed Apps Launcher
            item {
                SectionCard(title = "INSTALLED APPS (${installedApps.size})") {
                    OutlinedTextField(
                        value = appFilter,
                        onValueChange = { appFilter = it },
                        placeholder = { Text("Search installed apps to launch...") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_search_input")
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (filteredApps.isEmpty()) {
                        Text(
                            text = "No matching apps found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onLaunchApp(app.label) }
                                        .testTag("launch_app_${app.packageName}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = 12.dp,
                                            vertical = 10.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Apps,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 8. Permissions Matrix
            item {
                SectionCard(title = "PERMISSIONS & HARDWARE ACCESS") {
                    PermissionRow(
                        icon = Icons.Filled.Mic,
                        title = "Microphone (Voice & 24x7 Mode)",
                        granted = hasMicPermission,
                        onGrant = { onRequestPermission(Manifest.permission.RECORD_AUDIO) }
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Spacer(modifier = Modifier.height(10.dp))
                        PermissionRow(
                            icon = Icons.Filled.Notifications,
                            title = "Post Notifications (24x7 Lock Status)",
                            granted = hasNotifPostPermission,
                            onGrant = { onRequestPermission(Manifest.permission.POST_NOTIFICATIONS) }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionRow(
                        icon = Icons.Filled.Contacts,
                        title = "Contacts (Call / Message by Name)",
                        granted = hasContactsPermission,
                        onGrant = { onRequestPermission(Manifest.permission.READ_CONTACTS) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionRow(
                        icon = Icons.Filled.Call,
                        title = "Direct Calling (Instant Voice Call)",
                        granted = hasCallPermission,
                        onGrant = { onRequestPermission(Manifest.permission.CALL_PHONE) }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Device System Settings",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        OutlinedButton(onClick = { onOpenSetting("main") }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open")
                        }
                    }
                }
            }

            // 9. App Version & Remote Lock (GitHub Releases)
            item {
                SectionCard(title = "APP VERSION & REMOTE LOCK (GITHUB RELEASES)") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Bela v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            val statusText = when (remoteLockState.status) {
                                RemoteVersionStatus.NOT_CONFIGURED -> "GitHub repo set nahi hai"
                                RemoteVersionStatus.CHECKING -> "GitHub se check ho raha hai..."
                                RemoteVersionStatus.UP_TO_DATE -> "Latest version active hai"
                                RemoteVersionStatus.UPDATE_AVAILABLE ->
                                    "Update available: v${remoteLockState.latestVersionName}"
                                RemoteVersionStatus.LOCKED -> "LOCKED by remote control"
                                RemoteVersionStatus.CHECK_FAILED ->
                                    remoteLockState.errorMessage ?: "Check failed"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = when (remoteLockState.status) {
                                    RemoteVersionStatus.UP_TO_DATE -> EmeraldOnline
                                    RemoteVersionStatus.UPDATE_AVAILABLE,
                                    RemoteVersionStatus.CHECKING -> AmberTelemetry
                                    RemoteVersionStatus.LOCKED,
                                    RemoteVersionStatus.CHECK_FAILED -> MaterialTheme.colorScheme.error
                                    RemoteVersionStatus.NOT_CONFIGURED -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = remoteSourceInput,
                        onValueChange = { remoteSourceInput = it },
                        label = { Text("GitHub Repo (owner/repo) or Config URL") },
                        placeholder = { Text("e.g. username/bela-ai") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("remote_lock_source_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSaveRemoteLockSource(remoteSourceInput) },
                            modifier = Modifier.testTag("save_remote_lock_btn")
                        ) {
                            Text("Save & Check")
                        }
                        OutlinedButton(
                            onClick = onCheckRemoteVersion,
                            modifier = Modifier.testTag("check_remote_update_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check Now")
                        }
                        if (remoteLockState.hasUpdate && remoteLockState.updateUrl.isNotBlank()) {
                            Button(
                                onClick = onLaunchRemoteUpdate,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldOnline,
                                    contentColor = ObsidianVoid
                                ),
                                modifier = Modifier.testTag("download_update_btn")
                            ) {
                                Icon(Icons.Filled.SystemUpdate, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Update")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "GITHUB RELEASE CONTROL GUIDE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "• Update dene ke liye GitHub Release (e.g. v0.2) mein .apk attach karein.\n• Purane versions band karne ke liye Release notes mein likhein: [LOCK_BELOW_CODE:2] ya bela-config.json attach karein.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun MediaActionButton(
    icon: ImageVector,
    label: String,
    command: String,
    onCommand: (String) -> Unit
) {
    FilledTonalIconButton(
        onClick = { onCommand(command) },
        modifier = Modifier
            .size(48.dp)
            .testTag("media_$command")
    ) {
        Icon(imageVector = icon, contentDescription = label)
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) EmeraldOnline else AmberTelemetry
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (granted) {
            Surface(
                shape = RoundedCornerShape(50),
                color = EmeraldOnline.copy(alpha = 0.14f)
            ) {
                Text(
                    text = "GRANTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldOnline,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        } else {
            OutlinedButton(onClick = onGrant) {
                Text("Grant")
            }
        }
    }
}
