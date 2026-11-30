package com.fittrack.domain.coach

import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.MealItemDraft
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import com.fittrack.domain.planner.DurationEstimator
import com.fittrack.domain.planner.ExerciseRules
import com.fittrack.domain.planner.PlanItem
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt

/** A proposal that passed validation and can be shown with an Apply button. */
sealed interface Proposal {
    val why: String
}

data class WorkoutProposal(
    val title: String,
    val date: LocalDate,
    val kind: WorkoutKind,
    val items: List<PlanItem>,
    val estimatedMinutes: Int,
    val targetMinutes: Int,
    override val why: String,
) : Proposal

data class ActivityProposal(
    val type: ActivityType,
    val date: LocalDate,
    val start: LocalTime?,
    val minutes: Int,
    val distanceKm: Double?,
    val note: String,
    override val why: String,
) : Proposal

data class WaterProposal(val date: LocalDate, val ml: Int, override val why: String) : Proposal

data class WeightProposal(val date: LocalDate, val kg: Double, override val why: String) : Proposal

data class MoveProposal(
    val plannedId: String,
    val title: String,
    val from: LocalDate,
    val to: LocalDate,
    override val why: String,
) : Proposal

data class TargetsProposal(
    val stepGoal: Int?,
    val activeMinutesGoal: Int?,
    val waterGoalMl: Int?,
    override val why: String,
    val proteinGoalG: Int? = null,
) : Proposal

data class MealProposal(
    val date: LocalDate,
    val time: LocalTime,
    val type: MealType,
    /** Custom name for [MealType.OTHER]. */
    val name: String?,
    /** Priced from the app's food catalog, never from the model. */
    val items: List<MealItemDraft>,
    val note: String,
    override val why: String,
) : Proposal {
    val title: String get() = if (type == MealType.OTHER) name ?: type.label else type.label
}

sealed interface Checked {
    /** [notes] tell the person what the app changed or wants them to double-check. */
    data class Ok(val proposal: Proposal, val notes: List<String> = emptyList()) : Checked
    data class Rejected(val kind: String, val reason: String) : Checked
}

data class ValidationContext(
    val today: LocalDate,
    val now: LocalTime,
    val profile: ProfileEntity,
    val catalog: Map<String, ExerciseEntity>,
    /** "P1" → planned workout id, as shown to the model. */
    val plannedRefs: Map<String, String>,
    /** Current state of the referenced planned workouts, by id. */
    val planned: Map<String, PlannedWorkoutEntity>,
    val foods: Map<String, FoodItemEntity> = emptyMap(),
    val nutritionEnabled: Boolean = true,
)

/**
 * Deterministic guardrails for model output (spec §12.3): unknown or disallowed exercises are removed,
 * numbers are kept in sane ranges, dates must make sense, and nothing touches completed work.
 * Re-run whenever a proposal is displayed or applied, so a stale proposal can't act on changed data.
 */
object ProposalValidator {
    const val MAX_PROPOSALS = 3
    private const val MAX_EXERCISES = 12

    fun checkAll(raw: List<RawProposal>, ctx: ValidationContext): List<Checked> = raw.take(MAX_PROPOSALS).map { check(it, ctx) }

    fun check(p: RawProposal, ctx: ValidationContext): Checked = when (p.kind) {
        "workout" -> workout(p, ctx)
        "log_activity" -> activity(p, ctx)
        "log_water" -> water(p, ctx)
        "log_weight" -> weight(p, ctx)
        "move_workout" -> move(p, ctx)
        "set_targets" -> targets(p, ctx)
        "log_meal" -> meal(p, ctx)
        else -> Checked.Rejected(p.kind, "The coach suggested something the app can't do (${p.kind}).")
    }

