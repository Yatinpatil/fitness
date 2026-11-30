package com.fittrack.domain

import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.seed.ExerciseSeed
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.SessionStatus
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.progression.ProgressionAction
import com.fittrack.domain.progression.ProgressionEngine
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.domain.records.RecordType
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.domain.review.ActivityMath
import com.fittrack.domain.review.SuggestedChange
import com.fittrack.domain.review.WeekData
import com.fittrack.domain.review.WeeklyReviewCalculator
import com.fittrack.notifications.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class ProgressionTest {
    private val catalog = ExerciseSeed.all.associateBy { it.id }
    private val profile = ProfileEntity(equipment = setOf(Equipment.DUMBBELLS))
    private val t0 = Instant.parse("2026-11-01T10:00:00Z")

    private fun session(id: String, day: Long, ex: String, weight: Double?, vararg reps: Int, d: Discomfort = Discomfort.NONE, min: Int = 8, max: Int = 12) =
        reps.mapIndexed { i, r ->
            SetHistoryRow(id, t0.plusSeconds(day * 86400), ex, i, SetType.WORKING, r, weight, null, null, min, max, d)
        }

    @Test fun increasesLoadAfterTwoSessionsAtTopOfRange() {
        val rows = session("a", 0, "goblet_squat", 20.0, 12, 12, 12) + session("b", 3, "goblet_squat", 20.0, 12, 12, 12)
        val s = ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog)!!
        assertEquals(ProgressionAction.INCREASE_LOAD, s.action)
        assertEquals(22.0, s.weightKg!!, 0.01)
        assertEquals(8, s.reps)
    }

    @Test fun holdsAfterOnlyOneSessionAtTop() {
        val rows = session("a", 0, "goblet_squat", 20.0, 10, 10, 9) + session("b", 3, "goblet_squat", 20.0, 12, 12, 12)
        assertEquals(ProgressionAction.HOLD, ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog)!!.action)
    }

    @Test fun addsRepsWithinRange() {
        val rows = session("a", 0, "goblet_squat", 20.0, 9, 9, 8)
        val s = ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog)!!
        assertEquals(ProgressionAction.ADD_REPS, s.action)
        assertEquals(9, s.reps)
    }

    @Test fun reducesAfterTwoSessionsBelowMinimum() {
        val rows = session("a", 0, "goblet_squat", 20.0, 6, 6, 5) + session("b", 3, "goblet_squat", 20.0, 7, 6, 6)
        val s = ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog)!!
        assertEquals(ProgressionAction.REDUCE_LOAD, s.action)
        assertTrue(s.weightKg!! < 20.0)
    }

    @Test fun discomfortBlocksProgression() {
        val rows = session("a", 0, "goblet_squat", 20.0, 12, 12, 12) +
            session("b", 3, "goblet_squat", 20.0, 12, 12, 12, d = Discomfort.MODERATE)
        assertEquals(ProgressionAction.REDUCE_LOAD, ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog)!!.action)
    }

    @Test fun ownedDumbbellsDecideTheNextWeight() {
        val p = profile.copy(dumbbellWeightsKg = listOf(5.0, 7.5, 12.5))
        val rows = session("a", 0, "goblet_squat", 7.5, 12, 12, 12) + session("b", 3, "goblet_squat", 7.5, 12, 12, 12)
        assertEquals(12.5, ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, p, catalog)!!.weightKg!!, 0.01)
        // Top of the owned set: suggest an extra set instead.
        val top = session("c", 0, "goblet_squat", 12.5, 12, 12, 12) + session("d", 3, "goblet_squat", 12.5, 12, 12, 12)
        assertEquals(ProgressionAction.ADD_SET, ProgressionEngine.suggest(catalog["goblet_squat"]!!, top, p, catalog)!!.action)
    }

    @Test fun imperialIncrementsAreRoundPounds() {
        val p = profile.copy(unitSystem = UnitSystem.IMPERIAL)
        val w = 40 * Units.KG_PER_LB
        val rows = session("a", 0, "goblet_squat", w, 12, 12, 12) + session("b", 3, "goblet_squat", w, 12, 12, 12)
        val next = ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, p, catalog)!!.weightKg!!
        assertEquals(45.0, next / Units.KG_PER_LB, 0.01)
    }

    @Test fun bodyweightProgressesToHarderVariation() {
        val ex = catalog["incline_pushup"]!!
        val p = ProfileEntity()
        val rows = session("a", 0, ex.id, null, 15, 15, 15, min = 8, max = 15) + session("b", 3, ex.id, null, 15, 15, 15, min = 8, max = 15)
        val s = ProgressionEngine.suggest(ex, rows, p, catalog, ex.repMin, ex.repMax)!!
        assertEquals(ProgressionAction.HARDER_VARIATION, s.action)
        assertEquals("pushup", s.nextExerciseId)
    }

    @Test fun lowReadinessTurnsIncreaseIntoHold() {
        val rows = session("a", 0, "goblet_squat", 20.0, 12, 12, 12) + session("b", 3, "goblet_squat", 20.0, 12, 12, 12)
        val s = ProgressionEngine.suggest(catalog["goblet_squat"]!!, rows, profile, catalog, readinessLow = true)!!
        assertEquals(ProgressionAction.HOLD, s.action)
    }

    @Test fun noHistoryNoSuggestion() {
        assertNull(ProgressionEngine.suggest(catalog["goblet_squat"]!!, emptyList(), profile, catalog))
    }
}

class ReadinessTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test fun unknownWithFewAnswers() {
        assertEquals(ReadinessLevel.UNKNOWN, ReadinessEngine.evaluate(null).level)
        assertEquals(ReadinessLevel.UNKNOWN, ReadinessEngine.evaluate(CheckInEntity(today, energy = 4)).level)
    }

    @Test fun goodDay() {
        val r = ReadinessEngine.evaluate(CheckInEntity(today, sleepHours = 8.0, sleepQuality = 4, energy = 4, stress = 2, soreness = 2))
        assertEquals(ReadinessLevel.GOOD, r.level)
    }

    @Test fun severeSorenessIsARedFlag() {
        val r = ReadinessEngine.evaluate(CheckInEntity(today, sleepHours = 8.0, energy = 5, soreness = 5))
        assertEquals(ReadinessLevel.LOW, r.level)
        assertTrue(r.factors.first().startsWith("Soreness"))
    }

    @Test fun shortSleepAndStressIsLow() {
        assertEquals(ReadinessLevel.LOW, ReadinessEngine.evaluate(CheckInEntity(today, sleepHours = 4.5, stress = 5, energy = 2)).level)
    }
}

class RecordsAndActivityTest {
    private val t0 = Instant.parse("2026-11-01T10:00:00Z")
    private fun row(s: String, day: Long, w: Double, r: Int) =
        SetHistoryRow(s, t0.plusSeconds(day * 86400), "goblet_squat", 0, SetType.WORKING, r, w, null, null, 8, 12, Discomfort.NONE)

    @Test fun firstSessionIsNotAPrButLaterImprovementIs() {
        val rows = listOf(row("a", 0, 20.0, 10), row("b", 3, 22.0, 8))
        assertTrue(RecordsCalculator.prsInSession("a", rows).isEmpty())
        val prs = RecordsCalculator.prsInSession("b", rows)
        assertTrue(prs.any { it.type == RecordType.HEAVIEST && it.value == 22.0 })
    }

    @Test fun epleyOnlyForLowReps() {
        assertNotNull(RecordsCalculator.e1rm(100.0, 5))
        assertNull(RecordsCalculator.e1rm(100.0, 20))
    }

    @Test fun overlappingIntervalsCountOnce() {
        val a = Instant.parse("2026-11-01T10:00:00Z")
        val minutes = ActivityMath.unionMinutes(listOf(a to a.plusSeconds(1800), a.plusSeconds(900) to a.plusSeconds(2700), a.plusSeconds(3600) to a.plusSeconds(4200)))
        assertEquals(55, minutes)
    }
}

