package com.fittrack.domain.goals

import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.GoalEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.GoalType
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.review.ActivityMath
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the app knows that goals are measured against. */
data class GoalData(
    val today: LocalDate,
    /** Last ~60 days. */
    val weights: List<MetricEntryEntity>,
    val waists: List<MetricEntryEntity>,
    /** Completed sessions, last 28 days. */
    val sessions28: List<WorkoutSessionEntity>,
    /** Last 7 days. */
    val steps: List<DailyStepsEntity>,
    val history: List<SetHistoryRow>,
)

data class GoalView(
    val goal: GoalEntity,
    val current: Double?,
    val start: Double?,
    /** 0–1 from start to target, null when it can't be measured yet. */
    val fraction: Float?,
    val reached: Boolean,
    val headline: String,
    val detail: String?,
)

object GoalMath {
    fun title(g: GoalEntity, unit: UnitSystem, exerciseName: String?): String = when (g.type) {
        GoalType.BODY_WEIGHT -> "Weigh ${Units.formatWeight(g.targetValue, unit)}"
        GoalType.WAIST -> "Waist ${Units.formatLength(g.targetValue, unit)}"
        GoalType.WEEKLY_WORKOUTS -> "${Units.num(g.targetValue)} workouts a week"
        GoalType.DAILY_STEPS -> "${Units.grouped(g.targetValue.roundToInt())} steps a day"
        GoalType.LIFT -> "${exerciseName ?: "Lift"}: ${Units.formatWeight(g.targetValue, unit)}"
    } + (g.targetDate?.let { " by ${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar(Char::uppercase).take(3)} ${it.year}" } ?: "")

    /** The current value of whatever the goal measures. */
    fun current(type: GoalType, exerciseId: String?, d: GoalData): Double? = when (type) {
        GoalType.BODY_WEIGHT -> recentAverage(d.weights, d.today)
        GoalType.WAIST -> d.waists.maxByOrNull { it.measuredAt }?.value
        GoalType.WEEKLY_WORKOUTS -> d.sessions28.count { it.endedAt != null } / 4.0
        GoalType.DAILY_STEPS -> ActivityMath.resolvedSteps(d.steps).values.map { it.steps }.takeIf { it.isNotEmpty() }?.average()
        GoalType.LIFT -> d.history.filter { it.exerciseId == exerciseId && it.type == SetType.WORKING && (it.reps ?: 0) > 0 }
            .mapNotNull { it.weightKg }.maxOrNull()
    }

    /** 7-day average when there are entries in the last week, else the latest entry. */
    fun recentAverage(entries: List<MetricEntryEntity>, today: LocalDate): Double? {
        val week = entries.filter { !it.date.isBefore(today.minusDays(6)) }
        return if (week.isNotEmpty()) week.map { it.value }.average() else entries.maxByOrNull { it.measuredAt }?.value
    }

    fun evaluate(g: GoalEntity, d: GoalData, unit: UnitSystem): GoalView {
        val current = current(g.type, g.exerciseId, d)
        val start = g.startValue
        val lower = !g.type.higherIsBetter
        val reached = current != null && if (lower) current <= g.targetValue + 1e-9 else current >= g.targetValue - 1e-9
        val fraction = if (current != null && start != null && abs(start - g.targetValue) > 1e-9) {
            (if (lower) (start - current) / (start - g.targetValue) else (current - start) / (g.targetValue - start)).toFloat().coerceIn(0f, 1f)
        } else if (reached) 1f else null

        fun fmt(v: Double) = when (g.type) {
            GoalType.BODY_WEIGHT, GoalType.LIFT -> Units.formatWeight(v, unit)
            GoalType.WAIST -> Units.formatLength(v, unit)
            GoalType.WEEKLY_WORKOUTS -> "${Units.num(v)} a week"
            GoalType.DAILY_STEPS -> "${Units.grouped(v.roundToInt())} steps"
        }
        val headline = when {
            current == null -> when (g.type) {
                GoalType.BODY_WEIGHT -> "Log your weight to track this."
                GoalType.WAIST -> "Log a waist measurement to track this."
                GoalType.LIFT -> "Log this exercise in a workout to track it."
                else -> "No data yet."
            }
            reached -> "Reached: ${fmt(current)} now."
            else -> {
                val gap = abs(g.targetValue - current)
                "${fmt(current)} now · " + when (g.type) {
                    GoalType.WEEKLY_WORKOUTS -> "${Units.num(gap)} more a week to go"
                    GoalType.DAILY_STEPS -> "${Units.grouped(gap.roundToInt())} more a day to go"
                    else -> "${fmt(gap)} to go"
                }
            }
        }
        return GoalView(g, current, start, fraction, reached, headline, pace(g, d, current, unit))
    }

    /** Timing notes for dated weight/waist goals: the pace needed vs the recent trend, and a gentle flag if it's steep. */
    private fun pace(g: GoalEntity, d: GoalData, current: Double?, unit: UnitSystem): String? {
        val date = g.targetDate ?: return null
        if (current == null) return null
        val days = ChronoUnit.DAYS.between(d.today, date)
        if (days <= 0) return "The target date has passed. Pick a new one whenever you like; progress still counts."
        if (g.type != GoalType.BODY_WEIGHT) return "${days} days to go."
        val weeks = days / 7.0
        val needed = (current - g.targetValue) / weeks // kg per week, positive = losing
        val parts = mutableListOf<String>()
        if (abs(needed) >= 0.05) parts += "Needs about ${Units.formatWeight(abs(needed), unit)} a week ${if (needed > 0) "down" else "up"}."
        trendPerWeek(d)?.let { t ->
            if (abs(t) >= 0.05) parts += "Recent trend: ${Units.formatWeight(abs(t), unit)} a week ${if (t < 0) "down" else "up"}." else parts += "Recent trend: steady."
        }
        // Losing more than about 1% of body weight a week is a steep pace; mention it without alarm.
        if (needed > 0 && needed > current * 0.01) parts += "That's a steep pace; a later date would be easier to sustain."
        return parts.joinToString(" ").ifEmpty { null }
    }

    /** kg per week from the average of the last 7 days vs the 7 days three weeks earlier. Null without enough data. */
    fun trendPerWeek(d: GoalData): Double? {
        val recent = d.weights.filter { !it.date.isBefore(d.today.minusDays(6)) }.map { it.value }
        val earlier = d.weights.filter { it.date in d.today.minusDays(27)..d.today.minusDays(21) }.map { it.value }
        if (recent.isEmpty() || earlier.isEmpty()) return null
        return (recent.average() - earlier.average()) / 3.0
    }
}
