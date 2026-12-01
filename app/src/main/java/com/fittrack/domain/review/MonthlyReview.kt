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
import com.fittrack.data.db.WorkoutSessionEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.records.PersonalRecord
import com.fittrack.domain.records.RecordsCalculator
import com.fittrack.domain.sleep.SleepMath
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

data class MonthData(
    val month: YearMonth,
    val today: LocalDate,
    val profile: ProfileEntity,
    val weekStart: (LocalDate) -> LocalDate,
    val planned: List<PlannedWorkoutEntity>,
    val sessions: List<WorkoutSessionEntity>,
    val activities: List<ActivityLogEntity>,
    val steps: List<DailyStepsEntity>,
    val checkIns: List<CheckInEntity>,
    val sleep: List<SleepLogEntity>,
    val weights: List<MetricEntryEntity>,
    val habits: List<HabitEntity>,
    val habitLogs: List<HabitLogEntity>,
    val history: List<SetHistoryRow>,
    val meals: List<MealWithItems>,
)

data class MonthWeek(val start: LocalDate, val workouts: Int, val activeMinutes: Int, val volumeKg: Double)

data class MonthlyReview(
    val month: YearMonth,
    /** Days of the month so far (the whole month once it's over). */
    val days: Int,
    val plannedDue: Int,
    val completedPlanned: Int,
    val totalWorkouts: Int,
    val workoutMinutes: Int,
    val activeMinutes: Int,
    val activeDays: Int,
    val avgSteps: Int?,
    val stepGoalDays: Int,
    val stepDaysTracked: Int,
    val weeks: List<MonthWeek>,
    val prs: List<PersonalRecord>,
    val weightStartKg: Double?,
    val weightEndKg: Double?,
    val habitDone: Int,
    val habitScheduled: Int,
    val avgSleepHours: Double?,
    val sleepNights: Int,
    val food: WeekFood?,
    val observations: List<String>,
)

