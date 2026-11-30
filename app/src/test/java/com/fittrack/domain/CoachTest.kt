package com.fittrack.domain

import com.fittrack.data.coach.CoachModels
import com.fittrack.data.db.AppJson
import com.fittrack.data.db.MealItemEntity
import com.fittrack.data.db.MealLogEntity
import com.fittrack.data.db.PlannedWorkoutEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.seed.ExerciseSeed
import com.fittrack.data.seed.FoodSeed
import com.fittrack.domain.coach.MealProposal
import com.fittrack.domain.coach.RawFoodItem
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.coach.ActivityProposal
import com.fittrack.domain.coach.Checked
import com.fittrack.domain.coach.CoachContext
import com.fittrack.domain.coach.CoachContextFormatter
import com.fittrack.domain.coach.CoachPrompt
import com.fittrack.domain.coach.CoachReply
import com.fittrack.domain.coach.CoachSafety
import com.fittrack.domain.coach.CoachSchema
import com.fittrack.domain.coach.CoachSnapshot
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.coach.CoachTurn
import com.fittrack.domain.coach.MoveProposal
import com.fittrack.domain.coach.ProposalValidator
import com.fittrack.domain.coach.RawExercise
import com.fittrack.domain.coach.RawProposal
import com.fittrack.domain.coach.TargetsProposal
import com.fittrack.domain.coach.ValidationContext
import com.fittrack.domain.coach.WeightProposal
import com.fittrack.domain.coach.WorkoutProposal
import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.BodyRegion
import com.fittrack.domain.model.Equipment
import com.fittrack.domain.model.Intensity
import com.fittrack.domain.model.PlannedStatus
import com.fittrack.domain.model.WorkoutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class CoachSchemaTest {
    /** Structured outputs: every object closes additionalProperties and lists all fields as required; no numeric/length bounds. */
    @Test fun schemaFollowsStructuredOutputRules() {
        val unsupported = setOf("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf", "minLength", "maxLength", "minItems", "maxItems", "pattern")
        var objects = 0
        fun walk(node: Any?, path: String) {
            when (node) {
                is Map<*, *> -> {
                    node.keys.forEach { k -> assertFalse("$path uses unsupported '$k'", k in unsupported) }
                    if (node["type"] == "object") {
                        objects++
                        assertEquals("$path additionalProperties", false, node["additionalProperties"])
                        val props = (node["properties"] as Map<*, *>).keys
                        assertEquals("$path required", props, (node["required"] as List<*>).toSet())
                    }
                    node.forEach { (k, v) -> walk(v, "$path.$k") }
                }
                is List<*> -> node.forEachIndexed { i, v -> walk(v, "$path[$i]") }
            }
        }
        walk(CoachSchema.schema, "$")
        assertEquals(1 + 7 + 2, objects) // root, seven proposal kinds, workout exercise, meal item
    }

    @Test fun everyProposalKindIsHandledByTheValidator() {
        val kinds = CoachSchema.proposals.map { ((it["properties"] as Map<*, *>)["kind"] as Map<*, *>)["const"] as String }
        val ctx = CoachFixtures.ctx()
        kinds.forEach { k ->
            val r = ProposalValidator.check(RawProposal(kind = k), ctx)
            if (r is Checked.Rejected) assertFalse("$k fell through to the unknown-kind branch", r.reason.contains("can't do"))
        }
    }

    @Test fun parsesAModelReply() {
        val json = """
            {"reply":"Here's a quick one.","data_used":["Workout 27 Nov: Full Body A"],
             "proposals":[{"kind":"workout","title":"Quick upper","date":"2026-11-30","workout_kind":"UPPER","target_minutes":20,
               "exercises":[{"exercise_id":"pushup","sets":3,"reps_min":8,"reps_max":12,"seconds":0,"rest_sec":60}],"why":"Short on time."},
              {"kind":"log_water","date":"2026-11-30","amount_ml":500,"why":"You said so."}]}
        """.trimIndent()
        val r = AppJson.decodeFromString(CoachReply.serializer(), json)
        assertEquals(2, r.proposals.size)
        assertEquals("pushup", r.proposals[0].exercises!!.single().exerciseId)
        assertEquals(500, r.proposals[1].amountMl)
    }
}

