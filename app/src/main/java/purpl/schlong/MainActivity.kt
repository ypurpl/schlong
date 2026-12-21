package purpl.schlong

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import purpl.schlong.data.local.LockEntity
import purpl.schlong.data.model.AlarmMode
import purpl.schlong.data.model.ThemeMode
import purpl.schlong.ui.components.ExpressiveFlexibleNavigationBar
import purpl.schlong.ui.components.ExpressiveNavRail
import purpl.schlong.ui.components.GoogleHomeTopBar
import purpl.schlong.ui.components.KeystoneTab
import purpl.schlong.ui.screens.ActivityScreen
import purpl.schlong.ui.screens.AddAccessCodeSheet
import purpl.schlong.ui.screens.AddLockSheet
import purpl.schlong.ui.screens.AddVirtualKeySheet
import purpl.schlong.ui.screens.CodesScreen
import purpl.schlong.ui.screens.DevicesScreen
import purpl.schlong.ui.screens.FavoritesScreen
import purpl.schlong.ui.screens.LockDetailScreen
import purpl.schlong.ui.screens.SettingsScreen
import purpl.schlong.ui.theme.KeystoneTheme
import purpl.schlong.ui.viewmodel.KeystoneViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: KeystoneViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val selectedLockId by viewModel.selectedLockId.collectAsStateWithLifecycle()

            val useDark = when (uiState.prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            KeystoneTheme(
                darkTheme = useDark,
                dynamicColor = uiState.prefs.dynamicColor,
            ) {
                KeystoneApp(
                    viewModel = viewModel,
                    selectedLockId = selectedLockId,
                )
            }
        }
    }
}

