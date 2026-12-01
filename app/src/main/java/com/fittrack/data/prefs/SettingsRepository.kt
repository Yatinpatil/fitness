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

/**
 * One provider's endpoint. Prices are USD per million tokens, entered by the person, and only feed the spend estimate
 * and monthly budget; null = cost not estimated.
 */
@Serializable
data class LlmEndpoint(
    val model: String = "",
    val baseUrl: String = "",
    val priceInPerM: Double? = null,
    val priceOutPerM: Double? = null,
)

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Bumped when a UI update changes a default once for existing installs (1 = dark redesign). */
    val uiRevision: Int = 1,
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

    /** AI coach. The API key is stored separately (see [CoachKeyStore]) so it never lands in a backup file. */
    val coachEnabled: Boolean = true,
    val coachModel: String = "claude-opus-5-5",
    /** low | medium | high */
    val coachEffort: String = "medium",
    val coachDailyLimit: Int = 40,
    val coachMonthlyBudgetUsd: Double = 10.0,
    /** Blank = Anthropic's API. Set to use your own proxy. */
    val coachBaseUrl: String = "",
    /** Which AI provider answers (see LlmProvider ids). coachModel/coachBaseUrl above are Anthropic's settings. */
    val coachProvider: String = "anthropic",
    /** Model, base URL and optional prices for each non-Anthropic provider, by provider id. */
    val coachEndpoints: Map<String, LlmEndpoint> = emptyMap(),
    /** Providers the person agreed to send their data to (asked once per provider, before the first request). */
    val coachConsents: Set<String> = emptySet(),

    /** Count steps with the phone's own step sensor (foreground service with a quiet notification). */
    val phoneStepsEnabled: Boolean = false,

    /** Food logging (optional module). Off hides it everywhere; logged meals are kept. */
    val nutritionEnabled: Boolean = true,

    /** Quick-add buttons for water. */
    val waterContainers: List<WaterContainer> = WaterContainer.DEFAULTS,

    /** Daily automatic backup to a file the user picked (any storage provider that allows it, e.g. Google Drive). */
    val autoBackupUri: String? = null,
    val autoBackupLastMs: Long? = null,
    val autoBackupError: String? = null,

    val seedVersion: Int = 0,
    val foodSeedVersion: Int = 0,
    val lastAutoPlannedWeek: String? = null,
    val dismissedInsightKey: String? = null,
)

@Serializable
data class WaterContainer(val name: String, val ml: Int) {
    companion object {
        val DEFAULTS = listOf(WaterContainer("Small glass", 150), WaterContainer("Glass", 250), WaterContainer("Bottle", 500))
    }
}

private val Context.settingsStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val key = stringPreferencesKey("app_settings_json")

    val settings: Flow<AppSettings> = context.settingsStore.data.map { prefs ->
        prefs[key]?.let { runCatching { AppJson.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
    }

    suspend fun get(): AppSettings = settings.first()

    /**
     * One-time update for installs from before the dark redesign: they saved "System" as the old default, so move them
     * to the new dark look once. Anything chosen afterwards sticks. Saved settings without the field read as revision 0.
     */
    suspend fun migrateUi() {
        context.settingsStore.edit { prefs ->
            val raw = prefs[key] ?: return@edit
            if (raw.contains("\"uiRevision\"")) return@edit
            val s = runCatching { AppJson.decodeFromString<AppSettings>(raw) }.getOrNull() ?: return@edit
            prefs[key] = AppJson.encodeToString(s.copy(themeMode = if (s.themeMode == ThemeMode.SYSTEM) ThemeMode.DARK else s.themeMode, uiRevision = 1))
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { prefs ->
            val current = prefs[key]?.let { runCatching { AppJson.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
            prefs[key] = AppJson.encodeToString(transform(current))
        }
    }

    suspend fun replace(settings: AppSettings) = update { settings }
}
