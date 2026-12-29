package purpl.schlong.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import purpl.schlong.data.local.HomeEntity
import purpl.schlong.data.model.AppConnectionMode
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.ThemeMode
import purpl.schlong.data.remote.BridgeDebugLog
import purpl.schlong.data.remote.DebugLogLevel
import purpl.schlong.notifications.LockNotificationHelper
import purpl.schlong.ui.components.ExpressiveSegmentedPicker
import purpl.schlong.ui.components.IconActionCardItem
import purpl.schlong.ui.components.IconSquircleBadge
import purpl.schlong.ui.components.IconToggleCardItem
import purpl.schlong.ui.components.RoundedCardGroup
import purpl.schlong.ui.components.segmentedCardShape
import purpl.schlong.ui.theme.DmMonoFamily
import purpl.schlong.ui.theme.KeystoneThemeTokens
import purpl.schlong.ui.util.StrongAuthAvailability
import purpl.schlong.ui.util.checkStrongScreenLockAvailability
import purpl.schlong.ui.util.rememberScreenLockRequester
import purpl.schlong.ui.viewmodel.KeystoneUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    uiState: KeystoneUiState,
    onSaveConnection: (AppConnectionMode, String, String) -> Unit,
    onTestBridge: (String, String) -> Unit,
    onSyncBridge: () -> Unit,
    onClearBridgeStatus: () -> Unit,
    onAddHome: (String, String) -> Unit,
    onDeleteHome: (HomeEntity) -> Unit,
    onSelectHome: (String) -> Unit,
    onUpdateNotifications: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onSetLiveMonitoring: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    hasNotificationPermission: Boolean,
    onSendTestNotification: () -> Unit,
    onSetRequireScreenLock: (Boolean) -> Unit,
    onAuthMessage: (String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onEnableDemoSandbox: () -> Unit,
    onDisableDemoSandbox: () -> Unit,
    onResetLocalData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val screenLock = rememberScreenLockRequester()

    var strongAuthStatus by remember { mutableStateOf(checkStrongScreenLockAvailability(context)) }
    var bridgeUrl by remember(uiState.prefs.bridgeBaseUrl) { mutableStateOf(uiState.prefs.bridgeBaseUrl) }
    var bridgeToken by remember(uiState.prefs.bridgeToken) { mutableStateOf(uiState.prefs.bridgeToken) }
    var showToken by remember { mutableStateOf(false) }

    // Re-check strong authentication capability when returning from Android Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        strongAuthStatus = checkStrongScreenLockAvailability(context)
    }

    // Always re-mask the bearer token when leaving the app foreground
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        showToken = false
    }

    var showAddHomeDialog by remember { mutableStateOf(false) }
    var showCompatibilitySheet by remember { mutableStateOf(false) }
    var debugExpanded by remember { mutableStateOf(uiState.prefs.debugDemoEnabled) }
    var showResetConfirm by remember { mutableStateOf(false) }
    val debugLogs by BridgeDebugLog.entries.collectAsStateWithLifecycle()

    val lockColors = KeystoneThemeTokens.lockColors
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        // Live Bridge connection (production default — clean grouped card)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Bridge Server")
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            IconSquircleBadge(
                                icon = Icons.Rounded.Hub,
                                containerColor = if (uiState.prefs.bridgeBaseUrl.isNotBlank()) lockColors.successContainer
                                else MaterialTheme.colorScheme.primaryContainer,
                                iconTint = if (uiState.prefs.bridgeBaseUrl.isNotBlank()) lockColors.successAccent
                                else MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Schlong Bridge (HTTPS)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Connect to your ghcr.io/ypurpl/schlong-bridge container.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = bridgeUrl,
                            onValueChange = {
                                bridgeUrl = it
                                onClearBridgeStatus()
                            },
                            label = { Text("HTTPS Bridge URL") },
                            placeholder = { Text("https://locks.yourdomain.com") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = DmMonoFamily),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bridge_url_input"),
                        )
                        OutlinedTextField(
                            value = bridgeToken,
                            onValueChange = { bridgeToken = it },
                            label = { Text("Bearer token") },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        if (showToken) {
                                            showToken = false
                                        } else if (!uiState.prefs.requireScreenLock) {
                                            showToken = true
                                        } else {
                                            screenLock.requireAuth(
                                                title = "Reveal bearer token",
                                                subtitle = "Verify your screen lock to view the bridge bearer token.",
                                                onSuccess = { showToken = true },
                                                onFailure = { onAuthMessage(it) },
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("toggle_token_visibility_button"),
                                ) {
                                    Icon(
                                        if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showToken) "Hide bearer token" else if (uiState.prefs.requireScreenLock) "Unlock to show bearer token" else "Show bearer token",
                                    )
                                }
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        uiState.bridgeTestStatus?.let { status ->
                            val isSuccess = status.startsWith("Connected")
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSuccess) lockColors.successContainer else MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = if (isSuccess) lockColors.successAccent else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = status,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSuccess) lockColors.successAccent else MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onTestBridge(bridgeUrl, bridgeToken) },
                                enabled = !uiState.bridgeTesting,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("test_bridge_button"),
                            ) {
                                if (uiState.bridgeTesting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Test")
                                }
                            }
                            Button(
                                onClick = { onSaveConnection(AppConnectionMode.BRIDGE, bridgeUrl, bridgeToken) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_bridge_button"),
                            ) {
                                Text("Save")
                            }
                        }

                        if (uiState.prefs.bridgeBaseUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = onSyncBridge,
                                enabled = !uiState.bridgeTesting,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("sync_bridge_button"),
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sync locks, codes & logs now")
                            }
                        }
                    }
                }
            }
        }

        // Homes (Essentials segmented rounded stack)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SettingsGroupLabel("Homes")
                    TextButton(onClick = { showAddHomeDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
                RoundedCardGroup(itemCount = uiState.homes.size) { index, shape ->
                    val home = uiState.homes[index]
                    val isActive = home.id == uiState.activeHome?.id
                    Surface(
                        shape = shape,
                        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .clickable { onSelectHome(home.id) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            IconSquircleBadge(
                                icon = Icons.Rounded.Home,
                                containerColor = if (isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                iconTint = if (isActive) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = home.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = home.addressLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (uiState.homes.size > 1) {
                                IconButton(onClick = { onDeleteHome(home) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${home.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Appearance (Essentials rounded card stack)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Appearance")
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    Surface(
                        shape = segmentedCardShape(0, 3),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                IconSquircleBadge(
                                    icon = Icons.Rounded.Palette,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Column {
                                    Text(
                                        text = "Theme mode",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Follow system or lock light/dark.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            ExpressiveSegmentedPicker(
                                options = ThemeMode.entries,
                                selectedOption = uiState.prefs.themeMode,
                                labelFor = { it.label },
                                onSelect = onSetThemeMode,
                            )
                        }
                    }

                    IconToggleCardItem(
                        icon = Icons.Rounded.ColorLens,
                        title = "Adapt colors to system",
                        subtitle = if (supportsDynamic) {
                            "Match your wallpaper's Material You palette instead of the default theme."
                        } else {
                            "Available on Android 12 and newer."
                        },
                        checked = supportsDynamic && uiState.prefs.dynamicColor,
                        enabled = supportsDynamic,
                        shape = segmentedCardShape(1, 3),
                        onCheckedChange = onSetDynamicColor,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("dynamic_color_toggle"),
                    )

                    IconToggleCardItem(
                        icon = Icons.Rounded.Vibration,
                        title = "Tactile lock haptics",
                        subtitle = "Crisp haptic snap when toggling locks.",
                        checked = uiState.prefs.hapticFeedback,
                        shape = segmentedCardShape(2, 3),
                        onCheckedChange = onSetHaptics,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        // Security (default-on strong screen lock check for PINs & bearer token)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Security")
                val status = strongAuthStatus
                IconToggleCardItem(
                    icon = Icons.Rounded.Lock,
                    title = "Require screen lock for secrets",
                    subtitle = when (status) {
                        StrongAuthAvailability.Available ->
                            "Ask for strong biometric or device unlock to reveal PINs and the bearer token."
                        is StrongAuthAvailability.Unavailable -> status.reason
                    },
                    checked = uiState.prefs.requireScreenLock,
                    shape = RoundedCornerShape(24.dp),
                    iconContainerColor = if (status is StrongAuthAvailability.Available) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    iconTint = if (status is StrongAuthAvailability.Available) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    onCheckedChange = { enable ->
                        val liveStatus = checkStrongScreenLockAvailability(context)
                        strongAuthStatus = liveStatus
                        if (enable) {
                            if (liveStatus is StrongAuthAvailability.Unavailable) {
                                onAuthMessage("Cannot enable: ${liveStatus.reason}")
                            } else {
                                onSetRequireScreenLock(true)
                            }
                        } else {
                            if (liveStatus is StrongAuthAvailability.Available) {
                                screenLock.requireAuth(
                                    title = "Disable secret lock",
                                    subtitle = "Verify your screen lock before turning off secret protection.",
                                    onSuccess = { onSetRequireScreenLock(false) },
                                    onFailure = { onAuthMessage(it) },
                                )
                            } else {
                                onSetRequireScreenLock(false)
                            }
                        }
                    },
                    modifier = Modifier.testTag("require_screen_lock_toggle"),
                )
            }
        }

        // Notifications (Essentials rounded card stack)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Notifications")
                if (!hasNotificationPermission) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                IconSquircleBadge(
                                    icon = Icons.Rounded.NotificationsOff,
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                    iconTint = MaterialTheme.colorScheme.error,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Notifications disabled",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        text = "Allow notifications so Schlong can alert you the moment a lock changes state.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onRequestNotificationPermission,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("grant_notifications_button"),
                                ) {
                                    Text("Allow")
                                }
                                OutlinedButton(
                                    onClick = { LockNotificationHelper.openAppNotificationSettings(context) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                ) {
                                    Text("App settings")
                                }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    IconToggleCardItem(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Instant live monitoring",
                        subtitle = "Keep a quiet stream open to your bridge for immediate state-change alerts.",
                        checked = uiState.prefs.liveMonitoringEnabled,
                        shape = segmentedCardShape(0, 6),
                        onCheckedChange = onSetLiveMonitoring,
                        iconContainerColor = lockColors.successContainer,
                        iconTint = lockColors.successAccent,
                        modifier = Modifier.testTag("live_monitoring_toggle"),
                    )
                    IconToggleCardItem(
                        icon = Icons.Rounded.Lock,
                        title = "Lock & unlock alerts",
                        subtitle = "Notify when doors change state.",
                        checked = uiState.prefs.notifyLockUnlock,
                        shape = segmentedCardShape(1, 6),
                        onCheckedChange = { onUpdateNotifications(it, null, null, null) },
                    )
                    IconToggleCardItem(
                        icon = Icons.Rounded.Dialpad,
                        title = "Access code usage",
                        subtitle = "Alert when a guest PIN is entered.",
                        checked = uiState.prefs.notifyCodeUsed,
                        shape = segmentedCardShape(2, 6),
                        onCheckedChange = { onUpdateNotifications(null, it, null, null) },
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    IconToggleCardItem(
                        icon = Icons.Rounded.BatteryAlert,
                        title = "Low battery warnings",
                        subtitle = "Advance alert below 20%.",
                        checked = uiState.prefs.notifyLowBattery,
                        shape = segmentedCardShape(3, 6),
                        onCheckedChange = { onUpdateNotifications(null, null, it, null) },
                        iconContainerColor = lockColors.warningContainer,
                        iconTint = lockColors.warningAccent,
                    )
                    IconToggleCardItem(
                        icon = Icons.Rounded.Security,
                        title = "Alarm & lockout events",
                        subtitle = "High-priority tamper or wrong-PIN alerts.",
                        checked = uiState.prefs.notifyAlarm,
                        shape = segmentedCardShape(4, 6),
                        onCheckedChange = { onUpdateNotifications(null, null, null, it) },
                        iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                        iconTint = MaterialTheme.colorScheme.error,
                    )
                    IconActionCardItem(
                        icon = Icons.Rounded.CheckCircle,
                        title = "Send test notification",
                        subtitle = if (hasNotificationPermission) "Verify alerts appear on this device."
                        else "Grant notification permission first.",
                        shape = segmentedCardShape(5, 6),
                        onClick = onSendTestNotification,
                        modifier = Modifier.testTag("test_notification_button"),
                    )
                }
            }
        }

        // Reference info card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsGroupLabel("Reference")
                IconActionCardItem(
                    icon = Icons.Rounded.Info,
                    title = "Hardware & API compatibility matrix",
                    subtitle = "Compare Official API, pyschlage cloud, Arrive, and Sense BLE limits.",
                    shape = RoundedCornerShape(24.dp),
                    onClick = { showCompatibilitySheet = true },
                )
            }
        }

        // Hidden Debug subsection (collapsed by default — Demo mode lives strictly here!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                IconActionCardItem(
                    icon = Icons.Rounded.BugReport,
                    title = "Debug & sandbox",
                    subtitle = if (uiState.prefs.debugDemoEnabled) "Demo sandbox currently active"
                    else "Advanced testing tools",
                    shape = if (debugExpanded) segmentedCardShape(0, 4) else RoundedCornerShape(24.dp),
                    iconContainerColor = if (uiState.prefs.debugDemoEnabled) lockColors.warningContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    iconTint = if (uiState.prefs.debugDemoEnabled) lockColors.warningAccent
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = { debugExpanded = !debugExpanded },
                    trailing = {
                        Icon(
                            imageVector = if (debugExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Expand debug section",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier.testTag("debug_section_toggle"),
                )

                AnimatedVisibility(
                    visible = debugExpanded,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                        Surface(
                            shape = segmentedCardShape(1, 4),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("debug_log_card"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    IconSquircleBadge(
                                        icon = Icons.Rounded.Terminal,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Live monitor log",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = if (debugLogs.isEmpty()) "No entries yet"
                                            else "${debugLogs.size} entries · newest first",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val text = BridgeDebugLog.formatAll()
                                            if (text.isNotEmpty()) {
                                                val cm = context.getSystemService(ClipboardManager::class.java)
                                                cm?.setPrimaryClip(ClipData.newPlainText("Schlong Monitor Log", text))
                                                onAuthMessage("Copied ${debugLogs.size} log entries")
                                            }
                                        },
                                        enabled = debugLogs.isNotEmpty(),
                                        modifier = Modifier.testTag("debug_log_copy_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy monitor log",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            BridgeDebugLog.clear()
                                            onAuthMessage("Cleared monitor log")
                                        },
                                        enabled = debugLogs.isNotEmpty(),
                                        modifier = Modifier.testTag("debug_log_clear_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Clear monitor log",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (debugLogs.isEmpty()) {
                                        Text(
                                            text = "No background stream events recorded yet. Enable Live monitoring and connect your bridge to see connection status and errors here.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(14.dp),
                                        )
                                    } else {
                                        val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 100.dp, max = 260.dp)
                                                .verticalScroll(rememberScrollState())
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            debugLogs.forEach { entry ->
                                                val levelColor = when (entry.level) {
                                                    DebugLogLevel.ERROR -> MaterialTheme.colorScheme.error
                                                    DebugLogLevel.WARN -> lockColors.warningAccent
                                                    DebugLogLevel.INFO -> MaterialTheme.colorScheme.primary
                                                }
                                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = timeFormatter.format(Date(entry.timestampMillis)),
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = DmMonoFamily),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        Text(
                                                            text = entry.level.label,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = DmMonoFamily,
                                                                fontWeight = FontWeight.Bold,
                                                            ),
                                                            color = levelColor,
                                                        )
                                                        Text(
                                                            text = entry.source,
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = DmMonoFamily),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Text(
                                                        text = entry.message,
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = DmMonoFamily),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        IconToggleCardItem(
                            icon = Icons.Rounded.Science,
                            title = "Demo sandbox mode",
                            subtitle = "Load sample homes & simulated locks for offline testing. Turning off clears demo data.",
                            checked = uiState.prefs.debugDemoEnabled,
                            shape = segmentedCardShape(2, 4),
                            iconContainerColor = lockColors.warningContainer,
                            iconTint = lockColors.warningAccent,
                            onCheckedChange = { enable ->
                                if (enable) onEnableDemoSandbox() else onDisableDemoSandbox()
                            },
                            modifier = Modifier.testTag("debug_demo_switch"),
                        )
                        IconActionCardItem(
                            icon = Icons.Rounded.DeleteSweep,
                            title = "Reset local database",
                            subtitle = "Clear cached homes, locks, codes, and history.",
                            shape = segmentedCardShape(3, 4),
                            iconContainerColor = MaterialTheme.colorScheme.errorContainer,
                            iconTint = MaterialTheme.colorScheme.error,
                            onClick = { showResetConfirm = true },
                        )
                    }
                }
            }
        }
    }

    if (showAddHomeDialog) {
        var homeName by remember { mutableStateOf("") }
        var homeAddress by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddHomeDialog = false },
            title = { Text("Add a new home") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = homeName,
                        onValueChange = { homeName = it },
                        label = { Text("Home name") },
                        placeholder = { Text("e.g. City Condo") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = homeAddress,
                        onValueChange = { homeAddress = it },
                        label = { Text("Address label") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddHome(homeName, homeAddress)
                        showAddHomeDialog = false
                    },
                    enabled = homeName.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showAddHomeDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset local database?") },
            text = { Text("This clears all cached homes, locks, access codes, and activity history on this device. Your bridge URL and token stay saved.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetLocalData()
                    }
                ) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showCompatibilitySheet) {
        CompatibilityMatrixSheet(onDismiss = { showCompatibilitySheet = false })
    }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompatibilityMatrixSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Lock compatibility & API paths",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Summary of third-party interoperability across supported lock models:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RoundedCardGroup(itemCount = LockModelType.entries.size) { index, shape ->
                val model = LockModelType.entries[index]
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Max PIN codes: ${model.maxCodes} · Alarm: ${if (model.supportsAlarm) "Yes" else "No"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = buildString {
                                append("Official API: ")
                                append(if (model.supportsOfficialApi) "Partner only" else "No")
                                append(" · pyschlage: ")
                                append(if (model.supportsPyschlage) "Supported" else "No")
                                append(" · Local BLE: ")
                                append(if (model.supportsBleLocal) "Yes (uWeave)" else "No")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Got it")
            }
        }
    }
}
