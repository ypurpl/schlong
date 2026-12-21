package purpl.schlong.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import purpl.schlong.data.local.AccessCodeEntity
import purpl.schlong.data.local.ActivityEventEntity
import purpl.schlong.data.local.LockEntity
import purpl.schlong.data.model.AlarmMode
import purpl.schlong.data.model.ConnectionType
import purpl.schlong.data.model.EventType
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.LockState
import purpl.schlong.ui.theme.DmMonoFamily
import purpl.schlong.ui.theme.KeystoneThemeTokens
import purpl.schlong.ui.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LockDetailScreen(
    lock: LockEntity,
    codes: List<AccessCodeEntity>,
    events: List<ActivityEventEntity>,
    hapticsEnabled: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUpdateSettings: (
        autoLockSeconds: Int,
        lockAndLeave: Boolean,
        beeper: Boolean,
        alarmMode: AlarmMode,
        alarmSensitivity: Int,
        notifyLockUnlock: Boolean,
        notifyCodeUsed: Boolean,
        notifyLowBattery: Boolean,
    ) -> Unit,
    onAddCodeForLock: () -> Unit,
    onToggleCodeEnabled: (AccessCodeEntity) -> Unit,
    onDeleteCode: (AccessCodeEntity) -> Unit,
    onDeleteLock: () -> Unit,
) {
    BackHandler { onBack() }

    val haptic = LocalHapticFeedback.current
    val lockColors = KeystoneThemeTokens.lockColors
    val model = LockModelType.fromName(lock.modelType)
    val state = LockState.fromName(lock.lockState)
    val isLocked = state == LockState.LOCKED
    val isTransitioning = state == LockState.LOCKING || state == LockState.UNLOCKING

    var activeSection by remember { mutableIntStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val dialBgColor by animateColorAsState(
        targetValue = if (isLocked) lockColors.lockedTile else lockColors.unlockedTile,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dialBg",
    )
    val dialAccent by animateColorAsState(
        targetValue = if (isLocked) lockColors.lockedAccent else lockColors.unlockedAccent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dialAccent",
    )
    val dialRadius by animateDpAsState(
        targetValue = if (isLocked) 94.dp else 44.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "dialRadius",
    )
    val dialScale by animateFloatAsState(
        targetValue = if (isTransitioning) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "dialScale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Google Home style detail header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lock.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${lock.room} · ${model.shortName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("detail_fav_button")) {
                Icon(
                    imageVector = if (lock.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Pin to Favorites",
                    tint = if (lock.isFavorite) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showDeleteConfirm = true }) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove lock",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .testTag("detail_pull_refresh"),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            // Iconic Google Home giant tactile lock/unlock controller
            item {
                Surface(
                    shape = RoundedCornerShape(36.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        dialBgColor.copy(alpha = 0.55f),
                                        MaterialTheme.colorScheme.surfaceContainerLow,
                                    )
                                )
                            )
                            .padding(vertical = 28.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(188.dp)
                                .scale(dialScale)
                                .clip(RoundedCornerShape(dialRadius))
                                .background(dialBgColor)
                                .clickable(enabled = !isTransitioning && state != LockState.OFFLINE) {
                                    if (hapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    onToggleLock()
                                }
                                .testTag("hero_lock_dial"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isTransitioning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(46.dp),
                                        strokeWidth = 4.dp,
                                        color = dialAccent,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        contentDescription = "Toggle lock",
                                        tint = dialAccent,
                                        modifier = Modifier.size(56.dp),
                                    )
                                }
                                Text(
                                    text = state.label,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLocked) lockColors.lockedOn else lockColors.unlockedOn,
                                )
                                Text(
                                    text = if (isTransitioning) "Verifying…"
                                    else if (isLocked) "Tap to unlock"
                                    else "Tap to lock",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = (if (isLocked) lockColors.lockedOn else lockColors.unlockedOn).copy(alpha = 0.72f),
                                )
                            }
                        }

                        // Telemetry pills strip
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TelemetryPill(
                                icon = if (lock.batteryPercent <= 20) Icons.Rounded.BatteryAlert
                                else Icons.Rounded.BatteryChargingFull,
                                label = "${lock.batteryPercent}%",
                                isAlert = lock.batteryPercent <= 20,
                            )
                            TelemetryPill(
                                icon = if (model.connectionType == ConnectionType.BLE) Icons.Rounded.Bluetooth
                                else Icons.Rounded.Wifi,
                                label = "${Formatters.signalQuality(lock.signalDbm)} (${lock.signalDbm} dBm)",
                            )
                        }

                        Text(
                            text = "Last updated ${Formatters.relativeTime(lock.lastChangedAt)} · ${lock.lastChangedBy}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Segmented tabs: Settings / Codes / History
            item {
                val tabs = listOf(
                    Triple(0, "Settings", Icons.Rounded.Tune),
                    Triple(1, "Codes (${codes.size})", Icons.Rounded.Dialpad),
                    Triple(2, "History", Icons.Rounded.History),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { index, (_, label, icon) ->
                        SegmentedButton(
                            selected = activeSection == index,
                            onClick = { activeSection = index },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                            icon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                        ) {
                            Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            when (activeSection) {
                0 -> {
                    // Auto-lock delay card
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Auto-lock delay",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Automatically relock the deadbolt after it's unlocked.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf(0, 15, 30, 60, 120, 240)) { secs ->
                                        FilterChip(
                                            selected = lock.autoLockSeconds == secs,
                                            onClick = {
                                                onUpdateSettings(
                                                    secs,
                                                    lock.lockAndLeaveEnabled,
                                                    lock.beeperEnabled,
                                                    AlarmMode.fromName(lock.alarmMode),
                                                    lock.alarmSensitivity,
                                                    lock.notifyOnLockUnlock,
                                                    lock.notifyOnCodeUsed,
                                                    lock.notifyOnLowBattery,
                                                )
                                            },
                                            label = { Text(Formatters.autoLockLabel(secs)) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Behavior toggles
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SettingSwitchRow(
                                    title = "1-Touch Lock & Leave",
                                    subtitle = "Lock the door from outside with a single keypad tap.",
                                    checked = lock.lockAndLeaveEnabled,
                                    onCheckedChange = {
                                        onUpdateSettings(
                                            lock.autoLockSeconds, it, lock.beeperEnabled,
                                            AlarmMode.fromName(lock.alarmMode), lock.alarmSensitivity,
                                            lock.notifyOnLockUnlock, lock.notifyOnCodeUsed, lock.notifyOnLowBattery,
                                        )
                                    },
                                )
                                SettingSwitchRow(
                                    title = "Keypad Beeper",
                                    subtitle = "Play audible tones when keys are pressed.",
                                    checked = lock.beeperEnabled,
                                    onCheckedChange = {
                                        onUpdateSettings(
                                            lock.autoLockSeconds, lock.lockAndLeaveEnabled, it,
                                            AlarmMode.fromName(lock.alarmMode), lock.alarmSensitivity,
                                            lock.notifyOnLockUnlock, lock.notifyOnCodeUsed, lock.notifyOnLowBattery,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // Built-in Alarm settings (note Schlage Arrive doesn't support built-in alarm)
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Security,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Built-in Alarm",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                if (!model.supportsAlarm) {
                                    Text(
                                        text = "${model.shortName} does not include built-in disturbance alarm hardware.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val currentAlarm = AlarmMode.fromName(lock.alarmMode)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(AlarmMode.entries) { mode ->
                                            FilterChip(
                                                selected = currentAlarm == mode,
                                                onClick = {
                                                    onUpdateSettings(
                                                        lock.autoLockSeconds, lock.lockAndLeaveEnabled, lock.beeperEnabled,
                                                        mode, lock.alarmSensitivity,
                                                        lock.notifyOnLockUnlock, lock.notifyOnCodeUsed, lock.notifyOnLowBattery,
                                                    )
                                                },
                                                label = { Text(mode.label) },
                                            )
                                        }
                                    }
                                    Text(
                                        text = currentAlarm.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (currentAlarm != AlarmMode.OFF) {
                                        var sensitivity by remember(lock.alarmSensitivity) {
                                            mutableStateOf(lock.alarmSensitivity.toFloat())
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text("Sensitivity", style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                "Level ${sensitivity.toInt()} / 5",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Slider(
                                            value = sensitivity,
                                            onValueChange = { sensitivity = it },
                                            onValueChangeFinished = {
                                                onUpdateSettings(
                                                    lock.autoLockSeconds, lock.lockAndLeaveEnabled, lock.beeperEnabled,
                                                    currentAlarm, sensitivity.toInt(),
                                                    lock.notifyOnLockUnlock, lock.notifyOnCodeUsed, lock.notifyOnLowBattery,
                                                )
                                            },
                                            valueRange = 1f..5f,
                                            steps = 3,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Notifications & Device info
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(bottom = 4.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "Alerts for this lock",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                SettingSwitchRow(
                                    title = "Lock & unlock events",
                                    subtitle = "Notify when state changes remotely or manually.",
                                    checked = lock.notifyOnLockUnlock,
                                    onCheckedChange = {
                                        onUpdateSettings(
                                            lock.autoLockSeconds, lock.lockAndLeaveEnabled, lock.beeperEnabled,
                                            AlarmMode.fromName(lock.alarmMode), lock.alarmSensitivity,
                                            it, lock.notifyOnCodeUsed, lock.notifyOnLowBattery,
                                        )
                                    },
                                )
                                SettingSwitchRow(
                                    title = "Access code usage",
                                    subtitle = "Alert when a guest or scheduled PIN unlocks this door.",
                                    checked = lock.notifyOnCodeUsed,
                                    onCheckedChange = {
                                        onUpdateSettings(
                                            lock.autoLockSeconds, lock.lockAndLeaveEnabled, lock.beeperEnabled,
                                            AlarmMode.fromName(lock.alarmMode), lock.alarmSensitivity,
                                            lock.notifyOnLockUnlock, it, lock.notifyOnLowBattery,
                                        )
                                    },
                                )
                                SettingSwitchRow(
                                    title = "Low battery warnings",
                                    subtitle = "Advance warning at 20% remaining.",
                                    checked = lock.notifyOnLowBattery,
                                    onCheckedChange = {
                                        onUpdateSettings(
                                            lock.autoLockSeconds, lock.lockAndLeaveEnabled, lock.beeperEnabled,
                                            AlarmMode.fromName(lock.alarmMode), lock.alarmSensitivity,
                                            lock.notifyOnLockUnlock, lock.notifyOnCodeUsed, it,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // Hardware info
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Device details",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                InfoRow("Model", model.displayName)
                                InfoRow("Serial", lock.serialNumber, mono = true)
                                InfoRow("Firmware", lock.firmwareVersion, mono = true)
                                InfoRow("Code capacity", "${codes.size} / ${model.maxCodes}")
                                InfoRow(
                                    "Control path",
                                    when {
                                        model.supportsOfficialApi -> "Official API & pyschlage"
                                        model.supportsBleLocal -> "Local BLE (uWeave/SPAKE2)"
                                        else -> "Unofficial cloud bridge only"
                                    },
                                )
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${codes.size} of ${model.maxCodes} codes used",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onAddCodeForLock) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add code")
                            }
                        }
                    }
                    if (codes.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Text(
                                    text = "No access codes configured for ${lock.name}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        }
                    } else {
                        items(codes, key = { it.id }) { code ->
                            AccessCodeCompactCard(
                                code = code,
                                onToggleEnabled = { onToggleCodeEnabled(code) },
                                onDelete = { onDeleteCode(code) },
                            )
                        }
                    }
                }

                2 -> {
                    if (events.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Text(
                                    text = "No activity recorded for ${lock.name} yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        }
                    } else {
                        items(events, key = { it.id }) { evt ->
                            EventTimelineRow(event = evt)
                        }
                    }
                }
            }
        }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Remove ${lock.name}?") },
            text = { Text("This deletes the lock and its saved access codes from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteLock()
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TelemetryPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isAlert: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color = if (isAlert) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
        border = BorderStroke(
            1.dp,
            if (isAlert) MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isAlert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f),
            )
        }
        purpl.schlong.ui.components.ExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (mono) MaterialTheme.typography.labelMedium.copy(fontFamily = DmMonoFamily)
            else MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun AccessCodeCompactCard(
    code: AccessCodeEntity,
    onToggleEnabled: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(code.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${Formatters.scheduleSummary(code)} · PIN ${"•".repeat(code.pin.length)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = code.enabled, onCheckedChange = { onToggleEnabled() })
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete code")
            }
        }
    }
}

@Composable
fun EventTimelineRow(event: ActivityEventEntity) {
    val lockColors = KeystoneThemeTokens.lockColors
    val type = EventType.fromName(event.eventType)
    val (bg, tint) = when (type) {
        EventType.LOCKED -> lockColors.lockedTile to lockColors.lockedAccent
        EventType.UNLOCKED, EventType.CODE_USED -> lockColors.unlockedTile to lockColors.unlockedAccent
        EventType.LOW_BATTERY, EventType.ALARM, EventType.LOCKOUT ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when (type) {
                        EventType.LOCKED -> Icons.Rounded.Lock
                        EventType.UNLOCKED -> Icons.Rounded.LockOpen
                        EventType.CODE_USED, EventType.CODE_ADDED, EventType.CODE_DELETED -> Icons.Rounded.Dialpad
                        EventType.LOW_BATTERY -> Icons.Rounded.BatteryAlert
                        EventType.ALARM, EventType.LOCKOUT -> Icons.Rounded.Security
                        EventType.SETTINGS_CHANGED -> Icons.Rounded.Tune
                    },
                    contentDescription = type.label,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${event.lockName} · ${event.actor} · ${Formatters.eventTime(event.timestamp)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
