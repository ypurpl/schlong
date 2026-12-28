package purpl.schlong.data.repository

import purpl.schlong.data.local.AccessCodeEntity
import purpl.schlong.data.local.ActivityEventEntity
import purpl.schlong.data.local.AppPreferences
import purpl.schlong.data.local.DemoSeedData
import purpl.schlong.data.local.HomeEntity
import purpl.schlong.data.local.KeystoneDatabase
import purpl.schlong.data.local.LockEntity
import purpl.schlong.data.local.UserPrefs
import purpl.schlong.data.local.VirtualKeyEntity
import purpl.schlong.data.model.AlarmMode
import purpl.schlong.data.model.AppConnectionMode
import purpl.schlong.data.model.EventType
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.LockState
import purpl.schlong.data.model.ScheduleType
import purpl.schlong.data.model.ThemeMode
import purpl.schlong.data.model.VirtualKeyRole
import android.content.Context
import purpl.schlong.data.remote.BridgeApiService
import purpl.schlong.data.remote.BridgeClientFactory
import purpl.schlong.data.remote.CreateCodeRequestDto
import purpl.schlong.data.remote.RemoteBridgeEventDto
import purpl.schlong.data.remote.RemoteLockDto
import purpl.schlong.data.remote.UpdateSettingsRequestDto
import purpl.schlong.notifications.LockNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

sealed class BridgeTestResult {
    data class Success(val message: String) : BridgeTestResult()
    data class Failure(val message: String) : BridgeTestResult()
}

