package com.fittrack.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ProfileEntity::class,
        ExerciseEntity::class,
        TemplateEntity::class,
        TemplateExerciseEntity::class,
        PlannedWorkoutEntity::class,
        PlannedExerciseEntity::class,
        WorkoutSessionEntity::class,
        SessionExerciseEntity::class,
        SetLogEntity::class,
        ActivityLogEntity::class,
        DailyStepsEntity::class,
        CheckInEntity::class,
        MetricEntryEntity::class,
        WaterLogEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
        ReminderEventEntity::class,
        WeeklyReviewEntity::class,
        CoachConversationEntity::class,
        CoachMessageEntity::class,
        CoachActionEntity::class,
        CoachUsageEntity::class,
        FoodItemEntity::class,
        MealLogEntity::class,
        MealItemEntity::class,
        MealTemplateEntity::class,
        SleepLogEntity::class,
        GoalEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun templateDao(): TemplateDao
    abstract fun planDao(): PlanDao
    abstract fun sessionDao(): SessionDao
    abstract fun activityDao(): ActivityDao
    abstract fun stepsDao(): StepsDao
    abstract fun checkInDao(): CheckInDao
    abstract fun metricDao(): MetricDao
    abstract fun waterDao(): WaterDao
    abstract fun habitDao(): HabitDao
    abstract fun reminderEventDao(): ReminderEventDao
    abstract fun weeklyReviewDao(): WeeklyReviewDao
    abstract fun backupDao(): BackupDao
    abstract fun coachDao(): CoachDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun sleepDao(): SleepDao
    abstract fun goalDao(): GoalDao

    companion object {
        const val SCHEMA_VERSION = 4

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "fittrack.db")
                // Schema changes ship explicit Migrations; never fall back to destructive migration for personal data.
                .addMigrations(*Migrations.ALL)
                .build()
    }
}
