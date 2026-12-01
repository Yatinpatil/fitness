package com.fittrack.domain.review

import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.HabitEntity
import com.fittrack.data.db.HabitLogEntity
import com.fittrack.data.db.MetricEntryEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.db.SetHistoryRow
import com.fittrack.data.db.SleepLogEntity
import com.fittrack.domain.sleep.SleepMath
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.SetType
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.records.PersonalRecord
import com.fittrack.domain.records.RecordsCalculator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

object ActivityMath {
    /** Prefer sensor (Health Connect) steps for a day, fall back to manual entry. */
    /**
     * One steps row per day. Counted steps (this phone's sensor or Health Connect) win over a manual entry; when both
     * are counted, the higher one is used, since each misses steps the other catches (e.g. a watch while the phone
     * sits on the desk).
     */
    fun resolvedSteps(rows: List<DailyStepsEntity>): Map<LocalDate, DailyStepsEntity> =
        rows.groupBy { it.date }.mapValues { (_, r) ->
            r.filter { it.source == DataSource.HEALTH_CONNECT || it.source == DataSource.PHONE }.maxByOrNull { it.steps } ?: r.first()
        }

    /**
     * Active minutes per day as the union of workout and activity intervals, so a watch-recorded session
     * overlapping an in-app workout is not counted twice.
     */
    fun activeMinutesByDate(
        sessions: List<WorkoutSessionEntity>,
        activities: List<ActivityLogEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<LocalDate, Int> {
        val intervals = buildList {
            sessions.forEach { s -> s.endedAt?.let { add(s.startedAt to it) } }
            activities.forEach { a -> add(a.startAt to a.startAt.plusSeconds(a.durationSec.toLong())) }
        }
        return intervals.groupBy { it.first.atZone(zone).toLocalDate() }.mapValues { (_, list) -> unionMinutes(list) }
    }

    fun unionMinutes(intervals: List<Pair<Instant, Instant>>): Int {
        if (intervals.isEmpty()) return 0
        val sorted = intervals.filter { it.second.isAfter(it.first) }.sortedBy { it.first }
        var total = Duration.ZERO
        var curStart: Instant? = null
        var curEnd: Instant? = null
        for ((s, e) in sorted) {
            if (curEnd == null || s.isAfter(curEnd)) {
                if (curStart != null) total += Duration.between(curStart, curEnd)
                curStart = s
                curEnd = e
            } else if (e.isAfter(curEnd)) {
                curEnd = e
            }
        }
        if (curStart != null && curEnd != null) total += Duration.between(curStart, curEnd)
        return total.toMinutes().toInt()
    }

    fun volumeKg(rows: List<SetHistoryRow>): Double =
        rows.filter { it.type == SetType.WORKING }.sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
}

enum class SuggestedChange(val label: String) {
    FEWER_DAYS("Plan one fewer day"),
    SHORTER_SESSIONS("Shorter sessions"),
    KEEP_PLAN("Keep the plan"),
    ADD_WALKS("Add short walks"),
}

data class Observation(val title: String, val body: String, val change: SuggestedChange? = null)

data class WeekData(
    val weekStart: LocalDate,
    val today: LocalDate,
    val profile: ProfileEntity,
    val planned: List<PlannedWorkoutEntity>,
    val sessions: List<WorkoutSessionEntity>,
    val activities: List<ActivityLogEntity>,
    val steps: List<DailyStepsEntity>,
    val checkIns: List<CheckInEntity>,
    val weights: List<MetricEntryEntity>,
    val prevWeights: List<MetricEntryEntity>,
    val habits: List<HabitEntity>,
    val habitLogs: List<HabitLogEntity>,
    val history: List<SetHistoryRow>,
    val meals: List<MealWithItems> = emptyList(),
    val sleep: List<SleepLogEntity> = emptyList(),
)

/** Food summary for a week. Averages are over days with something logged, so unlogged days don't read as zero. */
data class WeekFood(
    val daysLogged: Int,
    val daysCounted: Int,
    val avgKcal: Int?,
    val avgProteinG: Int?,
    val proteinGoalDays: Int,
    val avgFruitVeg: Double?,
)

data class WeeklyReview(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val planned: Int,
    val completedPlanned: Int,
    val skipped: Int,
    val missed: Int,
    val upcoming: Int,
    val totalWorkouts: Int,
    val workoutMinutes: Int,
    val activeMinutes: Int,
    val activityDays: Int,
    val avgSteps: Int?,
    val stepGoalDays: Int,
    val stepDaysTracked: Int,
    val volumeKg: Double,
    val prevVolumeKg: Double,
    val prs: List<PersonalRecord>,
    val weightAvgKg: Double?,
    val prevWeightAvgKg: Double?,
    val habitDone: Int,
    val habitScheduled: Int,
    val checkIns: Int,
    val avgSleepHours: Double?,
    val avgEnergy: Double?,
    val avgSoreness: Double?,
    val observations: List<Observation>,
    val food: WeekFood? = null,
) {
    /** Completed / (planned that are due), null if nothing was due yet. */
    val adherence: Double? get() {
        val due = planned - upcoming
        return if (due <= 0) null else completedPlanned.toDouble() / due
    }
}

object WeeklyReviewCalculator {