object CoachFixtures {
    val today: LocalDate = LocalDate.of(2026, 11, 30)
    val catalog = ExerciseSeed.all.associateBy { it.id }
    val profile = ProfileEntity(equipment = setOf(Equipment.DUMBBELLS, Equipment.MAT), avoidRegions = setOf(BodyRegion.KNEE), onboardingComplete = true)

    fun planned(id: String, date: LocalDate, status: PlannedStatus = PlannedStatus.PLANNED) = PlannedWorkoutEntity(
        id = id, date = date, originalDate = date, weekStart = today, title = "Full Body A", kind = WorkoutKind.FULL_BODY,
        intensity = Intensity.MODERATE, estimatedMinutes = 30, targetMinutes = 30, status = status,
    )

    fun ctx(planned: List<PlannedWorkoutEntity> = emptyList()) = ValidationContext(
        today = today, now = LocalTime.of(14, 0), profile = profile, catalog = catalog,
        plannedRefs = planned.mapIndexed { i, w -> "P${i + 1}" to w.id }.toMap(), planned = planned.associateBy { it.id },
    )
}

class ProposalValidatorTest {
    private val today = CoachFixtures.today

    private fun workout(vararg ex: RawExercise, date: String = today.toString(), minutes: Int = 20) =
        RawProposal(kind = "workout", title = "Quick upper", date = date, workoutKind = "UPPER", targetMinutes = minutes, exercises = ex.toList(), why = "Fits your day")

    @Test fun workoutDropsUnknownAndDisallowedExercisesAndKeepsTheRest() {
        val r = ProposalValidator.check(
            workout(
                RawExercise("pushup", 3, 8, 12, 0, 60),
                RawExercise("made_up_move", 3, 10, 10, 0, 60),
                RawExercise("back_squat", 3, 5, 5, 0, 120),      // needs a barbell
                RawExercise("goblet_squat", 3, 8, 12, 0, 90),    // loads the knee, which they avoid
                RawExercise("db_row", 3, 8, 12, 0, 75),
            ),
            CoachFixtures.ctx(),
        )
        val ok = r as Checked.Ok
        val w = ok.proposal as WorkoutProposal
        assertEquals(listOf("pushup", "db_row"), w.items.map { it.exerciseId })
        assertTrue(ok.notes.first().contains("made_up_move"))
        assertTrue(ok.notes.first().contains("Barbell Back Squat"))
        assertTrue(ok.notes.first().contains("Goblet Squat"))
    }

    @Test fun workoutClampsNumbersAndHandlesTimedMoves() {
        val w = (ProposalValidator.check(
            workout(RawExercise("pushup", 12, 0, 80, 0, 7), RawExercise("plank", 2, 10, 12, 0, 50)),
            CoachFixtures.ctx(),
        ) as Checked.Ok).proposal as WorkoutProposal
        val push = w.items[0]
        assertEquals(6, push.sets)
        assertEquals(50, push.repMax)
        assertEquals(push.repMax, push.repMin) // only a max given → fixed reps
        assertEquals(15, push.restSec)
        val plank = w.items[1]
        assertEquals(0, plank.repMax)
        assertEquals(CoachFixtures.catalog["plank"]!!.durationSec ?: 30, plank.durationSec)
        assertEquals(45, plank.restSec) // rounded to 15 s
    }

    @Test fun workoutWithNothingUsableOrInThePastIsRejected() {
        assertTrue(ProposalValidator.check(workout(RawExercise("back_squat")), CoachFixtures.ctx()) is Checked.Rejected)
        assertTrue(ProposalValidator.check(workout(RawExercise("pushup"), date = today.minusDays(1).toString()), CoachFixtures.ctx()) is Checked.Rejected)
        assertTrue(ProposalValidator.check(workout(RawExercise("pushup"), date = "next tuesday"), CoachFixtures.ctx()) is Checked.Rejected)
    }

