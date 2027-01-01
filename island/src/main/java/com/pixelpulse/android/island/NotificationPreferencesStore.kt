package com.pixelpulse.android.island

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.notificationDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixelpulse_notification_prefs"
)

interface NotificationPreferencesStore {
    val preferences: Flow<NotificationPrivacyPreferences>
    suspend fun update(transform: (NotificationPrivacyPreferences) -> NotificationPrivacyPreferences)
}

/**
 * Persists user-controlled notification privacy settings (disabled by default).
 * Never stores notification message content.
 */
class DataStoreNotificationPreferencesStore(
    private val context: Context
) : NotificationPreferencesStore {

    private object Keys {
        val ENABLED = booleanPreferencesKey("notif_enabled")
        val SUMMARIZATION_ENABLED = booleanPreferencesKey("notif_summarization_enabled")
        val EXCLUDED_PACKAGES = stringSetPreferencesKey("notif_excluded_packages")
        val HIDE_SILENT = booleanPreferencesKey("notif_hide_silent")
        val MAX_HISTORY = intPreferencesKey("notif_max_history_per_group")
    }

    override val preferences: Flow<NotificationPrivacyPreferences> =
        context.notificationDataStore.data.map(::decode)

    override suspend fun update(transform: (NotificationPrivacyPreferences) -> NotificationPrivacyPreferences) {
        context.notificationDataStore.edit { prefs ->
            val updated = transform(decode(prefs))
            prefs[Keys.ENABLED] = updated.enabled
            prefs[Keys.SUMMARIZATION_ENABLED] = updated.summarizationEnabled
            prefs[Keys.EXCLUDED_PACKAGES] = updated.excludedPackages
            prefs[Keys.HIDE_SILENT] = updated.hideSilentNotifications
            prefs[Keys.MAX_HISTORY] = updated.maxHistoryPerGroup.coerceIn(
                NotificationPrivacyPreferences.MIN_HISTORY_PER_GROUP,
                NotificationPrivacyPreferences.MAX_HISTORY_PER_GROUP
            )
        }
    }

    private fun decode(prefs: Preferences): NotificationPrivacyPreferences =
        NotificationPrivacyPreferences(
            enabled = prefs[Keys.ENABLED] ?: false,
            summarizationEnabled = prefs[Keys.SUMMARIZATION_ENABLED] ?: true,
            excludedPackages = prefs[Keys.EXCLUDED_PACKAGES] ?: emptySet(),
            hideSilentNotifications = prefs[Keys.HIDE_SILENT] ?: true,
            maxHistoryPerGroup = (prefs[Keys.MAX_HISTORY]
                ?: NotificationPrivacyPreferences.DEFAULT_MAX_HISTORY_PER_GROUP)
                .coerceIn(
                    NotificationPrivacyPreferences.MIN_HISTORY_PER_GROUP,
                    NotificationPrivacyPreferences.MAX_HISTORY_PER_GROUP
                )
        )
}