class SmartLockRepository(
    private val db: KeystoneDatabase,
    private val prefs: AppPreferences,
) {
    private val commandMutex = Mutex()
    private val inFlightLocks = mutableSetOf<String>()

    val userPrefs: Flow<UserPrefs> = prefs.prefs
    val homes: Flow<List<HomeEntity>> = db.homeDao().observeHomes()
    val allLocks: Flow<List<LockEntity>> = db.lockDao().observeAllLocks()

    fun observeLocks(homeId: String): Flow<List<LockEntity>> = db.lockDao().observeLocksByHome(homeId)
    fun observeCodes(homeId: String): Flow<List<AccessCodeEntity>> = db.accessCodeDao().observeCodesByHome(homeId)
    fun observeCodesForLock(lockId: String): Flow<List<AccessCodeEntity>> = db.accessCodeDao().observeCodesByLock(lockId)
    fun observeVirtualKeys(homeId: String): Flow<List<VirtualKeyEntity>> = db.virtualKeyDao().observeVirtualKeysByHome(homeId)
    fun observeEvents(homeId: String): Flow<List<ActivityEventEntity>> = db.activityEventDao().observeEventsByHome(homeId)

    suspend fun initialize() = withContext(Dispatchers.IO) {
        DemoSeedData.ensureDefaultHome(db)
    }

    suspend fun enableDemoSandbox() = withContext(Dispatchers.IO) {
        DemoSeedData.seedDemoHomes(db)
        prefs.setDebugDemoEnabled(true)
        prefs.setConnectionConfig(
            mode = AppConnectionMode.DEMO,
            baseUrl = prefs.prefs.first().bridgeBaseUrl,
            token = prefs.prefs.first().bridgeToken,
        )
        prefs.setSelectedHomeId("home_main")
    }

    suspend fun disableDemoSandbox() = withContext(Dispatchers.IO) {
        val current = prefs.prefs.first()
        prefs.setDebugDemoEnabled(false)
        prefs.setConnectionConfig(
            mode = AppConnectionMode.BRIDGE,
            baseUrl = current.bridgeBaseUrl,
            token = current.bridgeToken,
        )
        DemoSeedData.clearAndEnsureDefault(db)
        prefs.setSelectedHomeId("home_default")
    }

    suspend fun resetAllLocalData() = withContext(Dispatchers.IO) {
        val current = prefs.prefs.first()
        DemoSeedData.clearAndEnsureDefault(db)
        prefs.setSelectedHomeId("home_default")
        prefs.setDebugDemoEnabled(false)
        prefs.setConnectionConfig(
            mode = AppConnectionMode.BRIDGE,
            baseUrl = current.bridgeBaseUrl,
            token = current.bridgeToken,
        )
    }

    suspend fun selectHome(homeId: String) = prefs.setSelectedHomeId(homeId)

    suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)

    suspend fun setDynamicColor(enabled: Boolean) = prefs.setDynamicColor(enabled)

    suspend fun setHapticFeedback(enabled: Boolean) = prefs.setHapticFeedback(enabled)

    suspend fun updateNotificationPrefs(
        lockUnlock: Boolean? = null,
        codeUsed: Boolean? = null,
        lowBattery: Boolean? = null,
        alarm: Boolean? = null,
    ) = prefs.setNotificationPrefs(lockUnlock, codeUsed, lowBattery, alarm)

    suspend fun setLiveMonitoringEnabled(enabled: Boolean) = prefs.setLiveMonitoringEnabled(enabled)

    suspend fun setNotificationPrompted(prompted: Boolean) = prefs.setNotificationPrompted(prompted)

    suspend fun setRequireScreenLock(enabled: Boolean) = prefs.setRequireScreenLock(enabled)

    suspend fun getLastSeenEventId(): Long = prefs.prefs.first().lastSeenEventId

    /**
     * Applies a real-time bridge event to Room and returns the current [UserPrefs]
     * when the event is new and should be evaluated for a local notification.
     */
    suspend fun processBridgeEvent(event: RemoteBridgeEventDto): UserPrefs? = withContext(Dispatchers.IO) {
        val currentPrefs = prefs.prefs.first()
        if (event.id <= currentPrefs.lastSeenEventId) return@withContext null
        prefs.setLastSeenEventId(event.id)

        val homeId = currentPrefs.selectedHomeId.ifBlank { "home_default" }
        val existingLock = db.lockDao().getLockById(event.lock_id)
        val isInFlight = commandMutex.withLock { inFlightLocks.contains(event.lock_id) }

        if (existingLock != null && !isInFlight) {
            val newState = when {
                event.is_jammed -> LockState.JAMMED
                event.is_locked -> LockState.LOCKED
                else -> LockState.UNLOCKED
            }
            db.lockDao().updateLock(
                existingLock.copy(
                    lockState = newState.name,
                    batteryPercent = event.battery_level.coerceIn(0, 100),
                    lastChangedAt = event.timestamp,
                    lastChangedBy = event.actor?.takeIf { it.isNotBlank() } ?: "Bridge live",
                )
            )
        } else if (existingLock == null) {
            runCatching { syncFromBridge(homeId) }
        }

        val eventType = when (event.event_type.lowercase()) {
            "locked" -> EventType.LOCKED
            "unlocked" -> EventType.UNLOCKED
            "code_used" -> EventType.CODE_USED
            "low_battery" -> EventType.LOW_BATTERY
            "alarm", "jammed", "lockout" -> EventType.ALARM
            else -> EventType.SETTINGS_CHANGED
        }

        db.activityEventDao().insertEvent(
            ActivityEventEntity(
                id = "${event.lock_id}_evt_${event.id}",
                homeId = existingLock?.homeId ?: homeId,
                lockId = event.lock_id,
                lockName = event.lock_name,
                eventType = eventType.name,
                message = event.message,
                actor = event.actor?.takeIf { it.isNotBlank() } ?: "Lock",
                timestamp = event.timestamp,
            )
        )
        currentPrefs
    }

    suspend fun catchUpBridgeEvents(context: Context): Int = withContext(Dispatchers.IO) {
        val currentPrefs = prefs.prefs.first()
        if (currentPrefs.connectionMode != AppConnectionMode.BRIDGE || currentPrefs.bridgeBaseUrl.isBlank()) {
            return@withContext 0
        }
        val api = BridgeClientFactory.create(currentPrefs.bridgeBaseUrl, currentPrefs.bridgeToken)
            .getOrElse { return@withContext 0 }
        val response = api.listEvents(sinceId = currentPrefs.lastSeenEventId, limit = 50)
        if (!response.isSuccessful) return@withContext 0
        val body = response.body() ?: return@withContext 0

        var processed = 0
        if (currentPrefs.lastSeenEventId == 0L && body.latest_event_id > 0L && body.events.isNotEmpty()) {
            // On very first catch-up, seed cursor to latest so old backlog doesn't flood notifications.
            prefs.setLastSeenEventId(body.latest_event_id)
            return@withContext 0
        }
        for (event in body.events.sortedBy { it.id }) {
            val prefsForNotify = processBridgeEvent(event)
            if (prefsForNotify != null) {
                processed++
                LockNotificationHelper.postBridgeEventNotification(context, event, prefsForNotify)
            }
        }
        processed
    }

    suspend fun saveConnectionConfig(mode: AppConnectionMode, baseUrl: String, token: String) {
        prefs.setConnectionConfig(mode, baseUrl, token)
    }

    suspend fun testBridgeConnection(baseUrl: String, token: String): BridgeTestResult =
        withContext(Dispatchers.IO) {
            val api = BridgeClientFactory.create(baseUrl, token).getOrElse {
                return@withContext BridgeTestResult.Failure(it.message ?: "Invalid server URL.")
            }
            try {
                val res = api.health()
                if (res.isSuccessful) {
                    val count = res.body()?.locks_count
                    val suffix = if (count != null) " • $count lock(s) reported" else ""
                    BridgeTestResult.Success("Connected to bridge (${res.code()})$suffix")
                } else {
                    BridgeTestResult.Failure("Bridge responded with HTTP ${res.code()}. Check URL or bearer token.")
                }
            } catch (e: Exception) {
                BridgeTestResult.Failure("Unable to reach bridge: ${e.localizedMessage ?: "network error"}")
            }
        }

    suspend fun syncFromBridge(homeId: String): Result<Int> = withContext(Dispatchers.IO) {
        val currentPrefs = prefs.prefs.first()
        if (currentPrefs.connectionMode != AppConnectionMode.BRIDGE || currentPrefs.bridgeBaseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Save a Live Bridge URL first."))
        }
        val api = BridgeClientFactory.create(currentPrefs.bridgeBaseUrl, currentPrefs.bridgeToken)
            .getOrElse { return@withContext Result.failure(it) }
        try {
            val locksRes = api.listLocks(refresh = true)
            if (!locksRes.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("Bridge returned HTTP ${locksRes.code()}"))
            }
            val remoteLocks = locksRes.body().orEmpty()
            val now = System.currentTimeMillis()
            for (dto in remoteLocks) {
                val isInFlight = commandMutex.withLock { inFlightLocks.contains(dto.id) }
                if (!isInFlight) {
                    upsertLockFromDto(dto = dto, homeId = homeId, now = now, changedBy = "Bridge sync")
                }

                runCatching { api.listAccessCodes(dto.id) }.getOrNull()?.body()?.let { remoteCodes ->
                    val codeEntities = remoteCodes.filter { it.code.isNotBlank() }.map { c ->
                        AccessCodeEntity(
                            id = "${dto.id}_${c.id}",
                            lockId = dto.id,
                            name = c.name,
                            pin = c.code,
                            scheduleType = ScheduleType.ALWAYS.name,
                            daysOfWeekCsv = "MON,TUE,WED,THU,FRI,SAT,SUN",
                            startTime = "00:00",
                            endTime = "23:59",
                            startDateMillis = null,
                            endDateMillis = null,
                            enabled = c.enabled,
                            notifyOnUse = true,
                        )
                    }
                    if (codeEntities.isNotEmpty()) db.accessCodeDao().insertCodes(codeEntities)
                }

                runCatching { api.listLogs(dto.id, limit = 25) }.getOrNull()?.body()?.let { remoteLogs ->
                    val logEntities = remoteLogs.map { l ->
                        ActivityEventEntity(
                            id = "${dto.id}_log_${l.id}",
                            homeId = homeId,
                            lockId = dto.id,
                            lockName = dto.name,
                            eventType = when {
                                l.message.contains("unlocked", ignoreCase = true) -> EventType.UNLOCKED.name
                                l.message.contains("locked", ignoreCase = true) -> EventType.LOCKED.name
                                l.message.contains("battery", ignoreCase = true) -> EventType.LOW_BATTERY.name
                                l.message.contains("alarm", ignoreCase = true) -> EventType.ALARM.name
                                else -> EventType.SETTINGS_CHANGED.name
                            },
                            message = l.message,
                            actor = l.accessor_name ?: "System",
                            timestamp = l.timestamp,
                        )
                    }
                    if (logEntities.isNotEmpty()) db.activityEventDao().insertEvents(logEntities)
                }
            }
            Result.success(remoteLocks.size)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Sync failed: ${e.localizedMessage ?: "network error"}"))
        }
    }

    private fun mapDtoState(dto: RemoteLockDto): LockState = when {
        dto.is_jammed -> LockState.JAMMED
        dto.is_locked -> LockState.LOCKED
        else -> LockState.UNLOCKED
    }

    private suspend fun upsertLockFromDto(
        dto: RemoteLockDto,
        homeId: String,
        now: Long,
        changedBy: String,
    ): LockEntity {
        val model = when {
            dto.model?.contains("Plus", ignoreCase = true) == true -> LockModelType.ENCODE_PLUS
            dto.model?.contains("Lever", ignoreCase = true) == true -> LockModelType.ENCODE_LEVER
            dto.model?.contains("Sense Pro", ignoreCase = true) == true -> LockModelType.SENSE_PRO
            dto.model?.contains("Arrive", ignoreCase = true) == true -> LockModelType.ARRIVE
            else -> LockModelType.ENCODE_DEADBOLT
        }
        val state = mapDtoState(dto)
        val existing = db.lockDao().getLockById(dto.id)
        val stateChanged = existing == null || existing.lockState != state.name
        val entity = LockEntity(
            id = dto.id,
            homeId = existing?.homeId ?: homeId,
            name = dto.name,
            room = existing?.room ?: "Synced",
            modelType = model.name,
            lockState = state.name,
            batteryPercent = dto.battery_level.coerceIn(0, 100),
            signalDbm = existing?.signalDbm ?: -58,
            isFavorite = existing?.isFavorite ?: true,
            autoLockSeconds = dto.auto_lock_time ?: existing?.autoLockSeconds ?: 60,
            lockAndLeaveEnabled = dto.lock_and_leave ?: existing?.lockAndLeaveEnabled ?: true,
            beeperEnabled = dto.beeper_enabled ?: existing?.beeperEnabled ?: true,
            alarmMode = existing?.alarmMode ?: AlarmMode.OFF.name,
            alarmSensitivity = existing?.alarmSensitivity ?: 3,
            notifyOnLockUnlock = existing?.notifyOnLockUnlock ?: true,
            notifyOnCodeUsed = existing?.notifyOnCodeUsed ?: true,
            notifyOnLowBattery = existing?.notifyOnLowBattery ?: true,
            firmwareVersion = dto.firmware_version ?: existing?.firmwareVersion ?: "Unknown",
            serialNumber = existing?.serialNumber ?: dto.id.take(12),
            lastChangedAt = if (stateChanged) now else existing.lastChangedAt,
            lastChangedBy = if (stateChanged) changedBy else existing.lastChangedBy,
        )
        db.lockDao().insertLock(entity)
        return entity
    }

    private suspend fun fetchSingleLockFromBridge(
        api: BridgeApiService,
        lockId: String,
    ): RemoteLockDto? = runCatching {
        val res = api.listLocks(refresh = true)
        if (res.isSuccessful) res.body()?.firstOrNull { it.id == lockId } else null
    }.getOrNull()

    suspend fun toggleLock(lock: LockEntity): Result<LockState> = withContext(Dispatchers.IO) {
        val acquired = commandMutex.withLock {
            if (inFlightLocks.contains(lock.id)) false
            else {
                inFlightLocks.add(lock.id)
                true
            }
        }
        if (!acquired) {
            return@withContext Result.failure(
                IllegalStateException("${lock.name} is already updating — wait a moment.")
            )
        }

        try {
            val freshLock = db.lockDao().getLockById(lock.id) ?: lock
            val current = LockState.fromName(freshLock.lockState)
            if (current == LockState.OFFLINE) {
                return@withContext Result.failure(IllegalStateException("${freshLock.name} is offline."))
            }
            if (current == LockState.LOCKING || current == LockState.UNLOCKING) {
                return@withContext Result.failure(
                    IllegalStateException("${freshLock.name} is still updating — wait a moment.")
                )
            }

            val targetLocked = current != LockState.LOCKED
            val targetState = if (targetLocked) LockState.LOCKED else LockState.UNLOCKED
            val transitionState = if (targetLocked) LockState.LOCKING else LockState.UNLOCKING

            db.lockDao().updateLock(freshLock.copy(lockState = transitionState.name))

            val currentPrefs = prefs.prefs.first()
            if (currentPrefs.connectionMode == AppConnectionMode.BRIDGE && currentPrefs.bridgeBaseUrl.isNotBlank()) {
                val api = BridgeClientFactory.create(currentPrefs.bridgeBaseUrl, currentPrefs.bridgeToken)
                    .getOrElse {
                        db.lockDao().updateLock(freshLock)
                        return@withContext Result.failure(it)
                    }
                val response = try {
                    if (targetLocked) api.lock(freshLock.id) else api.unlock(freshLock.id)
                } catch (e: Exception) {
                    val actualDto = fetchSingleLockFromBridge(api, freshLock.id)
                    if (actualDto != null) {
                        upsertLockFromDto(actualDto, freshLock.homeId, System.currentTimeMillis(), "Bridge sync")
                    } else {
                        db.lockDao().updateLock(freshLock)
                    }
                    return@withContext Result.failure(
                        IllegalStateException("Connection failed: ${e.localizedMessage ?: "unreachable"}")
                    )
                }

                if (!response.isSuccessful) {
                    val actualDto = fetchSingleLockFromBridge(api, freshLock.id)
                    if (actualDto != null) {
                        upsertLockFromDto(actualDto, freshLock.homeId, System.currentTimeMillis(), "Bridge sync")
                    } else {
                        db.lockDao().updateLock(freshLock)
                    }
                    val message = if (response.code() == 429) {
                        "Too fast — wait a moment before toggling ${freshLock.name} again."
                    } else {
                        "Bridge error HTTP ${response.code()}"
                    }
                    return@withContext Result.failure(IllegalStateException(message))
                }

                val body = response.body()
                var verifiedDto: RemoteLockDto? = if (body?.confirmed != null && body.lock != null) {
                    body.lock
                } else {
                    null
                }

                // If talking to an older bridge image without server-side confirmation, poll directly.
                if (verifiedDto == null) {
                    for (attempt in 0 until 3) {
                        delay(1500L)
                        val polled = fetchSingleLockFromBridge(api, freshLock.id)
                        if (polled != null) {
                            verifiedDto = polled
                            val polledState = mapDtoState(polled)
                            if (polledState == targetState || polledState == LockState.JAMMED) {
                                break
                            }
                        }
                    }
                }

                val finalDto = verifiedDto
                if (finalDto == null) {
                    db.lockDao().updateLock(freshLock)
                    return@withContext Result.failure(
                        IllegalStateException("Could not verify ${freshLock.name} status. Pull down to sync.")
                    )
                }

                val actualState = mapDtoState(finalDto)
                val now = System.currentTimeMillis()
                upsertLockFromDto(
                    dto = finalDto,
                    homeId = freshLock.homeId,
                    now = now,
                    changedBy = if (actualState == targetState) "Bridge API" else "Bridge sync",
                )

                return@withContext when {
                    actualState == LockState.JAMMED -> {
                        db.activityEventDao().insertEvent(
                            ActivityEventEntity(
                                id = UUID.randomUUID().toString(),
                                homeId = freshLock.homeId,
                                lockId = freshLock.id,
                                lockName = freshLock.name,
                                eventType = EventType.ALARM.name,
                                message = "${freshLock.name} reported jammed",
                                actor = "Bridge",
                                timestamp = now,
                            )
                        )
                        Result.failure(IllegalStateException("${freshLock.name} reported jammed — check the door."))
                    }
                    actualState != targetState -> {
                        val actionVerb = if (targetLocked) "locking" else "unlocking"
                        Result.failure(
                            IllegalStateException(
                                "${freshLock.name} did not confirm $actionVerb — still ${actualState.label.lowercase()}."
                            )
                        )
                    }
                    else -> {
                        db.activityEventDao().insertEvent(
                            ActivityEventEntity(
                                id = UUID.randomUUID().toString(),
                                homeId = freshLock.homeId,
                                lockId = freshLock.id,
                                lockName = freshLock.name,
                                eventType = if (targetLocked) EventType.LOCKED.name else EventType.UNLOCKED.name,
                                message = if (targetLocked) "Locked via Schlong" else "Unlocked via Schlong",
                                actor = "You",
                                timestamp = now,
                            )
                        )
                        Result.success(actualState)
                    }
                }
            } else {
                delay(520)
                val now = System.currentTimeMillis()
                db.lockDao().updateLock(
                    freshLock.copy(
                        lockState = targetState.name,
                        lastChangedAt = now,
                        lastChangedBy = "You",
                    )
                )
                db.activityEventDao().insertEvent(
                    ActivityEventEntity(
                        id = UUID.randomUUID().toString(),
                        homeId = freshLock.homeId,
                        lockId = freshLock.id,
                        lockName = freshLock.name,
                        eventType = if (targetLocked) EventType.LOCKED.name else EventType.UNLOCKED.name,
                        message = if (targetLocked) "Locked via Schlong" else "Unlocked via Schlong",
                        actor = "You",
                        timestamp = now,
                    )
                )
                return@withContext Result.success(targetState)
            }
        } finally {
            commandMutex.withLock { inFlightLocks.remove(lock.id) }
        }
    }

    suspend fun lockAllInHome(homeId: String): Int = withContext(Dispatchers.IO) {
        val unlocked = db.lockDao().observeLocksByHome(homeId).first()
            .filter {
                val st = LockState.fromName(it.lockState)
                st == LockState.UNLOCKED || st == LockState.JAMMED
            }
        var count = 0
        for (lock in unlocked) {
            if (toggleLock(lock).isSuccess) count++
        }
        count
    }

    suspend fun toggleFavorite(lock: LockEntity) = withContext(Dispatchers.IO) {
        db.lockDao().updateLock(lock.copy(isFavorite = !lock.isFavorite))
    }

    suspend fun updateLockSettings(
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
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val currentPrefs = prefs.prefs.first()
        if (currentPrefs.connectionMode == AppConnectionMode.BRIDGE && currentPrefs.bridgeBaseUrl.isNotBlank()) {
            val api = BridgeClientFactory.create(currentPrefs.bridgeBaseUrl, currentPrefs.bridgeToken).getOrNull()
            if (api != null) {
                runCatching {
                    api.updateSettings(
                        lock.id,
                        UpdateSettingsRequestDto(
                            auto_lock_time = autoLockSeconds,
                            lock_and_leave = lockAndLeaveEnabled,
                            beeper_enabled = beeperEnabled,
                        ),
                    )
                }
            }
        }
        val updated = lock.copy(
            name = name.trim().ifBlank { lock.name },
            room = room.trim().ifBlank { lock.room },
            autoLockSeconds = autoLockSeconds,
            lockAndLeaveEnabled = lockAndLeaveEnabled,
            beeperEnabled = beeperEnabled,
            alarmMode = alarmMode.name,
            alarmSensitivity = alarmSensitivity.coerceIn(1, 5),
            notifyOnLockUnlock = notifyOnLockUnlock,
            notifyOnCodeUsed = notifyOnCodeUsed,
            notifyOnLowBattery = notifyOnLowBattery,
        )
        db.lockDao().updateLock(updated)
        db.activityEventDao().insertEvent(
            ActivityEventEntity(
                id = UUID.randomUUID().toString(),
                homeId = lock.homeId,
                lockId = lock.id,
                lockName = updated.name,
                eventType = EventType.SETTINGS_CHANGED.name,
                message = "Updated lock preferences",
                actor = "You",
                timestamp = System.currentTimeMillis(),
            )
        )
        Result.success(Unit)
    }

    suspend fun addLock(
        homeId: String,
        name: String,
        room: String,
        model: LockModelType,
        serial: String,
    ): LockEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = LockEntity(
            id = "lock_${UUID.randomUUID().toString().take(8)}",
            homeId = homeId,
            name = name.trim(),
            room = room.trim().ifBlank { "Entryway" },
            modelType = model.name,
            lockState = LockState.LOCKED.name,
            batteryPercent = 100,
            signalDbm = if (model == LockModelType.SENSE_BLE) -62 else -56,
            isFavorite = true,
            autoLockSeconds = 60,
            lockAndLeaveEnabled = true,
            beeperEnabled = true,
            alarmMode = if (model.supportsAlarm) AlarmMode.TAMPER.name else AlarmMode.OFF.name,
            alarmSensitivity = 3,
            notifyOnLockUnlock = true,
            notifyOnCodeUsed = true,
            notifyOnLowBattery = true,
            firmwareVersion = if (model == LockModelType.SENSE_BLE) "1.14.9" else "4.2.18",
            serialNumber = serial.trim().ifBlank { "SCH-${model.name.take(2)}-${(10000..99999).random()}" },
            lastChangedAt = now,
            lastChangedBy = "Paired",
        )
        db.lockDao().insertLock(entity)
        db.activityEventDao().insertEvent(
            ActivityEventEntity(
                id = UUID.randomUUID().toString(),
                homeId = homeId,
                lockId = entity.id,
                lockName = entity.name,
                eventType = EventType.SETTINGS_CHANGED.name,
                message = "Added ${model.shortName} in ${entity.room}",
                actor = "You",
                timestamp = now,
            )
        )
        entity
    }

    suspend fun deleteLock(lock: LockEntity) = withContext(Dispatchers.IO) {
        db.lockDao().deleteLock(lock.id)
    }

    suspend fun saveAccessCode(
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
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanPin = pin.filter { it.isDigit() }
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a label for this code."))
        }
        if (cleanPin.length !in 4..8) {
            return@withContext Result.failure(IllegalArgumentException("PIN must be 4 to 8 digits."))
        }
        val model = LockModelType.fromName(lock.modelType)
        if (existingId == null) {
            val count = db.accessCodeDao().countCodesForLock(lock.id)
            if (count >= model.maxCodes) {
                return@withContext Result.failure(
                    IllegalArgumentException("${model.shortName} supports up to ${model.maxCodes} access codes.")
                )
            }
        }

        val currentPrefs = prefs.prefs.first()
        if (existingId == null && currentPrefs.connectionMode == AppConnectionMode.BRIDGE && currentPrefs.bridgeBaseUrl.isNotBlank()) {
            val api = BridgeClientFactory.create(currentPrefs.bridgeBaseUrl, currentPrefs.bridgeToken).getOrNull()
            if (api != null) {
                val res = runCatching { api.addAccessCode(lock.id, CreateCodeRequestDto(cleanName, cleanPin, enabled)) }
                if (res.isFailure) {
                    return@withContext Result.failure(IllegalStateException("Could not push code to bridge."))
                }
            }
        }

        val entity = AccessCodeEntity(
            id = existingId ?: "code_${UUID.randomUUID().toString().take(8)}",
            lockId = lock.id,
            name = cleanName,
            pin = cleanPin,
            scheduleType = scheduleType.name,
            daysOfWeekCsv = daysCsv,
            startTime = startTime,
            endTime = endTime,
            startDateMillis = startDateMillis,
            endDateMillis = endDateMillis,
            enabled = enabled,
            notifyOnUse = notifyOnUse,
            createdAt = System.currentTimeMillis(),
        )
        db.accessCodeDao().insertCode(entity)
        db.activityEventDao().insertEvent(
            ActivityEventEntity(
                id = UUID.randomUUID().toString(),
                homeId = lock.homeId,
                lockId = lock.id,
                lockName = lock.name,
                eventType = EventType.CODE_ADDED.name,
                message = if (existingId == null) {
                    "Added ${scheduleType.label.lowercase()} code '$cleanName'"
                } else {
                    "Updated access code '$cleanName'"
                },
                actor = "You",
                timestamp = System.currentTimeMillis(),
            )
        )
        Result.success(Unit)
    }

    suspend fun toggleCodeEnabled(code: AccessCodeEntity, lock: LockEntity) = withContext(Dispatchers.IO) {
        db.accessCodeDao().updateCode(code.copy(enabled = !code.enabled))
    }

    suspend fun deleteAccessCode(code: AccessCodeEntity, lock: LockEntity) = withContext(Dispatchers.IO) {
        db.accessCodeDao().deleteCode(code.id)
        db.activityEventDao().insertEvent(
            ActivityEventEntity(
                id = UUID.randomUUID().toString(),
                homeId = lock.homeId,
                lockId = lock.id,
                lockName = lock.name,
                eventType = EventType.CODE_DELETED.name,
                message = "Removed access code '${code.name}'",
                actor = "You",
                timestamp = System.currentTimeMillis(),
            )
        )
    }

    suspend fun addVirtualKey(
        homeId: String,
        recipientName: String,
        recipientEmail: String,
        role: VirtualKeyRole,
        lockScopeLabel: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (recipientName.isBlank() || !recipientEmail.contains("@")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid name and email address."))
        }
        db.virtualKeyDao().insertVirtualKey(
            VirtualKeyEntity(
                id = "vk_${UUID.randomUUID().toString().take(8)}",
                homeId = homeId,
                recipientName = recipientName.trim(),
                recipientEmail = recipientEmail.trim(),
                role = role.name,
                lockScopeLabel = lockScopeLabel.trim().ifBlank { "All locks" },
                status = "Local record • cloud invite unavailable",
                createdAt = System.currentTimeMillis(),
            )
        )
        Result.success(Unit)
    }

    suspend fun deleteVirtualKey(keyId: String) = withContext(Dispatchers.IO) {
        db.virtualKeyDao().deleteVirtualKey(keyId)
    }

    suspend fun addHome(name: String, addressLabel: String): HomeEntity = withContext(Dispatchers.IO) {
        val home = HomeEntity(
            id = "home_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            addressLabel = addressLabel.trim().ifBlank { "Custom address" },
        )
        db.homeDao().insertHome(home)
        prefs.setSelectedHomeId(home.id)
        home
    }

    suspend fun renameHome(home: HomeEntity, newName: String, newAddress: String) = withContext(Dispatchers.IO) {
        db.homeDao().updateHome(
            home.copy(
                name = newName.trim().ifBlank { home.name },
                addressLabel = newAddress.trim(),
            )
        )
    }

    suspend fun deleteHome(homeId: String) = withContext(Dispatchers.IO) {
        val existing = db.homeDao().observeHomes().first()
        if (existing.size <= 1) return@withContext
        db.homeDao().deleteHome(homeId)
        val next = existing.firstOrNull { it.id != homeId }
        if (next != null) {
            prefs.setSelectedHomeId(next.id)
        }
    }

    suspend fun clearEventsForHome(homeId: String) = withContext(Dispatchers.IO) {
        db.activityEventDao().clearEventsForHome(homeId)
    }
}
