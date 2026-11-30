package com.fittrack.domain.progression

import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.domain.Units
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.LogType
import com.fittrack.domain.model.MovementPattern
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.planner.ExerciseRules
import kotlin.math.floor
import kotlin.math.roundToInt

enum class ProgressionAction { INCREASE_LOAD, HOLD, REDUCE_LOAD, ADD_REPS, ADD_SET, ADD_TIME, HARDER_VARIATION }

data class ProgressionSuggestion(
    val exerciseId: String,
    val action: ProgressionAction,
    val weightKg: Double? = null,
    val reps: Int? = null,
    val durationSec: Int? = null,
    val nextExerciseId: String? = null,
    val reason: String,
)

/** One past session's working sets for an exercise. */
data class SessionPerformance(
    val sessionId: String,
    val sets: List<SetHistoryRow>,
    val repMin: Int,
    val repMax: Int,
    val discomfort: Discomfort,
) {
    val topWeight: Double? get() = sets.mapNotNull { it.weightKg }.maxOrNull()
    val setsAtTop: List<SetHistoryRow> get() = topWeight?.let { w -> sets.filter { it.weightKg == w } } ?: sets
}

/**
 * Double progression (spec §6.5 / §11.4), rule-based and conservative:
 * add reps within the range; once every working set hits the top of the range in two consecutive sessions
 * at the same load, with no discomfort flagged, suggest the smallest available load increase.
 * Suggestions are never applied automatically.
 */
object ProgressionEngine {

    fun history(rows: List<SetHistoryRow>): List<SessionPerformance> =
        rows.filter { it.type == SetType.WORKING }
            .groupBy { it.sessionId }
            .values
            .sortedByDescending { it.first().startedAt }
            .map { sets ->
                val first = sets.first()
                SessionPerformance(first.sessionId, sets.sortedBy { it.setIndex }, first.repMin, first.repMax, first.discomfort)
            }

    fun suggest(
        exercise: ExerciseEntity,
        rows: List<SetHistoryRow>,
        profile: ProfileEntity,
        catalog: Map<String, ExerciseEntity>,
        targetRepMin: Int = exercise.repMin,
        targetRepMax: Int = exercise.repMax,
        targetDurationSec: Int? = exercise.durationSec,
        currentSets: Int = exercise.defaultSets,
        readinessLow: Boolean = false,
    ): ProgressionSuggestion? {
        val sessions = history(rows.filter { it.exerciseId == exercise.id })
        if (sessions.isEmpty()) return null
        val last = sessions.first()
        val u = profile.unitSystem

        if (last.discomfort == Discomfort.MODERATE || last.discomfort == Discomfort.SEVERE) {
            val w = last.topWeight
            return ProgressionSuggestion(
                exercise.id, if (w != null) ProgressionAction.REDUCE_LOAD else ProgressionAction.HOLD,
                weightKg = w?.let { lowerWeight(it, exercise, profile) },
                reason = "You flagged ${last.discomfort.label.lowercase()} discomfort last time. Go lighter or swap the exercise; " +
                    "if pain persists or worsens, get it checked by a professional.",
            )
        }

        val suggestion = when (exercise.logType) {
            LogType.WEIGHT_REPS -> weighted(exercise, sessions, profile, targetRepMin, targetRepMax, currentSets, u)
            LogType.REPS -> bodyweight(exercise, sessions, profile, catalog, targetRepMin, targetRepMax, currentSets)
            LogType.TIME, LogType.WEIGHT_TIME -> timed(exercise, sessions, profile, catalog, targetDurationSec ?: 30)
            LogType.DISTANCE_TIME -> null
        } ?: return null

        if (readinessLow && suggestion.action in setOf(
                ProgressionAction.INCREASE_LOAD, ProgressionAction.HARDER_VARIATION, ProgressionAction.ADD_SET,
            )
        ) {
            return suggestion.copy(
                action = ProgressionAction.HOLD,
                weightKg = last.topWeight,
                nextExerciseId = null,
                reason = "Ready to progress, but today's check-in is low. Repeat last session; progress next time.",
            )
        }
        return suggestion
    }

    private fun hitTop(s: SessionPerformance, repMax: Int): Boolean =
        s.setsAtTop.isNotEmpty() && s.setsAtTop.all { (it.reps ?: 0) >= repMax }

    private fun belowMin(s: SessionPerformance, repMin: Int): Boolean = s.setsAtTop.any { (it.reps ?: 0) < repMin }

