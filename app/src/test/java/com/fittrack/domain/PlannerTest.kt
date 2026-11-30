package com.fittrack.domain

import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.seed.ExerciseSeed
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Experience
import com.fittrack.domain.model.Goal
import com.fittrack.domain.model.MovementPattern
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.DurationEstimator
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.planner.PlanGenerator
import com.fittrack.domain.planner.PlanItem
import com.fittrack.domain.planner.WorkoutAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.random.Random

class PlannerTest {
    private val catalog = ExerciseSeed.all
    private val byId = catalog.associateBy { it.id }
    private val gen = PlanGenerator(catalog)
    private val monday = LocalDate.of(2026, 11, 30)

    private fun profile(
        goal: Goal = Goal.GENERAL_FITNESS,
        exp: Experience = Experience.BEGINNER,
        days: Set<Int> = setOf(1, 3, 5),
        minutes: Int = 30,
        equipment: Set<Equipment> = emptySet(),
        avoid: Set<BodyRegion> = emptySet(),
        lowImpact: Boolean = false,
    ) = ProfileEntity(
        primaryGoal = goal, experience = exp, workoutDays = days, sessionMinutes = minutes, equipment = equipment,
        avoidRegions = avoid, avoidHighImpact = lowImpact, onboardingComplete = true,
    )

    @Test fun seedIdsAreUniqueAndChainsResolve() {
        assertEquals(catalog.size, catalog.map { it.id }.toSet().size)
        catalog.forEach { e ->
            e.harderVariationId?.let { assertTrue("missing harder ${it} for ${e.id}", it in byId) }
            e.easierVariationId?.let { assertTrue("missing easier ${it} for ${e.id}", it in byId) }
        }
    }

    @Test fun beginnerBodyweightThreeDaysGetsSpacedFullBody() {
        val week = gen.generateWeek(profile(), monday)
        assertEquals(3, week.size)
        assertTrue(week.all { it.kind == WorkoutKind.FULL_BODY })
        week.forEach { w ->
            assertTrue("${w.title} ${w.estimatedMinutes} min", w.estimatedMinutes <= 30)
            w.items.forEach { assertTrue("${it.exerciseId} needs equipment", byId[it.exerciseId]!!.equipment.isEmpty()) }
            assertEquals("no duplicate exercises", w.items.size, w.items.map { it.exerciseId }.toSet().size)
        }
        // Main patterns are covered across the week.
        val patterns = week.flatMap { w -> w.items.map { byId[it.exerciseId]!!.pattern } }.toSet()
        assertTrue(patterns.containsAll(listOf(MovementPattern.SQUAT, MovementPattern.HINGE, MovementPattern.HORIZONTAL_PUSH)))
    }

    @Test fun restrictionsAreNeverViolated() {
        val p = profile(avoid = setOf(BodyRegion.KNEE, BodyRegion.WRIST), lowImpact = true, equipment = setOf(Equipment.DUMBBELLS))
        gen.generateWeek(p, monday).flatMap { it.items }.forEach { item ->
            val e = byId[item.exerciseId]!!
            assertFalse("${e.id} loads restricted region", e.stressRegions.any { it in p.avoidRegions })
            assertFalse("${e.id} is high impact", e.highImpact)
        }
    }

    @Test fun adjacentStrengthDaysUseUpperLowerSplit() {
        val week = gen.generateWeek(profile(days = setOf(1, 2, 3)), monday)
        val kinds = week.map { it.kind }
        assertEquals(listOf(WorkoutKind.UPPER, WorkoutKind.LOWER, WorkoutKind.UPPER), kinds)
    }

    @Test fun spreadOutMaximisesRest() {
        val dates = (0..6).map { monday.plusDays(it.toLong()) }
        val chosen = gen.spreadOut(dates, 3)
        val gaps = chosen.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
        assertTrue("gaps $gaps", gaps.all { it >= 2 })
    }

    @Test fun fourDaysForNonStrengthGoalKeepsAnEasyDay() {
        val week = gen.generateWeek(profile(days = setOf(1, 2, 4, 6), exp = Experience.INTERMEDIATE), monday)
        assertEquals(4, week.size)
        assertTrue(week.any { it.kind == WorkoutKind.CARDIO || it.kind == WorkoutKind.MOBILITY })
    }

    @Test fun generationFromMidWeekSkipsPastDays() {
        val week = gen.generateWeek(profile(), monday, fromDate = monday.plusDays(3))
        assertEquals(listOf(monday.plusDays(4)), week.map { it.date })
    }

