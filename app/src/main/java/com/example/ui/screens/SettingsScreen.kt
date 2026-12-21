package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.example.data.local.HomeEntity
import com.example.data.model.AppConnectionMode
import com.example.data.model.LockModelType
import com.example.data.model.ThemeMode
import com.example.ui.theme.DmMonoFamily
import com.example.ui.theme.KeystoneThemeTokens
import com.example.ui.viewmodel.KeystoneUiState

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
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by remember(uiState.prefs.connectionMode) { mutableStateOf(uiState.prefs.connectionMode) }
    var bridgeUrl by remember(uiState.prefs.bridgeBaseUrl) { mutableStateOf(uiState.prefs.bridgeBaseUrl) }
    var bridgeToken by remember(uiState.prefs.bridgeToken) { mutableStateOf(uiState.prefs.bridgeToken) }
    var showToken by remember { mutableStateOf(false) }

    var showAddHomeDialog by remember { mutableStateOf(false) }
    var showCompatibilitySheet by remember { mutableStateOf(false) }

    val lockColors = KeystoneThemeTokens.lockColors

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }

        // Connection / Bridge card
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Connection mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Sandbox locally or connect a self-hosted pyschlage HTTPS bridge.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppConnectionMode.entries.forEachIndexed { idx, m ->
                            SegmentedButton(
                                selected = mode == m,
                                onClick = {
                                    mode = m
                                    onClearBridgeStatus()
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, AppConnectionMode.entries.size),
                            ) {
                                Text(if (m == AppConnectionMode.DEMO) "Demo Home" else "Live Bridge")
                            }
                        }
                    }

                    if (mode == AppConnectionMode.BRIDGE) {
                        OutlinedTextField(
                            value = bridgeUrl,
                            onValueChange = { bridgeUrl = it },
                            label = { Text("HTTPS Bridge URL") },
                            placeholder = { Text("https://locks.yourdomain.com") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = DmMonoFamily),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bridge_url_input"),
                        )
                        OutlinedTextField(
                            value = bridgeToken,
                            onValueChange = { bridgeToken = it },
                            label = { Text("Bearer token (optional)") },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(
                                        if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle token visibility",
                                    )
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        uiState.bridgeTestStatus?.let { status ->
                            val isSuccess = status.startsWith("Connected")
                            Surface(
                                shape = RoundedCornerShape(14.dp),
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
                        Text(
                            text = "Expects a FastAPI wrapper around pyschlage exposing /health, /locks, /lock/{id}, /unlock/{id}, and /locks/{id}/codes over HTTPS.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                                Text("Save & use")
                            }
                        }
                        if (uiState.prefs.connectionMode == AppConnectionMode.BRIDGE && uiState.prefs.bridgeBaseUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = onSyncBridge,
                                enabled = !uiState.bridgeTesting,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("sync_bridge_button"),
                            ) {
                                Text("Sync locks, codes & logs now")
                            }
                        }
                    } else {
                        Button(
                            onClick = { onSaveConnection(AppConnectionMode.DEMO, bridgeUrl, bridgeToken) },
                            enabled = uiState.prefs.connectionMode != AppConnectionMode.DEMO,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (uiState.prefs.connectionMode == AppConnectionMode.DEMO) "Demo Home active"
                                else "Switch to Demo Home"
                            )
                        }
                    }
                }
            }
        }

        // Homes manager
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Homes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { showAddHomeDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                    uiState.homes.forEach { home ->
                        val isActive = home.id == uiState.activeHome?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else MaterialTheme.colorScheme.surfaceContainer
                                )
                                .clickable { onSelectHome(home.id) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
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

        // Compatibility matrix launcher (directly reflecting the user's thread!)
        item {
            Surface(
                onClick = { showCompatibilitySheet = true },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hardware & API compatibility matrix",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Compare Official API, pyschlage cloud, Arrive, and Sense BLE limits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        // Notifications
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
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
                        )
                        Text("Notifications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    SettingSwitchRow(
                        title = "Lock & unlock alerts",
                        subtitle = "Notify when doors change state.",
                        checked = uiState.prefs.notifyLockUnlock,
                        onCheckedChange = { onUpdateNotifications(it, null, null, null) },
                    )
                    SettingSwitchRow(
                        title = "Access code usage",
                        subtitle = "Notify when a guest PIN is entered.",
                        checked = uiState.prefs.notifyCodeUsed,
                        onCheckedChange = { onUpdateNotifications(null, it, null, null) },
                    )
                    SettingSwitchRow(
                        title = "Low battery warnings",
                        subtitle = "Advance alert below 20%.",
                        checked = uiState.prefs.notifyLowBattery,
                        onCheckedChange = { onUpdateNotifications(null, null, it, null) },
                    )
                    SettingSwitchRow(
                        title = "Alarm & lockout events",
                        subtitle = "High-priority alerts on tamper or repeated wrong PINs.",
                        checked = uiState.prefs.notifyAlarm,
                        onCheckedChange = { onUpdateNotifications(null, null, null, it) },
                    )
                }
            }
        }

        // Appearance & haptics
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, t ->
                            SegmentedButton(
                                selected = uiState.prefs.themeMode == t,
                                onClick = { onSetThemeMode(t) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                            ) {
                                Text(t.label)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    val supportsDynamic = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    SettingSwitchRow(
                        title = "Adapt colors to system",
                        subtitle = if (supportsDynamic) {
                            "Use your device wallpaper's Material You palette instead of the default theme."
                        } else {
                            "Available on Android 12 and newer."
                        },
                        checked = supportsDynamic && uiState.prefs.dynamicColor,
                        enabled = supportsDynamic,
                        onCheckedChange = onSetDynamicColor,
                        modifier = Modifier.testTag("dynamic_color_toggle"),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Vibration, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        SettingSwitchRow(
                            title = "Tactile lock haptics",
                            subtitle = "Subtle buzz when toggling locks.",
                            checked = uiState.prefs.hapticFeedback,
                            onCheckedChange = onSetHaptics,
                            modifier = Modifier.weight(1f),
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

    if (showCompatibilitySheet) {
        CompatibilityMatrixSheet(onDismiss = { showCompatibilitySheet = false })
    }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
            LockModelType.entries.forEach { model ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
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
            Text(
                text = "Note: Virtual key sharing resides in Schlage's proprietary cloud account layer and is unavailable to third-party APIs. Rate-limit polling to ≥20 seconds when using pyschlage.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text("Got it")
            }
        }
    }
}