    @Test fun activityLogValidation() {
        val base = RawProposal(kind = "log_activity", activity = "WALK", date = today.toString(), startTime = "13:05", durationMin = 25, distanceKm = 2.1, note = "after lunch")
        val ok = ProposalValidator.check(base, CoachFixtures.ctx()) as Checked.Ok
        val a = ok.proposal as ActivityProposal
        assertEquals(ActivityType.WALK, a.type)
        assertEquals(LocalTime.of(13, 5), a.start)
        assertEquals(2.1, a.distanceKm!!, 0.001)
        assertTrue(ok.notes.isEmpty())

        assertTrue(ProposalValidator.check(base.copy(date = today.plusDays(1).toString()), CoachFixtures.ctx()) is Checked.Rejected)
        assertTrue(ProposalValidator.check(base.copy(durationMin = 0), CoachFixtures.ctx()) is Checked.Rejected)
        val noTime = (ProposalValidator.check(base.copy(startTime = "", distanceKm = 0.0, activity = "SKATING"), CoachFixtures.ctx()) as Checked.Ok).proposal as ActivityProposal
        assertNull(noTime.start)
        assertNull(noTime.distanceKm)
        assertEquals(ActivityType.OTHER, noTime.type)
        val later = ProposalValidator.check(base.copy(startTime = "15:30"), CoachFixtures.ctx()) as Checked.Ok
        assertTrue(later.notes.any { it.contains("later than now") })
    }

    @Test fun weightInPoundsIsConvertedAndBoundsApply() {
        val w = (ProposalValidator.check(RawProposal(kind = "log_weight", date = today.toString(), weight = 172.0, unit = "lb"), CoachFixtures.ctx()) as Checked.Ok)
            .proposal as WeightProposal
        assertEquals(78.0, w.kg, 0.05)
        assertTrue(ProposalValidator.check(RawProposal(kind = "log_weight", date = today.toString(), weight = 7.8, unit = "kg"), CoachFixtures.ctx()) is Checked.Rejected)
        assertTrue(ProposalValidator.check(RawProposal(kind = "log_water", date = today.toString(), amountMl = 25), CoachFixtures.ctx()) is Checked.Rejected)
    }

    @Test fun movesOnlyOpenSessionsToSensibleDates() {
        val open = CoachFixtures.planned("a", today.plusDays(2))
        val done = CoachFixtures.planned("b", today, PlannedStatus.COMPLETED)
        val ctx = CoachFixtures.ctx(listOf(open, done))
        val ok = ProposalValidator.check(RawProposal(kind = "move_workout", plannedRef = "p1", newDate = today.plusDays(3).toString()), ctx) as Checked.Ok
        assertEquals("a", (ok.proposal as MoveProposal).plannedId)
        assertTrue(ProposalValidator.check(RawProposal(kind = "move_workout", plannedRef = "P2", newDate = today.plusDays(3).toString()), ctx) is Checked.Rejected)
        assertTrue(ProposalValidator.check(RawProposal(kind = "move_workout", plannedRef = "P1", newDate = today.minusDays(1).toString()), ctx) is Checked.Rejected)
        assertTrue(ProposalValidator.check(RawProposal(kind = "move_workout", plannedRef = "P9", newDate = today.plusDays(3).toString()), ctx) is Checked.Rejected)
    }

    @Test fun targetsOnlyCarryRealChanges() {
        val same = RawProposal(kind = "set_targets", stepGoal = CoachFixtures.profile.stepGoal, activeMinutesGoal = 0, waterGoalMl = 0)
        assertTrue(ProposalValidator.check(same, CoachFixtures.ctx()) is Checked.Rejected)
        val ok = ProposalValidator.check(RawProposal(kind = "set_targets", stepGoal = 9000, activeMinutesGoal = 900, waterGoalMl = 2000), CoachFixtures.ctx()) as Checked.Ok
        val t = ok.proposal as TargetsProposal
        assertEquals(9000, t.stepGoal)
        assertNull(t.activeMinutesGoal)
        assertEquals(2000, t.waterGoalMl)
        assertTrue(ok.notes.any { it.contains("active minutes") })
    }

    @Test fun proteinTargetNeedsFoodLoggingAndASaneValue() {
        val raw = RawProposal(kind = "set_targets", stepGoal = 0, activeMinutesGoal = 0, waterGoalMl = 0, proteinGoalG = 110)
        val t = (ProposalValidator.check(raw, CoachFixtures.ctx()) as Checked.Ok).proposal as TargetsProposal
        assertEquals(110, t.proteinGoalG)
        assertTrue(ProposalValidator.check(raw, CoachFixtures.ctx().copy(nutritionEnabled = false)) is Checked.Rejected)
        assertTrue(ProposalValidator.check(raw.copy(proteinGoalG = 900), CoachFixtures.ctx()) is Checked.Rejected)
    }