    private fun date(s: String?): LocalDate? = try {
        s?.trim()?.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it.take(10)) }
    } catch (_: DateTimeParseException) {
        null
    }

    private fun time(s: String?): LocalTime? {
        val t = s?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val m = Regex("""^(\d{1,2}):(\d{2})""").find(t) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
    }

    private fun why(p: RawProposal) = p.why.trim().take(300)

    // ------------------------------------------------------------------------------------------ workout

    private fun workout(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "workout"
        val d = date(p.date) ?: return Checked.Rejected(kindName, "The workout had no valid date.")
        if (d.isBefore(ctx.today)) return Checked.Rejected(kindName, "The workout was dated in the past.")
        if (d.isAfter(ctx.today.plusDays(28))) return Checked.Rejected(kindName, "The workout was more than four weeks out.")
        val raw = p.exercises.orEmpty()
        if (raw.isEmpty()) return Checked.Rejected(kindName, "The workout had no exercises.")

        val notes = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        val items = mutableListOf<PlanItem>()
        var compoundCount = 0
        for (r in raw) {
            if (items.size >= MAX_EXERCISES) break
            val id = r.exerciseId.trim()
            val e = ctx.catalog[id] ?: ctx.catalog.values.firstOrNull { it.id.equals(id, ignoreCase = true) }
            if (e == null) { removed += "\"$id\" isn't in your exercise library"; continue }
            if (!seen.add(e.id)) continue
            val conflicts = ExerciseRules.conflicts(e, ctx.profile)
            if (conflicts.isNotEmpty()) { removed += "${e.name}: ${conflicts.first().lowercase()}"; continue }
            if (!ExerciseRules.suitsLevel(e, ctx.profile)) {
                notes += "${e.name} is an ${e.difficulty.label.lowercase()} move; ease in or swap it."
            }
            val sets = r.sets.coerceIn(1, 6)
            val timeBased = e.repMax == 0
            val (lo, hi, dur) = if (timeBased) {
                val secs = (if (r.seconds > 0) r.seconds else e.durationSec ?: 30).coerceIn(10, 300)
                Triple(0, 0, secs)
            } else {
                var lo = r.repsMin
                var hi = r.repsMax
                if (lo <= 0 && hi <= 0) { lo = e.repMin; hi = e.repMax }
                if (lo <= 0) lo = hi
                lo = lo.coerceIn(1, 50)
                hi = hi.coerceIn(lo, 50)
                Triple(lo, hi, null)
            }
            val rest = ((r.restSec.coerceIn(15, 240) / 15.0).roundToInt() * 15)
            val priority = when {
                e.isCompound && compoundCount < 2 -> { compoundCount++; 1 }
                e.isCompound -> 2
                else -> 3
            }
            items += PlanItem(e.id, sets, lo, hi, dur, rest, priority)
        }
        if (removed.isNotEmpty()) notes.add(0, "Removed by the app: " + removed.joinToString("; ") + ".")
        if (items.isEmpty()) {
            return Checked.Rejected(kindName, "None of the suggested exercises fit your library and restrictions" +
                (if (removed.isNotEmpty()) " (${removed.joinToString("; ")})." else "."))
        }
        val target = (p.targetMinutes?.takeIf { it > 0 } ?: ctx.profile.sessionMinutes).coerceIn(5, 120)
        val est = DurationEstimator.estimateMinutes(items, ctx.catalog, DurationEstimator.warmupMinutes(target))
        if (est > 150) return Checked.Rejected(kindName, "The workout would take about $est minutes, which is too long.")
        if (est > target + 10) notes += "Estimated ~$est min, longer than the $target min asked for. \"Short on time\" can trim it after you add it."
        val kind = runCatching { WorkoutKind.valueOf(p.workoutKind.orEmpty()) }.getOrDefault(WorkoutKind.CUSTOM)
            .let { if (it == WorkoutKind.CARDIO) WorkoutKind.CUSTOM else it }
        val title = p.title?.trim()?.take(60)?.takeIf { it.isNotEmpty() } ?: "Coach workout"
        return Checked.Ok(WorkoutProposal(title, d, kind, items, est, target, why(p)), notes)
    }

    // ------------------------------------------------------------------------------------------ logs

    private fun activity(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "log_activity"
        val d = date(p.date) ?: return Checked.Rejected(kindName, "The activity had no valid date.")
        if (d.isAfter(ctx.today)) return Checked.Rejected(kindName, "The activity was dated in the future.")
        if (d.isBefore(ctx.today.minusDays(30))) return Checked.Rejected(kindName, "The activity was more than 30 days ago.")
        val minutes = p.durationMin ?: 0
        if (minutes !in 1..600) return Checked.Rejected(kindName, "The activity needs a duration between 1 minute and 10 hours.")
        val type = runCatching { ActivityType.valueOf(p.activity.orEmpty()) }.getOrDefault(ActivityType.OTHER)
        val notes = mutableListOf<String>()
        val start = time(p.startTime)
        if (start != null && d == ctx.today && start.plusMinutes(minutes.toLong()).isAfter(ctx.now.plusMinutes(5))) {
            notes += "The time looks later than now; check it before saving."
        }
        val km = p.distanceKm?.takeIf { it > 0 }
        val distance = when {
            km == null -> null
            km > 300 -> { notes += "Distance looked wrong and was left out."; null }
            else -> km
        }
        return Checked.Ok(ActivityProposal(type, d, start, minutes, distance, p.note?.trim()?.take(200).orEmpty(), why(p)), notes)
    }

    private fun water(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "log_water"
        val d = date(p.date) ?: ctx.today
        if (d.isAfter(ctx.today) || d.isBefore(ctx.today.minusDays(7))) return Checked.Rejected(kindName, "Water can be logged for the past week only.")
        val ml = p.amountMl ?: 0
        if (ml !in 50..3000) return Checked.Rejected(kindName, "The water amount ($ml ml) looked wrong.")
        return Checked.Ok(WaterProposal(d, ml, why(p)))
    }

    private fun weight(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "log_weight"
        val d = date(p.date) ?: ctx.today
        if (d.isAfter(ctx.today) || d.isBefore(ctx.today.minusDays(60))) return Checked.Rejected(kindName, "The weigh-in date looked wrong.")
        val w = p.weight ?: 0.0
        val kg = if (p.unit.equals("lb", ignoreCase = true)) w * 0.45359237 else w
        if (kg !in 25.0..350.0) return Checked.Rejected(kindName, "The weight looked wrong.")
        return Checked.Ok(WeightProposal(d, (kg * 10).roundToInt() / 10.0, why(p)))
    }

    // ------------------------------------------------------------------------------------------ plan & targets

    private fun move(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "move_workout"
        val id = ctx.plannedRefs[p.plannedRef?.trim()?.uppercase()]
        val w = id?.let { ctx.planned[it] } ?: return Checked.Rejected(kindName, "That session isn't in your plan anymore.")
        if (w.status != PlannedStatus.PLANNED || w.sessionId != null) {
            return Checked.Rejected(kindName, "${w.title} is already done or started, so it stays where it is.")
        }
        val to = date(p.newDate) ?: return Checked.Rejected(kindName, "No valid new date was given.")
        if (to.isBefore(ctx.today)) return Checked.Rejected(kindName, "Sessions can't be moved into the past.")
        if (to.isAfter(ctx.today.plusDays(21))) return Checked.Rejected(kindName, "That's more than three weeks out.")
        if (to == w.date) return Checked.Rejected(kindName, "${w.title} is already on that day.")
        return Checked.Ok(MoveProposal(w.id, w.title, w.date, to, why(p)))
    }

    private fun targets(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "set_targets"
        val notes = mutableListOf<String>()
        fun pick(v: Int?, range: IntRange, current: Int?, label: String): Int? {
            if (v == null || v == 0) return null
            if (v !in range) { notes += "Left $label unchanged (suggested value looked wrong)."; return null }
            return v.takeIf { it != current }
        }
        val steps = pick(p.stepGoal, 1000..50000, ctx.profile.stepGoal, "steps")
        val active = pick(p.activeMinutesGoal, 5..300, ctx.profile.activeMinutesGoal, "active minutes")
        val water = pick(p.waterGoalMl, 500..6000, ctx.profile.waterGoalMl, "water")
        val protein = if (ctx.nutritionEnabled) pick(p.proteinGoalG, 20..300, ctx.profile.proteinGoalG, "protein") else null
        if (steps == null && active == null && water == null && protein == null) return Checked.Rejected(kindName, "No change to your targets.")
        return Checked.Ok(TargetsProposal(steps, active, water, why(p), protein), notes)
    }

    // ------------------------------------------------------------------------------------------ meals

    private const val MAX_MEAL_ITEMS = 15

    private fun meal(p: RawProposal, ctx: ValidationContext): Checked {
        val kindName = "log_meal"
        if (!ctx.nutritionEnabled) return Checked.Rejected(kindName, "Food logging is turned off in Food settings.")
        val d = date(p.date) ?: ctx.today
        if (d.isAfter(ctx.today)) return Checked.Rejected(kindName, "The meal was dated in the future.")
        if (d.isBefore(ctx.today.minusDays(7))) return Checked.Rejected(kindName, "Meals can be logged for the past week only.")
        val given = time(p.time)
        val type = runCatching { MealType.valueOf(p.mealType.orEmpty()) }.getOrNull() ?: MealType.forHour((given ?: ctx.now).hour)
        val notes = mutableListOf<String>()
        val t = given ?: NutritionMath.typicalTime(type).let { if (d == ctx.today && it.isAfter(ctx.now)) ctx.now.withSecond(0).withNano(0) else it }
        if (given != null && d == ctx.today && given.isAfter(ctx.now.plusMinutes(5))) notes += "The time looks later than now; check it before saving."

        val removed = mutableListOf<String>()
        val items = mutableListOf<MealItemDraft>()
        for (r in p.items.orEmpty()) {
            if (items.size >= MAX_MEAL_ITEMS) break
            val id = r.foodId.trim()
            val f = ctx.foods[id] ?: ctx.foods.values.firstOrNull { it.id.equals(id, ignoreCase = true) }
            if (f == null) { removed += "\"$id\" isn't in the food list"; continue }
            val unit = r.unit.trim().ifEmpty { NutritionMath.defaultUnit(f) }
            val units = NutritionMath.unitsFor(f)
            if (units.none { it.equals(unit, ignoreCase = true) }) { removed += "${f.name}: \"$unit\" isn't a unit the app knows for it"; continue }
            val weighed = unit.equals("g", ignoreCase = true) || unit.equals("ml", ignoreCase = true)
            val max = if (weighed) 2000.0 else 20.0
            if (r.quantity <= 0.0 || r.quantity > max) { removed += "${f.name}: the amount looked wrong"; continue }
            NutritionMath.draft(f, r.quantity, unit)?.let { items += it }
        }
        if (removed.isNotEmpty()) notes.add(0, "Left out by the app: " + removed.joinToString("; ") + ".")
        if (items.isEmpty()) {
            return Checked.Rejected(kindName, "None of the foods matched the app's food list" +
                (if (removed.isNotEmpty()) " (${removed.joinToString("; ")})." else ". Try adding them yourself in Food."))
        }
        val name = p.mealName?.trim()?.take(40)?.takeIf { it.isNotEmpty() && type == MealType.OTHER }
        return Checked.Ok(MealProposal(d, t, type, name, items, p.note?.trim()?.take(200).orEmpty(), why(p)), notes)
    }
}
