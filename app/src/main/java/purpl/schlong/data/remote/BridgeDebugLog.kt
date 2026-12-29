package purpl.schlong.data.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class DebugLogLevel(val label: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERR"),
}

data class BridgeDebugLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: DebugLogLevel,
    val source: String,
    val message: String,
) {
    fun formatLine(): String {
        val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val time = formatter.format(Date(timestampMillis))
        return "$time [${level.label}] $source: $message"
    }
}

/**
 * In-memory ring buffer of sanitized background monitor and bridge stream diagnostics
 * displayed inside Settings -> Debug & sandbox. Never stores bearer tokens or PINs.
 */
object BridgeDebugLog {
    private const val MAX_ENTRIES = 100
    private const val MAX_MESSAGE_LENGTH = 300
    private val nextId = AtomicLong(1L)
    private val bearerRegex = Regex("(?i)Bearer\\s+\\S+")

    private val _entries = MutableStateFlow<List<BridgeDebugLogEntry>>(emptyList())
    val entries: StateFlow<List<BridgeDebugLogEntry>> = _entries.asStateFlow()

    fun info(source: String, message: String) = append(DebugLogLevel.INFO, source, message)

    fun warn(source: String, message: String) = append(DebugLogLevel.WARN, source, message)

    fun error(source: String, message: String) = append(DebugLogLevel.ERROR, source, message)

    fun clear() {
        _entries.value = emptyList()
    }

    fun formatAll(): String {
        val snapshot = _entries.value
        if (snapshot.isEmpty()) return ""
        return snapshot.joinToString("\n") { it.formatLine() }
    }

    private fun append(level: DebugLogLevel, source: String, message: String) {
        val sanitized = message
            .replace(bearerRegex, "Bearer ***")
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .take(MAX_MESSAGE_LENGTH)
            .ifEmpty { "(empty)" }

        val entry = BridgeDebugLogEntry(
            id = nextId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            level = level,
            source = source.take(8),
            message = sanitized,
        )

        _entries.update { current ->
            val updated = ArrayList<BridgeDebugLogEntry>(minOf(current.size + 1, MAX_ENTRIES))
            updated.add(entry)
            val copyCount = minOf(current.size, MAX_ENTRIES - 1)
            for (i in 0 until copyCount) {
                updated.add(current[i])
            }
            updated
        }
    }
}
