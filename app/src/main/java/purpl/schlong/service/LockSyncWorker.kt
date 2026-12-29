package purpl.schlong.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import purpl.schlong.data.local.AppPreferences
import purpl.schlong.data.local.KeystoneDatabase
import purpl.schlong.data.remote.BridgeDebugLog
import purpl.schlong.data.repository.SmartLockRepository
import java.util.concurrent.TimeUnit

/**
 * Periodic fallback worker that catches up on missed bridge events via `GET /events`
 * if the live SSE monitor is paused by Doze, disabled, or reaches Android's FGS limit.
 */
class LockSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = AppPreferences(applicationContext)
        val repository = SmartLockRepository(KeystoneDatabase.getInstance(applicationContext), prefs)
        BridgeDebugLog.info("WRK", "Periodic catch-up sync started")
        return runCatching {
            repository.catchUpBridgeEvents(applicationContext)
            BridgeDebugLog.info("WRK", "Periodic catch-up sync completed")
            Result.success()
        }.getOrElse { err ->
            BridgeDebugLog.error("WRK", "${err.javaClass.simpleName}: ${err.message ?: "sync failed"}")
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "schlong_bridge_event_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<LockSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            if (!WorkManager.isInitialized()) return
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
