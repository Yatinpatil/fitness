package com.fittrack.domain

import com.fittrack.data.db.AppJson
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.GoalEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SleepLogEntity
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.data.seed.FoodSeed
import com.fittrack.domain.activity.SedentaryMath
import com.fittrack.domain.goals.GoalData
import com.fittrack.domain.goals.GoalMath
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.GoalType
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.nutrition.PhotoEstimator
import com.fittrack.domain.nutrition.PhotoItem
import com.fittrack.domain.nutrition.PhotoReply
import com.fittrack.domain.nutrition.PhotoSchema
import com.fittrack.domain.review.MonthData
import com.fittrack.domain.review.MonthlyReviewCalculator
import com.fittrack.domain.sleep.SleepMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class PhotoEstimateTest {
    private val foods = FoodSeed.all.associateBy { it.id }

    @Test fun catalogMatchesArePricedByTheAppAndOthersUseTheModelEstimate() {
        val reply = PhotoReply(
            isFood = true, description = "Roti, dal and a samosa",
            items = listOf(
                PhotoItem(name = "Roti", foodId = "roti", quantity = 2.0, unit = "roti", kcal = 999.0, confidence = "high"),
                PhotoItem(name = "Dal", foodId = "dal", quantity = 1.0, unit = "bowl", grams = 200.0, confidence = "medium"),   // unit not in list → grams
                PhotoItem(name = "Paneer tikka masala", foodId = "", quantity = 1.0, unit = "bowl", grams = 180.0,
                    kcal = 380.0, proteinG = 16.0, carbsG = 12.0, fatG = 28.0, fiberG = -1.0, confidence = "low"),
                PhotoItem(name = "Mystery", foodId = "", kcal = 9000.0, confidence = "low"),                                   // dropped
                PhotoItem(name = "Garnish", foodId = "", kcal = 0.0),                                                           // dropped
            ),
            uncertainty = "Oil in the dal can't be seen.", followUp = "Was there ghee on the rotis?",
        )
        val e = PhotoEstimator.build(reply, foods)
        assertEquals(3, e.items.size)
        assertEquals(208.0, e.items[0].kcal, 0.5)                    // catalog, not the model's 999
        assertEquals("HIGH", e.items[0].photoConfidence)
        assertEquals("g", e.items[1].unit)                           // fell back to the estimated weight
        assertEquals(200.0, e.items[1].quantity, 0.001)
        assertNull("estimated items have no food id", e.items[2].foodId)
        assertEquals(380.0, e.items[2].kcal, 0.001)
        assertNull("fiber -1 means unknown", e.items[2].fiberG)
        assertEquals(2, e.notes.size)
        // Range widens with lower confidence: 208±15%, 200±25%, 380±40%.
        assertTrue(e.kcalLow < e.totals.kcal && e.kcalHigh > e.totals.kcal)
        assertEquals(((208 * 0.85 + 200 * 0.75 + 380 * 0.6) / 10).toInt() * 10.0, e.kcalLow.toDouble(), 10.0)
        assertEquals("Was there ghee on the rotis?", e.followUp)
    }

    @Test fun notFoodGivesNoItems() {
        val e = PhotoEstimator.build(PhotoReply(isFood = false, items = listOf(PhotoItem(name = "Cat", kcal = 100.0))), foods)
        assertFalse(e.isFood)
        assertTrue(e.items.isEmpty())
    }

    @Test fun modelRepliesParseAndTheSchemaIsClosed() {
        val json = """{"is_food":true,"description":"Idli and sambar","items":[{"name":"Idli","food_id":"idli","quantity":3,"unit":"piece",
            "grams":120,"kcal":170,"protein_g":5,"carbs_g":35,"fat_g":1,"fiber_g":2,"confidence":"high"}],"uncertainty":"","follow_up":""}"""
        val r = AppJson.decodeFromString(PhotoReply.serializer(), json)
        assertEquals("idli", r.items.single().foodId)
        assertEquals(168.0, PhotoEstimator.build(r, foods).items.single().kcal, 0.5)
        fun walk(n: Any?) {
            if (n is Map<*, *>) {
                if (n["type"] == "object") {
                    assertEquals(false, n["additionalProperties"])
                    assertEquals((n["properties"] as Map<*, *>).keys, (n["required"] as List<*>).toSet())
                }
                n.values.forEach(::walk)
            } else if (n is List<*>) n.forEach(::walk)
        }
        walk(PhotoSchema.schema)
    }
}

class SleepAndSedentaryTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun bedtimeBeforeMidnightBelongsToTheEveningBefore() {
        val d = LocalDate.of(2026, 12, 1)
        val (bed, wake) = SleepMath.interval(d, LocalTime.of(23, 30), LocalTime.of(6, 45), zone)
        assertEquals(435, SleepMath.minutes(bed, wake))
        assertEquals(d.minusDays(1), bed.atZone(zone).toLocalDate())
        val (bed2, wake2) = SleepMath.interval(d, LocalTime.of(0, 30), LocalTime.of(7, 0), zone)
        assertEquals(390, SleepMath.minutes(bed2, wake2))
        assertEquals("7 h 15 min", SleepMath.label(435))
    }

    @Test fun summaryAveragesNightsAndHandlesBedtimesAroundMidnight() {
        val today = LocalDate.of(2026, 12, 1)
        fun night(daysAgo: Long, bed: LocalTime, wake: LocalTime, q: Int? = null): SleepLogEntity {
            val (b, w) = SleepMath.interval(today.minusDays(daysAgo), bed, wake, zone)
            return SleepLogEntity(date = today.minusDays(daysAgo), bedtime = b, wakeTime = w, durationMin = SleepMath.minutes(b, w), quality = q)
        }
        val logs = listOf(
            night(0, LocalTime.of(23, 30), LocalTime.of(6, 30), 4), night(1, LocalTime.of(0, 30), LocalTime.of(7, 30), 3),
            night(2, LocalTime.of(23, 0), LocalTime.of(7, 0)), night(9, LocalTime.of(1, 0), LocalTime.of(6, 0)),
            // A nap on the same day doesn't replace the night.
            SleepLogEntity(date = today, bedtime = Instant.parse("2026-12-01T09:00:00Z"), wakeTime = Instant.parse("2026-12-01T09:30:00Z"), durationMin = 30),
        )
        val s = SleepMath.summary(logs, today, zone)
        assertEquals(420, s.lastNight!!.durationMin)
        assertEquals(3, s.nights7)
        assertEquals((7.0 + 7.0 + 8.0) / 3, s.avg7!!, 0.001)
        assertEquals(5.0, s.prevAvg7!!, 0.001)
        assertEquals(LocalTime.of(23, 40), s.typicalBedtime)            // 23:30, 00:30, 23:00 → about 23:40, not midday
        assertEquals(3.5, s.avgQuality!!, 0.001)
        assertTrue(SleepMath.trend(s)!!.contains("more a night"))
    }

    @Test fun sedentaryHoursFromHealthConnectSteps() {
        val hourly = MutableList(24) { 0 }.also { it[8] = 1200; it[9] = 100; it[10] = 50; it[11] = 30; it[12] = 900; it[13] = 120 }
        val s = SedentaryMath.fromHourly(hourly, wakeHour = 7, nowHour = 14)
        assertEquals(7, s.wakingHours)                 // 7..13
        assertEquals(5, s.stillHours)                  // 7, 9, 10, 11, 13
        assertEquals(3, s.longestStillHours)           // 9–11
        assertTrue(SedentaryMath.describe(s)!!.contains("5 of 7 waking hours"))
        assertEquals(hourly, SedentaryMath.decode(SedentaryMath.encode(hourly)))
        assertNull(SedentaryMath.decode("1,2,3"))
        val logs = SedentaryMath.fromLogs(Instant.parse("2026-12-01T04:00:00Z"), Instant.parse("2026-12-01T01:30:00Z"), Instant.parse("2026-12-01T06:10:00Z"))
        assertEquals(130L, logs.minutesSinceMoved)
        assertEquals("Last movement logged 2 h 10 min ago", SedentaryMath.describe(logs))
        assertNull(SedentaryMath.describe(SedentaryMath.fromLogs(null, Instant.parse("2026-12-01T05:30:00Z"), Instant.parse("2026-12-01T06:00:00Z"))))
    }
}

class GoalsAndMonthTest {
    private val today = LocalDate.of(2026, 12, 1)
    private fun weight(daysAgo: Long, kg: Double) = MetricEntryEntity(type = MetricType.WEIGHT, value = kg,
        measuredAt = today.minusDays(daysAgo).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant(), date = today.minusDays(daysAgo))
    private fun session(daysAgo: Long) = WorkoutSessionEntity(title = "W", kind = WorkoutKind.FULL_BODY, date = today.minusDays(daysAgo),
        startedAt = today.minusDays(daysAgo).atTime(18, 0).atZone(ZoneId.systemDefault()).toInstant(),
        endedAt = today.minusDays(daysAgo).atTime(18, 40).atZone(ZoneId.systemDefault()).toInstant())

