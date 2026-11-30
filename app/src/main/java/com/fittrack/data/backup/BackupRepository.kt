@file:UseSerializers(InstantSerializer::class)

package com.fittrack.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.AppJson
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.CoachActionEntity
import com.fittrack.data.db.CoachConversationEntity
import com.fittrack.data.db.CoachMessageEntity
import com.fittrack.data.db.CoachUsageEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.data.db.InstantSerializer
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.PlannedExerciseEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.ReminderEventEntity
import com.fittrack.data.db.SessionExerciseEntity
import com.fittrack.data.db.SetLogEntity
import com.fittrack.data.db.TemplateEntity
import com.fittrack.data.db.TemplateExerciseEntity
import com.fittrack.data.db.WaterLogEntity
import com.fittrack.data.db.WeeklyReviewEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.repo.CatalogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.io.OutputStreamWriter
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val schemaVersion: Int,
    val exportedAt: Instant,
    val settings: AppSettings,
    val profiles: List<ProfileEntity>,
    val customExercises: List<ExerciseEntity>,
    val favoriteExerciseIds: List<String>,
    val templates: List<TemplateEntity>,
    val templateExercises: List<TemplateExerciseEntity>,
    val plannedWorkouts: List<PlannedWorkoutEntity>,
    val plannedExercises: List<PlannedExerciseEntity>,
    val sessions: List<WorkoutSessionEntity>,
    val sessionExercises: List<SessionExerciseEntity>,
    val sets: List<SetLogEntity>,
    val activities: List<ActivityLogEntity>,
    val steps: List<DailyStepsEntity>,
    val checkIns: List<CheckInEntity>,
    val metrics: List<MetricEntryEntity>,
    val water: List<WaterLogEntity>,
    val habits: List<HabitEntity>,
    val habitLogs: List<HabitLogEntity>,
    val reminderEvents: List<ReminderEventEntity>,
    val weeklyReviews: List<WeeklyReviewEntity>,
    // Added in schema 2; defaults let schema-1 backups load.
    val coachConversations: List<CoachConversationEntity> = emptyList(),
    val coachMessages: List<CoachMessageEntity> = emptyList(),
    val coachActions: List<CoachActionEntity> = emptyList(),
    val coachUsage: List<CoachUsageEntity> = emptyList(),
) {
    companion object { const val FORMAT = "fittrack-backup" }
}

class BackupRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val catalog: CatalogRepository,
) {
    private val dao = db.backupDao()
    private val coach = db.coachDao()

    suspend fun snapshot(): BackupFile = BackupFile(
        schemaVersion = AppDatabase.SCHEMA_VERSION, exportedAt = Instant.now(), settings = settings.get(),
        profiles = dao.profiles(), customExercises = dao.customExercises(), favoriteExerciseIds = dao.favoriteIds(),
        templates = dao.templates(), templateExercises = dao.templateExercises(),
        plannedWorkouts = dao.plannedWorkouts(), plannedExercises = dao.plannedExercises(),
        sessions = dao.sessions(), sessionExercises = dao.sessionExercises(), sets = dao.sets(),
        activities = dao.activities(), steps = dao.steps(), checkIns = dao.checkIns(), metrics = dao.metrics(),
        water = dao.water(), habits = dao.habits(), habitLogs = dao.habitLogs(), reminderEvents = dao.reminderEvents(),
        weeklyReviews = dao.weeklyReviews(),
        coachConversations = coach.allConversations(), coachMessages = coach.allMessages(),
        coachActions = coach.allActions(), coachUsage = coach.allUsage(),
    )

    suspend fun exportJson(uri: Uri) = withContext(Dispatchers.IO) {
        val json = AppJson.encodeToString(BackupFile.serializer(), snapshot())
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
            ?: error("Could not open the file for writing")
    }

    /** Validates and fully replaces app data with the backup. */
    suspend fun importJson(uri: Uri): String = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Could not read the file")
        val b = runCatching { AppJson.decodeFromString(BackupFile.serializer(), text) }
            .getOrElse { throw IllegalArgumentException("Not a FitTrack backup file (${it.message})") }
        require(b.format == BackupFile.FORMAT) { "Not a FitTrack backup file" }
        require(b.schemaVersion <= AppDatabase.SCHEMA_VERSION) {
            "Backup is from a newer app version (schema ${b.schemaVersion}). Update the app first."
        }
        db.clearAllTables()
        catalog.ensureSeeded(force = true)
        db.withTransaction {
            dao.insertProfiles(b.profiles)
            dao.insertExercises(b.customExercises)
            if (b.favoriteExerciseIds.isNotEmpty()) dao.markFavorites(b.favoriteExerciseIds)
            dao.insertTemplates(b.templates)
            dao.insertTemplateExercises(b.templateExercises)
            dao.insertPlannedWorkouts(b.plannedWorkouts)
            dao.insertPlannedExercises(b.plannedExercises)
            dao.insertSessions(b.sessions)
            dao.insertSessionExercises(b.sessionExercises)
            dao.insertSets(b.sets)
            dao.insertActivities(b.activities)
            dao.insertSteps(b.steps)
            dao.insertCheckIns(b.checkIns)
            dao.insertMetrics(b.metrics)
            dao.insertWater(b.water)
            dao.insertHabits(b.habits)
            dao.insertHabitLogs(b.habitLogs)
            dao.insertReminderEvents(b.reminderEvents)
            dao.insertWeeklyReviews(b.weeklyReviews)
            coach.insertConversations(b.coachConversations)
            coach.insertMessages(b.coachMessages.filter { m -> b.coachConversations.any { it.id == m.conversationId } })
            coach.insertActions(b.coachActions)
            coach.insertUsages(b.coachUsage)
        }
        settings.replace(b.settings)
        "Restored ${b.sessions.size} workouts, ${b.activities.size} activities and ${b.metrics.size} measurements."
    }

    /** Spreadsheet-friendly export: one CSV per table inside a zip. */
    suspend fun exportCsvZip(uri: Uri) = withContext(Dispatchers.IO) {
        val b = snapshot()
        val names = catalog.map().mapValues { it.value.name }
        val sessionsById = b.sessions.associateBy { it.id }
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            ZipOutputStream(out).use { zip ->
                fun file(name: String, header: List<String>, rows: List<List<Any?>>) {
                    zip.putNextEntry(ZipEntry(name))
                    val w = OutputStreamWriter(zip, Charsets.UTF_8)
                    w.write(header.joinToString(",") + "\n")
                    rows.forEach { r -> w.write(r.joinToString(",") { csv(it) } + "\n") }
                    w.flush()
                    zip.closeEntry()
                }
                file("workouts.csv", listOf("session_id", "date", "title", "kind", "started_at", "ended_at", "paused_ms", "effort", "notes"),
                    b.sessions.map { listOf(it.id, it.date, it.title, it.kind, it.startedAt, it.endedAt, it.pausedTotalMs, it.effort, it.notes) })
                file("sets.csv", listOf("session_id", "date", "exercise", "set", "type", "reps", "weight_kg", "duration_s", "distance_m", "completed"),
                    b.sets.map {
                        listOf(it.sessionId, sessionsById[it.sessionId]?.date, names[it.exerciseId] ?: it.exerciseId, it.setIndex + 1, it.type,
                            it.reps, it.weightKg, it.durationSec, it.distanceM, it.completed)
                    })
                file("activities.csv", listOf("date", "type", "title", "start", "duration_min", "distance_m", "source", "notes"),
                    b.activities.map { listOf(it.date, it.type, it.title, it.startAt, it.durationSec / 60, it.distanceM, it.source, it.notes) })
                file("steps.csv", listOf("date", "source", "steps", "distance_m"), b.steps.map { listOf(it.date, it.source, it.steps, it.distanceM) })
                file("measurements.csv", listOf("date", "type", "value", "value2", "unit", "source", "notes"),
                    b.metrics.map { listOf(it.date, it.type, it.value, it.value2, it.type.canonicalUnit, it.source, it.notes) })
                file("checkins.csv", listOf("date", "sleep_h", "sleep_quality", "energy", "stress", "soreness", "mood", "notes"),
                    b.checkIns.map { listOf(it.date, it.sleepHours, it.sleepQuality, it.energy, it.stress, it.soreness, it.mood, it.notes) })
                file("water.csv", listOf("date", "time", "ml"), b.water.map { listOf(it.date, it.at, it.amountMl) })
                val habitNames = b.habits.associate { it.id to it.name }
                file("habits.csv", listOf("date", "habit", "count"), b.habitLogs.map { listOf(it.date, habitNames[it.habitId], it.count) })
            }
        } ?: error("Could not open the file for writing")
    }

    suspend fun resetAll() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        settings.replace(AppSettings())
        catalog.ensureSeeded(force = true)
    }

    private fun csv(v: Any?): String {
        val s = v?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
