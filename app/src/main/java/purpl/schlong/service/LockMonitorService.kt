package purpl.schlong.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import purpl.schlong.data.local.AppPreferences
import purpl.schlong.data.local.KeystoneDatabase
import purpl.schlong.data.model.AppConnectionMode
import purpl.schlong.data.remote.BridgeDebugLog
import purpl.schlong.data.remote.BridgeEventStreamClient
import purpl.schlong.data.repository.SmartLockRepository
import purpl.schlong.notifications.LockNotificationHelper

/**
 * Foreground dataSync service that maintains an authenticated HTTPS Server-Sent Events
 * stream to `schlong-bridge` (`/events/stream`) so lock state changes trigger instant
 * local notifications without relying on third-party push servers.
 */
class LockMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streamClient = BridgeEventStreamClient()
    private var streamJob: Job? = null

    private lateinit var prefs: AppPreferences
    private lateinit var repository: SmartLockRepository

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(applicationContext)
        repository = SmartLockRepository(KeystoneDatabase.getInstance(applicationContext), prefs)
        startInForeground("Connecting to Schlong Bridge…")
        BridgeDebugLog.info("SVC", "Live monitor service started")
        observeConfigAndStream()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS runtime cap — stop cleanly and let WorkManager continue.
        BridgeDebugLog.warn("SVC", "Foreground service timeout reached; stopping cleanly")
        stopSelf()
    }

    override fun onDestroy() {
        BridgeDebugLog.info("SVC", "Live monitor service stopped")
        streamJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(statusText: String) {
        val notification = LockNotificationHelper.buildMonitorNotification(applicationContext, statusText)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            LockNotificationHelper.MONITOR_NOTIFICATION_ID,
            notification,
            fgsType,
        )
    }

    private fun updateStatusNotification(statusText: String) {
        if (!LockNotificationHelper.hasNotificationPermission(applicationContext)) return
        val notification = LockNotificationHelper.buildMonitorNotification(applicationContext, statusText)
        runCatching {
            NotificationManagerCompat.from(applicationContext)
                .notify(LockNotificationHelper.MONITOR_NOTIFICATION_ID, notification)
        }
    }

    private fun observeConfigAndStream() {
        serviceScope.launch {
            prefs.prefs
                .map {
                    Triple(
                        it.connectionMode == AppConnectionMode.BRIDGE && it.liveMonitoringEnabled,
                        it.bridgeBaseUrl.trim(),
                        it.bridgeToken.trim(),
                    )
                }
                .distinctUntilChanged()
                .collect { (enabled, baseUrl, token) ->
                    streamJob?.cancel()
                    if (!enabled || baseUrl.isBlank() || token.isBlank()) {
                        BridgeDebugLog.info("SVC", "Monitoring disabled or bridge config incomplete; stopping")
                        stopSelf()
                        return@collect
                    }

                    val lastEventId = java.util.concurrent.atomic.AtomicLong(repository.getLastSeenEventId())
                    streamJob = serviceScope.launch {
                        streamClient.streamEvents(
                            baseUrl = baseUrl,
                            bearerToken = token,
                            initialSinceId = { lastEventId.get() },
                            onStatus = { _, message -> updateStatusNotification(message) },
                            onEvent = { event ->
                                val result = repository.processBridgeEvent(event)
                                if (event.id > lastEventId.get()) lastEventId.set(event.id)
                                if (result != null) {
                                    LockNotificationHelper.postBridgeEventNotification(
                                        context = applicationContext,
                                        event = event,
                                        prefs = result,
                                    )
                                }
                            },
                        )
                    }
                }
        }
    }

    companion object {
        const val ACTION_STOP = "purpl.schlong.action.STOP_MONITOR"

        fun syncServiceState(
            context: Context,
            shouldRun: Boolean,
        ) {
            if (!shouldRun || !LockNotificationHelper.hasNotificationPermission(context)) {
                runCatching { context.stopService(Intent(context, LockMonitorService::class.java)) }
                return
            }
            val intent = Intent(context, LockMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
