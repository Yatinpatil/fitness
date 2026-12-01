package com.fittrack.data.repo

import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.ReminderEventEntity
import com.fittrack.data.db.SleepLogEntity
import com.fittrack.data.db.WaterLogEntity
import com.fittrack.data.db.WeeklyReviewEntity
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.ReminderAction
import com.fittrack.domain.model.ReminderType
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ActivityRepository(private val db: AppDatabase) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    // ------------------------------------------------------------- activities
    fun activities(start: LocalDate, end: LocalDate): Flow<List<ActivityLogEntity>> = db.activityDao().observeRange(start, end)
    suspend fun activitiesOnce(start: LocalDate, end: LocalDate) = db.activityDao().getRange(start, end)
    fun recentActivities(limit: Int = 30) = db.activityDao().observeRecent(limit)
    suspend fun saveActivity(a: ActivityLogEntity) = db.activityDao().upsert(a)
    suspend fun deleteActivity(id: String) = db.activityDao().delete(id)

    suspend fun logMovementBreak(minutes: Int = 2, title: String = "Movement break"): String {
        val now = Instant.now()
        val a = ActivityLogEntity(
            type = ActivityType.MOVEMENT_BREAK, title = title, date = LocalDate.now(),
            startAt = now.minusSeconds(minutes * 60L), durationSec = minutes * 60, intensity = Intensity.EASY,
        )
        db.activityDao().upsert(a)
        recordReminder(ReminderType.MOVEMENT_BREAK, ReminderAction.DONE)
        return a.id
    }

    // ------------------------------------------------------------- steps
    fun steps(start: LocalDate, end: LocalDate): Flow<List<DailyStepsEntity>> = db.stepsDao().observeRange(start, end)
    suspend fun stepsOnce(start: LocalDate, end: LocalDate) = db.stepsDao().getRange(start, end)
    suspend fun setManualSteps(date: LocalDate, steps: Int?) {
        if (steps == null) db.stepsDao().delete(date, DataSource.MANUAL)
        else db.stepsDao().upsert(DailyStepsEntity(date, DataSource.MANUAL, steps))
    }

    // ------------------------------------------------------------- check-ins
    fun checkIn(date: LocalDate): Flow<CheckInEntity?> = db.checkInDao().observe(date)
    suspend fun checkInOnce(date: LocalDate) = db.checkInDao().get(date)
    fun checkIns(start: LocalDate, end: LocalDate) = db.checkInDao().observeRange(start, end)
    suspend fun checkInsOnce(start: LocalDate, end: LocalDate) = db.checkInDao().getRange(start, end)
    suspend fun saveCheckIn(c: CheckInEntity) = db.checkInDao().upsert(c.copy(updatedAt = Instant.now()))

    // ------------------------------------------------------------- metrics
    fun metrics(type: MetricType) = db.metricDao().observeByType(type)
    fun allMetrics() = db.metricDao().observeAll()
    suspend fun metricsOnce(type: MetricType, start: LocalDate, end: LocalDate) = db.metricDao().getByTypeRange(type, start, end)
    suspend fun addMetric(type: MetricType, value: Double, value2: Double? = null, at: Instant = Instant.now(), notes: String = "") =
        db.metricDao().upsert(
            MetricEntryEntity(type = type, value = value, value2 = value2, measuredAt = at, date = at.atZone(zone).toLocalDate(), notes = notes),
        )
    suspend fun deleteMetric(id: String) = db.metricDao().delete(id)

    // ------------------------------------------------------------- water
    fun water(date: LocalDate) = db.waterDao().observeForDate(date)
    fun waterTotals(start: LocalDate, end: LocalDate) = db.waterDao().observeTotals(start, end)
    suspend fun waterTotal(date: LocalDate) = db.waterDao().totalForDate(date)
    suspend fun addWater(ml: Int) = db.waterDao().insert(WaterLogEntity(date = LocalDate.now(), at = Instant.now(), amountMl = ml))

    /** Water for a given day (today = now, earlier days = midday). Returns the log id. */
    suspend fun addWaterOn(date: LocalDate, ml: Int): String {
        val at = if (date == LocalDate.now()) Instant.now() else date.atTime(12, 0).atZone(zone).toInstant()
        val w = WaterLogEntity(date = date, at = at, amountMl = ml)
        db.waterDao().insert(w)
        return w.id
    }
    suspend fun deleteWater(id: String) = db.waterDao().delete(id)

    // ------------------------------------------------------------- sleep
    fun sleep(start: LocalDate, end: LocalDate) = db.sleepDao().observeRange(start, end)
    suspend fun sleepOnce(start: LocalDate, end: LocalDate) = db.sleepDao().getRange(start, end)
    suspend fun saveSleep(s: SleepLogEntity) = db.sleepDao().upsert(s)
    suspend fun deleteSleep(id: String) = db.sleepDao().delete(id)

    // ------------------------------------------------------------- habits
    val habits: Flow<List<HabitEntity>> = db.habitDao().observeActive()
    val allHabits: Flow<List<HabitEntity>> = db.habitDao().observeAll()
    suspend fun habitsOnce() = db.habitDao().getActive()
    suspend fun habit(id: String) = db.habitDao().get(id)
    fun habitLogs(start: LocalDate, end: LocalDate) = db.habitDao().observeLogs(start, end)
    suspend fun habitLogsOnce(start: LocalDate, end: LocalDate) = db.habitDao().getLogs(start, end)
    suspend fun saveHabit(h: HabitEntity) = db.habitDao().upsert(h)
    suspend fun deleteHabit(id: String) = db.habitDao().delete(id)

    /** Tap to count; wraps back to zero after the target so a mistaken tap is easy to undo. */
    suspend fun tapHabit(habitId: String, date: LocalDate = LocalDate.now()) {
        val h = db.habitDao().get(habitId) ?: return
        val cur = db.habitDao().getLog(habitId, date)?.count ?: 0
        val next = if (cur >= h.targetPerDay) 0 else cur + 1
        if (next == 0) db.habitDao().deleteLog(habitId, date) else db.habitDao().upsertLog(HabitLogEntity(habitId, date, next))
    }

    suspend fun markHabitDone(habitId: String, date: LocalDate = LocalDate.now()) {
        val h = db.habitDao().get(habitId) ?: return
        db.habitDao().upsertLog(HabitLogEntity(habitId, date, h.targetPerDay))
    }

    // ------------------------------------------------------------- reminders / reviews
    fun reminderEventsSince(since: Instant) = db.reminderEventDao().observeSince(since)
    suspend fun recentReminderEvents(type: ReminderType, limit: Int) = db.reminderEventDao().recent(type, limit)
    suspend fun recordReminder(type: ReminderType, action: ReminderAction, refId: String? = null) =
        db.reminderEventDao().insert(ReminderEventEntity(type = type, action = action, at = Instant.now(), refId = refId))

    fun weeklyReview(weekStart: LocalDate) = db.weeklyReviewDao().observe(weekStart)
    suspend fun markReviewed(weekStart: LocalDate, accepted: Boolean) =
        db.weeklyReviewDao().upsert(WeeklyReviewEntity(weekStart = weekStart, acceptedNextPlan = accepted))
}
