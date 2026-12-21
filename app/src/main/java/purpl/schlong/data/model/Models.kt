package purpl.schlong.data.model

enum class LockModelType(
    val displayName: String,
    val shortName: String,
    val maxCodes: Int,
    val connectionType: ConnectionType,
    val supportsAlarm: Boolean,
    val supportsOfficialApi: Boolean,
    val supportsPyschlage: Boolean,
    val supportsBleLocal: Boolean,
) {
    ENCODE_PLUS(
        displayName = "Encode Plus WiFi Deadbolt",
        shortName = "Encode Plus",
        maxCodes = 100,
        connectionType = ConnectionType.WIFI,
        supportsAlarm = true,
        supportsOfficialApi = true,
        supportsPyschlage = true,
        supportsBleLocal = false,
    ),
    ENCODE_DEADBOLT(
        displayName = "Encode Smart WiFi Deadbolt",
        shortName = "Encode",
        maxCodes = 250,
        connectionType = ConnectionType.WIFI,
        supportsAlarm = true,
        supportsOfficialApi = true,
        supportsPyschlage = true,
        supportsBleLocal = false,
    ),
    ENCODE_LEVER(
        displayName = "Encode Smart WiFi Lever",
        shortName = "Encode Lever",
        maxCodes = 250,
        connectionType = ConnectionType.WIFI,
        supportsAlarm = true,
        supportsOfficialApi = true,
        supportsPyschlage = true,
        supportsBleLocal = false,
    ),
    SENSE_PRO(
        displayName = "Sense Pro Smart Deadbolt",
        shortName = "Sense Pro",
        maxCodes = 250,
        connectionType = ConnectionType.WIFI,
        supportsAlarm = true,
        supportsOfficialApi = false,
        supportsPyschlage = true,
        supportsBleLocal = true,
    ),
    ARRIVE(
        displayName = "Arrive Smart WiFi Deadbolt",
        shortName = "Arrive",
        maxCodes = 250,
        connectionType = ConnectionType.WIFI,
        supportsAlarm = false,
        supportsOfficialApi = false,
        supportsPyschlage = false,
        supportsBleLocal = false,
    ),
    SENSE_BLE(
        displayName = "Sense Smart Deadbolt (BLE)",
        shortName = "Sense BLE",
        maxCodes = 30,
        connectionType = ConnectionType.BLE,
        supportsAlarm = true,
        supportsOfficialApi = false,
        supportsPyschlage = false,
        supportsBleLocal = true,
    );

    companion object {
        fun fromName(name: String): LockModelType =
            entries.firstOrNull { it.name == name } ?: ENCODE_DEADBOLT
    }
}

enum class ConnectionType(val label: String) {
    WIFI("Wi-Fi"),
    BLE("Bluetooth"),
    WIFI_ADAPTER("Wi-Fi Adapter"),
}

enum class LockState(val label: String) {
    LOCKED("Locked"),
    UNLOCKED("Unlocked"),
    LOCKING("Locking…"),
    UNLOCKING("Unlocking…"),
    JAMMED("Jammed"),
    OFFLINE("Offline");

    companion object {
        fun fromName(name: String): LockState =
            entries.firstOrNull { it.name == name } ?: LOCKED
    }
}

enum class ScheduleType(val label: String) {
    ALWAYS("Always"),
    RECURRING("Recurring"),
    TEMPORARY("Temporary");

    companion object {
        fun fromName(name: String): ScheduleType =
            entries.firstOrNull { it.name == name } ?: ALWAYS
    }
}

enum class AlarmMode(val label: String, val description: String) {
    OFF("Off", "Built-in disturbance alarm disabled"),
    ACTIVITY("Activity", "Alerts when the door opens or closes"),
    TAMPER("Tamper", "Alerts on handle or lock tampering"),
    FORCED_ENTRY("Forced Entry", "Loud siren on strong physical impact");

    companion object {
        fun fromName(name: String): AlarmMode =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

enum class EventType(val label: String) {
    LOCKED("Locked"),
    UNLOCKED("Unlocked"),
    CODE_USED("Code used"),
    CODE_ADDED("Code added"),
    CODE_DELETED("Code removed"),
    LOW_BATTERY("Low battery"),
    ALARM("Alarm alert"),
    LOCKOUT("Keypad lockout"),
    SETTINGS_CHANGED("Settings");

    companion object {
        fun fromName(name: String): EventType =
            entries.firstOrNull { it.name == name } ?: LOCKED
    }
}

enum class VirtualKeyRole(val label: String, val description: String) {
    ADMIN("Admin", "Full access: lock, unlock, manage codes & settings"),
    GUEST("Guest", "Lock and unlock access only");

    companion object {
        fun fromName(name: String): VirtualKeyRole =
            entries.firstOrNull { it.name == name } ?: GUEST
    }
}

enum class AppConnectionMode(val label: String) {
    DEMO("Demo"),
    BRIDGE("Live");

    companion object {
        fun fromName(name: String): AppConnectionMode =
            entries.firstOrNull { it.name == name } ?: DEMO
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromName(name: String): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}