    fun calculate(d: WeekData, zone: ZoneId = ZoneId.systemDefault()): WeeklyReview {
        val end = d.weekStart.plusDays(6)
        val inWeek = { date: LocalDate -> !date.isBefore(d.weekStart) && !date.isAfter(end) }

        val planned = d.planned.filter { inWeek(it.date) }
        val completedPlanned = planned.count { it.status == PlannedStatus.COMPLETED }
        val skipped = planned.count { it.status == PlannedStatus.SKIPPED }
        val upcoming = planned.count { it.status == PlannedStatus.PLANNED && !it.date.isBefore(d.today) }
        val missed = planned.count { it.status == PlannedStatus.PLANNED && it.date.isBefore(d.today) }

        val sessions = d.sessions.filter { inWeek(it.date) && it.endedAt != null }
        val activities = d.activities.filter { inWeek(it.date) }
        val workoutMinutes = sessions.sumOf { s ->
            (Duration.between(s.startedAt, s.endedAt!!).toMillis() - s.pausedTotalMs).coerceAtLeast(0) / 60_000
        }.toInt()
        val activeByDay = ActivityMath.activeMinutesByDate(sessions, activities, zone)
        val activityDays = activeByDay.count { it.value >= d.profile.activityDayThresholdMin }

        val steps = ActivityMath.resolvedSteps(d.steps.filter { inWeek(it.date) })
        val avgSteps = if (steps.isEmpty()) null else steps.values.map { it.steps }.average().roundToInt()

        val weekStartInstant = d.weekStart.atStartOfDay(zone).toInstant()
        val weekEndInstant = end.plusDays(1).atStartOfDay(zone).toInstant()
        val prevStartInstant = d.weekStart.minusDays(7).atStartOfDay(zone).toInstant()
        val weekRows = d.history.filter { !it.startedAt.isBefore(weekStartInstant) && it.startedAt.isBefore(weekEndInstant) }
        val prevRows = d.history.filter { !it.startedAt.isBefore(prevStartInstant) && it.startedAt.isBefore(weekStartInstant) }
        val prs = weekRows.map { it.sessionId }.distinct().flatMap { RecordsCalculator.prsInSession(it, d.history) }

        val weightAvg = d.weights.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val prevWeightAvg = d.prevWeights.takeIf { it.isNotEmpty() }?.map { it.value }?.average()

        var habitScheduled = 0
        var habitDone = 0
        val habitLogMap = d.habitLogs.associateBy { it.habitId to it.date }
        var day = d.weekStart
        while (!day.isAfter(end) && !day.isAfter(d.today)) {
            for (h in d.habits) {
                val created = h.createdAt.atZone(zone).toLocalDate()
                if (day.dayOfWeek.value in h.days && !day.isBefore(created)) {
                    habitScheduled++
                    if ((habitLogMap[h.id to day]?.count ?: 0) >= h.targetPerDay) habitDone++
                }
            }
            day = day.plusDays(1)
        }

        val checkIns = d.checkIns.filter { inWeek(it.date) }
        val review = WeeklyReview(
            weekStart = d.weekStart, weekEnd = end,
            planned = planned.size, completedPlanned = completedPlanned, skipped = skipped, missed = missed, upcoming = upcoming,
            totalWorkouts = sessions.size, workoutMinutes = workoutMinutes,
            activeMinutes = activeByDay.values.sum(), activityDays = activityDays,
            avgSteps = avgSteps, stepGoalDays = steps.values.count { it.steps >= d.profile.stepGoal }, stepDaysTracked = steps.size,
            volumeKg = ActivityMath.volumeKg(weekRows), prevVolumeKg = ActivityMath.volumeKg(prevRows),
            prs = prs, weightAvgKg = weightAvg, prevWeightAvgKg = prevWeightAvg,
            habitDone = habitDone, habitScheduled = habitScheduled,
            checkIns = checkIns.size,
            // The sleep log when there is one, otherwise what check-ins said.
            avgSleepHours = SleepMath.nights(d.sleep.filter { inWeek(it.date) }).values.map { it.durationMin / 60.0 }.takeIf { it.isNotEmpty() }?.average()
                ?: checkIns.mapNotNull { it.sleepHours }.takeIf { it.isNotEmpty() }?.average(),
            avgEnergy = checkIns.mapNotNull { it.energy }.takeIf { it.isNotEmpty() }?.average(),
            avgSoreness = checkIns.mapNotNull { it.soreness }.takeIf { it.isNotEmpty() }?.average(),
            observations = emptyList(),
            food = food(d.meals.filter { inWeek(it.meal.date) }, d.profile),
        )
        return review.copy(observations = observations(review, d.profile))
    }

