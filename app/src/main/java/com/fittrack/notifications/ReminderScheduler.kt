package com.fittrack.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.repo.ActivityRepository
import com.fittrack.data.repo.ProfileRepository
import com.fittrack.domain.model.ReminderType
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Local reminders via AlarmManager inexact "allow while idle" alarms, which still fire in Doze
 * (a phone lying on a desk), unlike deferred WorkManager jobs. Timing may drift by a few minutes; that's
 * disclosed in settings. Every fire re-schedules the next one, and boot/time changes call [rescheduleAll].
 */
class ReminderScheduler(
    private val context: Context,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val activity: ActivityRepository,
) {
    private val am: AlarmManager = context.getSystemService(AlarmManager::class.java)

    suspend fun rescheduleAll(now: ZonedDateTime = ZonedDateTime.now()) {
        val s = settings.get()
        val p = profiles.get()
        val allDays = (1..7).toSet()

        val workoutTime = p?.preferredWorkoutTime?.minusMinutes(s.workoutReminderLeadMin.toLong())
        schedule(ReminderType.WORKOUT, null,
            if (s.workoutReminder && workoutTime != null && p?.onboardingComplete == true) nextDaily(now, workoutTime, allDays) else null)
        schedule(ReminderType.MOVEMENT_BREAK, null,
            if (s.movementReminders) nextInterval(now, s.movementIntervalMin, s.workStart, s.workEnd, s.workDays, s) else null)
        schedule(ReminderType.HYDRATION, null,
            if (s.hydrationReminders) nextInterval(now, s.hydrationIntervalMin, LocalTime.of(8, 0), LocalTime.of(21, 0), allDays, s) else null)
        schedule(ReminderType.CHECK_IN, null, if (s.checkInReminder) nextDaily(now, s.checkInTime, allDays) else null)
        schedule(ReminderType.WEEKLY_REVIEW, null,
            if (s.weeklyReviewReminder) nextDaily(now, s.weeklyReviewTime, setOf(s.weeklyReviewDay)) else null)

        activity.habitsOnce().forEach { h ->
            schedule(ReminderType.HABIT, h.id, h.reminderTime?.let { nextDaily(now, it, h.days) })
        }
    }

    fun snooze(type: ReminderType, refId: String?, minutes: Int) {
        val at = System.currentTimeMillis() + minutes * 60_000L
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(type, refId, snooze = true))
    }

    fun cancelHabit(habitId: String) = am.cancel(pending(ReminderType.HABIT, habitId, snooze = false))

    private fun schedule(type: ReminderType, refId: String?, at: ZonedDateTime?) {
        val pi = pending(type, refId, snooze = false)
        if (at == null) am.cancel(pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pi)
    }

    private fun pending(type: ReminderType, refId: String?, snooze: Boolean): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
            putExtra(ReminderReceiver.EXTRA_TYPE, type.name)
            refId?.let { putExtra(ReminderReceiver.EXTRA_REF, it) }
        }
        return PendingIntent.getBroadcast(context, requestCode(type, refId, snooze), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        fun requestCode(type: ReminderType, refId: String?, snooze: Boolean = false): Int =
            1000 + type.ordinal * 100_000 + (if (snooze) 50_000 else 0) + (refId?.let { Math.floorMod(it.hashCode(), 49_999) } ?: 0)

        fun inQuiet(t: LocalTime, s: AppSettings): Boolean =
            if (s.quietStart <= s.quietEnd) !t.isBefore(s.quietStart) && t.isBefore(s.quietEnd)
            else !t.isBefore(s.quietStart) || t.isBefore(s.quietEnd)

        /** Next occurrence of [time] on one of [days] (ISO), strictly after [now]. */
        fun nextDaily(now: ZonedDateTime, time: LocalTime, days: Set<Int>): ZonedDateTime? {
            if (days.isEmpty()) return null
            for (d in 0..7) {
                val c = now.toLocalDate().plusDays(d.toLong()).atTime(time).atZone(now.zone)
                if (c.isAfter(now) && c.dayOfWeek.value in days) return c
            }
            return null
        }

        /** Next slot every [intervalMin] inside [start, end] on [days], skipping quiet hours. */
        fun nextInterval(
            now: ZonedDateTime, intervalMin: Int, start: LocalTime, end: LocalTime, days: Set<Int>, s: AppSettings,
        ): ZonedDateTime? {
            if (days.isEmpty() || intervalMin < 15) return null
            for (d in 0..7) {
                val date = now.toLocalDate().plusDays(d.toLong())
                if (date.dayOfWeek.value !in days) continue
                var t = date.atTime(start).plusMinutes(intervalMin.toLong())
                val endDt = date.atTime(end)
                while (!t.isAfter(endDt)) {
                    val z = t.atZone(now.zone)
                    if (z.isAfter(now.plusSeconds(30)) && !inQuiet(t.toLocalTime(), s)) return z
                    t = t.plusMinutes(intervalMin.toLong())
                }
            }
            return null
        }
    }
}
