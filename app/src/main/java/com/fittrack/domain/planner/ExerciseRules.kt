package com.fittrack.domain.planner

import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.model.LogType
import kotlin.math.ceil

/** Deterministic safety/equipment filter. The planner, swaps, progression and break ideas all go through it. */
object ExerciseRules {
    fun hasEquipment(e: ExerciseEntity, p: ProfileEntity): Boolean = e.equipment.all { it in p.equipment }

    fun isAllowed(e: ExerciseEntity, p: ProfileEntity): Boolean =
        hasEquipment(e, p) &&
            e.id !in p.excludedExerciseIds &&
            e.stressRegions.none { it in p.avoidRegions } &&
            !(p.avoidHighImpact && e.highImpact)

    fun suitsLevel(e: ExerciseEntity, p: ProfileEntity): Boolean = e.difficulty.level <= p.experience.level

    /** Human-readable reasons an exercise conflicts with the profile (empty = OK). */
    fun conflicts(e: ExerciseEntity, p: ProfileEntity): List<String> = buildList {
        val missing = e.equipment.filter { it !in p.equipment }
        if (missing.isNotEmpty()) add("Needs ${missing.joinToString { it.label.lowercase() }}")
        e.stressRegions.filter { it in p.avoidRegions }.forEach { add("Loads ${it.label.lowercase()} (you asked to avoid)") }
        if (p.avoidHighImpact && e.highImpact) add("High impact")
        if (e.id in p.excludedExerciseIds) add("Excluded by you")
    }

    /**
     * Alternatives for a swap: same movement pattern (or same primary muscle), allowed for this profile.
     */
    fun alternatives(e: ExerciseEntity, catalog: List<ExerciseEntity>, p: ProfileEntity): List<ExerciseEntity> =
        catalog.asSequence()
            .filter { it.id != e.id && isAllowed(it, p) }
            .filter { it.pattern == e.pattern || it.primaryMuscle == e.primaryMuscle }
            .sortedWith(
                compareByDescending<ExerciseEntity> { it.pattern == e.pattern }
                    .thenByDescending { it.isFavorite }
                    .thenBy { kotlin.math.abs(it.difficulty.level - p.experience.level) }
                    .thenBy { it.name },
            )
            .toList()
}

/** A planned exercise prescription, independent of storage. */
data class PlanItem(
    val exerciseId: String,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val durationSec: Int?,
    val restSec: Int,
    val priority: Int,
    val dropped: Boolean = false,
    val originalSets: Int? = null,
    val originalRestSec: Int? = null,
)

object DurationEstimator {
    const val TRANSITION_SEC = 45

    fun warmupMinutes(targetMinutes: Int): Int = when {
        targetMinutes <= 10 -> 2
        targetMinutes <= 20 -> 3
        else -> 5
    }

    fun workSecondsPerSet(item: PlanItem, e: ExerciseEntity?): Int {
        val sides = if (e?.unilateral == true) 2 else 1
        val base = when (e?.logType) {
            LogType.TIME, LogType.WEIGHT_TIME, LogType.DISTANCE_TIME -> item.durationSec ?: e.durationSec ?: 30
            else -> ((item.repMin + item.repMax) / 2.0 * 3.0).toInt() + 10
        }
        return base * sides
    }

    fun exerciseSeconds(item: PlanItem, e: ExerciseEntity?): Int {
        if (item.dropped || item.sets <= 0) return 0
        // workSecondsPerSet already covers both sides of unilateral moves.
        val restBetween = (item.sets - 1).coerceAtLeast(0) * item.restSec
        return item.sets * workSecondsPerSet(item, e) + restBetween + TRANSITION_SEC
    }

    fun estimateMinutes(items: List<PlanItem>, exercises: Map<String, ExerciseEntity>, warmupMinutes: Int): Int {
        val sec = items.sumOf { exerciseSeconds(it, exercises[it.exerciseId]) } + warmupMinutes * 60
        return ceil(sec / 60.0).toInt()
    }
}
