package purpl.schlong.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import purpl.schlong.data.model.AlarmMode
import purpl.schlong.data.model.EventType
import purpl.schlong.data.model.LockModelType
import purpl.schlong.data.model.LockState
import purpl.schlong.data.model.ScheduleType
import purpl.schlong.data.model.VirtualKeyRole
import java.util.concurrent.TimeUnit

@Database(
    entities = [
        HomeEntity::class,
        LockEntity::class,
        AccessCodeEntity::class,
        VirtualKeyEntity::class,
        ActivityEventEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class KeystoneDatabase : RoomDatabase() {
    abstract fun homeDao(): HomeDao
    abstract fun lockDao(): LockDao
    abstract fun accessCodeDao(): AccessCodeDao
    abstract fun virtualKeyDao(): VirtualKeyDao
    abstract fun activityEventDao(): ActivityEventDao

    companion object {
        @Volatile
        private var INSTANCE: KeystoneDatabase? = null

        fun getInstance(context: Context): KeystoneDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KeystoneDatabase::class.java,
                    "keystone_locks.db",
                ).build().also { INSTANCE = it }
            }
    }
}

object DemoSeedData {
    suspend fun ensureDefaultHome(db: KeystoneDatabase) {
        if (db.homeDao().countHomes() > 0) return
        db.homeDao().insertHome(
            HomeEntity(
                id = "home_default",
                name = "My Home",
                addressLabel = "Connected via Live Bridge",
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun clearAndEnsureDefault(db: KeystoneDatabase) {
        db.clearAllTables()
        ensureDefaultHome(db)
    }

    suspend fun seedDemoHomes(db: KeystoneDatabase) {
        val now = System.currentTimeMillis()
        val min = TimeUnit.MINUTES.toMillis(1)
        val hr = TimeUnit.HOURS.toMillis(1)
        val day = TimeUnit.DAYS.toMillis(1)

        val homes = listOf(
            HomeEntity(
                id = "home_main",
                name = "Main House",
                addressLabel = "428 Maplecrest Ave",
                createdAt = now - 30 * day,
            ),
            HomeEntity(
                id = "home_cabin",
                name = "Lake Cabin",
                addressLabel = "19 Pine Ridge Rd",
                createdAt = now - 10 * day,
            ),
        )

        val locks = listOf(
            LockEntity(
                id = "lock_front",
                homeId = "home_main",
                name = "Front Door",
                room = "Entryway",
                modelType = LockModelType.ENCODE_PLUS.name,
                lockState = LockState.LOCKED.name,
                batteryPercent = 84,
                signalDbm = -54,
                isFavorite = true,
                autoLockSeconds = 60,
                lockAndLeaveEnabled = true,
                beeperEnabled = true,
                alarmMode = AlarmMode.TAMPER.name,
                alarmSensitivity = 3,
                notifyOnLockUnlock = true,
                notifyOnCodeUsed = true,
                notifyOnLowBattery = true,
                firmwareVersion = "4.2.18",
                serialNumber = "SCH-EP-99421",
                lastChangedAt = now - 24 * min,
                lastChangedBy = "Auto-lock",
            ),
            LockEntity(
                id = "lock_garage",
                homeId = "home_main",
                name = "Garage Entry",
                room = "Garage",
                modelType = LockModelType.ENCODE_DEADBOLT.name,
                lockState = LockState.UNLOCKED.name,
                batteryPercent = 62,
                signalDbm = -63,
                isFavorite = true,
                autoLockSeconds = 240,
                lockAndLeaveEnabled = true,
                beeperEnabled = true,
                alarmMode = AlarmMode.ACTIVITY.name,
                alarmSensitivity = 2,
                notifyOnLockUnlock = true,
                notifyOnCodeUsed = true,
                notifyOnLowBattery = true,
                firmwareVersion = "4.1.05",
                serialNumber = "SCH-EN-77103",
                lastChangedAt = now - 6 * min,
                lastChangedBy = "Maya (PIN)",
            ),
            LockEntity(
                id = "lock_patio",
                homeId = "home_main",
                name = "Back Patio",
                room = "Backyard",
                modelType = LockModelType.ENCODE_LEVER.name,
                lockState = LockState.LOCKED.name,
                batteryPercent = 18,
                signalDbm = -71,
                isFavorite = true,
                autoLockSeconds = 30,
                lockAndLeaveEnabled = false,
                beeperEnabled = false,
                alarmMode = AlarmMode.OFF.name,
                alarmSensitivity = 3,
                notifyOnLockUnlock = false,
                notifyOnCodeUsed = true,
                notifyOnLowBattery = true,
                firmwareVersion = "3.9.42",
                serialNumber = "SCH-EL-51284",
                lastChangedAt = now - 3 * hr,
                lastChangedBy = "Alex",
            ),
            LockEntity(
                id = "lock_side",
                homeId = "home_main",
                name = "Side Gate",
                room = "Side Entry",
                modelType = LockModelType.ARRIVE.name,
                lockState = LockState.LOCKED.name,
                batteryPercent = 91,
                signalDbm = -68,
                isFavorite = true,
                autoLockSeconds = 0,
                lockAndLeaveEnabled = true,
                beeperEnabled = true,
                alarmMode = AlarmMode.OFF.name,
                alarmSensitivity = 1,
                notifyOnLockUnlock = false,
                notifyOnCodeUsed = true,
                notifyOnLowBattery = true,
                firmwareVersion = "2.4.11",
                serialNumber = "SCH-AR-30119",
                lastChangedAt = now - 19 * hr,
                lastChangedBy = "Manual",
            ),
            LockEntity(
                id = "lock_cabin_front",
                homeId = "home_cabin",
                name = "Cabin Front",
                room = "Entryway",
                modelType = LockModelType.SENSE_PRO.name,
                lockState = LockState.LOCKED.name,
                batteryPercent = 76,
                signalDbm = -59,
                isFavorite = true,
                autoLockSeconds = 60,
                lockAndLeaveEnabled = true,
                beeperEnabled = true,
                alarmMode = AlarmMode.FORCED_ENTRY.name,
                alarmSensitivity = 4,
                notifyOnLockUnlock = true,
                notifyOnCodeUsed = true,
                notifyOnLowBattery = true,
                firmwareVersion = "5.0.2",
                serialNumber = "SCH-SP-11028",
                lastChangedAt = now - 2 * day,
                lastChangedBy = "Remote app",
            ),
            LockEntity(
                id = "lock_boathouse",
                homeId = "home_cabin",
                name = "Boathouse",
                room = "Dock",
                modelType = LockModelType.SENSE_BLE.name,
                lockState = LockState.LOCKED.name,
                batteryPercent = 47,
                signalDbm = -76,
                isFavorite = true,
                autoLockSeconds = 120,
                lockAndLeaveEnabled = false,
                beeperEnabled = true,
                alarmMode = AlarmMode.TAMPER.name,
                alarmSensitivity = 3,
                notifyOnLockUnlock = false,
                notifyOnCodeUsed = false,
                notifyOnLowBattery = true,
                firmwareVersion = "1.14.9",
                serialNumber = "SCH-SE-44820",
                lastChangedAt = now - 5 * day,
                lastChangedBy = "Bluetooth",
            ),
        )

        val codes = listOf(
            AccessCodeEntity(
                id = "code_family",
                lockId = "lock_front",
                name = "Family Master",
                pin = "4821",
                scheduleType = ScheduleType.ALWAYS.name,
                daysOfWeekCsv = "MON,TUE,WED,THU,FRI,SAT,SUN",
                startTime = "00:00",
                endTime = "23:59",
                startDateMillis = null,
                endDateMillis = null,
                enabled = true,
                notifyOnUse = false,
                createdAt = now - 25 * day,
                lastUsedAt = now - 2 * hr,
            ),
            AccessCodeEntity(
                id = "code_maya",
                lockId = "lock_garage",
                name = "Maya",
                pin = "7390",
                scheduleType = ScheduleType.ALWAYS.name,
                daysOfWeekCsv = "MON,TUE,WED,THU,FRI,SAT,SUN",
                startTime = "00:00",
                endTime = "23:59",
                startDateMillis = null,
                endDateMillis = null,
                enabled = true,
                notifyOnUse = true,
                createdAt = now - 20 * day,
                lastUsedAt = now - 6 * min,
            ),
            AccessCodeEntity(
                id = "code_cleaner",
                lockId = "lock_front",
                name = "Housekeeping",
                pin = "6152",
                scheduleType = ScheduleType.RECURRING.name,
                daysOfWeekCsv = "TUE,THU",
                startTime = "09:00",
                endTime = "14:00",
                startDateMillis = null,
                endDateMillis = null,
                enabled = true,
                notifyOnUse = true,
                createdAt = now - 14 * day,
                lastUsedAt = now - 2 * day,
            ),
            AccessCodeEntity(
                id = "code_walker",
                lockId = "lock_patio",
                name = "Dog Walker",
                pin = "2948",
                scheduleType = ScheduleType.RECURRING.name,
                daysOfWeekCsv = "MON,WED,FRI",
                startTime = "11:30",
                endTime = "13:30",
                startDateMillis = null,
                endDateMillis = null,
                enabled = true,
                notifyOnUse = true,
                createdAt = now - 12 * day,
                lastUsedAt = now - 1 * day,
            ),
            AccessCodeEntity(
                id = "code_contractor",
                lockId = "lock_side",
                name = "Plumber Visit",
                pin = "804319",
                scheduleType = ScheduleType.TEMPORARY.name,
                daysOfWeekCsv = "",
                startTime = "08:00",
                endTime = "17:00",
                startDateMillis = now - 1 * day,
                endDateMillis = now + 2 * day,
                enabled = true,
                notifyOnUse = true,
                createdAt = now - 1 * day,
                lastUsedAt = null,
            ),
            AccessCodeEntity(
                id = "code_cabin_guest",
                lockId = "lock_cabin_front",
                name = "Weekend Guests",
                pin = "5520",
                scheduleType = ScheduleType.TEMPORARY.name,
                daysOfWeekCsv = "",
                startTime = "15:00",
                endTime = "11:00",
                startDateMillis = now + 2 * day,
                endDateMillis = now + 5 * day,
                enabled = true,
                notifyOnUse = true,
                createdAt = now - 3 * day,
                lastUsedAt = null,
            ),
            AccessCodeEntity(
                id = "code_boathouse",
                lockId = "lock_boathouse",
                name = "Dock Caretaker",
                pin = "3318",
                scheduleType = ScheduleType.RECURRING.name,
                daysOfWeekCsv = "SAT",
                startTime = "08:00",
                endTime = "12:00",
                startDateMillis = null,
                endDateMillis = null,
                enabled = false,
                notifyOnUse = false,
                createdAt = now - 9 * day,
                lastUsedAt = now - 8 * day,
            ),
        )

        val virtualKeys = listOf(
            VirtualKeyEntity(
                id = "vk_1",
                homeId = "home_main",
                recipientName = "Jordan Rivera",
                recipientEmail = "jordan@example.com",
                role = VirtualKeyRole.ADMIN.name,
                lockScopeLabel = "All 4 locks",
                status = "Active (tracked locally)",
                createdAt = now - 22 * day,
            ),
            VirtualKeyEntity(
                id = "vk_2",
                homeId = "home_main",
                recipientName = "Sam Chen",
                recipientEmail = "sam.c@example.com",
                role = VirtualKeyRole.GUEST.name,
                lockScopeLabel = "Front Door, Garage Entry",
                status = "Pending invite",
                createdAt = now - 2 * day,
            ),
        )

        val events = listOf(
            ActivityEventEntity(
                id = "evt_1",
                homeId = "home_main",
                lockId = "lock_garage",
                lockName = "Garage Entry",
                eventType = EventType.CODE_USED.name,
                message = "Unlocked with access code 'Maya'",
                actor = "Maya",
                timestamp = now - 6 * min,
            ),
            ActivityEventEntity(
                id = "evt_2",
                homeId = "home_main",
                lockId = "lock_front",
                lockName = "Front Door",
                eventType = EventType.LOCKED.name,
                message = "Automatically locked after 1 min",
                actor = "Auto-lock",
                timestamp = now - 24 * min,
            ),
            ActivityEventEntity(
                id = "evt_3",
                homeId = "home_main",
                lockId = "lock_front",
                lockName = "Front Door",
                eventType = EventType.UNLOCKED.name,
                message = "Unlocked remotely via Schlong",
                actor = "You",
                timestamp = now - 26 * min,
            ),
            ActivityEventEntity(
                id = "evt_4",
                homeId = "home_main",
                lockId = "lock_patio",
                lockName = "Back Patio",
                eventType = EventType.LOW_BATTERY.name,
                message = "Battery down to 18% — replace 4× AA cells soon",
                actor = "System",
                timestamp = now - 2 * hr,
            ),
            ActivityEventEntity(
                id = "evt_5",
                homeId = "home_main",
                lockId = "lock_patio",
                lockName = "Back Patio",
                eventType = EventType.LOCKED.name,
                message = "Locked with thumbturn from inside",
                actor = "Manual",
                timestamp = now - 3 * hr,
            ),
            ActivityEventEntity(
                id = "evt_6",
                homeId = "home_main",
                lockId = "lock_side",
                lockName = "Side Gate",
                eventType = EventType.CODE_ADDED.name,
                message = "Created temporary code 'Plumber Visit'",
                actor = "You",
                timestamp = now - 22 * hr,
            ),
            ActivityEventEntity(
                id = "evt_7",
                homeId = "home_main",
                lockId = "lock_front",
                lockName = "Front Door",
                eventType = EventType.ALARM.name,
                message = "Tamper sensor triggered briefly — resolved",
                actor = "Built-in Alarm",
                timestamp = now - 2 * day - 4 * hr,
            ),
            ActivityEventEntity(
                id = "evt_8",
                homeId = "home_main",
                lockId = "lock_front",
                lockName = "Front Door",
                eventType = EventType.CODE_USED.name,
                message = "Unlocked with recurring code 'Housekeeping'",
                actor = "Housekeeping",
                timestamp = now - 2 * day - 8 * hr,
            ),
            ActivityEventEntity(
                id = "evt_9",
                homeId = "home_cabin",
                lockId = "lock_cabin_front",
                lockName = "Cabin Front",
                eventType = EventType.LOCKED.name,
                message = "Locked remotely via Schlong",
                actor = "You",
                timestamp = now - 2 * day,
            ),
            ActivityEventEntity(
                id = "evt_10",
                homeId = "home_cabin",
                lockId = "lock_boathouse",
                lockName = "Boathouse",
                eventType = EventType.LOCKED.name,
                message = "Locked over Bluetooth LE",
                actor = "Bluetooth",
                timestamp = now - 5 * day,
            ),
        )

        db.homeDao().insertHomes(homes)
        db.lockDao().insertLocks(locks)
        db.accessCodeDao().insertCodes(codes)
        db.virtualKeyDao().insertVirtualKeys(virtualKeys)
        db.activityEventDao().insertEvents(events)
    }
}
