package com.fittrack.domain

import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.domain.activity.PhoneStepMath
import com.fittrack.domain.activity.PhoneStepMath.Reading
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.review.ActivityMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PhoneStepMathTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 1)
    private fun ms(h: Int, m: Int = 0, d: LocalDate = day) = LocalDateTime.of(d, java.time.LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    /** A reading at wall time [atMs] on a phone that booted at [bootMs]. */
    private fun r(value: Long, atMs: Long, bootMs: Long = ms(6, 0, day.minusDays(3))) = Reading(value, atMs, atMs - bootMs)

    private fun total(m: Map<LocalDate, List<Int>>) = m.values.sumOf { it.sum() }

    @Test fun differenceWithinOneHour() {
        val out = PhoneStepMath.split(r(10_000, ms(9, 5)), r(10_800, ms(9, 50)), zone)
        assertEquals(setOf(day), out.keys)
        assertEquals(800, out[day]!![9])
        assertEquals(800, total(out))
    }

    @Test fun spreadsAcrossHoursByTimeAndKeepsTheExactTotal() {
        // 9:30 → 11:00 with 901 steps: a third in hour 9, two thirds in hour 10, nothing lost to rounding.
        val out = PhoneStepMath.split(r(0 + 1000, ms(9, 30)), r(1901, ms(11, 0)), zone)
        val h = out[day]!!
        assertEquals(901, h.sum())
        assertEquals(300, h[9])
        assertEquals(601, h[10])
        assertEquals(0, h[11])
    }

    @Test fun walkAcrossMidnightLandsOnBothDays() {
        val out = PhoneStepMath.split(r(5000, ms(23, 30)), r(5600, ms(0, 30, day.plusDays(1))), zone)
        assertEquals(300, out[day]!![23])
        assertEquals(300, out[day.plusDays(1)]!![0])
    }

    @Test fun restartIsDetectedAndCountsStepsSinceBoot() {
        val prev = r(12_000, ms(8, 0))
        val boot = ms(12, 0)
        // After the restart the counter starts again from zero: 700 steps since 12:00.
        val cur = Reading(700, ms(13, 0), ms(13, 0) - boot)
        assertTrue(PhoneStepMath.rebooted(prev, cur))
        val out = PhoneStepMath.split(prev, cur, zone)
        assertEquals(700, total(out))
        assertEquals(700, out[day]!![12])
    }

    @Test fun restartWithMoreStepsThanBeforeIsStillARestart() {
        val prev = Reading(300, ms(8, 0), elapsedMs = 2 * 3600_000L)
        val cur = Reading(900, ms(10, 0), elapsedMs = 30 * 60_000L)   // time since boot went down
        assertTrue(PhoneStepMath.rebooted(prev, cur))
        assertEquals(900, total(PhoneStepMath.split(prev, cur, zone)))
    }

    @Test fun firstReadingCountsOnlyWhenThePhoneStartedToday() {
        val bootToday = ms(7, 0)
        val first = Reading(2400, ms(9, 0), ms(9, 0) - bootToday)
        val out = PhoneStepMath.split(null, first, zone)
        assertEquals(2400, total(out))
        assertEquals(1200, out[day]!![7])
        assertEquals(1200, out[day]!![8])

        val bootEarlier = r(50_000, ms(9, 0))
        assertTrue(PhoneStepMath.split(null, bootEarlier, zone).isEmpty())
    }

    @Test fun noStepsOrGlitchesAddNothing() {
        assertTrue(PhoneStepMath.split(r(500, ms(9)), r(500, ms(10)), zone).isEmpty())
        assertTrue(PhoneStepMath.split(r(500, ms(9)), r(500 + PhoneStepMath.MAX_STEPS_PER_READING + 1, ms(10)), zone).isEmpty())
    }

    @Test fun clockSetBackPutsStepsInTheCurrentHour() {
        // Same boot (elapsed time grows) but the wall clock moved back an hour.
        val prev = Reading(1000, ms(10, 0), elapsedMs = 5 * 3600_000L)
        val cur = Reading(1250, ms(9, 30), elapsedMs = 5 * 3600_000L + 30 * 60_000L)
        val out = PhoneStepMath.split(prev, cur, zone)
        assertEquals(250, out[day]!![9])
        assertEquals(250, total(out))
    }

    @Test fun veryLongGapsAreSpreadOverTheLastWeekOnly() {
        val out = PhoneStepMath.split(r(0 + 10, ms(9, 0, day.minusDays(40))), r(70_010, ms(9, 0)), zone)
        assertEquals(70_000, total(out))
        assertTrue(out.keys.all { !it.isBefore(day.minusDays(7)) })
    }

    @Test fun mergeAddsHourByHour() {
        val a = List(24) { if (it == 9) 100 else 0 }
        val b = List(24) { if (it == 9) 50 else if (it == 10) 5 else 0 }
        val m = PhoneStepMath.merge(a, b)
        assertEquals(150, m[9]); assertEquals(5, m[10]); assertEquals(24, m.size)
        assertEquals(55, PhoneStepMath.merge(null, b).sum())
    }

    @Test fun countedStepsBeatManualAndTheHigherCountWins() {
        val rows = listOf(
            DailyStepsEntity(day, DataSource.MANUAL, 20_000),
            DailyStepsEntity(day, DataSource.HEALTH_CONNECT, 6_000),
            DailyStepsEntity(day, DataSource.PHONE, 6_400),
            DailyStepsEntity(day.minusDays(1), DataSource.MANUAL, 3_000),
            DailyStepsEntity(day.minusDays(2), DataSource.HEALTH_CONNECT, 9_000),
            DailyStepsEntity(day.minusDays(2), DataSource.PHONE, 7_000),
        )
        val r = ActivityMath.resolvedSteps(rows)
        assertEquals(DataSource.PHONE, r[day]!!.source)
        assertEquals(DataSource.MANUAL, r[day.minusDays(1)]!!.source)
        assertEquals(9_000, r[day.minusDays(2)]!!.steps)
    }
}
