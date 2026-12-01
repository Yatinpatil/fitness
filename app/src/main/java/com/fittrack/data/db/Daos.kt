package com.fittrack.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.ReminderType
import com.fittrack.domain.model.SetType
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 'me'")
    fun observe(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 'me'")
    suspend fun get(): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)
}

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercise ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercise ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<ExerciseEntity>

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun get(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercise WHERE id = :id")
    fun observe(id: String): Flow<ExerciseEntity?>

    @Upsert
    suspend fun upsert(exercise: ExerciseEntity)

    @Upsert
    suspend fun upsertAll(exercises: List<ExerciseEntity>)

    @Query("UPDATE exercise SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM exercise WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustom(id: String)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM workout_template ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM workout_template WHERE id = :id")
    suspend fun get(id: String): TemplateEntity?

    @Query("SELECT * FROM template_exercise WHERE templateId = :templateId ORDER BY orderIndex")
    suspend fun getExercises(templateId: String): List<TemplateExerciseEntity>

    @Query("SELECT * FROM template_exercise ORDER BY orderIndex")
    fun observeAllExercises(): Flow<List<TemplateExerciseEntity>>

    @Upsert
    suspend fun upsert(template: TemplateEntity)

    @Insert
    suspend fun insertExercises(items: List<TemplateExerciseEntity>)

    @Query("DELETE FROM template_exercise WHERE templateId = :templateId")
    suspend fun deleteExercises(templateId: String)

    @Query("DELETE FROM workout_template WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM planned_workout WHERE date BETWEEN :start AND :end ORDER BY date, createdAt")
    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<PlannedWorkoutEntity>>

    @Query("SELECT * FROM planned_workout WHERE date BETWEEN :start AND :end ORDER BY date, createdAt")
    suspend fun getRange(start: LocalDate, end: LocalDate): List<PlannedWorkoutEntity>

    @Query("SELECT * FROM planned_workout WHERE id = :id")
    suspend fun get(id: String): PlannedWorkoutEntity?

    @Query("SELECT * FROM planned_workout WHERE id = :id")
    fun observe(id: String): Flow<PlannedWorkoutEntity?>

    @Query("SELECT * FROM planned_workout WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getBySession(sessionId: String): PlannedWorkoutEntity?

    @Query("SELECT * FROM planned_exercise WHERE plannedWorkoutId = :plannedId ORDER BY orderIndex")
    suspend fun getExercises(plannedId: String): List<PlannedExerciseEntity>

    @Query("SELECT * FROM planned_exercise WHERE plannedWorkoutId = :plannedId ORDER BY orderIndex")
    fun observeExercises(plannedId: String): Flow<List<PlannedExerciseEntity>>

    @Query(
        "SELECT pe.* FROM planned_exercise pe JOIN planned_workout pw ON pe.plannedWorkoutId = pw.id " +
            "WHERE pw.date BETWEEN :start AND :end ORDER BY pe.orderIndex",
    )
    fun observeExercisesInRange(start: LocalDate, end: LocalDate): Flow<List<PlannedExerciseEntity>>

    @Insert
    suspend fun insertWorkout(workout: PlannedWorkoutEntity)

    @Insert
    suspend fun insertExercises(items: List<PlannedExerciseEntity>)

    @Update
    suspend fun updateWorkout(workout: PlannedWorkoutEntity)

    @Update
    suspend fun updateExercises(items: List<PlannedExerciseEntity>)

    @Query("DELETE FROM planned_exercise WHERE plannedWorkoutId = :plannedId")
    suspend fun deleteExercises(plannedId: String)

    @Query("DELETE FROM planned_workout WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM planned_workout WHERE date BETWEEN :start AND :end AND status = 'PLANNED' AND sessionId IS NULL")
    suspend fun deleteOpenInRange(start: LocalDate, end: LocalDate)
}

/** One completed set joined with its session/exercise context, for history and progression. */
data class SetHistoryRow(
    val sessionId: String,
    val startedAt: Instant,
    val exerciseId: String,
    val setIndex: Int,
    val type: SetType,
    val reps: Int?,
    val weightKg: Double?,
    val durationSec: Int?,
    val distanceM: Double?,
    val repMin: Int,
    val repMax: Int,
    val discomfort: Discomfort,
)

@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(session: WorkoutSessionEntity)

    @Update
    suspend fun updateSession(session: WorkoutSessionEntity)

    @Query("SELECT * FROM workout_session WHERE id = :id")
    suspend fun getSession(id: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE id = :id")
    fun observeSession(id: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_session WHERE status = 'IN_PROGRESS' ORDER BY startedAt DESC LIMIT 1")
    fun observeActive(): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_session WHERE status = 'IN_PROGRESS' ORDER BY startedAt DESC LIMIT 1")
    suspend fun getActive(): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE status = 'COMPLETED' ORDER BY startedAt DESC LIMIT :limit")
    fun observeCompleted(limit: Int): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_session WHERE status = 'COMPLETED' AND date BETWEEN :start AND :end ORDER BY startedAt")
    fun observeCompletedInRange(start: LocalDate, end: LocalDate): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_session WHERE status = 'COMPLETED' AND date BETWEEN :start AND :end ORDER BY startedAt")
    suspend fun getCompletedInRange(start: LocalDate, end: LocalDate): List<WorkoutSessionEntity>

    @Query("DELETE FROM workout_session WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Insert
    suspend fun insertExercise(item: SessionExerciseEntity)

    @Insert
    suspend fun insertExercises(items: List<SessionExerciseEntity>)

    @Update
    suspend fun updateExercise(item: SessionExerciseEntity)

    @Query("DELETE FROM session_exercise WHERE id = :id")
    suspend fun deleteExercise(id: String)

    @Query("SELECT * FROM session_exercise WHERE id = :id")
    suspend fun getExercise(id: String): SessionExerciseEntity?

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    suspend fun getExercises(sessionId: String): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY orderIndex")
    fun observeExercises(sessionId: String): Flow<List<SessionExerciseEntity>>

    @Insert
    suspend fun insertSet(set: SetLogEntity)

    @Insert
    suspend fun insertSets(sets: List<SetLogEntity>)

    @Update
    suspend fun updateSet(set: SetLogEntity)

    @Delete
    suspend fun deleteSet(set: SetLogEntity)

    @Query("SELECT * FROM set_log WHERE id = :id")
    suspend fun getSet(id: String): SetLogEntity?

    @Query("SELECT * FROM set_log WHERE sessionId = :sessionId ORDER BY setIndex")
    suspend fun getSets(sessionId: String): List<SetLogEntity>

    @Query("SELECT * FROM set_log WHERE sessionId = :sessionId ORDER BY setIndex")
    fun observeSets(sessionId: String): Flow<List<SetLogEntity>>

    @Query("SELECT * FROM set_log WHERE sessionExerciseId = :sessionExerciseId ORDER BY setIndex")
    suspend fun getSetsForExercise(sessionExerciseId: String): List<SetLogEntity>

    @Query("UPDATE set_log SET exerciseId = :exerciseId WHERE sessionExerciseId = :sessionExerciseId")
    suspend fun reassignSets(sessionExerciseId: String, exerciseId: String)

    @Query(
        "SELECT s.sessionId AS sessionId, w.startedAt AS startedAt, s.exerciseId AS exerciseId, " +
            "s.setIndex AS setIndex, s.type AS type, s.reps AS reps, s.weightKg AS weightKg, " +
            "s.durationSec AS durationSec, s.distanceM AS distanceM, se.repMin AS repMin, se.repMax AS repMax, " +
            "se.discomfort AS discomfort " +
            "FROM set_log s JOIN workout_session w ON s.sessionId = w.id " +
            "JOIN session_exercise se ON s.sessionExerciseId = se.id " +
            "WHERE s.exerciseId = :exerciseId AND w.status = 'COMPLETED' AND s.completed = 1 " +
            "ORDER BY w.startedAt DESC, s.setIndex",
    )
    suspend fun getHistoryForExercise(exerciseId: String): List<SetHistoryRow>

    @Query(
        "SELECT s.sessionId AS sessionId, w.startedAt AS startedAt, s.exerciseId AS exerciseId, " +
            "s.setIndex AS setIndex, s.type AS type, s.reps AS reps, s.weightKg AS weightKg, " +
            "s.durationSec AS durationSec, s.distanceM AS distanceM, se.repMin AS repMin, se.repMax AS repMax, " +
            "se.discomfort AS discomfort " +
            "FROM set_log s JOIN workout_session w ON s.sessionId = w.id " +
            "JOIN session_exercise se ON s.sessionExerciseId = se.id " +
            "WHERE w.status = 'COMPLETED' AND s.completed = 1 ORDER BY w.startedAt DESC, s.setIndex",
    )
    fun observeAllHistory(): Flow<List<SetHistoryRow>>

    @Query(
        "SELECT s.sessionId AS sessionId, w.startedAt AS startedAt, s.exerciseId AS exerciseId, " +
            "s.setIndex AS setIndex, s.type AS type, s.reps AS reps, s.weightKg AS weightKg, " +
            "s.durationSec AS durationSec, s.distanceM AS distanceM, se.repMin AS repMin, se.repMax AS repMax, " +
            "se.discomfort AS discomfort " +
            "FROM set_log s JOIN workout_session w ON s.sessionId = w.id " +
            "JOIN session_exercise se ON s.sessionExerciseId = se.id " +
            "WHERE w.status = 'COMPLETED' AND s.completed = 1 ORDER BY w.startedAt DESC, s.setIndex",
    )
    suspend fun getAllHistory(): List<SetHistoryRow>
}

data class DailyTotal(val date: LocalDate, val total: Int)

@Dao
interface ActivityDao {
    @Upsert
    suspend fun upsert(item: ActivityLogEntity)

    @Query("DELETE FROM activity_log WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM activity_log WHERE id = :id")
    suspend fun get(id: String): ActivityLogEntity?

    @Query("SELECT * FROM activity_log WHERE sourceRecordId = :sourceRecordId LIMIT 1")
    suspend fun getBySourceRecord(sourceRecordId: String): ActivityLogEntity?

    @Query("SELECT * FROM activity_log WHERE date BETWEEN :start AND :end ORDER BY startAt DESC")
    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<ActivityLogEntity>>

    @Query("SELECT * FROM activity_log WHERE date BETWEEN :start AND :end ORDER BY startAt DESC")
    suspend fun getRange(start: LocalDate, end: LocalDate): List<ActivityLogEntity>

    @Query("SELECT * FROM activity_log ORDER BY startAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ActivityLogEntity>>
}

@Dao
interface StepsDao {
    @Upsert
    suspend fun upsert(item: DailyStepsEntity)

    @Upsert
    suspend fun upsertAll(items: List<DailyStepsEntity>)

    @Query("SELECT * FROM daily_steps WHERE date BETWEEN :start AND :end ORDER BY date")
    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<DailyStepsEntity>>

    @Query("SELECT * FROM daily_steps WHERE date BETWEEN :start AND :end ORDER BY date")
    suspend fun getRange(start: LocalDate, end: LocalDate): List<DailyStepsEntity>

    @Query("DELETE FROM daily_steps WHERE date = :date AND source = :source")
    suspend fun delete(date: LocalDate, source: DataSource)

    @Query("SELECT * FROM daily_steps WHERE date = :date AND source = :source")
    suspend fun get(date: LocalDate, source: DataSource): DailyStepsEntity?

    @Query("SELECT * FROM daily_steps WHERE date = :date AND source = :source")
    fun observe(date: LocalDate, source: DataSource): Flow<DailyStepsEntity?>
}

@Dao
interface CheckInDao {
    @Upsert
    suspend fun upsert(item: CheckInEntity)

    @Query("SELECT * FROM check_in WHERE date = :date")
    fun observe(date: LocalDate): Flow<CheckInEntity?>

    @Query("SELECT * FROM check_in WHERE date = :date")
    suspend fun get(date: LocalDate): CheckInEntity?

    @Query("SELECT * FROM check_in WHERE date BETWEEN :start AND :end ORDER BY date")
    fun observeRange(start: LocalDate, end: LocalDate): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM check_in WHERE date BETWEEN :start AND :end ORDER BY date")
    suspend fun getRange(start: LocalDate, end: LocalDate): List<CheckInEntity>
}

@Dao
interface MetricDao {
    @Upsert
    suspend fun upsert(item: MetricEntryEntity)

    @Query("DELETE FROM metric_entry WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM metric_entry WHERE type = :type ORDER BY measuredAt DESC")
    fun observeByType(type: MetricType): Flow<List<MetricEntryEntity>>

    @Query("SELECT * FROM metric_entry ORDER BY measuredAt DESC")
    fun observeAll(): Flow<List<MetricEntryEntity>>

    @Query("SELECT * FROM metric_entry WHERE type = :type AND date BETWEEN :start AND :end ORDER BY measuredAt")
    suspend fun getByTypeRange(type: MetricType, start: LocalDate, end: LocalDate): List<MetricEntryEntity>

    @Query("SELECT * FROM metric_entry WHERE sourceRecordId = :sourceRecordId LIMIT 1")
    suspend fun getBySourceRecord(sourceRecordId: String): MetricEntryEntity?
}

@Dao
interface WaterDao {
    @Insert
    suspend fun insert(item: WaterLogEntity)

    @Query("DELETE FROM water_log WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM water_log WHERE date = :date ORDER BY at DESC")
    fun observeForDate(date: LocalDate): Flow<List<WaterLogEntity>>

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_log WHERE date = :date")
    suspend fun totalForDate(date: LocalDate): Int

    @Query("SELECT date AS date, SUM(amountMl) AS total FROM water_log WHERE date BETWEEN :start AND :end GROUP BY date ORDER BY date")
    fun observeTotals(start: LocalDate, end: LocalDate): Flow<List<DailyTotal>>
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habit WHERE active = 1 ORDER BY orderIndex, createdAt")
    fun observeActive(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit ORDER BY orderIndex, createdAt")
    fun observeAll(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit WHERE active = 1")
    suspend fun getActive(): List<HabitEntity>

    @Query("SELECT * FROM habit WHERE id = :id")
    suspend fun get(id: String): HabitEntity?

    @Upsert
    suspend fun upsert(habit: HabitEntity)

    @Query("DELETE FROM habit WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM habit_log WHERE date BETWEEN :start AND :end")
    fun observeLogs(start: LocalDate, end: LocalDate): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_log WHERE date BETWEEN :start AND :end")
    suspend fun getLogs(start: LocalDate, end: LocalDate): List<HabitLogEntity>

    @Query("SELECT * FROM habit_log WHERE habitId = :habitId AND date = :date")
    suspend fun getLog(habitId: String, date: LocalDate): HabitLogEntity?

    @Upsert
    suspend fun upsertLog(log: HabitLogEntity)

    @Query("DELETE FROM habit_log WHERE habitId = :habitId AND date = :date")
    suspend fun deleteLog(habitId: String, date: LocalDate)
}

@Dao
interface ReminderEventDao {
    @Insert
    suspend fun insert(event: ReminderEventEntity)

    @Query("SELECT * FROM reminder_event WHERE at >= :since ORDER BY at DESC")
    fun observeSince(since: Instant): Flow<List<ReminderEventEntity>>

    @Query("SELECT * FROM reminder_event WHERE type = :type ORDER BY at DESC LIMIT :limit")
    suspend fun recent(type: ReminderType, limit: Int): List<ReminderEventEntity>
}

@Dao
interface WeeklyReviewDao {
    @Upsert
    suspend fun upsert(item: WeeklyReviewEntity)

    @Query("SELECT * FROM weekly_review WHERE weekStart = :weekStart")
    fun observe(weekStart: LocalDate): Flow<WeeklyReviewEntity?>
}

/** Bulk read/write used by backup + restore. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM profile") suspend fun profiles(): List<ProfileEntity>
    @Query("SELECT * FROM exercise WHERE isCustom = 1") suspend fun customExercises(): List<ExerciseEntity>
    @Query("SELECT id FROM exercise WHERE isFavorite = 1") suspend fun favoriteIds(): List<String>
    @Query("SELECT * FROM workout_template") suspend fun templates(): List<TemplateEntity>
    @Query("SELECT * FROM template_exercise") suspend fun templateExercises(): List<TemplateExerciseEntity>
    @Query("SELECT * FROM planned_workout") suspend fun plannedWorkouts(): List<PlannedWorkoutEntity>
    @Query("SELECT * FROM planned_exercise") suspend fun plannedExercises(): List<PlannedExerciseEntity>
    @Query("SELECT * FROM workout_session") suspend fun sessions(): List<WorkoutSessionEntity>
    @Query("SELECT * FROM session_exercise") suspend fun sessionExercises(): List<SessionExerciseEntity>
    @Query("SELECT * FROM set_log") suspend fun sets(): List<SetLogEntity>
    @Query("SELECT * FROM activity_log") suspend fun activities(): List<ActivityLogEntity>
    @Query("SELECT * FROM daily_steps") suspend fun steps(): List<DailyStepsEntity>
    @Query("SELECT * FROM check_in") suspend fun checkIns(): List<CheckInEntity>
    @Query("SELECT * FROM metric_entry") suspend fun metrics(): List<MetricEntryEntity>
    @Query("SELECT * FROM water_log") suspend fun water(): List<WaterLogEntity>
    @Query("SELECT * FROM habit") suspend fun habits(): List<HabitEntity>
    @Query("SELECT * FROM habit_log") suspend fun habitLogs(): List<HabitLogEntity>
    @Query("SELECT * FROM reminder_event") suspend fun reminderEvents(): List<ReminderEventEntity>
    @Query("SELECT * FROM weekly_review") suspend fun weeklyReviews(): List<WeeklyReviewEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProfiles(items: List<ProfileEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertExercises(items: List<ExerciseEntity>)
    @Query("UPDATE exercise SET isFavorite = 1 WHERE id IN (:ids)") suspend fun markFavorites(ids: List<String>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTemplates(items: List<TemplateEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTemplateExercises(items: List<TemplateExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlannedWorkouts(items: List<PlannedWorkoutEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlannedExercises(items: List<PlannedExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSessions(items: List<WorkoutSessionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSessionExercises(items: List<SessionExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSets(items: List<SetLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertActivities(items: List<ActivityLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSteps(items: List<DailyStepsEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCheckIns(items: List<CheckInEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMetrics(items: List<MetricEntryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertWater(items: List<WaterLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHabits(items: List<HabitEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHabitLogs(items: List<HabitLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertReminderEvents(items: List<ReminderEventEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertWeeklyReviews(items: List<WeeklyReviewEntity>)
}