    private fun weighted(
        ex: ExerciseEntity, sessions: List<SessionPerformance>, p: ProfileEntity, repMin: Int, repMax: Int, sets: Int, u: UnitSystem,
    ): ProgressionSuggestion? {
        val last = sessions.first()
        val w = last.topWeight ?: return null
        val prev = sessions.getOrNull(1)
        val wl = Units.formatWeight(w, u)
        val sameLoadTwice = prev != null && prev.topWeight == w && prev.discomfort == Discomfort.NONE

        if (hitTop(last, repMax) && sameLoadTwice && hitTop(prev!!, repMax)) {
            val next = higherWeight(w, ex, p)
            return if (next != null) {
                ProgressionSuggestion(
                    ex.id, ProgressionAction.INCREASE_LOAD, weightKg = next, reps = repMin,
                    reason = "Every set hit $repMax reps at $wl in your last two sessions. " +
                        "Try ${Units.formatWeight(next, u)} for $repMin+ reps.",
                )
            } else if (sets < 4) {
                ProgressionSuggestion(
                    ex.id, ProgressionAction.ADD_SET, weightKg = w, reps = repMax,
                    reason = "You've maxed the range at $wl and there's no heavier weight in your set. Add a set.",
                )
            } else {
                ProgressionSuggestion(
                    ex.id, ProgressionAction.ADD_REPS, weightKg = w, reps = repMax + 3,
                    reason = "No heavier weight available. Slow the lowering (3 s) or extend to ${repMax + 3} reps.",
                )
            }
        }
        if (hitTop(last, repMax)) {
            return ProgressionSuggestion(
                ex.id, ProgressionAction.HOLD, weightKg = w, reps = repMax,
                reason = "Top of the range at $wl once. Repeat it to confirm before adding weight.",
            )
        }
        if (belowMin(last, repMin)) {
            val twice = prev != null && prev.topWeight == w && belowMin(prev, repMin)
            return if (twice) {
                val lower = lowerWeight(w, ex, p)
                ProgressionSuggestion(
                    ex.id, ProgressionAction.REDUCE_LOAD, weightKg = lower, reps = repMin,
                    reason = "Reps fell below $repMin at $wl twice. A small step down to " +
                        "${Units.formatWeight(lower, u)} lets you build back up.",
                )
            } else {
                ProgressionSuggestion(
                    ex.id, ProgressionAction.HOLD, weightKg = w, reps = repMin,
                    reason = "Below the $repMin-rep target last time. Keep $wl and aim for $repMin+.",
                )
            }
        }
        val minReps = last.setsAtTop.minOf { it.reps ?: 0 }
        val target = (minReps + 1).coerceAtMost(repMax)
        return ProgressionSuggestion(
            ex.id, ProgressionAction.ADD_REPS, weightKg = w, reps = target,
            reason = "Keep $wl and add a rep where you can (aim for $target).",
        )
    }

    private fun bodyweight(
        ex: ExerciseEntity, sessions: List<SessionPerformance>, p: ProfileEntity, catalog: Map<String, ExerciseEntity>,
        repMin: Int, repMax: Int, sets: Int,
    ): ProgressionSuggestion {
        val last = sessions.first()
        val prev = sessions.getOrNull(1)
        if (hitTop(last, repMax) && prev != null && prev.discomfort == Discomfort.NONE && hitTop(prev, repMax)) {
            val harder = ex.harderVariationId?.let { catalog[it] }?.takeIf { ExerciseRules.isAllowed(it, p) }
            return when {
                harder != null -> ProgressionSuggestion(
                    ex.id, ProgressionAction.HARDER_VARIATION, nextExerciseId = harder.id, reps = harder.repMin,
                    reason = "$repMax+ reps on every set twice in a row. Ready for ${harder.name}.",
                )
                sets < 4 -> ProgressionSuggestion(
                    ex.id, ProgressionAction.ADD_SET, reps = repMax,
                    reason = "$repMax+ reps on every set twice in a row. Add a set.",
                )
                else -> ProgressionSuggestion(
                    ex.id, ProgressionAction.ADD_REPS, reps = repMax + 3,
                    reason = "Make it harder with a slower tempo or aim for ${repMax + 3} reps.",
                )
            }
        }
        val minReps = last.sets.minOf { it.reps ?: 0 }
        return if (minReps < repMin) {
            val easier = ex.easierVariationId?.let { catalog[it] }?.takeIf { ExerciseRules.isAllowed(it, p) }
            ProgressionSuggestion(
                ex.id, ProgressionAction.HOLD, reps = repMin,
                nextExerciseId = easier?.id,
                reason = if (easier != null) "Below $repMin reps last time. Repeat, or use ${easier.name} to build up."
                else "Below $repMin reps last time. Repeat and aim for $repMin+.",
            )
        } else {
            ProgressionSuggestion(
                ex.id, ProgressionAction.ADD_REPS, reps = (minReps + 1).coerceAtMost(repMax),
                reason = "Add a rep where you can (aim for ${(minReps + 1).coerceAtMost(repMax)}).",
            )
        }
    }