@Composable
private fun KeystoneApp(
    viewModel: KeystoneViewModel,
    selectedLockId: String?,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(KeystoneTab.FAVORITES) }
    var showAddLockSheet by remember { mutableStateOf(false) }
    var addCodeForLock by remember { mutableStateOf<LockEntity?>(null) }
    var showAddCodeSheet by remember { mutableStateOf(false) }
    var showAddVirtualKeySheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back press on non-home tabs returns to Favorites
    BackHandler(enabled = selectedLockId == null && currentTab != KeystoneTab.FAVORITES) {
        currentTab = KeystoneTab.FAVORITES
    }

    val selectedLock = remember(uiState.locks, selectedLockId) {
        selectedLockId?.let { id -> uiState.locks.firstOrNull { it.id == id } }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 700.dp
            val gridColumns = when {
                maxWidth >= 900.dp -> 4
                maxWidth >= 600.dp -> 3
                else -> 2
            }

            Scaffold(
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = if (!isExpanded) Modifier.padding(bottom = 86.dp) else Modifier,
                    )
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (isExpanded) {
                        ExpressiveNavRail(
                            currentTab = currentTab,
                            onSelectTab = { currentTab = it },
                            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .windowInsetsPadding(WindowInsets.statusBars),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GoogleHomeTopBar(
                            homes = uiState.homes,
                            activeHome = uiState.activeHome,
                            connectionMode = uiState.prefs.connectionMode,
                            onSelectHome = viewModel::selectHome,
                            onAddClick = { showAddLockSheet = true },
                            onModeChipClick = { currentTab = KeystoneTab.SETTINGS },
                            modifier = Modifier.widthIn(max = 980.dp),
                        )

                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = 980.dp),
                            label = "tabTransition",
                        ) { tab ->
                            when (tab) {
                                KeystoneTab.FAVORITES -> FavoritesScreen(
                                    uiState = uiState,
                                    columns = gridColumns,
                                    isRefreshing = uiState.isSyncing,
                                    onRefresh = viewModel::refreshFromBridge,
                                    onToggleLock = viewModel::toggleLock,
                                    onOpenLockDetail = viewModel::openLockDetail,
                                    onLockAll = viewModel::lockAll,
                                    onAddLock = { showAddLockSheet = true },
                                    onOpenCodes = { currentTab = KeystoneTab.CODES },
                                    onOpenBridgeSettings = { currentTab = KeystoneTab.SETTINGS },
                                )

                                KeystoneTab.DEVICES -> DevicesScreen(
                                    uiState = uiState,
                                    isRefreshing = uiState.isSyncing,
                                    onRefresh = viewModel::refreshFromBridge,
                                    onToggleLock = viewModel::toggleLock,
                                    onOpenLockDetail = viewModel::openLockDetail,
                                    onAddLock = { showAddLockSheet = true },
                                )

                                KeystoneTab.CODES -> CodesScreen(
                                    uiState = uiState,
                                    onToggleCodeEnabled = viewModel::toggleCodeEnabled,
                                    onDeleteCode = viewModel::deleteAccessCode,
                                    onOpenAddCode = { lock ->
                                        addCodeForLock = lock
                                        showAddCodeSheet = true
                                    },
                                    onOpenAddVirtualKey = { showAddVirtualKeySheet = true },
                                    onDeleteVirtualKey = viewModel::deleteVirtualKey,
                                    onCopyPin = { label -> viewModel.notify("Copied PIN for $label") },
                                )

                                KeystoneTab.ACTIVITY -> ActivityScreen(
                                    uiState = uiState,
                                    onClearHistory = viewModel::clearHistory,
                                )

                                KeystoneTab.SETTINGS -> SettingsScreen(
                                    uiState = uiState,
                                    onSaveConnection = viewModel::saveConnection,
                                    onTestBridge = viewModel::testBridge,
                                    onSyncBridge = viewModel::syncBridge,
                                    onClearBridgeStatus = viewModel::clearBridgeTestStatus,
                                    onAddHome = viewModel::addHome,
                                    onDeleteHome = viewModel::deleteHome,
                                    onSelectHome = viewModel::selectHome,
                                    onUpdateNotifications = viewModel::updateNotificationPrefs,
                                    onSetThemeMode = viewModel::setThemeMode,
                                    onSetDynamicColor = viewModel::setDynamicColor,
                                    onSetHaptics = viewModel::setHaptics,
                                    onEnableDemoSandbox = viewModel::enableDemoSandbox,
                                    onDisableDemoSandbox = viewModel::disableDemoSandbox,
                                    onResetLocalData = viewModel::resetAllLocalData,
                                )
                            }
                        }
                    }
                }
            }

            if (!isExpanded && selectedLock == null) {
                ExpressiveFlexibleNavigationBar(
                    currentTab = currentTab,
                    onSelectTab = { currentTab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        // Full-screen Google Home style lock controller overlay
        if (selectedLock != null) {
            LockDetailScreen(
                lock = selectedLock,
                codes = uiState.codes.filter { it.lockId == selectedLock.id },
                events = uiState.events.filter { it.lockId == selectedLock.id },
                hapticsEnabled = uiState.prefs.hapticFeedback,
                isRefreshing = uiState.isSyncing,
                onRefresh = viewModel::refreshFromBridge,
                onBack = viewModel::closeLockDetail,
                onToggleLock = { viewModel.toggleLock(selectedLock) },
                onToggleFavorite = { viewModel.toggleFavorite(selectedLock) },
                onUpdateSettings = { autoLock, lockAndLeave, beeper, alarm, sens, nLock, nCode, nBat ->
                    viewModel.updateLockSettings(
                        lock = selectedLock,
                        autoLockSeconds = autoLock,
                        lockAndLeaveEnabled = lockAndLeave,
                        beeperEnabled = beeper,
                        alarmMode = alarm,
                        alarmSensitivity = sens,
                        notifyOnLockUnlock = nLock,
                        notifyOnCodeUsed = nCode,
                        notifyOnLowBattery = nBat,
                    )
                },
                onAddCodeForLock = {
                    addCodeForLock = selectedLock
                    showAddCodeSheet = true
                },
                onToggleCodeEnabled = { code -> viewModel.toggleCodeEnabled(code, selectedLock) },
                onDeleteCode = { code -> viewModel.deleteAccessCode(code, selectedLock) },
                onDeleteLock = { viewModel.deleteLock(selectedLock) },
            )
        }

        if (showAddLockSheet) {
            AddLockSheet(
                onDismiss = { showAddLockSheet = false },
                onAddLock = viewModel::addLock,
            )
        }

        if (showAddCodeSheet) {
            AddAccessCodeSheet(
                locks = uiState.locks,
                initialLock = addCodeForLock ?: uiState.locks.firstOrNull(),
                onDismiss = { showAddCodeSheet = false },
                onSave = { lock, name, pin, schedule, daysCsv, start, end, sDate, eDate, notify ->
                    viewModel.saveAccessCode(
                        existingId = null,
                        lock = lock,
                        name = name,
                        pin = pin,
                        scheduleType = schedule,
                        daysCsv = daysCsv,
                        startTime = start,
                        endTime = end,
                        startDateMillis = sDate,
                        endDateMillis = eDate,
                        notifyOnUse = notify,
                        onSuccess = { showAddCodeSheet = false },
                    )
                },
            )
        }

        if (showAddVirtualKeySheet) {
            AddVirtualKeySheet(
                lockNames = uiState.locks.map { it.name },
                onDismiss = { showAddVirtualKeySheet = false },
                onAdd = { name, email, role, scope ->
                    viewModel.addVirtualKey(
                        name = name,
                        email = email,
                        role = role,
                        scopeLabel = scope,
                        onSuccess = { showAddVirtualKeySheet = false },
                    )
                },
            )
        }
    }
}
