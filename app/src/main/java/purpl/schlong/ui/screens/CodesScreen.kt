package purpl.schlong.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import purpl.schlong.data.local.AccessCodeEntity
import purpl.schlong.data.local.LockEntity
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.ScheduleType
import purpl.schlong.data.model.VirtualKeyRole
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import purpl.schlong.ui.components.ExpressiveSwitch
import purpl.schlong.ui.theme.DmMonoFamily
import purpl.schlong.ui.util.Formatters
import purpl.schlong.ui.util.rememberScreenLockRequester
import purpl.schlong.ui.viewmodel.KeystoneUiState
import java.util.concurrent.TimeUnit

@Composable
fun CodesScreen(
    uiState: KeystoneUiState,
    onToggleCodeEnabled: (AccessCodeEntity, LockEntity) -> Unit,
    onDeleteCode: (AccessCodeEntity, LockEntity) -> Unit,
    onOpenAddCode: (LockEntity?) -> Unit,
    onOpenAddVirtualKey: () -> Unit,
    onDeleteVirtualKey: (String) -> Unit,
    onCopyPin: (String) -> Unit,
    onAuthMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var segment by remember { mutableIntStateOf(0) } // 0 = PIN Codes, 1 = Virtual Keys
    var scheduleFilter by remember { mutableStateOf<ScheduleType?>(null) }
    var visiblePins by remember { mutableStateOf(setOf<String>()) }
    val clipboard = LocalClipboardManager.current
    val screenLock = rememberScreenLockRequester()

    // Always re-hide revealed PINs when leaving the app foreground
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        visiblePins = emptySet()
    }

    val lockMap = remember(uiState.locks) { uiState.locks.associateBy { it.id } }
    val filteredCodes = remember(uiState.codes, scheduleFilter) {
        uiState.codes.filter { scheduleFilter == null || it.scheduleType == scheduleFilter?.name }
    }
    val totalCapacity = remember(uiState.locks) {
        uiState.locks.sumOf { LockModelType.fromName(it.modelType).maxCodes }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (segment == 0) onOpenAddCode(uiState.locks.firstOrNull())
                    else onOpenAddVirtualKey()
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(if (segment == 0) "New code" else "Add key") },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(bottom = 88.dp)
                    .testTag("add_code_fab"),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 128.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "Access",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            item {
                val labels = listOf("PIN Codes (${uiState.codes.size})", "Virtual Keys (${uiState.virtualKeys.size})")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    labels.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = segment == idx,
                            onClick = { segment = idx },
                            shape = SegmentedButtonDefaults.itemShape(idx, labels.size),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
            }

            if (segment == 0) {
                // Capacity card
                item {
                    val used = uiState.codes.size
                    val progress = if (totalCapacity > 0) (used.toFloat() / totalCapacity).coerceIn(0f, 1f) else 0f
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Total PIN capacity",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "$used / $totalCapacity slots",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = DmMonoFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                            )
                            Text(
                                text = "Limits vary by hardware: Encode/Arrive/Sense Pro (250) · Encode Plus (100) · Sense BLE (30).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Schedule filter chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = scheduleFilter == null,
                                onClick = { scheduleFilter = null },
                                label = { Text("All") },
                            )
                        }
                        items(ScheduleType.entries) { type ->
                            FilterChip(
                                selected = scheduleFilter == type,
                                onClick = { scheduleFilter = if (scheduleFilter == type) null else type },
                                label = { Text(type.label) },
                            )
                        }
                    }
                }

                if (filteredCodes.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Dialpad, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("No matching access codes", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Create an always-on, recurring, or temporary PIN for guests and services.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(filteredCodes, key = { it.id }) { code ->
                        val lock = lockMap[code.lockId] ?: return@items
                        val revealed = visiblePins.contains(code.id)
                        val scheduleType = ScheduleType.fromName(code.scheduleType)

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (code.enabled) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Dialpad,
                                            contentDescription = null,
                                            tint = if (code.enabled) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = code.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "${lock.name} · ${scheduleType.label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    ExpressiveSwitch(
                                        checked = code.enabled,
                                        onCheckedChange = { onToggleCodeEnabled(code, lock) },
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (revealed) code.pin else "•".repeat(code.pin.length),
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = DmMonoFamily),
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = {
                                            if (revealed) {
                                                visiblePins = visiblePins - code.id
                                            } else if (!uiState.prefs.requireScreenLock) {
                                                visiblePins = visiblePins + code.id
                                            } else {
                                                screenLock.requireAuth(
                                                    title = "Reveal access PIN",
                                                    subtitle = "Verify your screen lock to view the PIN for ${code.name}.",
                                                    onSuccess = { visiblePins = visiblePins + code.id },
                                                    onFailure = { onAuthMessage(it) },
                                                )
                                            }
                                        },
                                        modifier = Modifier.testTag("toggle_pin_visibility_${code.id}"),
                                    ) {
                                        Icon(
                                            imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (revealed) "Hide PIN" else if (uiState.prefs.requireScreenLock) "Unlock to show PIN" else "Show PIN",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (revealed || !uiState.prefs.requireScreenLock) {
                                                clipboard.setText(AnnotatedString(code.pin))
                                                onCopyPin(code.name)
                                            } else {
                                                screenLock.requireAuth(
                                                    title = "Copy access PIN",
                                                    subtitle = "Verify your screen lock to copy the PIN for ${code.name}.",
                                                    onSuccess = {
                                                        clipboard.setText(AnnotatedString(code.pin))
                                                        onCopyPin(code.name)
                                                    },
                                                    onFailure = { onAuthMessage(it) },
                                                )
                                            }
                                        },
                                        modifier = Modifier.testTag("copy_pin_${code.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy PIN",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    IconButton(onClick = { onDeleteCode(code, lock) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete access code",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }

                                Text(
                                    text = Formatters.scheduleSummary(code) +
                                        (code.lastUsedAt?.let { " · Used ${Formatters.relativeTime(it)}" } ?: " · Never used"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                // Virtual Keys honest disclosure card (from the AI thread)
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Virtual key sharing lives inside the manufacturer's proprietary cloud account layer and has no public third-party API. Schlong tracks Admin and Guest key assignments locally for visibility alongside your PIN codes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                items(uiState.virtualKeys, key = { it.id }) { vk ->
                    val role = VirtualKeyRole.fromName(vk.role)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (role == VirtualKeyRole.ADMIN) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (role == VirtualKeyRole.ADMIN) Icons.Rounded.AdminPanelSettings
                                    else Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = if (role == VirtualKeyRole.ADMIN) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = vk.recipientName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${role.label} · ${vk.lockScopeLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${vk.recipientEmail} · ${vk.status}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDeleteVirtualKey(vk.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove key")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAccessCodeSheet(
    locks: List<LockEntity>,
    initialLock: LockEntity?,
    onDismiss: () -> Unit,
    onSave: (
        lock: LockEntity,
        name: String,
        pin: String,
        scheduleType: ScheduleType,
        daysCsv: String,
        startTime: String,
        endTime: String,
        startDateMillis: Long?,
        endDateMillis: Long?,
        notifyOnUse: Boolean,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedLock by remember { mutableStateOf(initialLock ?: locks.firstOrNull()) }
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf((1000..9999).random().toString()) }
    var scheduleType by remember { mutableStateOf(ScheduleType.ALWAYS) }
    var selectedDays by remember { mutableStateOf(setOf("MON", "WED", "FRI")) }
    var startTime by remember { mutableStateOf("09:00") }
    var endTime by remember { mutableStateOf("17:00") }
    var tempDays by remember { mutableIntStateOf(3) }
    var notifyOnUse by remember { mutableStateOf(true) }
    val allDays = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Create access code",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )

            Text("Assign to lock", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(locks, key = { it.id }) { lock ->
                    FilterChip(
                        selected = selectedLock?.id == lock.id,
                        onClick = { selectedLock = lock },
                        label = { Text(lock.name) },
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Label") },
                placeholder = { Text("e.g. Dog Walker, Guest") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("code_name_input"),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                    label = { Text("PIN (4–8 digits)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = DmMonoFamily),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("code_pin_input"),
                )
                OutlinedButton(
                    onClick = { pin = (1000..999999).random().toString().take(if (pin.length >= 6) 6 else 4) },
                    shape = CircleShape,
                    modifier = Modifier.height(52.dp),
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = "Random PIN", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Roll")
                }
            }

            Text("Schedule", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ScheduleType.entries.forEachIndexed { idx, type ->
                    SegmentedButton(
                        selected = scheduleType == type,
                        onClick = { scheduleType = type },
                        shape = SegmentedButtonDefaults.itemShape(idx, ScheduleType.entries.size),
                    ) {
                        Text(type.label, maxLines = 1)
                    }
                }
            }

            when (scheduleType) {
                ScheduleType.RECURRING -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allDays) { day ->
                            FilterChip(
                                selected = selectedDays.contains(day),
                                onClick = {
                                    selectedDays = if (selectedDays.contains(day)) selectedDays - day
                                    else selectedDays + day
                                },
                                label = { Text(day.take(1) + day.drop(1).lowercase()) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = startTime,
                            onValueChange = { startTime = it.take(5) },
                            label = { Text("Start (HH:MM)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endTime,
                            onValueChange = { endTime = it.take(5) },
                            label = { Text("End (HH:MM)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                ScheduleType.TEMPORARY -> {
                    Text("Valid duration from today", style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(1, 3, 7, 14, 30)) { d ->
                            FilterChip(
                                selected = tempDays == d,
                                onClick = { tempDays = d },
                                label = { Text("$d day${if (d == 1) "" else "s"}") },
                            )
                        }
                    }
                }

                ScheduleType.ALWAYS -> {
                    Text(
                        text = "Active 24/7 until paused or deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingSwitchRow(
                title = "Alert when used",
                subtitle = "Send notification when this PIN unlocks the door.",
                checked = notifyOnUse,
                onCheckedChange = { notifyOnUse = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val target = selectedLock ?: return@Button
                        val now = System.currentTimeMillis()
                        val (sDate, eDate) = if (scheduleType == ScheduleType.TEMPORARY) {
                            now to (now + TimeUnit.DAYS.toMillis(tempDays.toLong()))
                        } else null to null
                        onSave(
                            target, name, pin, scheduleType,
                            selectedDays.joinToString(","),
                            startTime, endTime, sDate, eDate, notifyOnUse,
                        )
                    },
                    enabled = selectedLock != null && name.isNotBlank() && pin.length in 4..8,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_code_button"),
                ) {
                    Text("Save code")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddVirtualKeySheet(
    lockNames: List<String>,
    onDismiss: () -> Unit,
    onAdd: (name: String, email: String, role: VirtualKeyRole, scope: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(VirtualKeyRole.GUEST) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Track virtual key", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Recipient name") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                VirtualKeyRole.entries.forEachIndexed { idx, r ->
                    SegmentedButton(
                        selected = role == r,
                        onClick = { role = r },
                        shape = SegmentedButtonDefaults.itemShape(idx, VirtualKeyRole.entries.size),
                    ) {
                        Text(r.label)
                    }
                }
            }
            Text(
                text = role.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = onDismiss, shape = CircleShape, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        onAdd(name, email, role, if (lockNames.isEmpty()) "All locks" else "All ${lockNames.size} locks")
                    },
                    enabled = name.isNotBlank() && email.contains("@"),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("Save record")
                }
            }
        }
    }
}
