package com.fittrack.domain.activity

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/**
 * Sedentary time (spec §6.6). With hourly steps from Health Connect it counts waking hours with little movement;
 * without them it only says how long ago movement was last logged. Both are labelled with their source.
 */
data class Sedentary(
    /** Waking hours so far today with fewer than [SedentaryMath.STILL_STEPS] steps. Null without hourly data. */
    val stillHours: Int?,
    val wakingHours: Int?,
    /** Longest run of consecutive still hours. */
    val longestStillHours: Int?,
    /** Minutes since the last logged activity, workout or movement break (fallback). */
    val minutesSinceMoved: Long?,
    val fromSensor: Boolean,
)

object SedentaryMath {
    /** Under this many steps in an hour counts as a mostly still hour (roughly a couple of minutes of walking). */
    const val STILL_STEPS = 250

    fun encode(hourly: List<Int>): String = hourly.joinToString(",")
    fun decode(s: String?): List<Int>? = s?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 24 }

    /**
     * [wakeHour] is when the waking day starts (e.g. the end of quiet hours); the current, unfinished hour is left out.
     */
    fun fromHourly(hourly: List<Int>, wakeHour: Int, nowHour: Int): Sedentary {
        val hours = (wakeHour until nowHour).filter { it in 0..23 }
        if (hours.isEmpty()) return Sedentary(0, 0, 0, null, true)
        var still = 0
        var run = 0
        var longest = 0
        for (h in hours) {
            if (hourly[h] < STILL_STEPS) { still++; run++; longest = maxOf(longest, run) } else run = 0
        }
        return Sedentary(still, hours.size, longest, null, true)
    }

    /** Fallback from the app's own logs: time since the most recent end of any logged movement, counted from waking. */
    fun fromLogs(lastMovedEnd: Instant?, dayStart: Instant, now: Instant): Sedentary {
        val since = maxOf(lastMovedEnd ?: dayStart, dayStart)
        return Sedentary(null, null, null, Duration.between(since, now).toMinutes().coerceAtLeast(0), false)
    }

    fun wakeHour(quietEnd: LocalTime): Int = quietEnd.hour + if (quietEnd.minute >= 30) 1 else 0

    /** One line for Home/Activity, or null when there's nothing useful to say yet. */
    fun describe(s: Sedentary): String? = when {
        s.fromSensor && (s.wakingHours ?: 0) >= 2 ->
            "${s.stillHours} of ${s.wakingHours} waking hours with little movement" +
                (s.longestStillHours?.takeIf { it >= 2 }?.let { " · longest still stretch $it h" } ?: "")
        !s.fromSensor && (s.minutesSinceMoved ?: 0) >= 60 -> {
            val m = s.minutesSinceMoved ?: 0
            "Last movement logged ${if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"} ago"
        }
        else -> null
    }
}
