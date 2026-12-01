package com.fittrack.domain.coach

import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.CheckInEntity
import com.fittrack.data.db.DailyStepsEntity
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.FoodItemEntity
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
import com.fittrack.domain.model.Discomfort
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.SetType
import com.fittrack.domain.model.UnitSystem
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.readiness.ReadinessEngine
import com.fittrack.domain.readiness.ReadinessLevel
import com.fittrack.domain.review.ActivityMath
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Everything the coach may see, loaded by the data layer. Windows are bounded on purpose. */
data class CoachSnapshot(
    val now: LocalDateTime,
    val zone: ZoneId,
    val profile: ProfileEntity,
    val catalog: List<ExerciseEntity>,
    /** This week and next. */
    val planned: List<PlannedWorkoutEntity>,
    /** Completed sessions, last 14 days. */
    val sessions: List<WorkoutSessionEntity>,
    /** Completed sets for [sessions]. */
    val history: List<SetHistoryRow>,
    /** Last 14 days. */
    val activities: List<ActivityLogEntity>,
    /** Last 28 days. */
    val steps: List<DailyStepsEntity>,
    /** Completed sessions, last 28 days (for averages). */
    val sessions28: List<WorkoutSessionEntity>,
    /** Activities, last 28 days (for averages). */
    val activities28: List<ActivityLogEntity>,
    /** Last 7 days. */
    val checkIns: List<CheckInEntity>,
    /** Last 60 days. */
    val weights: List<MetricEntryEntity>,
    val habits: List<HabitEntity>,
    /** This week. */
    val habitLogs: List<HabitLogEntity>,
    val waterTodayMl: Int,
    /** Food logging on? Without it the coach sees no food list or meals. */
    val nutritionEnabled: Boolean = false,
    val foods: List<FoodItemEntity> = emptyList(),
    /** Last 7 days. */
    val meals: List<MealWithItems> = emptyList(),
    /** Last 7 nights. */
    val sleep: List<SleepLogEntity> = emptyList(),
    /** Active goals, already described ("Weigh 72 kg by 1 Mar: 74.1 kg now · 2.1 kg to go"). */
    val goals: List<String> = emptyList(),
)

