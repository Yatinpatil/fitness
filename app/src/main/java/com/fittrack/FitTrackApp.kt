package com.fittrack

import android.app.Application
import android.content.Context
import com.fittrack.data.backup.BackupRepository
import com.fittrack.data.coach.CoachRepository
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.health.HealthConnectRepository
import com.fittrack.data.prefs.CoachKeyStore
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.repo.ActivityRepository
import com.fittrack.data.repo.CatalogRepository
import com.fittrack.data.repo.NutritionRepository
import com.fittrack.data.repo.PhotoStore
import com.fittrack.data.repo.PlanRepository
import com.fittrack.data.repo.ProfileRepository
import com.fittrack.data.repo.WorkoutRepository
import com.fittrack.data.steps.PhoneStepCounter
import com.fittrack.notifications.BackgroundWork
import com.fittrack.notifications.Notifications
import com.fittrack.notifications.ReminderScheduler
import com.fittrack.notifications.RestTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency wiring. One instance per process. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = AppDatabase.build(context)
    val settings = SettingsRepository(context)
    val profiles = ProfileRepository(db)
    val catalog = CatalogRepository(db, settings)
    val workouts = WorkoutRepository(db)
    val plans = PlanRepository(db, catalog, profiles, workouts, settings)
    val activity = ActivityRepository(db)
    val nutrition = NutritionRepository(db, settings, PhotoStore(context))
    val health = HealthConnectRepository(context, db, settings)
    val backup = BackupRepository(context, db, settings, catalog, nutrition)
    val reminders = ReminderScheduler(context, settings, profiles, activity)
    val restTimer = RestTimer(context)
    val coach = CoachRepository(db, settings, CoachKeyStore(context), profiles, catalog, plans, workouts, activity, nutrition, reminders, appScope)
    val phoneSteps = PhoneStepCounter(context, db, settings)
}

class FitTrackApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.createChannels(this)
        container.appScope.launch {
            runCatching { container.settings.migrateUi() }
            container.catalog.ensureSeeded()
            container.nutrition.ensureSeeded()
            runCatching { container.nutrition.cleanupPhotos() }
            runCatching { container.plans.ensureCurrentWeek() }
            runCatching { container.reminders.rescheduleAll() }
            runCatching { BackgroundWork.schedule(this@FitTrackApp, container.settings.get()) }
        }
    }
}