    @Test fun mealsUseTheFoodListAndTheAppsOwnNumbers() {
        val ctx = CoachFixtures.ctx().copy(foods = FoodSeed.all.associateBy { it.id })
        fun check(p: RawProposal, c: ValidationContext = ctx) = ProposalValidator.check(p, c)
        val raw = RawProposal(
            kind = "log_meal", date = today.toString(), time = "13:15", mealType = "LUNCH", mealName = "", note = "", why = "You told me",
            items = listOf(
                RawFoodItem("roti", 2.0, "roti"), RawFoodItem("dal", 1.0, "Katori"), RawFoodItem("pizza_hut_special", 1.0, "slice"),
                RawFoodItem("rice", 1.0, "bucket"), RawFoodItem("curd", 0.0, "katori"), RawFoodItem("bhindi", 1.0, ""),
            ),
        )
        val ok = check(raw) as Checked.Ok
        val m = ok.proposal as MealProposal
        assertEquals(MealType.LUNCH, m.type)
        assertEquals(LocalTime.of(13, 15), m.time)
        assertEquals(listOf("roti", "dal", "bhindi"), m.items.map { it.foodId })
        assertEquals("katori", m.items[1].unit)                  // stored in the catalog's spelling
        assertEquals("katori", m.items[2].unit)                  // blank unit = the food's first unit
        assertEquals(208.0, m.items[0].kcal, 0.5)                // priced by the app, not the model
        val left = ok.notes.first()
        assertTrue(left, left.contains("pizza_hut_special") && left.contains("bucket") && left.contains("amount looked wrong"))

        assertTrue(check(raw.copy(items = listOf(RawFoodItem("nope")))) is Checked.Rejected)
        assertTrue(check(raw.copy(date = today.plusDays(1).toString())) is Checked.Rejected)
        assertTrue(check(raw.copy(date = today.minusDays(9).toString())) is Checked.Rejected)
        assertTrue(check(raw, ctx.copy(nutritionEnabled = false)) is Checked.Rejected)
        // No time: the meal's usual time, but never later than now (14:00 in the fixture).
        val dinner = (check(raw.copy(time = "", mealType = "DINNER")) as Checked.Ok).proposal as MealProposal
        assertEquals(LocalTime.of(14, 0), dinner.time)
        val breakfast = (check(raw.copy(time = "", mealType = "BREAKFAST")) as Checked.Ok).proposal as MealProposal
        assertEquals(LocalTime.of(8, 30), breakfast.time)
        // No type: read from the time.
        val byClock = (check(raw.copy(mealType = "", time = "21:00", date = today.minusDays(1).toString())) as Checked.Ok).proposal as MealProposal
        assertEquals(MealType.DINNER, byClock.type)
        val other = (check(raw.copy(mealType = "OTHER", mealName = "Pre-workout")) as Checked.Ok).proposal as MealProposal
        assertEquals("Pre-workout", other.title)
    }

    @Test fun atMostThreeProposalsAreConsidered() {
        val many = List(5) { RawProposal(kind = "log_water", date = today.toString(), amountMl = 250) }
        assertEquals(3, ProposalValidator.checkAll(many, CoachFixtures.ctx()).size)
    }
}

class CoachSafetyAndContextTest {
    @Test fun redFlagsAreCaughtWithoutFlaggingOrdinarySoreness() {
        listOf("I had chest pain during my run", "felt like I was going to faint", "I passed out after squats", "can't breathe properly",
            "sudden numbness on one side").forEach { assertTrue(it, CoachSafety.isRedFlag(it)) }
        listOf("my legs are sore", "chest day tomorrow?", "breathe out on the way up", "knee feels a bit stiff").forEach { assertFalse(it, CoachSafety.isRedFlag(it)) }
    }

    @Test fun contextOnlyListsAllowedExercisesAndNumbersThePlan() {
        val now = LocalDateTime.of(2026, 11, 30, 14, 0)
        val p = CoachFixtures.profile.copy(displayName = "Sam")
        val plan = listOf(CoachFixtures.planned("x", now.toLocalDate().plusDays(2)), CoachFixtures.planned("y", now.toLocalDate()))
        val ctx = CoachContextFormatter.build(
            CoachSnapshot(
                now = now, zone = ZoneId.of("Asia/Kolkata"), profile = p, catalog = ExerciseSeed.all, planned = plan,
                sessions = emptyList(), history = emptyList(), activities = emptyList(), steps = emptyList(),
                sessions28 = emptyList(), activities28 = emptyList(), checkIns = emptyList(), weights = emptyList(),
                habits = emptyList(), habitLogs = emptyList(), waterTodayMl = 0,
            ),
        )
        assertTrue(ctx.profileAndCatalog.contains("\npushup |"))
        assertFalse("barbell move listed", ctx.profileAndCatalog.contains("\nback_squat |"))
        assertFalse("knee-loading move listed", ctx.profileAndCatalog.contains("\ngoblet_squat |"))
        assertFalse("name sent", ctx.profileAndCatalog.contains("Sam") || ctx.current.contains("Sam"))
        assertEquals(mapOf("P1" to "y", "P2" to "x"), ctx.plannedRefs) // ordered by date
        assertTrue(ctx.current.contains("P1 | Mon 30 Nov | Full Body A"))
    }

