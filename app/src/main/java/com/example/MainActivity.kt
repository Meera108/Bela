package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.system.BelaRuntimeState
import com.example.system.RemoteLockState
import com.example.ui.JarvisViewModel
import com.example.ui.screens.CommandLogsScreen
import com.example.ui.screens.ControlsMatrixScreen
import com.example.ui.screens.CoreHudScreen
import com.example.ui.theme.AmberTelemetry
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.JarvisTheme
import com.example.ui.theme.ObsidianVoid
import kotlinx.coroutines.launch

enum class JarvisTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CORE(
        labelRes = R.string.nav_core,
        selectedIcon = Icons.Filled.GraphicEq,
        unselectedIcon = Icons.Outlined.GraphicEq,
        testTag = "nav_core"
    ),
    CONTROLS(
        labelRes = R.string.nav_controls,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_controls"
    ),
    LOGS(
        labelRes = R.string.nav_logs,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_logs"
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before Compose UI, ViewModels, or AI operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            JarvisTheme {
                JarvisApp()
            }
        }
    }
}

@Composable
fun JarvisApp(
    viewModel: JarvisViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by rememberSaveable { mutableStateOf(JarvisTab.CORE) }

    fun checkMicGranted() = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun checkNotifPostGranted() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    fun checkContactsGranted() = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED

    fun checkCallGranted() = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CALL_PHONE
    ) == PackageManager.PERMISSION_GRANTED

    var hasMicPermission by remember { mutableStateOf(checkMicGranted()) }
    var hasNotifPostPermission by remember { mutableStateOf(checkNotifPostGranted()) }
    var hasContactsPermission by remember { mutableStateOf(checkContactsGranted()) }
    var hasCallPermission by remember { mutableStateOf(checkCallGranted()) }

    var startListeningAfterMicGrant by remember { mutableStateOf(false) }
    var startGuardianAfterPermissionGrant by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = checkMicGranted()
        hasNotifPostPermission = checkNotifPostGranted()
        hasContactsPermission = checkContactsGranted()
        hasCallPermission = checkCallGranted()
        viewModel.syncHandsFreeListening(hasMicPermission)

        when {
            granted && startGuardianAfterPermissionGrant && hasMicPermission -> {
                startGuardianAfterPermissionGrant = false
                viewModel.setGuardianServiceEnabled(true)
            }
            granted && startListeningAfterMicGrant && hasMicPermission -> {
                startListeningAfterMicGrant = false
                viewModel.startVoiceCapture()
            }
            else -> {
                startListeningAfterMicGrant = false
                startGuardianAfterPermissionGrant = false
                if (!granted) {
                    scope.launch {
                        snackbarHostState.showSnackbar("Permission denied. You can grant it anytime from Controls.")
                    }
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshTelemetryAndApps()
                viewModel.checkRemoteVersionIfStale()
                hasMicPermission = checkMicGranted()
                hasNotifPostPermission = checkNotifPostGranted()
                hasContactsPermission = checkContactsGranted()
                hasCallPermission = checkCallGranted()
                viewModel.syncHandsFreeListening(hasMicPermission)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val remoteLockState by viewModel.remoteLockState.collectAsStateWithLifecycle()
    val updatePromptDismissed by viewModel.updatePromptDismissed.collectAsStateWithLifecycle()

    BackHandler(enabled = currentTab != JarvisTab.CORE && !remoteLockState.isLocked) {
        currentTab = JarvisTab.CORE
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceHint by viewModel.voiceHint.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val logs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isTorchOn by viewModel.isTorchOn.collectAsStateWithLifecycle()
    val mediaVolume by viewModel.mediaVolumePercent.collectAsStateWithLifecycle()
    val ringVolume by viewModel.ringVolumePercent.collectAsStateWithLifecycle()
    val isAccessibilityOnline by viewModel.isAccessibilityOnline.collectAsStateWithLifecycle()
    val isNotificationListenerOnline by viewModel.isNotificationListenerOnline.collectAsStateWithLifecycle()
    val capturedNotifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    val isSleepMode by viewModel.isSleepMode.collectAsStateWithLifecycle()
    val isGuardianRunning by viewModel.isGuardianRunning.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()

    // Resume 24x7 Guardian service automatically if the user had left it enabled
    LaunchedEffect(settings.alwaysOnGuardianEnabled, hasMicPermission) {
        if (settings.alwaysOnGuardianEnabled && hasMicPermission && !BelaRuntimeState.isGuardianRunning.value) {
            viewModel.setGuardianServiceEnabled(true)
        }
    }

    // Keep hands-free continuous listening running automatically when mic permission is granted
    LaunchedEffect(hasMicPermission, settings.alwaysListeningEnabled, isGuardianRunning) {
        viewModel.syncHandsFreeListening(hasMicPermission)
    }

    val openAccessibilitySettings = remember(context) {
        {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val openNotificationSettings = remember(context) {
        {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val handleToggleGuardian: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setGuardianServiceEnabled(false)
        } else if (!hasMicPermission) {
            startGuardianAfterPermissionGrant = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPostPermission) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.setGuardianServiceEnabled(true)
        }
    }

    val handleToggleAlwaysListening: () -> Unit = {
        if (!settings.alwaysListeningEnabled && !hasMicPermission) {
            startListeningAfterMicGrant = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.toggleAlwaysListening(hasMicPermission)
        }
    }

    val handleCoreTap: () -> Unit = {
        if (isSleepMode) {
            viewModel.toggleSleepModeManual()
        } else if (isListening) {
            viewModel.stopVoiceCapture()
        } else if (hasMicPermission) {
            viewModel.startVoiceCapture()
        } else {
            startListeningAfterMicGrant = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                when (currentTab) {
                    JarvisTab.CORE -> {
                        CoreHudScreen(
                            uiState = uiState,
                            voiceHint = voiceHint,
                            telemetry = telemetry,
                            settings = settings,
                            isTorchOn = isTorchOn,
                            mediaVolumePercent = mediaVolume,
                            isAccessibilityOnline = isAccessibilityOnline,
                            isNotificationListenerOnline = isNotificationListenerOnline,
                            capturedNotificationsCount = capturedNotifications.size,
                            isSleepMode = isSleepMode,
                            isGuardianRunning = isGuardianRunning,
                            isListening = isListening,
                            isSpeaking = isSpeaking,
                            audioLevel = audioLevel,
                            hasMicPermission = hasMicPermission,
                            onCoreTap = handleCoreTap,
                            onSubmitCommand = { viewModel.submitCommand(it) },
                            onToggleTts = { viewModel.toggleVoiceFeedback() },
                            onCycleLocale = { viewModel.setSpeechLocale(it) },
                            onToggleSleepMode = { viewModel.toggleSleepModeManual() },
                            onToggleGuardian = handleToggleGuardian,
                            onToggleAlwaysListening = handleToggleAlwaysListening,
                            onRequestPermission = { perm -> permissionLauncher.launch(perm) },
                            onOpenAccessibilitySettings = openAccessibilitySettings,
                            onOpenNotificationSettings = openNotificationSettings,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    JarvisTab.CONTROLS -> {
                        ControlsMatrixScreen(
                            isTorchOn = isTorchOn,
                            mediaVolumePercent = mediaVolume,
                            ringVolumePercent = ringVolume,
                            realtimeDataInfo = telemetry.realtimeDataInfo,
                            isAccessibilityOnline = isAccessibilityOnline,
                            isNotificationListenerOnline = isNotificationListenerOnline,
                            autoReadNotifications = settings.autoReadNotifications,
                            capturedNotifications = capturedNotifications,
                            isGuardianRunning = isGuardianRunning,
                            alwaysListeningEnabled = settings.alwaysListeningEnabled,
                            isSleepMode = isSleepMode,
                            remoteLockSource = settings.remoteLockSource,
                            remoteLockState = remoteLockState,
                            installedApps = installedApps,
                            hasMicPermission = hasMicPermission,
                            hasNotifPostPermission = hasNotifPostPermission,
                            hasContactsPermission = hasContactsPermission,
                            hasCallPermission = hasCallPermission,
                            onToggleGuardian = handleToggleGuardian,
                            onToggleAlwaysListening = handleToggleAlwaysListening,
                            onToggleSleepMode = { viewModel.toggleSleepModeManual() },
                            onSaveRemoteLockSource = { viewModel.saveRemoteLockSourceAndCheck(it) },
                            onCheckRemoteVersion = { viewModel.checkRemoteVersionNow() },
                            onLaunchRemoteUpdate = {
                                if (!viewModel.triggerRemoteUpdate()) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Valid GitHub release link uplabdh nahi hai.")
                                    }
                                }
                            },
                            onToggleAutoReadNotifications = { viewModel.toggleAutoReadNotifications() },
                            onReadNotificationsNow = {
                                currentTab = JarvisTab.CORE
                                viewModel.readLatestNotificationsNow()
                            },
                            onClearNotifications = { viewModel.clearCapturedNotifications() },
                            onOpenNotificationSettings = openNotificationSettings,
                            onToggleTorch = { viewModel.toggleFlashlightDirect() },
                            onMediaVolumeChange = { viewModel.setMediaVolumeDirect(it) },
                            onRingVolumeChange = { viewModel.setRingVolumeDirect(it) },
                            onMediaCommand = { viewModel.dispatchMediaCommandDirect(it) },
                            onOpenSetting = { viewModel.openSystemSettingDirect(it) },
                            onLaunchApp = { viewModel.launchAppDirect(it) },
                            onExecuteGlobalAction = { viewModel.executeGlobalAccessibilityDirect(it) },
                            onOpenAccessibilitySettings = openAccessibilitySettings,
                            onRequestPermission = { perm -> permissionLauncher.launch(perm) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    JarvisTab.LOGS -> {
                        CommandLogsScreen(
                            logs = logs,
                            onReplayCommand = { command ->
                                currentTab = JarvisTab.CORE
                                viewModel.submitCommand(command)
                            },
                            onDeleteLog = { viewModel.deleteLog(it) },
                            onClearAllLogs = { viewModel.clearAllLogs() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (remoteLockState.isLocked) {
        RemoteLockBlockingDialog(
            state = remoteLockState,
            onUpdateClick = {
                if (!viewModel.triggerRemoteUpdate()) {
                    scope.launch {
                        snackbarHostState.showSnackbar("Valid GitHub release link uplabdh nahi hai.")
                    }
                }
            },
            onOkForceExit = {
                viewModel.shutdownForRemoteLock()
                val activity = context.findActivity()
                activity?.finishAndRemoveTask() ?: activity?.finishAffinity()
            }
        )
    } else if (remoteLockState.hasUpdate && !updatePromptDismissed) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissOptionalUpdatePrompt() },
            containerColor = MaterialTheme.colorScheme.surface,
            icon = {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = EmeraldOnline
                )
            },
            title = {
                Text(
                    text = if (remoteLockState.latestVersionName.isNotBlank()) {
                        "Update Available • v${remoteLockState.latestVersionName}"
                    } else {
                        remoteLockState.title.ifBlank { "Update Available" }
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = remoteLockState.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (remoteLockState.releaseNotes.isNotBlank()) {
                        Text(
                            text = remoteLockState.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.triggerRemoteUpdate()
                        viewModel.dismissOptionalUpdatePrompt()
                    },
                    enabled = remoteLockState.updateUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldOnline,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier.testTag("optional_update_button")
                ) {
                    Text("Update")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissOptionalUpdatePrompt() },
                    modifier = Modifier.testTag("optional_update_dismiss_button")
                ) {
                    Text("Not Now")
                }
            }
        )
    }
}

@Composable
private fun RemoteLockBlockingDialog(
    state: RemoteLockState,
    onUpdateClick: () -> Unit,
    onOkForceExit: () -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler(enabled = true) {
            onOkForceExit()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianVoid.copy(alpha = 0.96f))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(26.dp)
                            )
                        }
                        Column {
                            Text(
                                text = state.title.ifBlank { "Bela Version Locked" },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = buildString {
                                    append("Current: v${state.currentVersionName} (Code ${state.currentVersionCode})")
                                    if (state.latestVersionName.isNotBlank()) {
                                        append(" → Latest: v${state.latestVersionName}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberTelemetry
                            )
                        }
                    }

                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (state.releaseNotes.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.releaseNotes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOkForceExit,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("remote_lock_ok_button")
                        ) {
                            Text("OK")
                        }

                        if (state.updateUrl.isNotBlank()) {
                            Button(
                                onClick = onUpdateClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldOnline,
                                    contentColor = ObsidianVoid
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("remote_lock_update_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Update")
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