class ReminderSchedulingTest {
    private val zone = ZoneOffset.UTC
    private val s = AppSettings(quietStart = LocalTime.of(22, 0), quietEnd = LocalTime.of(7, 0))

    @Test fun movementSlotsStayInsideWorkHours() {
        val now = ZonedDateTime.of(2026, 11, 30, 10, 5, 0, 0, zone) // Monday
        val next = ReminderScheduler.nextInterval(now, 60, LocalTime.of(9, 0), LocalTime.of(17, 0), setOf(1, 2, 3, 4, 5), s)!!
        assertEquals(LocalTime.of(11, 0), next.toLocalTime())
        val evening = ZonedDateTime.of(2026, 12, 4, 17, 30, 0, 0, zone) // Friday after work
        val monday = ReminderScheduler.nextInterval(evening, 60, LocalTime.of(9, 0), LocalTime.of(17, 0), setOf(1, 2, 3, 4, 5), s)!!
        assertEquals(1, monday.dayOfWeek.value)
        assertEquals(LocalTime.of(10, 0), monday.toLocalTime())
    }

    @Test fun quietHoursWrapMidnight() {
        assertTrue(ReminderScheduler.inQuiet(LocalTime.of(23, 30), s))
        assertTrue(ReminderScheduler.inQuiet(LocalTime.of(6, 0), s))
        assertTrue(!ReminderScheduler.inQuiet(LocalTime.of(12, 0), s))
    }

    @Test fun dailyOnlyOnChosenDays() {
        val now = ZonedDateTime.of(2026, 11, 30, 19, 0, 0, 0, zone) // Monday 19:00
        val next = ReminderScheduler.nextDaily(now, LocalTime.of(18, 0), setOf(7))!!
        assertEquals(7, next.dayOfWeek.value)
    }
}

class WeeklyReviewTest {
    private val ws = LocalDate.of(2026, 11, 23)
    private val profile = ProfileEntity(workoutDays = setOf(1, 3, 5), stepGoal = 8000)

    private fun planned(day: Long, status: PlannedStatus) = PlannedWorkoutEntity(
        date = ws.plusDays(day), originalDate = ws.plusDays(day), weekStart = ws, title = "W$day", kind = WorkoutKind.FULL_BODY,
        intensity = Intensity.HARD, estimatedMinutes = 30, targetMinutes = 30, status = status,
    )

    @Test fun lowAdherenceSuggestsALighterWeek() {
        val r = WeeklyReviewCalculator.calculate(
            WeekData(
                weekStart = ws, today = ws.plusDays(7), profile = profile,
                planned = listOf(planned(0, PlannedStatus.COMPLETED), planned(2, PlannedStatus.PLANNED), planned(4, PlannedStatus.PLANNED)),
                sessions = listOf(
                    WorkoutSessionEntity(title = "W0", kind = WorkoutKind.FULL_BODY, date = ws, startedAt = ws.atTime(18, 0).toInstant(ZoneOffset.UTC),
                        endedAt = ws.atTime(18, 40).toInstant(ZoneOffset.UTC), status = SessionStatus.COMPLETED),
                ),
                activities = listOf(ActivityLogEntity(type = ActivityType.WALK, date = ws.plusDays(1), startAt = ws.plusDays(1).atTime(12, 0).toInstant(ZoneOffset.UTC), durationSec = 1800)),
                steps = emptyList(), checkIns = emptyList(), weights = emptyList(), prevWeights = emptyList(),
                habits = emptyList(), habitLogs = emptyList(), history = emptyList(),
            ),
            ZoneOffset.UTC,
        )
        assertEquals(1, r.completedPlanned)
        assertEquals(2, r.missed)
        assertEquals(1.0 / 3, r.adherence!!, 0.001)
        assertEquals(40, r.workoutMinutes)
        assertEquals(2, r.activityDays)
        assertEquals(SuggestedChange.FEWER_DAYS, r.observations.first().change)
    }
}