    private fun timed(
        ex: ExerciseEntity, sessions: List<SessionPerformance>, p: ProfileEntity, catalog: Map<String, ExerciseEntity>, target: Int,
    ): ProgressionSuggestion? {
        val last = sessions.first()
        val prev = sessions.getOrNull(1) ?: return null
        val done = { s: SessionPerformance -> s.sets.isNotEmpty() && s.sets.all { (it.durationSec ?: 0) >= target } }
        if (!done(last) || !done(prev)) return null
        val harder = ex.harderVariationId?.let { catalog[it] }?.takeIf { ExerciseRules.isAllowed(it, p) }
        if (target >= 60 && harder != null) {
            return ProgressionSuggestion(
                ex.id, ProgressionAction.HARDER_VARIATION, nextExerciseId = harder.id,
                reason = "Holding ${target}s comfortably. Try ${harder.name}.",
            )
        }
        if (target >= 90) return null
        val next = target + if (target < 30) 5 else 10
        return ProgressionSuggestion(
            ex.id, ProgressionAction.ADD_TIME, durationSec = next, weightKg = last.topWeight,
            reason = "Completed ${target}s on every set twice. Try ${next}s.",
        )
    }

    // ---------------------------------------------------------------- load increments

    private val standardKettlebells = listOf(4.0, 6.0, 8.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 24.0, 28.0, 32.0, 36.0, 40.0, 48.0)

    private fun isLowerBody(ex: ExerciseEntity) = ex.pattern in setOf(MovementPattern.SQUAT, MovementPattern.HINGE, MovementPattern.LUNGE)

    /** Smallest sensible increase for this equipment and unit system; null if nothing heavier is available. */
    fun higherWeight(w: Double, ex: ExerciseEntity, p: ProfileEntity): Double? {
        val owned = ownedSteps(ex, p)
        if (owned != null) return owned.filter { it > w + 0.01 }.minOrNull()
        val stepKg = incrementKg(ex, p)
        return roundTo(w + stepKg, p.unitSystem)
    }

    fun lowerWeight(w: Double, ex: ExerciseEntity, p: ProfileEntity): Double {
        val owned = ownedSteps(ex, p)
        if (owned != null) return owned.filter { it < w - 0.01 }.maxOrNull() ?: w
        val tenPercent = w * 0.9
        val stepped = w - incrementKg(ex, p)
        return roundTo(maxOf(0.0, minOf(tenPercent, stepped)), p.unitSystem, down = true)
    }

    private fun ownedSteps(ex: ExerciseEntity, p: ProfileEntity): List<Double>? = when {
        Equipment.DUMBBELLS in ex.equipment && p.dumbbellWeightsKg.isNotEmpty() -> p.dumbbellWeightsKg.sorted()
        Equipment.KETTLEBELL in ex.equipment -> p.kettlebellWeightsKg.ifEmpty { standardKettlebells }.sorted()
        else -> null
    }

    private fun incrementKg(ex: ExerciseEntity, p: ProfileEntity): Double {
        val metric = p.unitSystem == UnitSystem.METRIC
        val lower = isLowerBody(ex)
        return when {
            Equipment.BARBELL in ex.equipment -> if (metric) (if (lower) 5.0 else 2.5) else (if (lower) 10.0 else 5.0) * Units.KG_PER_LB
            Equipment.DUMBBELLS in ex.equipment -> if (metric) 2.0 else 5.0 * Units.KG_PER_LB
            else -> if (metric) (if (lower) 5.0 else 2.5) else 5.0 * Units.KG_PER_LB
        }
    }

    private fun roundTo(kg: Double, u: UnitSystem, down: Boolean = false): Double = if (u == UnitSystem.METRIC) {
        val halves = kg * 2
        (if (down) floor(halves) else halves.roundToInt().toDouble()) / 2.0
    } else {
        val lb = kg / Units.KG_PER_LB
        val steps = lb / 2.5
        val r = (if (down) floor(steps) else steps.roundToInt().toDouble()) * 2.5
        r * Units.KG_PER_LB
    }
}
