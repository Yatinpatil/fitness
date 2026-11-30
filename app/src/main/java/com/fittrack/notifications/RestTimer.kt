package com.fittrack.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.fittrack.ui.navigation.Routes
import java.time.Instant

/**
 * Rest timer that works with the screen off: an exact alarm fires [RestTimerReceiver] at the end of rest,
 * and an ongoing notification shows a live countdown. State lives in the database, so nothing is lost
 * if the process is killed mid-workout.
 */
class RestTimer(private val context: Context) {
    private val am: AlarmManager = context.getSystemService(AlarmManager::class.java)

    private fun pending(): PendingIntent = PendingIntent.getBroadcast(
        context, 77, Intent(context, RestTimerReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(endsAt: Instant) {
        val t = endsAt.toEpochMilli()
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pending())
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pending())
    }

    fun cancel() {
        am.cancel(pending())
        Notifications.cancel(context, Notifications.ID_REST_DONE)
    }

    fun showOngoing(title: String, sessionId: String, startedAt: Instant, restEndsAt: Instant?, paused: Boolean) {
        val b = Notifications.builder(context, Notifications.CH_WORKOUT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(Notifications.openApp(context, Routes.session(sessionId), 5))
            .setContentTitle(title)
        when {
            paused -> b.setContentText("Paused").setUsesChronometer(false).setShowWhen(false)
            restEndsAt != null && restEndsAt.isAfter(Instant.now()) ->
                b.setContentText("Resting").setUsesChronometer(true).setChronometerCountDown(true).setWhen(restEndsAt.toEpochMilli())
            else -> b.setContentText("Workout in progress").setUsesChronometer(true).setWhen(startedAt.toEpochMilli())
        }
        Notifications.post(context, Notifications.ID_ONGOING_WORKOUT, b.build())
    }

    fun clearOngoing() {
        Notifications.cancel(context, Notifications.ID_ONGOING_WORKOUT)
        cancel()
    }
}

class RestTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val n = Notifications.builder(context, Notifications.CH_REST)
            .setContentTitle("Rest done")
            .setContentText("Next set when you're ready.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setContentIntent(Notifications.openApp(context, null, 6))
            .build()
        Notifications.post(context, Notifications.ID_REST_DONE, n)
    }
}
