package purpl.schlong.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import purpl.schlong.data.model.AppConnectionMode
import purpl.schlong.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "keystone_prefs")

data class UserPrefs(
    val selectedHomeId: String = "home_default",
    val connectionMode: AppConnectionMode = AppConnectionMode.BRIDGE,
    val bridgeBaseUrl: String = "",
    val bridgeToken: String = "",
    val notifyLockUnlock: Boolean = true,
    val notifyCodeUsed: Boolean = true,
    val notifyLowBattery: Boolean = true,
    val notifyAlarm: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val hapticFeedback: Boolean = true,
    val debugDemoEnabled: Boolean = false,
    val liveMonitoringEnabled: Boolean = true,
    val lastSeenEventId: Long = 0L,
    val notificationPrompted: Boolean = false,
    val requireScreenLock: Boolean = true,
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val SELECTED_HOME_ID = stringPreferencesKey("selected_home_id")
        val CONNECTION_MODE = stringPreferencesKey("connection_mode")
        val BRIDGE_BASE_URL = stringPreferencesKey("bridge_base_url")
        val BRIDGE_TOKEN = stringPreferencesKey("bridge_token")
        val NOTIFY_LOCK_UNLOCK = booleanPreferencesKey("notify_lock_unlock")
        val NOTIFY_CODE_USED = booleanPreferencesKey("notify_code_used")
        val NOTIFY_LOW_BATTERY = booleanPreferencesKey("notify_low_battery")
        val NOTIFY_ALARM = booleanPreferencesKey("notify_alarm")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val DEBUG_DEMO_ENABLED = booleanPreferencesKey("debug_demo_enabled")
        val LIVE_MONITORING_ENABLED = booleanPreferencesKey("live_monitoring_enabled")
        val LAST_SEEN_EVENT_ID = longPreferencesKey("last_seen_event_id")
        val NOTIFICATION_PROMPTED = booleanPreferencesKey("notification_prompted")
        val REQUIRE_SCREEN_LOCK = booleanPreferencesKey("require_screen_lock")
    }

    val prefs: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            selectedHomeId = p[Keys.SELECTED_HOME_ID] ?: "home_default",
            connectionMode = AppConnectionMode.fromName(p[Keys.CONNECTION_MODE] ?: AppConnectionMode.BRIDGE.name),
            bridgeBaseUrl = p[Keys.BRIDGE_BASE_URL] ?: "",
            bridgeToken = p[Keys.BRIDGE_TOKEN] ?: "",
            notifyLockUnlock = p[Keys.NOTIFY_LOCK_UNLOCK] ?: true,
            notifyCodeUsed = p[Keys.NOTIFY_CODE_USED] ?: true,
            notifyLowBattery = p[Keys.NOTIFY_LOW_BATTERY] ?: true,
            notifyAlarm = p[Keys.NOTIFY_ALARM] ?: true,
            themeMode = ThemeMode.fromName(p[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name),
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: false,
            hapticFeedback = p[Keys.HAPTIC_FEEDBACK] ?: true,
            debugDemoEnabled = p[Keys.DEBUG_DEMO_ENABLED] ?: false,
            liveMonitoringEnabled = p[Keys.LIVE_MONITORING_ENABLED] ?: true,
            lastSeenEventId = p[Keys.LAST_SEEN_EVENT_ID] ?: 0L,
            notificationPrompted = p[Keys.NOTIFICATION_PROMPTED] ?: false,
            requireScreenLock = p[Keys.REQUIRE_SCREEN_LOCK] ?: true,
        )
    }

    suspend fun setSelectedHomeId(homeId: String) {
        context.dataStore.edit { it[Keys.SELECTED_HOME_ID] = homeId }
    }

    suspend fun setConnectionConfig(mode: AppConnectionMode, baseUrl: String, token: String) {
        context.dataStore.edit {
            it[Keys.CONNECTION_MODE] = mode.name
            it[Keys.BRIDGE_BASE_URL] = baseUrl.trim()
            it[Keys.BRIDGE_TOKEN] = token.trim()
        }
    }

    suspend fun setNotificationPrefs(
        lockUnlock: Boolean? = null,
        codeUsed: Boolean? = null,
        lowBattery: Boolean? = null,
        alarm: Boolean? = null,
    ) {
        context.dataStore.edit { p ->
            lockUnlock?.let { p[Keys.NOTIFY_LOCK_UNLOCK] = it }
            codeUsed?.let { p[Keys.NOTIFY_CODE_USED] = it }
            lowBattery?.let { p[Keys.NOTIFY_LOW_BATTERY] = it }
            alarm?.let { p[Keys.NOTIFY_ALARM] = it }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setDebugDemoEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEBUG_DEMO_ENABLED] = enabled }
    }

    suspend fun setLiveMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_MONITORING_ENABLED] = enabled }
    }

    suspend fun setLastSeenEventId(eventId: Long) {
        context.dataStore.edit { p ->
            val current = p[Keys.LAST_SEEN_EVENT_ID] ?: 0L
            if (eventId > current) p[Keys.LAST_SEEN_EVENT_ID] = eventId
        }
    }

    suspend fun setNotificationPrompted(prompted: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATION_PROMPTED] = prompted }
    }

    suspend fun setRequireScreenLock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_SCREEN_LOCK] = enabled }
    }
}
