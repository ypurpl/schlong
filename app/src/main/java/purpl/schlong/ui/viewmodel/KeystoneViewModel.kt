package purpl.schlong.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import purpl.schlong.data.local.AccessCodeEntity
import purpl.schlong.data.local.ActivityEventEntity
import purpl.schlong.data.local.AppPreferences
import purpl.schlong.data.local.HomeEntity
import purpl.schlong.data.local.KeystoneDatabase
import purpl.schlong.data.local.LockEntity
import purpl.schlong.data.local.UserPrefs
import purpl.schlong.data.local.VirtualKeyEntity
import purpl.schlong.data.model.AlarmMode
import purpl.schlong.data.model.AppConnectionMode
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.LockState
import purpl.schlong.data.model.ScheduleType
import purpl.schlong.data.model.ThemeMode
import purpl.schlong.data.model.VirtualKeyRole
import purpl.schlong.data.repository.BridgeTestResult
import purpl.schlong.data.repository.SmartLockRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeystoneUiState(
    val isLoading: Boolean = true,
    val prefs: UserPrefs = UserPrefs(),
    val homes: List<HomeEntity> = emptyList(),
    val activeHome: HomeEntity? = null,
    val locks: List<LockEntity> = emptyList(),
    val codes: List<AccessCodeEntity> = emptyList(),
    val virtualKeys: List<VirtualKeyEntity> = emptyList(),
    val events: List<ActivityEventEntity> = emptyList(),
    val bridgeTestStatus: String? = null,
    val bridgeTesting: Boolean = false,
    val isLockingAll: Boolean = false,
    val isSyncing: Boolean = false,
) {
    val lockedCount: Int get() = locks.count { LockState.fromName(it.lockState) == LockState.LOCKED }
    val unlockedCount: Int get() = locks.count { LockState.fromName(it.lockState) == LockState.UNLOCKED }
    val lowBatteryLocks: List<LockEntity> get() = locks.filter { it.batteryPercent <= 20 }
    val favoriteLocks: List<LockEntity> get() = locks.filter { it.isFavorite }
}

