package com.dip.attendify.notifications

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.notifDataStore by preferencesDataStore(name = "notification_prefs")

data class NotificationSettings(
    val dailyMarkReminder: Boolean = true,
    val taskAlerts: Boolean = true,
    val lowAttendanceAlerts: Boolean = true,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
)

@Singleton
class NotificationPrefs @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val DAILY_MARK = booleanPreferencesKey("daily_mark_reminder")
        val TASK_ALERTS = booleanPreferencesKey("task_alerts")
        val LOW_ATTENDANCE = booleanPreferencesKey("low_attendance_alerts")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
    }

    val settings: Flow<NotificationSettings> = context.notifDataStore.data.map { prefs ->
        NotificationSettings(
            dailyMarkReminder = prefs[Keys.DAILY_MARK] ?: true,
            taskAlerts = prefs[Keys.TASK_ALERTS] ?: true,
            lowAttendanceAlerts = prefs[Keys.LOW_ATTENDANCE] ?: true,
            reminderHour = prefs[Keys.REMINDER_HOUR] ?: 20,
            reminderMinute = prefs[Keys.REMINDER_MINUTE] ?: 0,
        )
    }

    suspend fun getCurrent(): NotificationSettings = settings.first()

    suspend fun setDailyMarkReminder(enabled: Boolean) {
        context.notifDataStore.edit { it[Keys.DAILY_MARK] = enabled }
    }

    suspend fun setTaskAlerts(enabled: Boolean) {
        context.notifDataStore.edit { it[Keys.TASK_ALERTS] = enabled }
    }

    suspend fun setLowAttendanceAlerts(enabled: Boolean) {
        context.notifDataStore.edit { it[Keys.LOW_ATTENDANCE] = enabled }
    }
}
