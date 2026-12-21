package purpl.schlong.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "homes")
data class HomeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val addressLabel: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "locks",
    foreignKeys = [
        ForeignKey(
            entity = HomeEntity::class,
            parentColumns = ["id"],
            childColumns = ["homeId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("homeId")],
)
data class LockEntity(
    @PrimaryKey val id: String,
    val homeId: String,
    val name: String,
    val room: String,
    val modelType: String,
    val lockState: String,
    val batteryPercent: Int,
    val signalDbm: Int,
    val isFavorite: Boolean,
    val autoLockSeconds: Int,
    val lockAndLeaveEnabled: Boolean,
    val beeperEnabled: Boolean,
    val alarmMode: String,
    val alarmSensitivity: Int,
    val notifyOnLockUnlock: Boolean,
    val notifyOnCodeUsed: Boolean,
    val notifyOnLowBattery: Boolean,
    val firmwareVersion: String,
    val serialNumber: String,
    val lastChangedAt: Long,
    val lastChangedBy: String,
)

@Entity(
    tableName = "access_codes",
    foreignKeys = [
        ForeignKey(
            entity = LockEntity::class,
            parentColumns = ["id"],
            childColumns = ["lockId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("lockId")],
)
data class AccessCodeEntity(
    @PrimaryKey val id: String,
    val lockId: String,
    val name: String,
    val pin: String,
    val scheduleType: String,
    val daysOfWeekCsv: String,
    val startTime: String,
    val endTime: String,
    val startDateMillis: Long?,
    val endDateMillis: Long?,
    val enabled: Boolean,
    val notifyOnUse: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long? = null,
)

@Entity(
    tableName = "virtual_keys",
    foreignKeys = [
        ForeignKey(
            entity = HomeEntity::class,
            parentColumns = ["id"],
            childColumns = ["homeId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("homeId")],
)
data class VirtualKeyEntity(
    @PrimaryKey val id: String,
    val homeId: String,
    val recipientName: String,
    val recipientEmail: String,
    val role: String,
    val lockScopeLabel: String,
    val status: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "activity_events",
    foreignKeys = [
        ForeignKey(
            entity = HomeEntity::class,
            parentColumns = ["id"],
            childColumns = ["homeId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("homeId"), Index("lockId")],
)
data class ActivityEventEntity(
    @PrimaryKey val id: String,
    val homeId: String,
    val lockId: String,
    val lockName: String,
    val eventType: String,
    val message: String,
    val actor: String,
    val timestamp: Long,
)
