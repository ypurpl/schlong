package purpl.schlong.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import purpl.schlong.MainActivity
import purpl.schlong.R
import purpl.schlong.data.local.UserPrefs
import purpl.schlong.data.remote.RemoteBridgeEventDto

object LockNotificationHelper {
    const val CHANNEL_LOCK_STATE = "lock_state_alerts"
    const val CHANNEL_CODE_USED = "access_code_alerts"
    const val CHANNEL_LOW_BATTERY = "battery_alerts"
    const val CHANNEL_SECURITY = "security_alerts"
    const val CHANNEL_MONITOR_STATUS = "monitor_status"

    const val MONITOR_NOTIFICATION_ID = 9001
    const val EXTRA_OPEN_LOCK_ID = "open_lock_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_LOCK_STATE,
                "Lock & unlock alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Alerts when a door is locked or unlocked."
            },
            NotificationChannel(
                CHANNEL_CODE_USED,
                "Access code usage",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Alerts when a keypad PIN is used to unlock a door."
            },
            NotificationChannel(
                CHANNEL_LOW_BATTERY,
                "Low battery warnings",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Alerts when a lock battery drops to 20% or below."
            },
            NotificationChannel(
                CHANNEL_SECURITY,
                "Alarms & jams",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "High-priority alerts for jammed deadbolts, tampers, or lockouts."
            },
            NotificationChannel(
                CHANNEL_MONITOR_STATUS,
                "Live monitoring status",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Quiet status indicator while streaming live updates from your bridge."
                setShowBadge(false)
            },
        )
        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun buildMonitorNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(context, CHANNEL_MONITOR_STATUS)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle("Schlong live monitor")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun postBridgeEventNotification(
        context: Context,
        event: RemoteBridgeEventDto,
        prefs: UserPrefs,
    ) {
        if (!hasNotificationPermission(context)) return
        val normalizedType = event.event_type.lowercase()
        val (allowed, channelId, title, priority) = when (normalizedType) {
            "alarm", "jammed", "lockout" -> Quad(
                prefs.notifyAlarm,
                CHANNEL_SECURITY,
                "${event.lock_name} alert",
                NotificationCompat.PRIORITY_HIGH,
            )
            "code_used" -> Quad(
                prefs.notifyCodeUsed,
                CHANNEL_CODE_USED,
                "${event.lock_name} unlocked with code",
                NotificationCompat.PRIORITY_DEFAULT,
            )
            "low_battery" -> Quad(
                prefs.notifyLowBattery,
                CHANNEL_LOW_BATTERY,
                "Low battery · ${event.lock_name}",
                NotificationCompat.PRIORITY_DEFAULT,
            )
            "locked" -> Quad(
                prefs.notifyLockUnlock,
                CHANNEL_LOCK_STATE,
                "${event.lock_name} locked",
                NotificationCompat.PRIORITY_HIGH,
            )
            "unlocked" -> Quad(
                prefs.notifyLockUnlock,
                CHANNEL_LOCK_STATE,
                "${event.lock_name} unlocked",
                NotificationCompat.PRIORITY_HIGH,
            )
            else -> return
        }
        if (!allowed) return

        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_LOCK_ID, event.lock_id)
        }
        val requestCode = (event.id % Int.MAX_VALUE).toInt()
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val body = buildString {
            append(event.message)
            val actor = event.actor?.takeIf { it.isNotBlank() && it != "System" }
            if (actor != null && !event.message.contains(actor, ignoreCase = true)) {
                append(" · $actor")
            }
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setCategory(
                if (normalizedType == "alarm" || normalizedType == "jammed") {
                    NotificationCompat.CATEGORY_ALARM
                } else {
                    NotificationCompat.CATEGORY_STATUS
                }
            )
            .setAutoCancel(true)
            .setWhen(event.timestamp)
            .setShowWhen(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode.coerceAtLeast(100), notification)
        }
    }

    fun postTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            7777,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_LOCK_STATE)
            .setSmallIcon(R.drawable.ic_stat_lock)
            .setContentTitle("Notifications are working")
            .setContentText("You'll get instant alerts here whenever a lock changes state.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(7777, notification)
        }.isSuccess
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
