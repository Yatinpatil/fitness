package com.fittrack.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.fittrack.AppContainer
import com.fittrack.FitTrackApp
import com.fittrack.domain.Units
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.ReminderAction
import com.fittrack.domain.model.ReminderType
import com.fittrack.domain.planner.MovementBreaks
import com.fittrack.ui.navigation.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = (context.applicationContext as FitTrackApp).container
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handle(context.applicationContext, container, intent)
            } catch (_: Exception) {
                // Never crash a broadcast; next app start reschedules.
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(context: Context, c: AppContainer, intent: Intent) {
        val type = intent.getStringExtra(EXTRA_TYPE)?.let { runCatching { ReminderType.valueOf(it) }.getOrNull() }
        val ref = intent.getStringExtra(EXTRA_REF)
        when (intent.action) {
            ACTION_FIRE -> {
                if (type != null && fire(context, c, type, ref)) c.activity.recordReminder(type, ReminderAction.SHOWN, ref)
                c.reminders.rescheduleAll()
            }
            ACTION_DONE -> {
                when (type) {
                    ReminderType.MOVEMENT_BREAK -> c.activity.logMovementBreak()
                    ReminderType.HYDRATION -> { c.activity.addWater(250); c.activity.recordReminder(type, ReminderAction.DONE) }
                    ReminderType.HABIT -> if (ref != null) { c.activity.markHabitDone(ref); c.activity.recordReminder(type, ReminderAction.DONE, ref) }
                    else -> {}
                }
                type?.let { Notifications.cancel(context, notificationId(it, ref)) }
            }
            ACTION_SNOOZE -> if (type != null) {
                c.reminders.snooze(type, ref, c.settings.get().snoozeMinutes)
                c.activity.recordReminder(type, ReminderAction.SNOOZED, ref)
                Notifications.cancel(context, notificationId(type, ref))
            }
            ACTION_DISMISS -> if (type != null) c.activity.recordReminder(type, ReminderAction.DISMISSED, ref)
        }
    }

    /** Decide whether the reminder is still relevant and post it. Returns true if shown. */
    private suspend fun fire(context: Context, c: AppContainer, type: ReminderType, ref: String?): Boolean {
        val today = LocalDate.now()
        val s = c.settings.get()
        val id = notificationId(type, ref)
        val b = Notifications.builder(context, Notifications.CH_REMINDERS)
            .setAutoCancel(true)
            .setDeleteIntent(action(context, ACTION_DISMISS, type, ref))
        when (type) {
            ReminderType.WORKOUT -> {
                val open = c.plans.getRange(today, today).filter { it.status == PlannedStatus.PLANNED && it.sessionId == null }
                val w = open.firstOrNull() ?: return false
                b.setContentTitle("Today: ${w.title}")
                    .setContentText("About ${w.estimatedMinutes} min. Short on time? A 10–15 min version works too.")
                    .setContentIntent(Notifications.openApp(context, Routes.HOME, id))
            }
            ReminderType.MOVEMENT_BREAK -> {
                if (c.workouts.getActive() != null) return false
                val since = Instant.now().minusSeconds(s.movementIntervalMin * 30L)
                val recent = c.activity.activitiesOnce(today, today).any { it.startAt.plusSeconds(it.durationSec.toLong()).isAfter(since) }
                if (recent) return false
                val idea = MovementBreaks.pick(c.profiles.get(), LocalTime.now().toSecondOfDay() / 60)
                b.setContentTitle("Movement break: ${idea.title}")
                    .setContentText(idea.detail)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(idea.detail))
                    .setContentIntent(Notifications.openApp(context, Routes.ACTIVITY, id))
                    .addAction(0, "Done", action(context, ACTION_DONE, type, ref))
                    .addAction(0, "Snooze ${s.snoozeMinutes} min", action(context, ACTION_SNOOZE, type, ref))
            }
            ReminderType.HYDRATION -> {
                val goal = c.profiles.get()?.waterGoalMl
                val total = c.activity.waterTotal(today)
                if (goal != null && total >= goal) return false
                b.setContentTitle("Water break")
                    .setContentText(if (goal != null) "${Units.grouped(total)} of ${Units.grouped(goal)} ml today" else "Time for some water")
                    .setContentIntent(Notifications.openApp(context, Routes.ACTIVITY, id))
                    .addAction(0, "+250 ml", action(context, ACTION_DONE, type, ref))
                    .addAction(0, "Snooze", action(context, ACTION_SNOOZE, type, ref))
            }
            ReminderType.CHECK_IN -> {
                if (c.activity.checkInOnce(today) != null) return false
                b.setContentTitle("Quick check-in")
                    .setContentText("30 seconds: sleep, energy, stress, soreness. Skip it any time.")
                    .setContentIntent(Notifications.openApp(context, Routes.CHECKIN, id))
            }
            ReminderType.WEEKLY_REVIEW -> {
                b.setContentTitle("Your weekly review is ready")
                    .setContentText("See how the week went and preview next week's plan.")
                    .setContentIntent(Notifications.openApp(context, Routes.reviewRouteForToday(), id))
            }
            ReminderType.HABIT -> {
                val h = ref?.let { c.activity.habit(it) } ?: return false
                if (!h.active || today.dayOfWeek.value !in h.days) return false
                val log = c.activity.habitLogsOnce(today, today).firstOrNull { it.habitId == h.id }
                if ((log?.count ?: 0) >= h.targetPerDay) return false
                b.setContentTitle(h.name)
                    .setContentText("Habit reminder")
                    .setContentIntent(Notifications.openApp(context, Routes.ACTIVITY, id))
                    .addAction(0, "Done", action(context, ACTION_DONE, type, ref))
                    .addAction(0, "Snooze", action(context, ACTION_SNOOZE, type, ref))
            }
        }
        Notifications.post(context, id, b.build())
        return Notifications.canPost(context)
    }

    private fun action(context: Context, action: String, type: ReminderType, ref: String?): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TYPE, type.name)
            ref?.let { putExtra(EXTRA_REF, it) }
        }
        val code = ReminderScheduler.requestCode(type, ref) + action.hashCode() % 997
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val ACTION_FIRE = "com.fittrack.reminder.FIRE"
        const val ACTION_DONE = "com.fittrack.reminder.DONE"
        const val ACTION_SNOOZE = "com.fittrack.reminder.SNOOZE"
        const val ACTION_DISMISS = "com.fittrack.reminder.DISMISS"
        const val EXTRA_TYPE = "type"
        const val EXTRA_REF = "ref"

        fun notificationId(type: ReminderType, ref: String?): Int =
            100 + type.ordinal * 1000 + (ref?.let { Math.floorMod(it.hashCode(), 997) } ?: 0)
    }
}

/** Re-register alarms after reboot, app update or clock/time-zone change (alarms don't survive these). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = (context.applicationContext as FitTrackApp).container
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { container.reminders.rescheduleAll() }
                // After a restart or an app update, resume step counting (Android allows starting it from these broadcasts).
                runCatching { container.phoneSteps.ensureRunning() }
            } finally { pending.finish() }
        }
    }
}
