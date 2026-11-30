package com.fittrack.domain.planner

import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.Experience
import com.fittrack.domain.model.Goal
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.MovementPattern
import com.fittrack.domain.model.MovementPattern.CARRY
import com.fittrack.domain.model.MovementPattern.CONDITIONING
import com.fittrack.domain.model.MovementPattern.CORE
import com.fittrack.domain.model.MovementPattern.HINGE
import com.fittrack.domain.model.MovementPattern.HORIZONTAL_PULL
import com.fittrack.domain.model.MovementPattern.HORIZONTAL_PUSH
import com.fittrack.domain.model.MovementPattern.ISOLATION
import com.fittrack.domain.model.MovementPattern.LUNGE
import com.fittrack.domain.model.MovementPattern.MOBILITY
import com.fittrack.domain.model.MovementPattern.ROTATION
import com.fittrack.domain.model.MovementPattern.SQUAT
import com.fittrack.domain.model.MovementPattern.VERTICAL_PULL
import com.fittrack.domain.model.MovementPattern.VERTICAL_PUSH
import com.fittrack.domain.model.Muscle
import com.fittrack.domain.model.WorkoutKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class GeneratedWorkout(
    val date: LocalDate,
    val title: String,
    val kind: WorkoutKind,
    val intensity: Intensity,
    val targetMinutes: Int,
    val estimatedMinutes: Int,
    val activityType: ActivityType? = null,
    val items: List<PlanItem> = emptyList(),
)

/** One position in a workout blueprint: try [patterns] in order; [muscles] narrows isolation slots. */
data class Slot(val patterns: List<MovementPattern>, val priority: Int, val muscles: Set<Muscle> = emptySet())

/**
 * Rule-based weekly planner (spec §11). Deterministic: same inputs → same plan.
 *
 * Inputs: profile (goal, experience, days, minutes, equipment, restrictions), catalog,
 * and how often each exercise was used recently (to keep exercises stable for progression).
 */
class PlanGenerator(private val catalog: List<ExerciseEntity>) {

    private val byId = catalog.associateBy { it.id }

    fun generateWeek(
        profile: ProfileEntity,
        weekStart: LocalDate,
        recentUse: Map<String, Int> = emptyMap(),
        fromDate: LocalDate? = null,
    ): List<GeneratedWorkout> {
        val dates = profile.workoutDays
            .map { dateFor(weekStart, it) }
            .filter { fromDate == null || !it.isBefore(fromDate) }
            .sorted()
        if (dates.isEmpty()) return emptyList()

        val strengthCount = strengthDays(profile.primaryGoal, profile.experience, dates.size)
        val strengthDates = spreadOut(dates, strengthCount)
        val hasAdjacent = strengthDates.zipWithNext().any { (a, b) -> ChronoUnit.DAYS.between(a, b) <= 1 }
        val splits = splitFor(strengthDates.size, profile.experience, hasAdjacent)
        val easyRotation = easyDayRotation(profile)

        val usedThisWeek = mutableSetOf<String>()
        var fullBodyVariant = 0
        var easyIndex = 0
        var strengthIndex = 0

        return dates.map { date ->
            if (date in strengthDates) {
                val kind = splits[strengthIndex++]
                val variant = if (kind == WorkoutKind.FULL_BODY) fullBodyVariant++ else 0
                buildStrength(profile, date, kind, variant, profile.sessionMinutes, recentUse, usedThisWeek)
            } else {
                val kind = easyRotation[easyIndex++ % easyRotation.size]
                buildEasyDay(profile, date, kind, profile.sessionMinutes, recentUse, usedThisWeek)
            }
        }
    }

    /** A single ad-hoc workout, e.g. "short on time" or a quick session from the Train tab. */
    fun generateSingle(
        profile: ProfileEntity,
        date: LocalDate,
        kind: WorkoutKind,
        minutes: Int,
        recentUse: Map<String, Int> = emptyMap(),
        variant: Int = 0,
    ): GeneratedWorkout = when (kind) {
        WorkoutKind.CARDIO, WorkoutKind.MOBILITY -> buildEasyDay(profile, date, kind, minutes, recentUse, mutableSetOf())
        WorkoutKind.CIRCUIT -> buildCircuit(profile, date, minutes, recentUse, mutableSetOf())
        else -> buildStrength(profile, date, kind, variant, minutes, recentUse, mutableSetOf())
    }

    // ---------------------------------------------------------------- week structure