    /** Property-style check over many random profiles: every plan respects equipment, restrictions, level and time. */
    @Test fun randomProfilesAlwaysProduceValidPlans() {
        val rnd = Random(42)
        repeat(300) {
            val p = profile(
                goal = Goal.entries.random(rnd),
                exp = Experience.entries.random(rnd),
                days = (1..7).filter { rnd.nextBoolean() }.toSet().ifEmpty { setOf(1) },
                minutes = listOf(10, 15, 20, 30, 45, 60).random(rnd),
                equipment = Equipment.entries.filter { rnd.nextInt(3) == 0 }.toSet(),
                avoid = BodyRegion.entries.filter { rnd.nextInt(5) == 0 }.toSet(),
                lowImpact = rnd.nextBoolean(),
            )
            val week = gen.generateWeek(p, monday)
            assertEquals(p.workoutDays.size, week.size)
            week.forEach { w ->
                w.items.forEach { item ->
                    val e = byId[item.exerciseId]!!
                    assertTrue("${e.id} not allowed for $p", ExerciseRules.isAllowed(e, p))
                    if (e.pattern != MovementPattern.MOBILITY && e.pattern != MovementPattern.CONDITIONING) {
                        assertTrue("${e.id} too hard", ExerciseRules.suitsLevel(e, p))
                    }
                    assertTrue(item.sets >= 1)
                }
                if (w.items.size > 2) assertTrue("${w.title} ${w.estimatedMinutes} > ${w.targetMinutes}", w.estimatedMinutes <= w.targetMinutes)
            }
        }
    }

    @Test fun fitToTimeDropsAccessoriesFirstAndRestores() {
        val items = listOf(
            PlanItem("goblet_squat", 3, 8, 12, null, 90, 1),
            PlanItem("db_floor_press", 3, 8, 12, null, 90, 1),
            PlanItem("db_rdl", 3, 8, 12, null, 90, 1),
            PlanItem("db_row", 3, 8, 12, null, 90, 1),
            PlanItem("db_split_squat", 3, 10, 12, null, 75, 2),
            PlanItem("db_curl", 2, 12, 15, null, 60, 3),
            PlanItem("plank", 3, 0, 0, 30, 45, 3),
        )
        val full = DurationEstimator.estimateMinutes(items, byId, 5)
        assertTrue(full > 30)
        val fit = WorkoutAdapter.fitToMinutes(items, byId, 20)
        assertTrue("${fit.estimatedMinutes}", fit.estimatedMinutes <= 20)
        val kept = fit.items.filter { !it.dropped }
        assertTrue(kept.any { it.priority == 1 })
        assertTrue("accessories dropped before main lifts", fit.items.filter { it.priority == 3 }.all { it.dropped })
        val restored = WorkoutAdapter.restore(fit.items)
        assertEquals(items.map { it.sets }, restored.map { it.sets })
        assertTrue(restored.none { it.dropped })
    }

    @Test fun shorteningKeepsPushAndPullAndRoundsRest() {
        val items = listOf(
            PlanItem("db_rdl", 3, 8, 12, null, 90, 1),
            PlanItem("db_row", 3, 8, 12, null, 90, 1),
            PlanItem("db_split_squat", 3, 8, 12, null, 90, 1),
            PlanItem("db_shoulder_press", 3, 8, 12, null, 90, 1),
        )
        // Room for three of four: the duplicate lower-body move goes, push and pull both stay.
        val fit = WorkoutAdapter.fitToMinutes(items, byId, 16)
        val kept = fit.items.filter { !it.dropped }.map { byId[it.exerciseId]!!.pattern }
        assertEquals(3, kept.size)
        assertTrue("lower kept: $kept", kept.any { it == MovementPattern.HINGE || it == MovementPattern.LUNGE })
        assertTrue("push kept: $kept", kept.any { it == MovementPattern.VERTICAL_PUSH || it == MovementPattern.HORIZONTAL_PUSH })
        assertTrue("pull kept: $kept", kept.any { it == MovementPattern.HORIZONTAL_PULL || it == MovementPattern.VERTICAL_PULL })
        fit.items.forEach { assertEquals("rest ${it.restSec} is a 15 s step", 0, it.restSec % 15) }
    }

    @Test fun quickTenMinuteSessionFits() {
        val w = gen.generateSingle(profile(equipment = setOf(Equipment.DUMBBELLS)), monday, WorkoutKind.FULL_BODY, 10)
        assertTrue(w.items.size >= 2)
        assertTrue("${w.estimatedMinutes}", w.estimatedMinutes <= 12)
    }

    @Test fun mobilityDaysAreCappedAndVaried() {
        val week = gen.generateWeek(profile(goal = Goal.MOBILITY, days = setOf(1, 2, 3, 5, 6), minutes = 45), monday)
        val mobility = week.filter { it.kind == WorkoutKind.MOBILITY }
        assertTrue(mobility.size >= 2)
        mobility.forEach { assertTrue(it.items.size <= PlanGenerator.MAX_MOBILITY_MOVES); assertTrue(it.estimatedMinutes <= 45) }
        val (a, b) = mobility.take(2).map { w -> w.items.map { it.exerciseId }.toSet() }
        assertTrue("two mobility days should differ", a != b)
    }

    @Test fun weekStartHelpers() {
        val sunday = monday.plusDays(6)
        assertEquals(monday, PlanGenerator.weekStartFor(sunday, 1))
        assertEquals(sunday, PlanGenerator.weekStartFor(sunday, 7))
        assertEquals(monday.plusDays(2), PlanGenerator.dateFor(monday, 3))
    }
}
