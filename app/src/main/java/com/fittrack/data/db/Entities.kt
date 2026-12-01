@file:UseSerializers(InstantSerializer::class, LocalDateSerializer::class, LocalTimeSerializer::class)

package com.fittrack.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Experience
import com.fittrack.domain.model.Goal
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.MovementPattern
import com.fittrack.domain.model.Muscle
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.ReminderAction
import com.fittrack.domain.model.ReminderType
import com.fittrack.domain.model.SessionStatus
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.model.WorkoutKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

const val PROFILE_ID = "me"

@Serializable
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: String = PROFILE_ID,
    val displayName: String? = null,
    val birthYear: Int? = null,
    val heightCm: Double? = null,
    val experience: Experience = Experience.BEGINNER,
    val primaryGoal: Goal = Goal.GENERAL_FITNESS,
    val secondaryGoals: Set<Goal> = emptySet(),
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    /** ISO day-of-week (1 = Monday). */
    val weekStartDay: Int = 1,
    /** ISO days-of-week the user wants to train. */
    val workoutDays: Set<Int> = setOf(1, 3, 5),
    val preferredWorkoutTime: LocalTime? = LocalTime.of(18, 0),
    val sessionMinutes: Int = 30,
    val equipment: Set<Equipment> = emptySet(),
    /** Fixed dumbbells owned (per dumbbell). Empty = adjustable / gym rack. */
    val dumbbellWeightsKg: List<Double> = emptyList(),
    val kettlebellWeightsKg: List<Double> = emptyList(),
    val avoidRegions: Set<BodyRegion> = emptySet(),
    val avoidHighImpact: Boolean = false,
    val excludedExerciseIds: Set<String> = emptySet(),
    val restrictionNotes: String = "",
    val stepGoal: Int = 8000,
    val activeMinutesGoal: Int = 30,
    val waterGoalMl: Int? = null,
    /** Optional nutrition targets (schema 3). Null = no target; logging works without any of them. */
    val calorieGoal: Int? = null,
    val proteinGoalG: Int? = null,
    val fruitVegGoal: Int? = null,
    /** Minutes of activity that make a day count as an "activity day". */
    val activityDayThresholdMin: Int = 20,
    val onboardingComplete: Boolean = false,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(tableName = "exercise", indices = [Index("pattern"), Index("primaryMuscle")])
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val primaryMuscle: Muscle,
    val secondaryMuscles: Set<Muscle> = emptySet(),
    val pattern: MovementPattern,
    /** All of these are required. Empty = bodyweight / no equipment. */
    val equipment: Set<Equipment> = emptySet(),
    val logType: LogType = LogType.WEIGHT_REPS,
    val difficulty: Experience = Experience.BEGINNER,
    val isCompound: Boolean = false,
    val unilateral: Boolean = false,
    /** Weight is entered per dumbbell/kettlebell rather than total. */
    val weightPerHand: Boolean = false,
    val highImpact: Boolean = false,
    val stressRegions: Set<BodyRegion> = emptySet(),
    val defaultSets: Int = 3,
    val repMin: Int = 8,
    val repMax: Int = 12,
    val durationSec: Int? = null,
    val restSec: Int = 90,
    val instructions: String = "",
    val cues: List<String> = emptyList(),
    val mistakes: String = "",
    val harderVariationId: String? = null,
    val easierVariationId: String? = null,
    val isFavorite: Boolean = false,
    val isCustom: Boolean = false,
    val notes: String = "",
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(tableName = "workout_template")
data class TemplateEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val kind: WorkoutKind = WorkoutKind.CUSTOM,
    val intensity: Intensity = Intensity.MODERATE,
    val notes: String = "",
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(
    tableName = "template_exercise",
    foreignKeys = [ForeignKey(
        entity = TemplateEntity::class, parentColumns = ["id"], childColumns = ["templateId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("templateId")],
)
data class TemplateExerciseEntity(
    @PrimaryKey val id: String = newId(),
    val templateId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val durationSec: Int? = null,
    val restSec: Int,
    /** 1 = main lift, 2 = secondary, 3 = accessory (dropped first when short on time). */
    val priority: Int = 2,
)

/** A scheduled workout on a specific day. Rest days are days with no planned workout. */
@Serializable
@Entity(
    tableName = "planned_workout",
    indices = [Index("date"), Index("weekStart"), Index("sessionId")],
)
data class PlannedWorkoutEntity(
    @PrimaryKey val id: String = newId(),
    val date: LocalDate,
    /** Date the planner originally chose; differs from [date] when the user moved it. */
    val originalDate: LocalDate,
    val weekStart: LocalDate,
    val title: String,
    val kind: WorkoutKind,
    val intensity: Intensity,
    val estimatedMinutes: Int,
    /** For cardio/mobility days: target minutes. */
    val targetMinutes: Int,
    val activityType: ActivityType? = null,
    val status: PlannedStatus = PlannedStatus.PLANNED,
    val sessionId: String? = null,
    val activityLogId: String? = null,
    /** Non-null when the user shortened the session; the original exercise list is restorable. */
    val shortenedTo: Int? = null,
    val source: DataSource = DataSource.RULES,
    val notes: String = "",
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(
    tableName = "planned_exercise",
    foreignKeys = [ForeignKey(
        entity = PlannedWorkoutEntity::class, parentColumns = ["id"], childColumns = ["plannedWorkoutId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("plannedWorkoutId")],
)
data class PlannedExerciseEntity(
    @PrimaryKey val id: String = newId(),
    val plannedWorkoutId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val durationSec: Int? = null,
    val restSec: Int,
    val priority: Int = 2,
    /** Hidden because the session was shortened. */
    val dropped: Boolean = false,
    val originalSets: Int? = null,
    val originalRestSec: Int? = null,
)

@Serializable
@Entity(
    tableName = "workout_session",
    indices = [Index("startedAt"), Index("plannedWorkoutId"), Index("status"), Index("date")],
)
data class WorkoutSessionEntity(
    @PrimaryKey val id: String = newId(),
    val plannedWorkoutId: String? = null,
    val templateId: String? = null,
    val title: String,
    val kind: WorkoutKind,
    val date: LocalDate,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val pausedAt: Instant? = null,
    val pausedTotalMs: Long = 0,
    val status: SessionStatus = SessionStatus.IN_PROGRESS,
    /** Session RPE 1–10. */
    val effort: Int? = null,
    val notes: String = "",
    val restEndsAt: Instant? = null,
    val restTotalSec: Int? = null,
    val warmupDone: Boolean = false,
    val source: DataSource = DataSource.MANUAL,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(
    tableName = "session_exercise",
    foreignKeys = [ForeignKey(
        entity = WorkoutSessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class SessionExerciseEntity(
    @PrimaryKey val id: String = newId(),
    val sessionId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val targetSets: Int,
    val repMin: Int,
    val repMax: Int,
    val durationSec: Int? = null,
    val restSec: Int,
    val priority: Int = 2,
    val substitutedFromId: String? = null,
    val discomfort: Discomfort = Discomfort.NONE,
    val notes: String = "",
)

@Serializable
@Entity(
    tableName = "set_log",
    foreignKeys = [ForeignKey(
        entity = SessionExerciseEntity::class, parentColumns = ["id"], childColumns = ["sessionExerciseId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("sessionExerciseId"), Index("sessionId"), Index("exerciseId")],
)
data class SetLogEntity(
    @PrimaryKey val id: String = newId(),
    val sessionExerciseId: String,
    val sessionId: String,
    val exerciseId: String,
    val setIndex: Int,
    val type: SetType = SetType.WORKING,
    val reps: Int? = null,
    /** Canonical kg. Per dumbbell when the exercise is weightPerHand. */
    val weightKg: Double? = null,
    val durationSec: Int? = null,
    val distanceM: Double? = null,
    val rir: Int? = null,
    val completed: Boolean = false,
    val completedAt: Instant? = null,
)

@Serializable
@Entity(
    tableName = "activity_log",
    indices = [Index("date"), Index(value = ["sourceRecordId"], unique = true)],
)
data class ActivityLogEntity(
    @PrimaryKey val id: String = newId(),
    val type: ActivityType,
    val title: String? = null,
    val date: LocalDate,
    val startAt: Instant,
    val durationSec: Int,
    val distanceM: Double? = null,
    val steps: Int? = null,
    val caloriesEst: Double? = null,
    val intensity: Intensity = Intensity.MODERATE,
    val source: DataSource = DataSource.MANUAL,
    val sourceRecordId: String? = null,
    val sourceApp: String? = null,
    val notes: String = "",
    val ingestedAt: Instant = Instant.now(),
)

/** One row per day per source, so manual and Health Connect values can coexist. */
@Serializable
@Entity(tableName = "daily_steps", primaryKeys = ["date", "source"])
data class DailyStepsEntity(
    val date: LocalDate,
    val source: DataSource,
    val steps: Int,
    val distanceM: Double? = null,
    val updatedAt: Instant = Instant.now(),
    /** Health Connect only (schema 4): active calories as reported by the source app, an estimate. */
    val activeKcal: Double? = null,
    /** Health Connect only: steps per clock hour, 24 comma-separated values. Used for sedentary time. */
    val hourly: String? = null,
)

@Serializable
@Entity(tableName = "check_in")
data class CheckInEntity(
    @PrimaryKey val date: LocalDate,
    val sleepHours: Double? = null,
    val sleepQuality: Int? = null,
    val energy: Int? = null,
    val stress: Int? = null,
    val soreness: Int? = null,
    val mood: Int? = null,
    val notes: String = "",
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(tableName = "metric_entry", indices = [Index(value = ["type", "measuredAt"])])
data class MetricEntryEntity(
    @PrimaryKey val id: String = newId(),
    val type: MetricType,
    /** Canonical unit (kg, cm, bpm, mmHg systolic). */
    val value: Double,
    /** Diastolic for blood pressure. */
    val value2: Double? = null,
    val measuredAt: Instant,
    val date: LocalDate,
    val source: DataSource = DataSource.MANUAL,
    val sourceRecordId: String? = null,
    val notes: String = "",
)

@Serializable
@Entity(tableName = "water_log", indices = [Index("date")])
data class WaterLogEntity(
    @PrimaryKey val id: String = newId(),
    val date: LocalDate,
    val at: Instant,
    val amountMl: Int,
)

@Serializable
@Entity(tableName = "habit")
data class HabitEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    /** ISO days-of-week the habit is scheduled. */
    val days: Set<Int> = (1..7).toSet(),
    val targetPerDay: Int = 1,
    val reminderTime: LocalTime? = null,
    val active: Boolean = true,
    val orderIndex: Int = 0,
    val createdAt: Instant = Instant.now(),
)

@Serializable
@Entity(
    tableName = "habit_log",
    primaryKeys = ["habitId", "date"],
    foreignKeys = [ForeignKey(
        entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habitId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("date")],
)
data class HabitLogEntity(
    val habitId: String,
    val date: LocalDate,
    val count: Int,
    val updatedAt: Instant = Instant.now(),
)

@Serializable
@Entity(tableName = "reminder_event", indices = [Index(value = ["type", "at"])])
data class ReminderEventEntity(
    @PrimaryKey val id: String = newId(),
    val type: ReminderType,
    val action: ReminderAction,
    val at: Instant,
    val refId: String? = null,
)

@Serializable
@Entity(tableName = "weekly_review")
data class WeeklyReviewEntity(
    @PrimaryKey val weekStart: LocalDate,
    val reviewedAt: Instant = Instant.now(),
    val acceptedNextPlan: Boolean = false,
    val notes: String = "",
)