    internal fun strengthDays(goal: Goal, exp: Experience, available: Int): Int {
        val cap = when (goal) {
            Goal.STRENGTH -> when (exp) { Experience.BEGINNER -> 3; Experience.INTERMEDIATE -> 4; Experience.ADVANCED -> 5 }
            Goal.ENDURANCE, Goal.MOBILITY -> if (available <= 2) 1 else 2
            else -> if (exp == Experience.BEGINNER) 3 else if (exp == Experience.ADVANCED) 4 else 3
        }
        val wanted = minOf(cap, available)
        // Keep at least one easy day when the user trains 4+ days and the goal isn't pure strength.
        return if (available >= 4 && goal != Goal.STRENGTH) minOf(wanted, available - 1) else wanted
    }

    /** Choose [count] of [dates] maximising the smallest gap between chosen days (wrap-around aware). */
    internal fun spreadOut(dates: List<LocalDate>, count: Int): List<LocalDate> {
        if (count <= 0) return emptyList()
        if (count >= dates.size) return dates
        var best: List<LocalDate> = dates.take(count)
        var bestScore = Int.MIN_VALUE to Int.MIN_VALUE
        combinations(dates.indices.toList(), count).forEach { combo ->
            val chosen = combo.map { dates[it] }
            val gaps = chosen.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() } +
                (7 - ChronoUnit.DAYS.between(chosen.first(), chosen.last()).toInt())
            val score = gaps.min() to -gaps.count { it <= 1 }
            if (score.first > bestScore.first || (score.first == bestScore.first && score.second > bestScore.second)) {
                bestScore = score
                best = chosen
            }
        }
        return best
    }

    internal fun splitFor(count: Int, exp: Experience, hasAdjacent: Boolean): List<WorkoutKind> = when {
        count >= 5 && exp == Experience.ADVANCED ->
            listOf(WorkoutKind.PUSH, WorkoutKind.PULL, WorkoutKind.LEGS, WorkoutKind.UPPER, WorkoutKind.LOWER).take(count)
        count >= 4 -> List(count) { if (it % 2 == 0) WorkoutKind.UPPER else WorkoutKind.LOWER }
        hasAdjacent && count >= 2 -> List(count) { if (it % 2 == 0) WorkoutKind.UPPER else WorkoutKind.LOWER }
        else -> List(count) { WorkoutKind.FULL_BODY }
    }

    private fun easyDayRotation(p: ProfileEntity): List<WorkoutKind> {
        val base = when (p.primaryGoal) {
            Goal.ENDURANCE -> listOf(WorkoutKind.CARDIO, WorkoutKind.CARDIO, WorkoutKind.MOBILITY)
            Goal.MOBILITY -> listOf(WorkoutKind.MOBILITY, WorkoutKind.CARDIO)
            Goal.FAT_LOSS -> listOf(WorkoutKind.CIRCUIT, WorkoutKind.CARDIO)
            Goal.STRENGTH -> listOf(WorkoutKind.MOBILITY, WorkoutKind.CARDIO)
            else -> listOf(WorkoutKind.CARDIO, WorkoutKind.MOBILITY)
        }
        val extra = buildList {
            if (Goal.MOBILITY in p.secondaryGoals) add(WorkoutKind.MOBILITY)
            if (Goal.ENDURANCE in p.secondaryGoals || Goal.FAT_LOSS in p.secondaryGoals) add(WorkoutKind.CARDIO)
        }
        return (extra + base).distinct().ifEmpty { listOf(WorkoutKind.CARDIO) }
    }

    // ---------------------------------------------------------------- builders

    private fun buildStrength(
        p: ProfileEntity, date: LocalDate, kind: WorkoutKind, variant: Int, minutes: Int,
        recentUse: Map<String, Int>, usedThisWeek: MutableSet<String>,
    ): GeneratedWorkout {
        if (kind == WorkoutKind.CIRCUIT) return buildCircuit(p, date, minutes, recentUse, usedThisWeek)
        val slots = blueprint(kind, variant)
        val items = fillSlots(p, slots, recentUse, usedThisWeek) { slot, ex -> scheme(p, slot.priority, ex) }
        val fit = WorkoutAdapter.fitToMinutes(items, byId, minutes)
        // Freshly generated plans should not look "shortened": bake the fitted values in.
        val baked = fit.items.filter { !it.dropped }.map { it.copy(originalSets = null, originalRestSec = null) }
        val title = when (kind) {
            WorkoutKind.FULL_BODY -> "Full Body ${'A' + (variant % 3)}"
            else -> kind.label
        }
        return GeneratedWorkout(
            date = date, title = title, kind = kind, intensity = Intensity.HARD,
            targetMinutes = minutes, estimatedMinutes = fit.estimatedMinutes, items = baked,
        )
    }

    private fun buildCircuit(
        p: ProfileEntity, date: LocalDate, minutes: Int, recentUse: Map<String, Int>, usedThisWeek: MutableSet<String>,
    ): GeneratedWorkout {
        val slots = listOf(
            Slot(listOf(SQUAT, LUNGE), 2), Slot(listOf(HORIZONTAL_PUSH, VERTICAL_PUSH), 2), Slot(listOf(CONDITIONING), 2),
            Slot(listOf(HINGE), 2), Slot(listOf(HORIZONTAL_PULL, VERTICAL_PULL), 2), Slot(listOf(CONDITIONING), 3),
            Slot(listOf(CORE), 3),
        )
        val rounds = if (p.experience == Experience.BEGINNER) 2 else 3
        val items = fillSlots(p, slots, recentUse, usedThisWeek) { _, ex ->
            val isTime = ex.logType == LogType.TIME || ex.logType == LogType.WEIGHT_TIME
            PlanItem(
                exerciseId = ex.id, sets = rounds,
                repMin = if (isTime) 0 else if (ex.logType == LogType.REPS) ex.repMin else 10,
                repMax = if (isTime) 0 else if (ex.logType == LogType.REPS) ex.repMax else 15,
                durationSec = if (isTime) (ex.durationSec ?: 30).coerceAtMost(40) else null,
                restSec = 20, priority = 2,
            )
        }
        val fit = WorkoutAdapter.fitToMinutes(items, byId, minutes)
        val baked = fit.items.filter { !it.dropped }.map { it.copy(originalSets = null, originalRestSec = null) }
        return GeneratedWorkout(date, "Circuit", WorkoutKind.CIRCUIT, Intensity.MODERATE, minutes, fit.estimatedMinutes, items = baked)
    }

    private fun buildEasyDay(
        p: ProfileEntity, date: LocalDate, kind: WorkoutKind, minutes: Int,
        recentUse: Map<String, Int>, usedThisWeek: MutableSet<String>,
    ): GeneratedWorkout = when (kind) {
        WorkoutKind.CIRCUIT -> buildCircuit(p, date, minutes, recentUse, usedThisWeek)
        WorkoutKind.MOBILITY -> {
            val warmup = 0
            val candidates = catalog.filter { it.pattern == MOBILITY && ExerciseRules.isAllowed(it, p) }
                .sortedWith(compareByDescending<ExerciseEntity> { it.isFavorite }.thenBy { it.id in usedThisWeek }.thenBy { it.id })
            val chosen = mutableListOf<PlanItem>()
            for (ex in candidates) {
                if (chosen.size >= MAX_MOBILITY_MOVES) break
                val item = PlanItem(
                    exerciseId = ex.id, sets = 2, repMin = ex.repMin, repMax = ex.repMax,
                    durationSec = if (ex.logType == LogType.TIME) ex.durationSec ?: 30 else null,
                    restSec = 10, priority = 2,
                )
                if (chosen.isNotEmpty() && DurationEstimator.estimateMinutes(chosen + item, byId, warmup) > minutes) break
                chosen += item
                usedThisWeek += ex.id
            }
            // Long sessions: add a third round rather than ever more different moves.
            for (i in chosen.indices) {
                val more = chosen[i].copy(sets = 3)
                val trial = chosen.toMutableList().also { it[i] = more }
                if (DurationEstimator.estimateMinutes(trial, byId, warmup) <= minutes) chosen[i] = more
            }
            GeneratedWorkout(
                date, "Mobility Flow", WorkoutKind.MOBILITY, Intensity.EASY, minutes,
                DurationEstimator.estimateMinutes(chosen, byId, warmup), items = chosen,
            )
        }
        else -> {
            val brisk = p.avoidHighImpact || p.experience == Experience.BEGINNER || p.primaryGoal != Goal.ENDURANCE
            val type = if (brisk) ActivityType.WALK else ActivityType.RUN
            val target = maxOf(20, minutes)
            GeneratedWorkout(
                date, if (type == ActivityType.WALK) "Brisk Walk" else "Easy Run", WorkoutKind.CARDIO,
                if (type == ActivityType.WALK) Intensity.EASY else Intensity.MODERATE, target, target, type,
            )
        }
    }

    // ---------------------------------------------------------------- slot filling

    internal fun blueprint(kind: WorkoutKind, variant: Int): List<Slot> = when (kind) {
        WorkoutKind.FULL_BODY -> when (variant % 3) {
            0 -> listOf(
                Slot(listOf(SQUAT, LUNGE), 1), Slot(listOf(HORIZONTAL_PUSH, VERTICAL_PUSH), 1), Slot(listOf(HINGE), 1),
                Slot(listOf(HORIZONTAL_PULL, VERTICAL_PULL), 1), Slot(listOf(LUNGE, SQUAT), 2), Slot(listOf(CORE), 3),
                Slot(listOf(CARRY, ROTATION, CORE), 3),
            )
            1 -> listOf(
                Slot(listOf(HINGE), 1), Slot(listOf(VERTICAL_PULL, HORIZONTAL_PULL), 1), Slot(listOf(LUNGE, SQUAT), 1),
                Slot(listOf(VERTICAL_PUSH, HORIZONTAL_PUSH), 1), Slot(listOf(CORE), 2), Slot(listOf(ROTATION, CORE), 3),
                Slot(listOf(ISOLATION), 3, setOf(Muscle.BICEPS, Muscle.TRICEPS, Muscle.SHOULDERS)),
            )
            else -> listOf(
                Slot(listOf(SQUAT, LUNGE), 1), Slot(listOf(HORIZONTAL_PULL, VERTICAL_PULL), 1),
                Slot(listOf(HORIZONTAL_PUSH, VERTICAL_PUSH), 1), Slot(listOf(HINGE), 1), Slot(listOf(CARRY, CORE), 2),
                Slot(listOf(ISOLATION), 3, setOf(Muscle.GLUTES, Muscle.CALVES, Muscle.HAMSTRINGS)), Slot(listOf(CORE), 3),
            )
        }
        WorkoutKind.UPPER -> listOf(
            Slot(listOf(HORIZONTAL_PUSH), 1), Slot(listOf(HORIZONTAL_PULL), 1), Slot(listOf(VERTICAL_PUSH, HORIZONTAL_PUSH), 2),
            Slot(listOf(VERTICAL_PULL, HORIZONTAL_PULL), 2), Slot(listOf(ISOLATION), 3, setOf(Muscle.BICEPS)),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.TRICEPS)), Slot(listOf(ISOLATION), 3, setOf(Muscle.SHOULDERS)),
        )
        WorkoutKind.LOWER -> listOf(
            Slot(listOf(SQUAT, LUNGE), 1), Slot(listOf(HINGE), 1), Slot(listOf(LUNGE, SQUAT), 2),
            Slot(listOf(ISOLATION, HINGE), 3, setOf(Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.QUADS)),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.CALVES)), Slot(listOf(CORE), 3),
        )
        WorkoutKind.PUSH -> listOf(
            Slot(listOf(HORIZONTAL_PUSH), 1), Slot(listOf(VERTICAL_PUSH), 1), Slot(listOf(HORIZONTAL_PUSH, VERTICAL_PUSH), 2),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.SHOULDERS)), Slot(listOf(ISOLATION), 3, setOf(Muscle.TRICEPS)),
        )
        WorkoutKind.PULL -> listOf(
            Slot(listOf(VERTICAL_PULL, HORIZONTAL_PULL), 1), Slot(listOf(HORIZONTAL_PULL), 1),
            Slot(listOf(HORIZONTAL_PULL, ISOLATION), 2, setOf(Muscle.SHOULDERS, Muscle.BACK)),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.BICEPS)), Slot(listOf(CORE), 3),
        )
        WorkoutKind.LEGS -> listOf(
            Slot(listOf(SQUAT), 1), Slot(listOf(HINGE), 1), Slot(listOf(LUNGE), 2),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.HAMSTRINGS, Muscle.QUADS, Muscle.GLUTES)),
            Slot(listOf(ISOLATION), 3, setOf(Muscle.CALVES)),
        )
        WorkoutKind.CORE -> listOf(
            Slot(listOf(CORE), 2), Slot(listOf(ROTATION, CORE), 2), Slot(listOf(CORE), 2), Slot(listOf(CARRY, CORE), 3),
        )
        else -> blueprint(WorkoutKind.FULL_BODY, variant)
    }

    private fun fillSlots(
        p: ProfileEntity,
        slots: List<Slot>,
        recentUse: Map<String, Int>,
        usedThisWeek: MutableSet<String>,
        prescribe: (Slot, ExerciseEntity) -> PlanItem,
    ): List<PlanItem> {
        val inWorkout = mutableSetOf<String>()
        val items = mutableListOf<PlanItem>()
        for (slot in slots) {
            val pick = pickFor(p, slot, recentUse, usedThisWeek, inWorkout) ?: continue
            inWorkout += pick.id
            usedThisWeek += pick.id
            items += prescribe(slot, pick)
        }
        return items
    }

    internal fun pickFor(
        p: ProfileEntity, slot: Slot, recentUse: Map<String, Int>, usedThisWeek: Set<String>, inWorkout: Set<String>,
    ): ExerciseEntity? {
        for (pattern in slot.patterns) {
            val candidates = catalog.filter { ex ->
                ex.pattern == pattern && ex.id !in inWorkout &&
                    ExerciseRules.isAllowed(ex, p) && ExerciseRules.suitsLevel(ex, p) &&
                    (slot.muscles.isEmpty() || ex.primaryMuscle in slot.muscles)
            }
            val best = candidates.maxWithOrNull(
                compareBy<ExerciseEntity> { score(it, p, slot, recentUse, usedThisWeek) }.thenByDescending { it.id },
            )
            if (best != null) return best
        }
        return null
    }

    private fun score(ex: ExerciseEntity, p: ProfileEntity, slot: Slot, recentUse: Map<String, Int>, usedThisWeek: Set<String>): Int {
        var s = 0
        if (ex.isFavorite) s += 50
        s += minOf(40, (recentUse[ex.id] ?: 0) * 8) // continuity helps progression
        if (slot.priority == 1 && ex.isCompound) s += 15
        if (ex.logType == LogType.WEIGHT_REPS || ex.logType == LogType.REPS) s += 5
        if (ex.difficulty == p.experience) s += 6 else if (ex.difficulty.level == p.experience.level - 1) s += 3
        if (ex.equipment.isNotEmpty()) s += 4 // use what the user owns: easier to progress with load
        if (ex.harderVariationId != null && ex.easierVariationId != null) s += 3 // middle of a progression chain
        if (ex.id in usedThisWeek) s -= 12
        return s
    }

    internal fun scheme(p: ProfileEntity, priority: Int, ex: ExerciseEntity): PlanItem {
        val beginner = p.experience == Experience.BEGINNER
        data class S(val sets: Int, val min: Int, val max: Int, val rest: Int)
        val s = when (p.primaryGoal) {
            Goal.STRENGTH -> when (priority) {
                1 -> if (beginner) S(3, 6, 10, 120) else S(4, 5, 8, 150)
                2 -> S(3, 8, 12, 90)
                else -> S(if (p.experience == Experience.ADVANCED) 3 else 2, 10, 15, 60)
            }
            Goal.ENDURANCE -> when (priority) {
                1 -> S(3, 12, 15, 60)
                2 -> S(if (beginner) 2 else 3, 12, 15, 45)
                else -> S(2, 15, 20, 45)
            }
            else -> when (priority) {
                1 -> S(3, 8, 12, 90)
                2 -> S(if (beginner) 2 else 3, 10, 12, 75)
                else -> S(2, 12, 15, 60)
            }
        }
        return when (ex.logType) {
            LogType.TIME, LogType.WEIGHT_TIME -> PlanItem(
                ex.id, sets = minOf(s.sets, 3), repMin = 0, repMax = 0, durationSec = ex.durationSec ?: 30,
                restSec = minOf(s.rest, 60), priority = priority,
            )
            // Bodyweight: the exercise's own rep range is the realistic one.
            LogType.REPS -> PlanItem(ex.id, s.sets, ex.repMin, ex.repMax, null, maxOf(45, minOf(s.rest, ex.restSec + 30)), priority)
            LogType.DISTANCE_TIME -> PlanItem(ex.id, 1, 0, 0, ex.durationSec ?: 600, 60, priority)
            LogType.WEIGHT_REPS -> PlanItem(ex.id, s.sets, s.min, s.max, null, s.rest, priority)
        }
    }

    companion object {
        const val MAX_MOBILITY_MOVES = 10

        /** Date of ISO day-of-week [isoDay] within the week starting [weekStart]. */
        fun dateFor(weekStart: LocalDate, isoDay: Int): LocalDate {
            val offset = ((isoDay - weekStart.dayOfWeek.value) + 7) % 7
            return weekStart.plusDays(offset.toLong())
        }

        fun weekStartFor(date: LocalDate, weekStartDay: Int): LocalDate {
            val back = ((date.dayOfWeek.value - weekStartDay) + 7) % 7
            return date.minusDays(back.toLong())
        }

        internal fun <T> combinations(items: List<T>, k: Int): List<List<T>> {
            if (k == 0) return listOf(emptyList())
            if (items.size < k) return emptyList()
            val head = items.first()
            val tail = items.drop(1)
            return combinations(tail, k - 1).map { listOf(head) + it } + combinations(tail, k)
        }
    }
}