    fun food(meals: List<MealWithItems>, p: ProfileEntity): WeekFood? {
        if (meals.isEmpty()) return null
        val days = meals.map { it.meal.date }.distinct().map { NutritionMath.day(it, meals) }
        val counted = days.filter { it.itemCount > 0 }
        val fv = days.mapNotNull { it.fruitVegServings }
        return WeekFood(
            daysLogged = days.size, daysCounted = counted.size,
            avgKcal = counted.takeIf { it.isNotEmpty() }?.map { it.totals.kcal }?.average()?.roundToInt(),
            avgProteinG = counted.takeIf { it.isNotEmpty() }?.map { it.totals.proteinG }?.average()?.roundToInt(),
            proteinGoalDays = p.proteinGoalG?.let { g -> counted.count { it.totals.proteinG >= g } } ?: 0,
            avgFruitVeg = fv.takeIf { it.isNotEmpty() }?.average(),
        )
    }

    fun observations(r: WeeklyReview, p: ProfileEntity): List<Observation> {
        val out = mutableListOf<Observation>()
        val due = r.planned - r.upcoming
        val adherence = r.adherence
        if (adherence != null && due >= 2 && adherence < 0.5) {
            out += Observation(
                "Completed ${r.completedPlanned} of $due planned sessions",
                "Busy weeks happen, and there's nothing to catch up on. A lighter plan next week may stick better.",
                if (p.workoutDays.size > 2) SuggestedChange.FEWER_DAYS else SuggestedChange.SHORTER_SESSIONS,
            )
        } else if (adherence != null && due >= 2 && adherence >= 0.999) {
            out += Observation(
                "Every planned session done",
                "Keep the same plan. Workouts will show progression suggestions when you're ready to step up.",
                SuggestedChange.KEEP_PLAN,
            )
        }
        if (r.prs.isNotEmpty()) {
            out += Observation("${r.prs.size} new personal record${if (r.prs.size > 1) "s" else ""}", "Nice work. Records are listed below.")
        }
        if (r.avgSteps != null && r.avgSteps < p.stepGoal * 0.7) {
            out += Observation(
                "Steps averaged ${Units.grouped(r.avgSteps)}/day",
                "Short walks after meals or during calls add up. Movement-break reminders can prompt them.",
                SuggestedChange.ADD_WALKS,
            )
        }
        r.avgSoreness?.takeIf { it >= 3.5 }?.let {
            out += Observation(
                "Soreness was high (${Units.num(it)}/5)",
                "Keep loads the same next week and prioritise sleep. Swapping one hard day for mobility is fine.",
            )
        }
        r.avgSleepHours?.takeIf { it < 6.5 }?.let {
            out += Observation("Sleep averaged ${Units.num(it)} h", "Short sleep makes training feel harder. Keep intensity steady.")
        }
        if (r.prevVolumeKg > 0 && r.volumeKg > 0) {
            val change = (r.volumeKg - r.prevVolumeKg) / r.prevVolumeKg
            if (abs(change) >= 0.1) {
                out += Observation(
                    "Training volume ${if (change > 0) "up" else "down"} ${(abs(change) * 100).roundToInt()}%",
                    "Volume is total load × reps, a rough guide only, not a fitness score.",
                )
            }
        }
        if (r.weightAvgKg != null && r.prevWeightAvgKg != null) {
            val diff = r.weightAvgKg - r.prevWeightAvgKg
            if (abs(diff) >= 0.3) {
                out += Observation(
                    "Weekly average weight ${if (diff > 0) "+" else "−"}${Units.formatWeight(abs(diff), p.unitSystem)}",
                    "Daily weight swings a lot; the weekly average is the useful signal.",
                )
            }
        }
        return out.take(3)
    }
}