    private fun data(weights: List<MetricEntryEntity> = emptyList(), sessions: List<WorkoutSessionEntity> = emptyList(), steps: List<DailyStepsEntity> = emptyList()) =
        GoalData(today, weights, emptyList(), sessions, steps, emptyList())

    @Test fun weightGoalProgressUsesTheWeeklyAverageAndFlagsSteepDates() {
        val d = data(listOf(weight(24, 80.0), weight(23, 80.0), weight(2, 78.4), weight(1, 78.6), weight(0, 78.5)))
        val g = GoalEntity(type = GoalType.BODY_WEIGHT, targetValue = 75.0, startValue = 80.0, targetDate = today.plusDays(28))
        val v = GoalMath.evaluate(g, d, UnitSystem.METRIC)
        assertEquals(78.5, v.current!!, 0.01)
        assertEquals(0.3f, v.fraction!!, 0.01f)       // 1.5 of 5 kg
        assertFalse(v.reached)
        assertTrue(v.headline, v.headline.startsWith("78.5 kg now · 3.5 kg to go"))
        assertTrue(v.detail!!, v.detail!!.contains("steep pace"))   // 3.5 kg in 4 weeks is ~0.9 kg/week (>1% of 78.5)
        assertTrue(v.detail!!.contains("Recent trend"))
        val easy = GoalMath.evaluate(g.copy(targetDate = today.plusDays(120)), d, UnitSystem.METRIC)
        assertFalse(easy.detail!!.contains("steep"))
        assertTrue(GoalMath.evaluate(g.copy(targetValue = 79.0), d, UnitSystem.METRIC).reached)
    }

    @Test fun habitStyleGoalsMeasureFromLogs() {
        val d = data(sessions = (0L until 10L).map { session(it * 2) },
            steps = listOf(DailyStepsEntity(today, DataSource.MANUAL, 9000), DailyStepsEntity(today.minusDays(1), DataSource.MANUAL, 7000)))
        val workouts = GoalMath.evaluate(GoalEntity(type = GoalType.WEEKLY_WORKOUTS, targetValue = 3.0, startValue = 1.0), d, UnitSystem.METRIC)
        assertEquals(2.5, workouts.current!!, 0.001)                // 10 sessions in 28 days
        assertEquals(0.75f, workouts.fraction!!, 0.001f)
        val steps = GoalMath.evaluate(GoalEntity(type = GoalType.DAILY_STEPS, targetValue = 8000.0), d, UnitSystem.METRIC)
        assertTrue(steps.reached)
        val none = GoalMath.evaluate(GoalEntity(type = GoalType.LIFT, targetValue = 20.0, exerciseId = "goblet_squat"), d, UnitSystem.METRIC)
        assertNull(none.current)
        assertTrue(none.headline.contains("Log this exercise"))
        assertTrue(GoalMath.title(GoalEntity(type = GoalType.BODY_WEIGHT, targetValue = 72.0, targetDate = LocalDate.of(2027, 3, 1)), UnitSystem.METRIC, null)
            .startsWith("Weigh 72 kg by 1 Mar 2027"))
    }

    @Test fun monthlyReviewCountsTheMonthOnly() {
        val p = ProfileEntity(stepGoal = 8000)
        val m = YearMonth.of(2026, 11)
        val sessions = listOf(session(1), session(5), session(12), session(40)) // 30 Nov, 26 Nov, 19 Nov; the last is in October
        val r = MonthlyReviewCalculator.calculate(
            MonthData(
                month = m, today = today, profile = p, weekStart = { it.minusDays((it.dayOfWeek.value - 1).toLong()) },
                planned = emptyList(), sessions = sessions, activities = emptyList(),
                steps = listOf(DailyStepsEntity(LocalDate.of(2026, 11, 10), DataSource.MANUAL, 10000), DailyStepsEntity(LocalDate.of(2026, 11, 11), DataSource.MANUAL, 6000)),
                checkIns = emptyList(), sleep = emptyList(),
                weights = listOf(weight(28, 80.0), weight(2, 79.0)), habits = emptyList(), habitLogs = emptyList(), history = emptyList(), meals = emptyList(),
            ),
        )
        assertEquals(30, r.days)
        assertEquals(3, r.totalWorkouts)
        assertEquals(120, r.workoutMinutes)
        assertEquals(8000, r.avgSteps)
        assertEquals(1, r.stepGoalDays)
        assertEquals(6, r.weeks.size)                   // Mon 26 Oct … Mon 30 Nov
        assertEquals(80.0, r.weightStartKg!!, 0.001)
        assertEquals(79.0, r.weightEndKg!!, 0.001)
        assertNotNull(r.observations.firstOrNull { it.contains("Average weight") })
    }
}
