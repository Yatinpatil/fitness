@file:UseSerializers(LocalTimeSerializer::class)

package com.fittrack.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fittrack.data.db.AppJson
import com.fittrack.data.db.LocalTimeSerializer
import com.fittrack.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalTime

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = true,
    val restTimerAlerts: Boolean = true,

    val quietStart: LocalTime = LocalTime.of(22, 0),
    val quietEnd: LocalTime = LocalTime.of(7, 0),
    val snoozeMinutes: Int = 15,

    val workoutReminder: Boolean = true,
    val workoutReminderLeadMin: Int = 0,

    val movementReminders: Boolean = false,
    val movementIntervalMin: Int = 60,
    val workStart: LocalTime = LocalTime.of(9, 30),
    val workEnd: LocalTime = LocalTime.of(18, 30),
    val workDays: Set<Int> = setOf(1, 2, 3, 4, 5),

    val hydrationReminders: Boolean = false,
    val hydrationIntervalMin: Int = 120,

    val checkInReminder: Boolean = false,
    val checkInTime: LocalTime = LocalTime.of(8, 0),

    val weeklyReviewReminder: Boolean = true,
    /** ISO day-of-week. */
    val weeklyReviewDay: Int = 7,
    val weeklyReviewTime: LocalTime = LocalTime.of(18, 0),

    val healthConnectEnabled: Boolean = false,
    val lastHealthSyncEpochMs: Long? = null,

    val seedVersion: Int = 0,
    val lastAutoPlannedWeek: String? = null,
    val dismissedInsightKey: String? = null,
)

private val Context.settingsStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val key = stringPreferencesKey("app_settings_json")

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        prefs[key]?.let { runCatching { AppJson.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
    }

    suspend fun get(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { prefs ->
            val current = prefs[key]?.let { runCatching { AppJson.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
            prefs[key] = AppJson.encodeToString(transform(current))
        }
    }

    suspend fun replace(settings: AppSettings) = update { settings }
}
