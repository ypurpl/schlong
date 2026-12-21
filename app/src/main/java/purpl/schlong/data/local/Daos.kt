package purpl.schlong.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HomeDao {
    @Query("SELECT * FROM homes ORDER BY createdAt ASC")
    fun observeHomes(): Flow<List<HomeEntity>>

    @Query("SELECT COUNT(*) FROM homes")
    suspend fun countHomes(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHome(home: HomeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHomes(homes: List<HomeEntity>)

    @Update
    suspend fun updateHome(home: HomeEntity)

    @Query("DELETE FROM homes WHERE id = :homeId")
    suspend fun deleteHome(homeId: String)
}

@Dao
interface LockDao {
    @Query("SELECT * FROM locks WHERE homeId = :homeId ORDER BY isFavorite DESC, room ASC, name ASC")
    fun observeLocksByHome(homeId: String): Flow<List<LockEntity>>

    @Query("SELECT * FROM locks ORDER BY room ASC, name ASC")
    fun observeAllLocks(): Flow<List<LockEntity>>

    @Query("SELECT * FROM locks WHERE id = :lockId LIMIT 1")
    suspend fun getLockById(lockId: String): LockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLock(lock: LockEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocks(locks: List<LockEntity>)

    @Update
    suspend fun updateLock(lock: LockEntity)

    @Query("DELETE FROM locks WHERE id = :lockId")
    suspend fun deleteLock(lockId: String)
}

@Dao
interface AccessCodeDao {
    @Query(
        """
        SELECT ac.* FROM access_codes ac
        INNER JOIN locks l ON ac.lockId = l.id
        WHERE l.homeId = :homeId
        ORDER BY ac.createdAt DESC
        """
    )
    fun observeCodesByHome(homeId: String): Flow<List<AccessCodeEntity>>

    @Query("SELECT * FROM access_codes WHERE lockId = :lockId ORDER BY createdAt DESC")
    fun observeCodesByLock(lockId: String): Flow<List<AccessCodeEntity>>

    @Query("SELECT COUNT(*) FROM access_codes WHERE lockId = :lockId")
    suspend fun countCodesForLock(lockId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCode(code: AccessCodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCodes(codes: List<AccessCodeEntity>)

    @Update
    suspend fun updateCode(code: AccessCodeEntity)

    @Query("DELETE FROM access_codes WHERE id = :codeId")
    suspend fun deleteCode(codeId: String)
}

@Dao
interface VirtualKeyDao {
    @Query("SELECT * FROM virtual_keys WHERE homeId = :homeId ORDER BY createdAt DESC")
    fun observeVirtualKeysByHome(homeId: String): Flow<List<VirtualKeyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVirtualKey(key: VirtualKeyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVirtualKeys(keys: List<VirtualKeyEntity>)

    @Query("DELETE FROM virtual_keys WHERE id = :keyId")
    suspend fun deleteVirtualKey(keyId: String)
}

@Dao
interface ActivityEventDao {
    @Query("SELECT * FROM activity_events WHERE homeId = :homeId ORDER BY timestamp DESC LIMIT 200")
    fun observeEventsByHome(homeId: String): Flow<List<ActivityEventEntity>>

    @Query("SELECT * FROM activity_events WHERE lockId = :lockId ORDER BY timestamp DESC LIMIT 100")
    fun observeEventsByLock(lockId: String): Flow<List<ActivityEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: ActivityEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvents(events: List<ActivityEventEntity>)

    @Query("DELETE FROM activity_events WHERE homeId = :homeId")
    suspend fun clearEventsForHome(homeId: String)
}