object MonthlyReviewCalculator {
    fun calculate(d: MonthData, zone: ZoneId = ZoneId.systemDefault()): MonthlyReview {
        val first = d.month.atDay(1)
        val last = minOf(d.month.atEndOfMonth(), d.today)
        val inMonth = { date: LocalDate -> !date.isBefore(first) && !date.isAfter(last) }
        val days = (last.toEpochDay() - first.toEpochDay() + 1).toInt().coerceAtLeast(0)

        val planned = d.planned.filter { inMonth(it.date) }
        val due = planned.filter { it.date.isBefore(d.today) || it.status != PlannedStatus.PLANNED }
        val sessions = d.sessions.filter { inMonth(it.date) && it.endedAt != null }
        val acts = d.activities.filter { inMonth(it.date) }
        val activeByDay = ActivityMath.activeMinutesByDate(sessions, acts, zone).filterKeys(inMonth)
        val steps = ActivityMath.resolvedSteps(d.steps.filter { inMonth(it.date) })
        val start = first.atStartOfDay(zone).toInstant()
        val end = last.plusDays(1).atStartOfDay(zone).toInstant()
        val rows = d.history.filter { !it.startedAt.isBefore(start) && it.startedAt.isBefore(end) }

        // Weeks overlapping the month, by the person's week start.
        val weekStarts = generateSequence(d.weekStart(first)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(last) }.toList()
        val weeks = weekStarts.map { ws ->
            val we = ws.plusDays(6)
            val within = { date: LocalDate -> !date.isBefore(ws) && !date.isAfter(we) && inMonth(date) }
            val wsInstant = maxOf(ws, first).atStartOfDay(zone).toInstant()
            val weInstant = minOf(we, last).plusDays(1).atStartOfDay(zone).toInstant()
            MonthWeek(
                ws, sessions.count { within(it.date) }, activeByDay.filterKeys(within).values.sum(),
                ActivityMath.volumeKg(rows.filter { !it.startedAt.isBefore(wsInstant) && it.startedAt.isBefore(weInstant) }),
            )
        }

        val sortedWeights = d.weights.filter { inMonth(it.date) }.sortedBy { it.measuredAt }
        val weightStart = sortedWeights.filter { it.date.isBefore(first.plusDays(7)) }.map { it.value }.takeIf { it.isNotEmpty() }?.average()
        val weightEnd = sortedWeights.filter { !it.date.isBefore(last.minusDays(6)) }.map { it.value }.takeIf { it.isNotEmpty() }?.average()

        var habitScheduled = 0
        var habitDone = 0
        val logMap = d.habitLogs.associateBy { it.habitId to it.date }
        var day = first
        while (!day.isAfter(last)) {
            for (h in d.habits) {
                if (day.dayOfWeek.value in h.days && !day.isBefore(h.createdAt.atZone(zone).toLocalDate())) {
                    habitScheduled++
                    if ((logMap[h.id to day]?.count ?: 0) >= h.targetPerDay) habitDone++
                }
            }
            day = day.plusDays(1)
        }

        val nights = SleepMath.nights(d.sleep.filter { inMonth(it.date) })
        val sleepHours = nights.values.map { it.durationMin / 60.0 }.ifEmpty {
            d.checkIns.filter { inMonth(it.date) }.mapNotNull { it.sleepHours }
        }

        val r = MonthlyReview(
            month = d.month, days = days,
            plannedDue = due.size, completedPlanned = due.count { it.status == PlannedStatus.COMPLETED },
            totalWorkouts = sessions.size,
            workoutMinutes = sessions.sumOf { s -> (Duration.between(s.startedAt, s.endedAt!!).toMillis() - s.pausedTotalMs).coerceAtLeast(0) / 60_000 }.toInt(),
            activeMinutes = activeByDay.values.sum(),
            activeDays = activeByDay.count { it.value >= d.profile.activityDayThresholdMin },
            avgSteps = steps.values.map { it.steps }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            stepGoalDays = steps.values.count { it.steps >= d.profile.stepGoal }, stepDaysTracked = steps.size,
            weeks = weeks,
            prs = rows.map { it.sessionId }.distinct().flatMap { RecordsCalculator.prsInSession(it, d.history) },
            weightStartKg = weightStart, weightEndKg = weightEnd.takeIf { sortedWeights.size >= 2 },
            habitDone = habitDone, habitScheduled = habitScheduled,
            avgSleepHours = sleepHours.takeIf { it.isNotEmpty() }?.average(), sleepNights = sleepHours.size,
            food = WeeklyReviewCalculator.food(d.meals.filter { inMonth(it.meal.date) }, d.profile),
            observations = emptyList(),
        )
        return r.copy(observations = observations(r, d.profile))
    }

    /** Up to three plain, non-judgemental notes. */
    fun observations(r: MonthlyReview, p: ProfileEntity): List<String> = buildList {
        val trainedWeeks = r.weeks.count { it.workouts > 0 }
        if (r.weeks.size >= 2 && r.totalWorkouts > 0) add("You trained in $trainedWeeks of ${r.weeks.size} weeks.")
        r.weeks.maxByOrNull { it.workouts }?.takeIf { it.workouts >= 2 && r.weeks.size >= 2 }?.let {
            add("Your busiest week started ${it.start.dayOfMonth} ${it.start.month.name.lowercase().replaceFirstChar(Char::uppercase).take(3)} with ${it.workouts} workouts.")
        }
        if (r.prs.isNotEmpty()) add("${r.prs.size} new personal record${if (r.prs.size == 1) "" else "s"}.")
        val ws = r.weightStartKg
        val we = r.weightEndKg
        if (ws != null && we != null && abs(we - ws) >= 0.3) {
            add("Average weight went from ${Units.formatWeight(ws, p.unitSystem)} to ${Units.formatWeight(we, p.unitSystem)}.")
        }
        r.avgSteps?.let { if (it >= p.stepGoal) add("Steps averaged ${Units.grouped(it)} a day, above your goal.") }
    }.take(3)
}