object CoachContextFormatter {
    private const val MAX_SESSIONS = 8
    private const val MAX_EXERCISES_PER_SESSION = 8
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val fullFmt = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH)

    fun build(s: CoachSnapshot): CoachContext {
        val refs = linkedMapOf<String, String>()
        s.planned.sortedWith(compareBy({ it.date }, { it.createdAt })).forEachIndexed { i, w -> refs["P${i + 1}"] = w.id }
        val foods = if (s.nutritionEnabled) s.foods else null
        return CoachContext(profileAndCatalog = profileAndCatalog(s.profile, s.catalog, s.now.toLocalDate(), foods), current = current(s, refs), plannedRefs = refs)
    }

    // ------------------------------------------------------------------------------------------ stable part

    /** [foods] is null when food logging is off. */
    fun profileAndCatalog(p: ProfileEntity, catalog: List<ExerciseEntity>, today: LocalDate, foods: List<FoodItemEntity>? = null): String = buildString {
        val u = p.unitSystem
        appendLine("## Person")
        append("Goal: ${p.primaryGoal.label}")
        if (p.secondaryGoals.isNotEmpty()) append("; also ${p.secondaryGoals.joinToString { it.label.lowercase() }}")
        appendLine(". Experience: ${p.experience.label.lowercase()}.")
        val about = listOfNotNull(
            p.birthYear?.let { "age about ${today.year - it}" },
            p.heightCm?.let { "height ${Units.formatLength(it, u)}" },
        )
        if (about.isNotEmpty()) appendLine(about.joinToString(", ").replaceFirstChar { it.uppercase() } + ".")
        appendLine("Units: " + if (u == UnitSystem.METRIC) "metric (kg, km)." else "imperial (lb, miles). Proposal distances are always km.")
        val days = p.workoutDays.sorted().joinToString { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
        appendLine("Usual schedule: ${days.ifEmpty { "no fixed days" }}; sessions about ${p.sessionMinutes} min" +
            (p.preferredWorkoutTime?.let { "; prefers $it" } ?: "") + ".")
        appendLine("Equipment: " + equipment(p) + ".")
        val restrictions = buildList {
            if (p.avoidRegions.isNotEmpty()) add("avoid loading ${p.avoidRegions.joinToString { it.label.lowercase() }}")
            if (p.avoidHighImpact) add("no high-impact moves")
            if (p.excludedExerciseIds.isNotEmpty()) add("excluded exercises: " + p.excludedExerciseIds.mapNotNull { id -> catalog.firstOrNull { it.id == id }?.name ?: id }.joinToString())
            if (p.restrictionNotes.isNotBlank()) add("their note: \"${p.restrictionNotes.trim().take(300)}\"")
        }
        appendLine("Restrictions: " + (restrictions.joinToString("; ").ifEmpty { "none given" }) + ".")
        appendLine("Daily targets: ${Units.grouped(p.stepGoal)} steps, ${p.activeMinutesGoal} active minutes" +
            (p.waterGoalMl?.let { ", water ${Units.grouped(it)} ml" } ?: ", no water target") + ".")
        if (foods != null) {
            val food = listOfNotNull(
                p.proteinGoalG?.let { "protein $it g" }, p.calorieGoal?.let { "${Units.grouped(it)} kcal" },
                p.fruitVegGoal?.let { "$it fruit & veg servings" },
            )
            appendLine("Food targets: " + (food.joinToString(", ").ifEmpty { "none set" }) + ".")
        } else {
            appendLine("Food logging is turned off in the app.")
        }
        appendLine()
        appendLine("## Exercise catalog")
        appendLine("Only these exercises fit their equipment and restrictions. Use the ids exactly.")
        appendLine("id | name | pattern | default | level")
        catalog.filter { ExerciseRules.isAllowed(it, p) }.sortedWith(compareBy({ it.pattern.ordinal }, { it.difficulty.level }, { it.name })).forEach { e ->
            val dflt = if (e.repMax == 0) "${e.defaultSets} × ${e.durationSec ?: 30} s" else "${e.defaultSets} × ${e.repMin}–${e.repMax}"
            appendLine("${e.id} | ${e.name} | ${e.pattern.label.lowercase()} | $dflt, rest ${e.restSec} s | ${e.difficulty.label.lowercase()}")
        }
        if (foods != null) {
            appendLine()
            append(foodList(foods, "Use these ids and units exactly in log_meal."))
        }
    }.trim()

    /** The food table shared by the coach and photo estimates. */
    fun foodList(foods: List<FoodItemEntity>, usage: String = "Use these ids and units exactly."): String = buildString {
        appendLine("## Food list")
        appendLine("$usage Values are the app's estimates; the app prices meals itself.")
        appendLine("id | name | units | estimate for one of the first unit")
        foods.sortedWith(compareBy({ it.isCustom }, { it.category.ordinal }, { it.name })).forEach { f -> appendLine(foodRow(f)) }
    }

    private fun foodRow(f: FoodItemEntity): String {
        val base = NutritionMath.baseUnit(f)
        val units = f.units.joinToString(", ") { u -> if (f.weightKnown) "${u.name}=${Units.num(u.grams, 0)}$base" else u.name } +
            if (f.weightKnown) (if (f.units.isEmpty()) base else ", $base") else ""
        val first = NutritionMath.defaultUnit(f)
        val est = NutritionMath.draft(f, if (first == base) 100.0 else 1.0, first)?.let { d ->
            "${Units.num(d.kcal, 0)} kcal, ${Units.num(d.proteinG)} g protein per ${if (first == base) "100 $base" else first}"
        } ?: ""
        return "${f.id} | ${f.name}${if (f.isCustom) " (their own)" else ""} | $units | $est"
    }

    private fun equipment(p: ProfileEntity): String {
        if (p.equipment.isEmpty()) return "bodyweight only"
        return p.equipment.joinToString { eq ->
            when {
                eq.name == "DUMBBELLS" && p.dumbbellWeightsKg.isNotEmpty() ->
                    "dumbbells (owned, per dumbbell: ${p.dumbbellWeightsKg.sorted().joinToString { Units.formatWeight(it, p.unitSystem, withUnit = false) }} ${Units.weightUnit(p.unitSystem)})"
                eq.name == "KETTLEBELL" && p.kettlebellWeightsKg.isNotEmpty() ->
                    "kettlebells (${p.kettlebellWeightsKg.sorted().joinToString { Units.formatWeight(it, p.unitSystem, withUnit = false) }} ${Units.weightUnit(p.unitSystem)})"
                else -> eq.label.lowercase()
            }
        }
    }

    // ------------------------------------------------------------------------------------------ per-message part

    private fun current(s: CoachSnapshot, refs: Map<String, String>): String = buildString {
        val p = s.profile
        val u = p.unitSystem
        val today = s.now.toLocalDate()
        val names = s.catalog.associate { it.id to it.name }

        appendLine("## Today")
        appendLine("${s.now.format(fullFmt)}. Weeks start on ${DayOfWeek.of(p.weekStartDay).getDisplayName(TextStyle.FULL, Locale.ENGLISH)}.")
        val checkInToday = s.checkIns.firstOrNull { it.date == today }
        val r = ReadinessEngine.evaluate(checkInToday)
        appendLine(
            if (r.level == ReadinessLevel.UNKNOWN) "No check-in today, so readiness is unknown."
            else "Readiness today (app rule): ${r.level.label}" + (r.factors.takeIf { it.isNotEmpty() }?.let { " — ${it.joinToString(", ")}" } ?: "") + ".",
        )
        appendLine()

        appendLine("## Plan (this week and next)")
        val byId = s.planned.associateBy { it.id }
        if (refs.isEmpty()) appendLine("Nothing planned.")
        refs.forEach { (ref, id) ->
            val w = byId[id] ?: return@forEach
            val status = when {
                w.status == PlannedStatus.COMPLETED -> "completed"
                w.status == PlannedStatus.SKIPPED -> "skipped"
                w.sessionId != null -> "in progress"
                w.date.isBefore(today) -> "missed"
                else -> "planned"
            }
            val what = if (w.kind == WorkoutKind.CARDIO) "${(w.activityType?.label ?: "cardio").lowercase()} ${w.targetMinutes} min"
            else "${w.kind.label.lowercase()}, ${w.intensity.label.lowercase()}, ~${w.estimatedMinutes} min"
            appendLine("$ref | ${w.date.format(dayFmt)} | ${w.title} | $what | $status")
        }
        appendLine()

        appendLine("## Workouts in the last 14 days")
        val bySession = s.history.filter { it.type == SetType.WORKING }.groupBy { it.sessionId }
        val recent = s.sessions.sortedByDescending { it.startedAt }.take(MAX_SESSIONS)
        if (recent.isEmpty()) appendLine("None logged.")
        recent.forEach { w ->
            val minutes = w.endedAt?.let { (Duration.between(w.startedAt, it).toMinutes() - w.pausedTotalMs / 60000).coerceAtLeast(0) }
            val head = listOfNotNull(w.title, minutes?.let { "$it min" }, w.effort?.let { "effort $it/10" }).joinToString(", ")
            val rows = bySession[w.id].orEmpty()
            val perExercise = rows.groupBy { it.exerciseId }
            val detail = perExercise.entries.take(MAX_EXERCISES_PER_SESSION).joinToString("; ") { (exId, sets) -> "${names[exId] ?: exId} ${sets(sets, u)}" }
            val sore = perExercise.filter { (_, sets) -> sets.any { it.discomfort != Discomfort.NONE } }
                .map { (exId, sets) -> "${names[exId] ?: exId} (${sets.first { it.discomfort != Discomfort.NONE }.discomfort.label.lowercase()})" }
            append("- ${w.date.format(dayFmt)}: $head.")
            if (detail.isNotEmpty()) append(" $detail.")
            if (sore.isNotEmpty()) append(" Discomfort flagged: ${sore.joinToString()}.")
            if (w.notes.isNotBlank()) append(" Note: \"${w.notes.trim().take(120)}\"")
            appendLine()
        }
        appendLine()

        appendLine("## Activity, last 14 days")
        val steps = ActivityMath.resolvedSteps(s.steps)
        val active = ActivityMath.activeMinutesByDate(s.sessions, s.activities, s.zone)
        val acts = s.activities.groupBy { it.date }
        var anyDay = false
        (13 downTo 0).map { today.minusDays(it.toLong()) }.forEach { d ->
            val st = steps[d]?.steps
            val am = active[d] ?: 0
            val list = acts[d].orEmpty().sortedBy { it.startAt }.joinToString { a ->
                (a.title ?: a.type.label) + " ${a.durationSec / 60} min" + (a.distanceM?.let { " (${Units.formatDistance(it, u)})" } ?: "")
            }
            if (st == null && am == 0 && list.isEmpty()) return@forEach
            anyDay = true
            appendLine("${d.format(dayFmt)} | ${st?.let { Units.grouped(it) + " steps" } ?: "steps not tracked"} | $am active min" + if (list.isNotEmpty()) " | $list" else "")
        }
        if (!anyDay) appendLine("Nothing tracked.")
        val start28 = today.minusDays(27)
        val tracked = steps.filterKeys { !it.isBefore(start28) }.values
        val active28 = ActivityMath.activeMinutesByDate(s.sessions28, s.activities28, s.zone).filterKeys { !it.isBefore(start28) }.values.sum()
        appendLine("Last 28 days: " + listOfNotNull(
            tracked.takeIf { it.isNotEmpty() }?.let { t -> "average ${Units.grouped(t.sumOf { it.steps } / t.size)} steps on ${t.size} tracked days" },
            "${active28 / 28} active min/day on average",
            "${s.sessions28.size} workout" + if (s.sessions28.size == 1) "" else "s",
        ).joinToString("; ") + ".")
        appendLine()

        if (s.checkIns.isNotEmpty()) {
            appendLine("## Check-ins, last 7 days (1–5 scales)")
            s.checkIns.sortedBy { it.date }.forEach { c ->
                val parts = listOfNotNull(
                    c.sleepHours?.let { "sleep ${Units.num(it)} h" + (c.sleepQuality?.let { q -> " (quality $q)" } ?: "") },
                    c.energy?.let { "energy $it" }, c.stress?.let { "stress $it" }, c.soreness?.let { "soreness $it" }, c.mood?.let { "mood $it" },
                )
                appendLine("${c.date.format(dayFmt)}: ${parts.joinToString(", ").ifEmpty { "no answers" }}" +
                    (c.notes.takeIf { it.isNotBlank() }?.let { ". Note: \"${it.trim().take(120)}\"" } ?: ""))
            }
            appendLine()
        }

        if (s.weights.isNotEmpty()) {
            appendLine("## Body weight")
            val sorted = s.weights.sortedBy { it.measuredAt }
            val latest = sorted.last()
            val week = sorted.filter { !it.date.isBefore(today.minusDays(6)) }
            val month = sorted.filter { it.date.isBefore(today.minusDays(21)) }
            append("Latest ${Units.formatWeight(latest.value, u)} on ${latest.date.format(dayFmt)}")
            if (week.size > 1) append("; 7-day average ${Units.formatWeight(week.map { it.value }.average(), u)}")
            if (month.isNotEmpty()) append("; around ${Units.formatWeight(month.takeLast(3).map { it.value }.average(), u)} about a month ago")
            appendLine(".")
            appendLine()
        }

        if (s.sleep.isNotEmpty()) {
            appendLine("## Sleep log, last 7 nights")
            SleepMath.nights(s.sleep).values.sortedBy { it.date }.forEach { n ->
                appendLine("${n.date.format(dayFmt)}: ${SleepMath.label(n.durationMin)} asleep, " +
                    "${n.bedtime.atZone(s.zone).toLocalTime()}–${n.wakeTime.atZone(s.zone).toLocalTime()}" + (n.quality?.let { ", quality $it/5" } ?: ""))
            }
            appendLine()
        }

        if (s.goals.isNotEmpty()) {
            appendLine("## Their goals")
            s.goals.forEach { appendLine("- $it") }
            appendLine()
        }

        if (s.habits.isNotEmpty()) {
            appendLine("## Habits this week")
            s.habits.forEach { h ->
                val done = s.habitLogs.count { it.habitId == h.id && it.count >= h.targetPerDay }
                appendLine("${h.name}: done on $done day(s)")
            }
            appendLine()
        }

        val waterGoal = p.waterGoalMl
        if (waterGoal != null) appendLine("## Water today\n${Units.grouped(s.waterTodayMl)} of ${Units.grouped(waterGoal)} ml.")
        else if (s.waterTodayMl > 0) appendLine("## Water today\n${Units.grouped(s.waterTodayMl)} ml.")

        if (s.nutritionEnabled) {
            appendLine()
            appendLine("## Food, last 7 days (app estimates)")
            if (s.meals.isEmpty()) appendLine("Nothing logged.")
            (6 downTo 0).map { today.minusDays(it.toLong()) }.forEach { d ->
                val day = NutritionMath.day(d, s.meals)
                if (day.meals == 0) return@forEach
                val totals = if (day.itemCount > 0) "≈ ${Units.num(day.totals.kcal, 0)} kcal, ${Units.num(day.totals.proteinG, 0)} g protein, " +
                    "${Units.num(day.totals.carbsG, 0)} g carbs, ${Units.num(day.totals.fatG, 0)} g fat" else "no foods counted"
                val extras = listOfNotNull(day.fruitVegServings?.let { "$it fruit/veg servings" }, day.proteinServings?.let { "$it protein servings" })
                appendLine("${d.format(dayFmt)} | ${day.meals} meal${if (day.meals == 1) "" else "s"} | $totals" +
                    (if (extras.isNotEmpty()) " | ${extras.joinToString()}" else ""))
                // Recent days in detail, so questions like "what did I eat yesterday" can be answered.
                if (!d.isBefore(today.minusDays(1))) {
                    s.meals.filter { it.meal.date == d }.sortedBy { it.meal.time }.forEach { m ->
                        val what = m.items.joinToString(", ") { NutritionMath.itemLabel(it.name, it.quantity, it.unit) }.ifEmpty { "quick log" }
                        val q = m.meal.quality?.let { " (felt: ${qualityWord(it)})" } ?: ""
                        appendLine("  - ${m.title} ${m.meal.time}: $what$q" + (m.meal.notes.takeIf { it.isNotBlank() }?.let { ". Note: \"${it.trim().take(100)}\"" } ?: ""))
                    }
                }
            }
        }
    }.trim()

    private fun qualityWord(q: Int) = when (q) { 1 -> "could be better"; 2 -> "okay"; else -> "good" }

    /** "3×10 @ 10 kg", "10/9/8 @ 12.5 kg", "2×30 s". */
    private fun sets(rows: List<SetHistoryRow>, u: UnitSystem): String {
        val sorted = rows.sortedBy { it.setIndex }
        if (sorted.all { it.reps == null && it.durationSec != null }) {
            val d = sorted.map { it.durationSec!! }
            return if (d.distinct().size == 1) "${d.size}×${d.first()} s" else d.joinToString("/") + " s"
        }
        return sorted.groupBy { it.weightKg }.entries.joinToString(", ") { (kg, group) ->
            val reps = group.mapNotNull { it.reps }
            val r = if (reps.isEmpty()) "${group.size} sets" else if (reps.distinct().size == 1) "${reps.size}×${reps.first()}" else reps.joinToString("/")
            r + (kg?.takeIf { it > 0 }?.let { " @ ${Units.formatWeight(it, u)}" } ?: "")
        }
    }
}
