package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.JarvisSettings
import com.example.ui.DeviceTelemetryUi
import com.example.ui.JarvisUiState
import com.example.ui.components.ArcReactorCore
import com.example.ui.components.CoreVisualMode
import com.example.ui.theme.AmberTelemetry
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.ObsidianVoid

private val QuickVoicePrompts = listOf(
    "Data panel kholo",
    "Meri notifications padho",
    "Sleep mode on",
    "Torch on karo",
    "Battery & speed batao",
    "7 AM alarm lagao",
    "YouTube kholo",
    "Screenshot lo"
)

private val SpeechLocales = listOf(
    "en-IN" to "EN-IN",
    "hi-IN" to "HI-IN",
    "en-US" to "EN-US"
)

@Composable
fun CoreHudScreen(
    uiState: JarvisUiState,
    voiceHint: String?,
    telemetry: DeviceTelemetryUi,
    settings: JarvisSettings,
    isTorchOn: Boolean,
    mediaVolumePercent: Int,
    isAccessibilityOnline: Boolean,
    isNotificationListenerOnline: Boolean,
    capturedNotificationsCount: Int,
    isSleepMode: Boolean,
    isGuardianRunning: Boolean,
    isListening: Boolean,
    isSpeaking: Boolean,
    audioLevel: Float,
    hasMicPermission: Boolean,
    onCoreTap: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onToggleTts: () -> Unit,
    onCycleLocale: (String) -> Unit,
    onToggleSleepMode: () -> Unit,
    onToggleGuardian: (Boolean) -> Unit,
    onToggleAlwaysListening: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var typedCommand by rememberSaveable { mutableStateOf("") }

    val coreMode = when {
        isSleepMode -> CoreVisualMode.SLEEP
        isListening -> CoreVisualMode.LISTENING
        uiState is JarvisUiState.Processing -> CoreVisualMode.PROCESSING
        isSpeaking -> CoreVisualMode.SPEAKING
        uiState is JarvisUiState.Error -> CoreVisualMode.ERROR
        else -> CoreVisualMode.IDLE
    }

    val handsFreeActive = (settings.alwaysListeningEnabled || isGuardianRunning) && hasMicPermission
    val statusLabel = when (coreMode) {
        CoreVisualMode.SLEEP -> stringResource(R.string.sleep_mode_label)
        CoreVisualMode.LISTENING -> if (handsFreeActive) {
            "ALWAYS LISTENING • SEEDHA BOLIYE"
        } else {
            stringResource(R.string.listening_label)
        }
        CoreVisualMode.PROCESSING -> stringResource(R.string.processing_label)
        CoreVisualMode.SPEAKING -> "BELA SPEAKING..."
        CoreVisualMode.ERROR -> "ATTENTION REQUIRED"
        CoreVisualMode.IDLE -> if (handsFreeActive) {
            "HANDS-FREE READY"
        } else {
            stringResource(R.string.tap_to_speak)
        }
    }

    val sleepViolet = Color(0xFF8B5CF6)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_jarvis_backdrop_1796305620255),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isSleepMode) 0.10f else 0.22f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ObsidianVoid.copy(alpha = 0.72f),
                            ObsidianVoid.copy(alpha = 0.48f),
                            ObsidianVoid.copy(alpha = 0.94f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "BELA",
                                style = MaterialTheme.typography.headlineMedium,
                                color = if (isSleepMode) sleepViolet else MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = "v${com.example.BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.core_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val nextLocale = when (settings.speechLocaleTag) {
                            "en-IN" -> "hi-IN"
                            "hi-IN" -> "en-US"
                            else -> "en-IN"
                        }
                        val currentLocaleShort = SpeechLocales
                            .firstOrNull { it.first == settings.speechLocaleTag }?.second ?: "EN-IN"

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { onCycleLocale(nextLocale) }
                                .testTag("language_toggle_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Translate,
                                    contentDescription = "Switch voice language",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = currentLocaleShort,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleTts,
                            modifier = Modifier.testTag("tts_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (settings.voiceFeedbackEnabled) {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                } else {
                                    Icons.Filled.VolumeOff
                                },
                                contentDescription = if (settings.voiceFeedbackEnabled) {
                                    "Mute Bela voice replies"
                                } else {
                                    "Enable Bela voice replies"
                                },
                                tint = if (settings.voiceFeedbackEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Mode Controls: Hands-Free Always Listening, 24x7 Lock-Screen Guardian & Sleep Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isHandsFreeOn = settings.alwaysListeningEnabled && hasMicPermission
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isHandsFreeOn) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isHandsFreeOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleAlwaysListening() }
                            .testTag("hands_free_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isHandsFreeOn) Icons.Filled.Mic else Icons.Filled.MicOff,
                                contentDescription = null,
                                tint = if (isHandsFreeOn) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isHandsFreeOn) "AUTO MIC" else "TAP MIC",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isHandsFreeOn) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isGuardianRunning) {
                            EmeraldOnline.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isGuardianRunning) EmeraldOnline else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleGuardian(!isGuardianRunning) }
                            .testTag("guardian_mode_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PowerSettingsNew,
                                contentDescription = null,
                                tint = if (isGuardianRunning) EmeraldOnline else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isGuardianRunning) "24x7 ON" else "24x7 OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isGuardianRunning) EmeraldOnline else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSleepMode) {
                            sleepViolet.copy(alpha = 0.20f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSleepMode) sleepViolet else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleSleepMode() }
                            .testTag("sleep_mode_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isSleepMode) Icons.Filled.NightsStay else Icons.Filled.WbSunny,
                                contentDescription = null,
                                tint = if (isSleepMode) sleepViolet else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isSleepMode) "SLEEPING" else "AWAKE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSleepMode) sleepViolet else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Live Telemetry Strip (Battery, Torch, Realtime Data, Volume)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelemetryBadge(
                        icon = if (telemetry.isCharging) {
                            Icons.Filled.BatteryChargingFull
                        } else {
                            Icons.Filled.BatteryStd
                        },
                        label = "${telemetry.batteryPercent}%",
                        tint = if (telemetry.batteryPercent <= 20) AmberTelemetry else EmeraldOnline,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryBadge(
                        icon = if (isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                        label = if (isTorchOn) "TORCH" else "OFF",
                        tint = if (isTorchOn) AmberTelemetry else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    val netData = telemetry.realtimeDataInfo
                    TelemetryBadge(
                        icon = when {
                            netData.isWifiConnected -> Icons.Filled.Wifi
                            netData.isMobileDataActive -> Icons.Filled.SignalCellularAlt
                            else -> Icons.Filled.WifiOff
                        },
                        label = when {
                            netData.isWifiConnected -> "WI-FI"
                            netData.isMobileDataActive -> "DATA"
                            else -> "NO NET"
                        },
                        tint = if (netData.isWifiConnected || netData.isMobileDataActive) {
                            EmeraldOnline
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryBadge(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        label = "VOL $mediaVolumePercent%",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Notification Reader & System Bridge Status Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isNotificationListenerOnline) {
                            EmeraldOnline.copy(alpha = 0.12f)
                        } else {
                            AmberTelemetry.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isNotificationListenerOnline) {
                                EmeraldOnline.copy(alpha = 0.45f)
                            } else {
                                AmberTelemetry.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenNotificationSettings() }
                            .testTag("notification_reader_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = if (isNotificationListenerOnline) EmeraldOnline else AmberTelemetry,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isNotificationListenerOnline) {
                                    "Notifs LIVE ($capturedNotificationsCount)"
                                } else {
                                    "Enable Notif Reader"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isNotificationListenerOnline) EmeraldOnline else AmberTelemetry,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isAccessibilityOnline) {
                            EmeraldOnline.copy(alpha = 0.12f)
                        } else {
                            AmberTelemetry.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isAccessibilityOnline) {
                                EmeraldOnline.copy(alpha = 0.45f)
                            } else {
                                AmberTelemetry.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenAccessibilitySettings() }
                            .testTag("system_bridge_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = if (isAccessibilityOnline) EmeraldOnline else AmberTelemetry,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isAccessibilityOnline) {
                                    "Bridge ONLINE"
                                } else {
                                    "Enable Bridge"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAccessibilityOnline) EmeraldOnline else AmberTelemetry,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Interactive Arc Reactor Core
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    val orbSize = if (maxWidth < 360.dp) 180.dp else 208.dp
                    ArcReactorCore(
                        mode = coreMode,
                        audioLevel = audioLevel,
                        onClick = onCoreTap,
                        coreSize = orbSize
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = when (coreMode) {
                        CoreVisualMode.SLEEP -> sleepViolet
                        CoreVisualMode.ERROR -> MaterialTheme.colorScheme.error
                        CoreVisualMode.PROCESSING -> AmberTelemetry
                        else -> MaterialTheme.colorScheme.primary
                    }
                )

                if (!hasMicPermission) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onRequestPermission(android.Manifest.permission.RECORD_AUDIO) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.testTag("grant_mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Allow Microphone for Bela")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Sleep Mode Banner Card OR Normal State Card
                if (isSleepMode) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = sleepViolet.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, sleepViolet.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "SLEEP MODE ENGAGED",
                                style = MaterialTheme.typography.labelSmall,
                                color = sleepViolet
                            )
                            Text(
                                text = "Main abhi sleep mode mein hoon aur koi bhi voice command ya notification nahi sun rahi hoon. Mujhe wapas jagane ke liye boliye \"Sleep mode off\" ya neeche button dabaiye.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Button(
                                onClick = onToggleSleepMode,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = sleepViolet,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.testTag("wake_up_bela_button")
                            ) {
                                Text("Wake Up Bela (Sleep Mode Off)")
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = uiState,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "bela_state_card"
                    ) { state ->
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            tonalElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                when (state) {
                                    is JarvisUiState.Idle -> {
                                        Text(
                                            text = when {
                                                voiceHint != null -> "VOICE INPUT NOTICE"
                                                handsFreeActive -> "ALWAYS LISTENING ACTIVE"
                                                else -> "BELA READY"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (voiceHint != null) AmberTelemetry else MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = voiceHint
                                                ?: if (handsFreeActive) {
                                                    "Namaste! Main Bela hoon. Hands-Free mode on hai — bina mic dabaye seedha boliye, main aapki har command sun rahi hoon."
                                                } else {
                                                    "Namaste! Main Bela hoon, aapki AI assistant. Aap mujhse mobile data/Wi-Fi control, notifications padhwana, calls, alarms ya 24x7 lock-screen mode chalu karwa sakte hain."
                                                },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    is JarvisUiState.Listening -> {
                                        Text(
                                            text = if (handsFreeActive) {
                                                "HANDS-FREE ALWAYS LISTENING"
                                            } else {
                                                "LIVE VOICE STREAM"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = state.partialTranscript.ifBlank {
                                                if (handsFreeActive) {
                                                    "Bina mic dabaye seedha boliye... main sun rahi hoon"
                                                } else {
                                                    "Sun rahi hoon... apni command boliye"
                                                }
                                            },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    is JarvisUiState.Processing -> {
                                        Text(
                                            text = "\"${state.userCommand}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(4.dp)),
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        Text(
                                            text = "Bela is analyzing & executing...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AmberTelemetry
                                        )
                                    }

                                    is JarvisUiState.Success -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = state.action.wireValue,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(
                                                        horizontal = 8.dp,
                                                        vertical = 4.dp
                                                    )
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (state.actionSucceeded) {
                                                        Icons.Filled.CheckCircle
                                                    } else {
                                                        Icons.Filled.ErrorOutline
                                                    },
                                                    contentDescription = null,
                                                    tint = if (state.actionSucceeded) {
                                                        EmeraldOnline
                                                    } else {
                                                        AmberTelemetry
                                                    },
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = state.executionDetail,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (state.actionSucceeded) {
                                                        EmeraldOnline
                                                    } else {
                                                        AmberTelemetry
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        Text(
                                            text = "You: \"${state.userCommand}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        Text(
                                            text = state.replyText,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )

                                        if (state.missingPermission != null) {
                                            Button(
                                                onClick = { onRequestPermission(state.missingPermission) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.primary
                                                ),
                                                modifier = Modifier.testTag("grant_missing_permission_btn")
                                            ) {
                                                Text(stringResource(R.string.grant_permission))
                                            }
                                        }

                                        if (state.openAccessibilityPrompt) {
                                            Button(
                                                onClick = onOpenAccessibilitySettings,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = AmberTelemetry,
                                                    contentColor = ObsidianVoid
                                                ),
                                                modifier = Modifier.testTag("enable_accessibility_btn")
                                            ) {
                                                Text("Enable Bela System Bridge")
                                            }
                                        }

                                        if (state.openNotificationListenerPrompt) {
                                            Button(
                                                onClick = onOpenNotificationSettings,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = AmberTelemetry,
                                                    contentColor = ObsidianVoid
                                                ),
                                                modifier = Modifier.testTag("enable_notif_listener_btn")
                                            ) {
                                                Text("Enable Notification Reader")
                                            }
                                        }
                                    }

                                    is JarvisUiState.Error -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ErrorOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                            Text(
                                                text = "COMMAND ERROR",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        if (state.userCommand.isNotBlank()) {
                                            Text(
                                                text = "Command: \"${state.userCommand}\"",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = state.message,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (state.userCommand.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { onSubmitCommand(state.userCommand) },
                                                modifier = Modifier.testTag("retry_command_button")
                                            ) {
                                                Text("Retry Command")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Quick Voice Suggestions
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(QuickVoicePrompts) { prompt ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(enabled = !isSleepMode) { onSubmitCommand(prompt) }
                                .alpha(if (isSleepMode) 0.45f else 1f)
                                .testTag("quick_prompt_${prompt.lowercase().replace(" ", "_")}")
                        ) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Command Input Bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledIconButton(
                        onClick = onCoreTap,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = when {
                                isSleepMode -> sleepViolet
                                isListening -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            },
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mic_bar_button")
                    ) {
                        Icon(
                            imageVector = when {
                                isSleepMode -> Icons.Filled.NightsStay
                                isListening -> Icons.Filled.Stop
                                else -> Icons.Filled.Mic
                            },
                            contentDescription = if (isListening) "Stop listening" else "Speak to Bela"
                        )
                    }

                    OutlinedTextField(
                        value = typedCommand,
                        onValueChange = { typedCommand = it },
                        placeholder = {
                            Text(
                                text = if (isSleepMode) {
                                    "Type 'Sleep mode off' to wake Bela..."
                                } else {
                                    stringResource(R.string.command_input_hint)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (typedCommand.isNotBlank()) {
                                    onSubmitCommand(typedCommand)
                                    typedCommand = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_text_input")
                    )

                    IconButton(
                        onClick = {
                            if (typedCommand.isNotBlank()) {
                                onSubmitCommand(typedCommand)
                                typedCommand = ""
                            }
                        },
                        enabled = typedCommand.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send command to Bela",
                            tint = if (typedCommand.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryBadge(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
