package com.fittrack.domain.planner

import com.fittrack.data.db.ExerciseEntity
import com.fittrack.domain.model.MovementPattern
import kotlin.math.roundToInt

data class FitResult(
    val items: List<PlanItem>,
    val estimatedMinutes: Int,
    val warmupMinutes: Int,
    /** True if even the minimal version is longer than the target. */
    val stillOver: Boolean,
)

/**
 * Shortens a workout to fit available time (spec §11.3):
 * keep warm-up concise, protect main compound work, cut accessories first, keep at least two exercises.
 * Every change keeps the original value so the full session can be restored.
 */
object WorkoutAdapter {

    fun fitToMinutes(items: List<PlanItem>, exercises: Map<String, ExerciseEntity>, targetMinutes: Int): FitResult {
        val warmup = DurationEstimator.warmupMinutes(targetMinutes)
        val work = items.map { it.copy(originalSets = it.originalSets ?: it.sets, originalRestSec = it.originalRestSec ?: it.restSec) }
            .toMutableList()

        fun est() = DurationEstimator.estimateMinutes(work, exercises, warmup)
        fun fits() = est() <= targetMinutes
        fun activeCount() = work.count { !it.dropped }

        if (fits()) return FitResult(work, est(), warmup, false)

        // 1. Accessories (P3): trim sets to 2, then drop them.
        trimSets(work, priority = 3, minSets = 2, ::fits)
        dropBalanced(work, priority = 3, keepAtLeast = 2, exercises, ::fits, ::activeCount)
        // 2. Secondary (P2): trim to 2 sets, then drop.
        trimSets(work, priority = 2, minSets = 2, ::fits)
        dropBalanced(work, priority = 2, keepAtLeast = 2, exercises, ::fits, ::activeCount)
        // 3. Main lifts: trim to 2 sets.
        trimSets(work, priority = 1, minSets = 2, ::fits)
        // 4. Shorter rests in 15 s steps (never below 45 s for main lifts, 30 s otherwise).
        if (!fits()) {
            for (i in work.indices) {
                val it = work[i]
                if (it.dropped) continue
                val floor = if (it.priority == 1) 45 else 30
                val reduced = ((it.restSec * 0.7) / 15.0).roundToInt() * 15
                work[i] = it.copy(restSec = maxOf(floor, reduced))
            }
        }
        // 5. Drop main lifts while more than two remain, keeping the session balanced.
        dropBalanced(work, priority = 1, keepAtLeast = 2, exercises, ::fits, ::activeCount)

        return FitResult(work, est(), warmup, !fits())
    }

    /** Undo every shortening change. */
    fun restore(items: List<PlanItem>): List<PlanItem> = items.map {
        it.copy(
            dropped = false,
            sets = it.originalSets ?: it.sets,
            restSec = it.originalRestSec ?: it.restSec,
            originalSets = null,
            originalRestSec = null,
        )
    }

    private fun trimSets(work: MutableList<PlanItem>, priority: Int, minSets: Int, fits: () -> Boolean) {
        var changed = true
        while (!fits() && changed) {
            changed = false
            for (i in work.indices.reversed()) {
                val it = work[i]
                if (it.dropped || it.priority != priority || it.sets <= minSets) continue
                work[i] = it.copy(sets = it.sets - 1)
                changed = true
                if (fits()) return
            }
        }
    }

    /** Movement group used to keep a shortened session balanced: lower body, push, pull, other. */
    private fun group(e: ExerciseEntity?): Int = when (e?.pattern) {
        MovementPattern.SQUAT, MovementPattern.HINGE, MovementPattern.LUNGE -> 0
        MovementPattern.HORIZONTAL_PUSH, MovementPattern.VERTICAL_PUSH -> 1
        MovementPattern.HORIZONTAL_PULL, MovementPattern.VERTICAL_PULL -> 2
        else -> 3
    }

    /**
     * Drop items of [priority] until it fits, always removing from the most-represented movement group
     * (ties: the later exercise), so e.g. two leg moves lose one before the only push or pull goes.
     */
    private fun dropBalanced(
        work: MutableList<PlanItem>,
        priority: Int,
        keepAtLeast: Int,
        exercises: Map<String, ExerciseEntity>,
        fits: () -> Boolean,
        activeCount: () -> Int,
    ) {
        while (!fits() && activeCount() > keepAtLeast) {
            val active = work.withIndex().filter { !it.value.dropped }
            val candidates = active.filter { it.value.priority == priority }
            if (candidates.isEmpty()) return
            val counts = active.groupingBy { group(exercises[it.value.exerciseId]) }.eachCount()
            val victim = candidates.maxWith(
                compareBy<IndexedValue<PlanItem>> { counts[group(exercises[it.value.exerciseId])] ?: 0 }.thenBy { it.index },
            )
            work[victim.index] = victim.value.copy(dropped = true)
        }
    }
}