@OptIn(ExperimentalCoroutinesApi::class)
class KeystoneViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KeystoneDatabase.getInstance(application)
    private val prefs = AppPreferences(application)
    private val repository = SmartLockRepository(db, prefs)

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage = _snackbarMessage.asSharedFlow()

    private val _bridgeTestStatus = MutableStateFlow<String?>(null)
    private val _bridgeTesting = MutableStateFlow(false)
    private val _isLockingAll = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)

    private val _selectedLockId = MutableStateFlow<String?>(null)
    val selectedLockId: StateFlow<String?> = _selectedLockId.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initialize()
            runCatching { repository.catchUpBridgeEvents(getApplication()) }
        }
    }

    private val activeHomeFlow = combine(repository.homes, repository.userPrefs) { homes, userPrefs ->
        val active = homes.firstOrNull { it.id == userPrefs.selectedHomeId } ?: homes.firstOrNull()
        Triple(homes, active, userPrefs)
    }

    val uiState: StateFlow<KeystoneUiState> = activeHomeFlow
        .flatMapLatest { (homes, active, userPrefs) ->
            val homeId = active?.id
            if (homeId == null) {
                flowOf(
                    KeystoneUiState(
                        isLoading = homes.isEmpty(),
                        prefs = userPrefs,
                        homes = homes,
                        activeHome = null,
                    )
                )
            } else {
                val dataFlow = combine(
                    repository.observeLocks(homeId),
                    repository.observeCodes(homeId),
                    repository.observeVirtualKeys(homeId),
                    repository.observeEvents(homeId),
                ) { locks, codes, virtualKeys, events ->
                    KeystoneUiState(
                        isLoading = false,
                        prefs = userPrefs,
                        homes = homes,
                        activeHome = active,
                        locks = locks,
                        codes = codes,
                        virtualKeys = virtualKeys,
                        events = events,
                    )
                }
                combine(
                    dataFlow,
                    _bridgeTestStatus,
                    _bridgeTesting,
                    _isLockingAll,
                    _isSyncing,
                ) { base, testStatus, testing, lockingAll, syncing ->
                    base.copy(
                        bridgeTestStatus = testStatus,
                        bridgeTesting = testing,
                        isLockingAll = lockingAll,
                        isSyncing = syncing,
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KeystoneUiState(isLoading = true),
        )

    fun openLockDetail(lockId: String) {
        _selectedLockId.value = lockId
    }

    fun closeLockDetail() {
        _selectedLockId.value = null
    }

    fun selectHome(homeId: String) {
        viewModelScope.launch { repository.selectHome(homeId) }
    }

    fun toggleLock(lock: LockEntity) {
        viewModelScope.launch {
            val result = repository.toggleLock(lock)
            result.onSuccess { state ->
                _snackbarMessage.tryEmit("${lock.name} ${state.label.lowercase()}")
            }.onFailure { err ->
                _snackbarMessage.tryEmit(err.message ?: "Failed to update lock")
            }
        }
    }

    fun lockAll() {
        val homeId = uiState.value.activeHome?.id ?: return
        if (_isLockingAll.value) return
        viewModelScope.launch {
            _isLockingAll.value = true
            val count = repository.lockAllInHome(homeId)
            _isLockingAll.value = false
            _snackbarMessage.tryEmit(
                if (count > 0) "Locked $count door${if (count == 1) "" else "s"}"
                else "All doors are already locked"
            )
        }
    }

    fun toggleFavorite(lock: LockEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(lock)
            _snackbarMessage.tryEmit(
                if (!lock.isFavorite) "Pinned ${lock.name} to Favorites"
                else "Removed ${lock.name} from Favorites"
            )
        }
    }

    fun updateLockSettings(
        lock: LockEntity,
        name: String = lock.name,
        room: String = lock.room,
        autoLockSeconds: Int = lock.autoLockSeconds,
        lockAndLeaveEnabled: Boolean = lock.lockAndLeaveEnabled,
        beeperEnabled: Boolean = lock.beeperEnabled,
        alarmMode: AlarmMode = AlarmMode.fromName(lock.alarmMode),
        alarmSensitivity: Int = lock.alarmSensitivity,
        notifyOnLockUnlock: Boolean = lock.notifyOnLockUnlock,
        notifyOnCodeUsed: Boolean = lock.notifyOnCodeUsed,
        notifyOnLowBattery: Boolean = lock.notifyOnLowBattery,
    ) {
        viewModelScope.launch {
            repository.updateLockSettings(
                lock = lock,
                name = name,
                room = room,
                autoLockSeconds = autoLockSeconds,
                lockAndLeaveEnabled = lockAndLeaveEnabled,
                beeperEnabled = beeperEnabled,
                alarmMode = alarmMode,
                alarmSensitivity = alarmSensitivity,
                notifyOnLockUnlock = notifyOnLockUnlock,
                notifyOnCodeUsed = notifyOnCodeUsed,
                notifyOnLowBattery = notifyOnLowBattery,
            )
            _snackbarMessage.tryEmit("Saved ${name.ifBlank { lock.name }} settings")
        }
    }

    fun addLock(name: String, room: String, model: LockModelType, serial: String) {
        val homeId = uiState.value.activeHome?.id ?: return
        if (name.isBlank()) {
            _snackbarMessage.tryEmit("Enter a lock name")
            return
        }
        viewModelScope.launch {
            val lock = repository.addLock(homeId, name, room, model, serial)
            _snackbarMessage.tryEmit("Added ${lock.name} (${model.shortName})")
        }
    }

    fun deleteLock(lock: LockEntity) {
        viewModelScope.launch {
            if (_selectedLockId.value == lock.id) _selectedLockId.value = null
            repository.deleteLock(lock)
            _snackbarMessage.tryEmit("Removed ${lock.name}")
        }
    }

    fun saveAccessCode(
        existingId: String?,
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
        enabled: Boolean = true,
        onSuccess: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val res = repository.saveAccessCode(
                existingId, lock, name, pin, scheduleType, daysCsv,
                startTime, endTime, startDateMillis, endDateMillis, notifyOnUse, enabled,
            )
            res.onSuccess {
                _snackbarMessage.tryEmit(
                    if (existingId == null) "Created access code '$name'" else "Updated '$name'"
                )
                onSuccess()
            }.onFailure { err ->
                _snackbarMessage.tryEmit(err.message ?: "Could not save access code")
            }
        }
    }

    fun toggleCodeEnabled(code: AccessCodeEntity, lock: LockEntity) {
        viewModelScope.launch {
            repository.toggleCodeEnabled(code, lock)
            _snackbarMessage.tryEmit(if (!code.enabled) "Enabled '${code.name}'" else "Paused '${code.name}'")
        }
    }

    fun deleteAccessCode(code: AccessCodeEntity, lock: LockEntity) {
        viewModelScope.launch {
            repository.deleteAccessCode(code, lock)
            _snackbarMessage.tryEmit("Deleted '${code.name}'")
        }
    }

    fun addVirtualKey(
        name: String,
        email: String,
        role: VirtualKeyRole,
        scopeLabel: String,
        onSuccess: () -> Unit = {},
    ) {
        val homeId = uiState.value.activeHome?.id ?: return
        viewModelScope.launch {
            val res = repository.addVirtualKey(homeId, name, email, role, scopeLabel)
            res.onSuccess {
                _snackbarMessage.tryEmit("Added local key record for $name")
                onSuccess()
            }.onFailure {
                _snackbarMessage.tryEmit(it.message ?: "Invalid virtual key details")
            }
        }
    }

    fun deleteVirtualKey(keyId: String) {
        viewModelScope.launch {
            repository.deleteVirtualKey(keyId)
            _snackbarMessage.tryEmit("Removed virtual key record")
        }
    }

    fun addHome(name: String, address: String) {
        if (name.isBlank()) {
            _snackbarMessage.tryEmit("Enter a home name")
            return
        }
        viewModelScope.launch {
            val home = repository.addHome(name, address)
            _snackbarMessage.tryEmit("Switched to ${home.name}")
        }
    }

    fun renameHome(home: HomeEntity, newName: String, newAddress: String) {
        viewModelScope.launch {
            repository.renameHome(home, newName, newAddress)
            _snackbarMessage.tryEmit("Updated home details")
        }
    }

    fun deleteHome(home: HomeEntity) {
        viewModelScope.launch {
            repository.deleteHome(home.id)
            _snackbarMessage.tryEmit("Deleted ${home.name}")
        }
    }

    fun clearHistory() {
        val homeId = uiState.value.activeHome?.id ?: return
        viewModelScope.launch {
            repository.clearEventsForHome(homeId)
            _snackbarMessage.tryEmit("Cleared activity history")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { repository.setHapticFeedback(enabled) }
    }

    fun updateNotificationPrefs(
        lockUnlock: Boolean? = null,
        codeUsed: Boolean? = null,
        lowBattery: Boolean? = null,
        alarm: Boolean? = null,
    ) {
        viewModelScope.launch { repository.updateNotificationPrefs(lockUnlock, codeUsed, lowBattery, alarm) }
    }

    fun setLiveMonitoringEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setLiveMonitoringEnabled(enabled)
            _snackbarMessage.tryEmit(
                if (enabled) "Instant live monitoring enabled"
                else "Live monitoring paused (periodic checks remain active)"
            )
        }
    }

    fun setNotificationPrompted(prompted: Boolean) {
        viewModelScope.launch { repository.setNotificationPrompted(prompted) }
    }

    fun setRequireScreenLock(enabled: Boolean) {
        viewModelScope.launch {
            repository.setRequireScreenLock(enabled)
            _snackbarMessage.tryEmit(
                if (enabled) "Screen lock required to reveal PINs & bearer token"
                else "Screen lock requirement turned off"
            )
        }
    }

    fun saveConnection(mode: AppConnectionMode, baseUrl: String, token: String) {
        viewModelScope.launch {
            repository.saveConnectionConfig(mode, baseUrl, token)
            _bridgeTestStatus.value = null
            _snackbarMessage.tryEmit(
                if (mode == AppConnectionMode.BRIDGE) "Switched to Live Bridge mode"
                else "Switched to Demo Home mode"
            )
        }
    }

    fun testBridge(baseUrl: String, token: String) {
        viewModelScope.launch {
            _bridgeTesting.value = true
            _bridgeTestStatus.value = null
            val res = repository.testBridgeConnection(baseUrl, token)
            _bridgeTesting.value = false
            _bridgeTestStatus.value = when (res) {
                is BridgeTestResult.Success -> res.message
                is BridgeTestResult.Failure -> res.message
            }
        }
    }

    fun clearBridgeTestStatus() {
        _bridgeTestStatus.value = null
    }

    fun syncBridge() {
        val homeId = uiState.value.activeHome?.id ?: return
        if (_isSyncing.value) return
        viewModelScope.launch {
            _bridgeTesting.value = true
            _isSyncing.value = true
            val res = repository.syncFromBridge(homeId)
            _bridgeTesting.value = false
            _isSyncing.value = false
            res.onSuccess { count ->
                _bridgeTestStatus.value = "Connected • Synced $count lock(s)"
                _snackbarMessage.tryEmit("Synced $count lock(s) from bridge")
            }.onFailure { err ->
                val msg = err.message ?: "Sync failed"
                _bridgeTestStatus.value = msg
                _snackbarMessage.tryEmit(msg)
            }
        }
    }

    fun refreshFromBridge() {
        val homeId = uiState.value.activeHome?.id ?: return
        if (_isSyncing.value) return
        val currentPrefs = uiState.value.prefs
        if (currentPrefs.connectionMode != AppConnectionMode.BRIDGE || currentPrefs.bridgeBaseUrl.isBlank()) {
            _snackbarMessage.tryEmit(
                if (currentPrefs.connectionMode == AppConnectionMode.DEMO) "Demo mode — local state is up to date"
                else "Set up your bridge URL in Settings to sync"
            )
            return
        }
        viewModelScope.launch {
            _isSyncing.value = true
            val res = repository.syncFromBridge(homeId)
            _isSyncing.value = false
            res.onSuccess { count ->
                _bridgeTestStatus.value = "Connected • Synced $count lock(s)"
            }.onFailure { err ->
                val msg = err.message ?: "Sync failed"
                _bridgeTestStatus.value = msg
                _snackbarMessage.tryEmit(msg)
            }
        }
    }

    fun enableDemoSandbox() {
        viewModelScope.launch {
            repository.enableDemoSandbox()
            _snackbarMessage.tryEmit("Debug Demo mode enabled")
        }
    }

    fun disableDemoSandbox() {
        viewModelScope.launch {
            _selectedLockId.value = null
            repository.disableDemoSandbox()
            _snackbarMessage.tryEmit("Debug Demo cleared — Live Bridge active")
        }
    }

    fun resetAllLocalData() {
        viewModelScope.launch {
            _selectedLockId.value = null
            repository.resetAllLocalData()
            _snackbarMessage.tryEmit("Local database reset")
        }
    }

    fun notify(message: String) {
        _snackbarMessage.tryEmit(message)
    }
}
