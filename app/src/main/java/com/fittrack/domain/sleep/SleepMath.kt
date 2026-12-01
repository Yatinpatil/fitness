package com.fittrack.domain.sleep

import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.SleepLogEntity
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SleepSummary(
    val lastNight: SleepLogEntity?,
    /** Average hours over the last 7 nights with a log. */
    val avg7: Double?,
    /** Average hours over the 7 nights before that, for a simple trend. */
    val prevAvg7: Double?,
    val nights7: Int,
    /** Typical bedtime (as minutes after 18:00, so midnight doesn't split the average). */
    val typicalBedtime: LocalTime?,
    /** Standard deviation of bedtimes in minutes; lower = more regular. */
    val bedtimeSpreadMin: Int?,
    val avgQuality: Double?,
)

object SleepMath {
    /** Bed and wake clock times for the night ending on [wakeDate]; a bedtime after the wake time means the evening before. */
    fun interval(wakeDate: LocalDate, bed: LocalTime, wake: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Pair<Instant, Instant> {
        val wakeAt = LocalDateTime.of(wakeDate, wake)
        val bedDate = if (bed.isAfter(wake) || bed == wake) wakeDate.minusDays(1) else wakeDate
        val bedAt = LocalDateTime.of(bedDate, bed)
        return bedAt.atZone(zone).toInstant() to wakeAt.atZone(zone).toInstant()
    }

    fun minutes(bed: Instant, wake: Instant): Int = Duration.between(bed, wake).toMinutes().toInt().coerceAtLeast(0)

    /** One entry per wake date (the longest, so a nap doesn't replace the night). */
    fun nights(logs: List<SleepLogEntity>): Map<LocalDate, SleepLogEntity> =
        logs.groupBy { it.date }.mapValues { (_, l) -> l.maxBy { it.durationMin } }

    fun summary(logs: List<SleepLogEntity>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): SleepSummary {
        val byDate = nights(logs)
        val last7 = (0L..6L).mapNotNull { byDate[today.minusDays(it)] }
        val prev7 = (7L..13L).mapNotNull { byDate[today.minusDays(it)] }
        // Minutes after 18:00 so 23:30 and 00:30 average to midnight, not noon.
        val bedMinutes = last7.map { s ->
            val t = s.bedtime.atZone(zone).toLocalTime()
            val m = t.hour * 60 + t.minute - 18 * 60
            if (m < 0) m + 24 * 60 else m
        }
        val mean = bedMinutes.takeIf { it.isNotEmpty() }?.average()
        val spread = if (bedMinutes.size >= 3 && mean != null) sqrt(bedMinutes.map { (it - mean) * (it - mean) }.average()).roundToInt() else null
        return SleepSummary(
            lastNight = byDate[today],
            avg7 = last7.takeIf { it.isNotEmpty() }?.map { it.durationMin / 60.0 }?.average(),
            prevAvg7 = prev7.takeIf { it.isNotEmpty() }?.map { it.durationMin / 60.0 }?.average(),
            nights7 = last7.size,
            typicalBedtime = mean?.let { LocalTime.of(18, 0).plusMinutes(it.roundToInt().toLong()) },
            bedtimeSpreadMin = spread,
            avgQuality = last7.mapNotNull { it.quality }.takeIf { it.isNotEmpty() }?.average(),
        )
    }

    /** "7 h 20 min" */
    fun label(minutes: Int): String = if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h ${minutes % 60} min"

    /** Hours for a day: the sleep log if there is one, otherwise what the check-in said. */
    fun hoursFor(date: LocalDate, logs: Map<LocalDate, SleepLogEntity>, checkIns: List<CheckInEntity>): Double? =
        logs[date]?.let { it.durationMin / 60.0 } ?: checkIns.firstOrNull { it.date == date }?.sleepHours

    /** Plain-language trend for the last week vs the one before. Null when there isn't enough to compare. */
    fun trend(s: SleepSummary): String? {
        val now = s.avg7 ?: return null
        val before = s.prevAvg7 ?: return null
        val diff = ((now - before) * 60).roundToInt()
        return when {
            abs(diff) < 15 -> "About the same as the week before."
            diff > 0 -> "About ${label(diff)} more a night than the week before."
            else -> "About ${label(-diff)} less a night than the week before."
        }
    }
}
