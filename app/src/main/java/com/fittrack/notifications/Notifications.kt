package com.fittrack.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fittrack.MainActivity
import com.fittrack.R

object Notifications {
    const val CH_REMINDERS = "reminders"
    const val CH_REST = "rest_timer"
    const val CH_WORKOUT = "active_workout"
    const val CH_STEPS = "step_counting"

    const val ID_ONGOING_WORKOUT = 1
    const val ID_REST_DONE = 2
    const val ID_STEPS = 3

    const val EXTRA_ROUTE = "route"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Workout, movement break, water, habit and review reminders"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REST, "Rest timer", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts when a rest period ends"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_WORKOUT, "Workout in progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the current workout and rest countdown"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_STEPS, "Step counting", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shown while FitTrack counts steps with the phone's sensor. You can hide this channel; counting continues."
                setShowBadge(false)
            },
        )
    }

    fun canPost(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun openApp(context: Context, route: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            route?.let { putExtra(EXTRA_ROUTE, it) }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun builder(context: Context, channel: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_fittrack)
            .setColor(0xFF2BA89A.toInt())

    @Suppress("MissingPermission")
    fun post(context: Context, id: Int, n: android.app.Notification) {
        if (canPost(context)) NotificationManagerCompat.from(context).notify(id, n)
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)
}
