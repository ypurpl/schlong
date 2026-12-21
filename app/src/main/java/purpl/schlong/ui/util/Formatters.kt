package purpl.schlong.ui.util

import purpl.schlong.data.local.AccessCodeEntity
import purpl.schlong.data.model.ScheduleType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Formatters {
    fun relativeTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        val diff = (now - timestamp).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
        val hours = TimeUnit.MILLISECONDS.toHours(diff)
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        return when {
            minutes < 1 -> "Just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7 -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun eventTime(timestamp: Long): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestamp))

    fun shortDate(timestamp: Long): String =
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))

    fun dayBucket(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        val calNow = Calendar.getInstance().apply { timeInMillis = now }
        val calTarget = Calendar.getInstance().apply { timeInMillis = timestamp }
        val sameYear = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR)
        val dayDiff = calNow.get(Calendar.DAY_OF_YEAR) - calTarget.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff == 0 -> "Today"
            sameYear && dayDiff == 1 -> "Yesterday"
            else -> SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun autoLockLabel(seconds: Int): String = when (seconds) {
        0 -> "Off"
        15 -> "15 sec"
        30 -> "30 sec"
        60 -> "1 min"
        120 -> "2 min"
        240 -> "4 min"
        else -> "${seconds}s"
    }

    fun signalQuality(dbm: Int): String = when {
        dbm >= -60 -> "Strong"
        dbm >= -70 -> "Good"
        dbm >= -80 -> "Fair"
        else -> "Weak"
    }

    fun scheduleSummary(code: AccessCodeEntity): String = when (ScheduleType.fromName(code.scheduleType)) {
        ScheduleType.ALWAYS -> "Always active"
        ScheduleType.RECURRING -> {
            val days = code.daysOfWeekCsv.split(",")
                .filter { it.isNotBlank() }
                .joinToString(", ") { it.take(3).lowercase().replaceFirstChar(Char::titlecase) }
            val dayPart = days.ifBlank { "Selected days" }
            "$dayPart • ${code.startTime}–${code.endTime}"
        }
        ScheduleType.TEMPORARY -> {
            val start = code.startDateMillis?.let { shortDate(it) } ?: "Now"
            val end = code.endDateMillis?.let { shortDate(it) } ?: "Open"
            "$start – $end"
        }
    }
}