    @Test fun foodListAndMealsAreSentOnlyWhenFoodLoggingIsOn() {
        val now = LocalDateTime.of(2026, 11, 30, 14, 0)
        val lunch = MealLogEntity(id = "m", date = now.toLocalDate(), time = LocalTime.of(13, 0), type = MealType.LUNCH, quality = 3)
        val items = listOf(
            MealItemEntity(mealId = "m", foodId = "roti", name = "Roti / chapati", quantity = 2.0, unit = "roti", kcal = 208.0, proteinG = 6.8, carbsG = 42.4, fatG = 1.2),
        )
        fun snapshot(on: Boolean) = CoachSnapshot(
            now = now, zone = ZoneId.of("Asia/Kolkata"), profile = CoachFixtures.profile.copy(proteinGoalG = 100), catalog = ExerciseSeed.all,
            planned = emptyList(), sessions = emptyList(), history = emptyList(), activities = emptyList(), steps = emptyList(),
            sessions28 = emptyList(), activities28 = emptyList(), checkIns = emptyList(), weights = emptyList(),
            habits = emptyList(), habitLogs = emptyList(), waterTodayMl = 0,
            nutritionEnabled = on, foods = FoodSeed.all, meals = listOf(MealWithItems(lunch, items)),
        )
        val on = CoachContextFormatter.build(snapshot(true))
        assertTrue(on.profileAndCatalog.contains("Food targets: protein 100 g."))
        assertTrue(on.profileAndCatalog.contains("\nroti | Roti / chapati | roti=40g, g | 104 kcal, 3.4 g protein per roti"))
        assertTrue(on.profileAndCatalog.contains("\nmilk_toned | Milk, toned | glass=200ml, cup=150ml, ml |"))
        assertTrue(on.current.contains("## Food, last 7 days"))
        assertTrue(on.current.contains("Mon 30 Nov | 1 meal | ≈ 208 kcal, 7 g protein"))
        assertTrue(on.current.contains("  - Lunch 13:00: 2 roti (felt: good)"))
        val off = CoachContextFormatter.build(snapshot(false))
        assertFalse(off.profileAndCatalog.contains("## Food list"))
        assertTrue(off.profileAndCatalog.contains("Food logging is turned off"))
        assertFalse(off.current.contains("## Food"))
    }

    @Test fun userMessageCarriesDataHistoryAndTask() {
        val ctx = CoachContext("profile", "## Today\nMonday", emptyMap())
        val history = List(14) { CoachTurn(it % 2 == 0, "turn $it") }
        val msg = CoachPrompt.userMessage(ctx, history, CoachTask.PARSE_LOG, "walked 20 min")
        assertTrue(msg.startsWith("<app_data>\n## Today"))
        assertFalse(msg.contains("turn 3\n"))                     // only the last 10 turns
        assertTrue(msg.contains("Coach: turn 13"))
        assertTrue(msg.contains("<task>They're logging"))
        assertTrue(msg.trimEnd().endsWith("walked 20 min\n</message>"))
        assertNull(CoachPrompt.taskNote(CoachTask.ANSWER))
    }

    @Test fun costEstimateUsesPerModelPrices() {
        // 3,000 input + 1,000 output + 4,000 cache reads on Opus 5.5: 0.012 + 0.02 + 0.0008
        assertEquals(0.0328, CoachModels.cost("claude-opus-5-5", 3000, 1000, 4000, 0), 1e-9)
        assertTrue(CoachModels.cost("claude-haiku-5-5", 3000, 1000, 0, 0) < CoachModels.cost("claude-sonnet-5-5", 3000, 1000, 0, 0))
        assertNotNull(CoachModels.options.firstOrNull { it.id == CoachModels.DEFAULT })
    }
}
