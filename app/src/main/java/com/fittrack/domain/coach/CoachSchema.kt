package com.fittrack.domain.coach

import com.fittrack.domain.model.ActivityType
import com.fittrack.domain.model.MealType
import com.fittrack.domain.model.WorkoutKind

/**
 * JSON schema for the coach's structured output. Built from plain maps so it stays provider-neutral and testable.
 *
 * Structured outputs require `additionalProperties: false` on every object and don't support numeric or
 * length bounds, so every field is required (sentinels stand in for "not given") and ranges are enforced
 * by [ProposalValidator] instead.
 */
object CoachSchema {
    /** Workout kinds the coach may propose. Cardio is planned through the week planner, not as an exercise list. */
    val workoutKinds = WorkoutKind.entries.filter { it != WorkoutKind.CARDIO }.map { it.name }
    val activityTypes = ActivityType.entries.filter { it != ActivityType.MOVEMENT_BREAK }.map { it.name }
    val mealTypes = MealType.entries.map { it.name }

    private fun str(description: String? = null, format: String? = null): Map<String, Any> = buildMap {
        put("type", "string")
        if (format != null) put("format", format)
        if (description != null) put("description", description)
    }

    private fun int(description: String? = null): Map<String, Any> =
        if (description == null) mapOf("type" to "integer") else mapOf("type" to "integer", "description" to description)

    private fun num(description: String): Map<String, Any> = mapOf("type" to "number", "description" to description)

    private fun enumOf(values: List<String>): Map<String, Any> = mapOf("type" to "string", "enum" to values)

    private fun obj(properties: Map<String, Any>): Map<String, Any> = mapOf(
        "type" to "object",
        "additionalProperties" to false,
        "required" to properties.keys.toList(),
        "properties" to properties,
    )

    private fun proposal(kind: String, fields: Map<String, Any>): Map<String, Any> =
        obj(mapOf("kind" to mapOf("type" to "string", "const" to kind)) + fields + mapOf("why" to str("One sentence: why this helps, citing their data")))

    private val exercise = obj(
        linkedMapOf(
            "exercise_id" to str("An id from the exercise catalog"),
            "sets" to int(),
            "reps_min" to int("0 for time-based moves"),
            "reps_max" to int("0 for time-based moves"),
            "seconds" to int("Hold/work time for time-based moves, else 0"),
            "rest_sec" to int(),
        ),
    )

    private val foodItem = obj(
        linkedMapOf(
            "food_id" to str("An id from the food list"),
            "quantity" to num("How many of the unit, e.g. 2 (roti) or 150 (g)"),
            "unit" to str("One of that food's units from the food list"),
        ),
    )

    val proposals: List<Map<String, Any>> = listOf(
        proposal(
            "workout",
            linkedMapOf(
                "title" to str("Short name, e.g. \"Quick upper body\""),
                "date" to str(format = "date"),
                "workout_kind" to enumOf(workoutKinds),
                "target_minutes" to int(),
                "exercises" to mapOf("type" to "array", "items" to exercise),
            ),
        ),
        proposal(
            "log_activity",
            linkedMapOf(
                "activity" to enumOf(activityTypes),
                "date" to str(format = "date"),
                "start_time" to str("24-hour HH:MM, or empty if unknown"),
                "duration_min" to int(),
                "distance_km" to num("0 if not given"),
                "note" to str("Short note, or empty"),
            ),
        ),
        proposal(
            "log_water",
            linkedMapOf("date" to str(format = "date"), "amount_ml" to int()),
        ),
        proposal(
            "log_weight",
            linkedMapOf("date" to str(format = "date"), "weight" to num("Body weight in the given unit"), "unit" to enumOf(listOf("kg", "lb"))),
        ),
        proposal(
            "move_workout",
            linkedMapOf("planned_ref" to str("A P-ref from the plan, e.g. \"P2\""), "new_date" to str(format = "date")),
        ),
        proposal(
            "set_targets",
            linkedMapOf(
                "step_goal" to int("0 = leave unchanged"),
                "active_minutes_goal" to int("0 = leave unchanged"),
                "water_goal_ml" to int("0 = leave unchanged"),
                "protein_goal_g" to int("0 = leave unchanged"),
            ),
        ),
        proposal(
            "log_meal",
            linkedMapOf(
                "date" to str(format = "date"),
                "time" to str("24-hour HH:MM, or empty if unknown"),
                "meal_type" to enumOf(mealTypes),
                "meal_name" to str("Name when meal_type is OTHER, else empty"),
                "items" to mapOf("type" to "array", "items" to foodItem),
                "note" to str("Short note, or empty"),
            ),
        ),
    )

    val schema: Map<String, Any> = obj(
        linkedMapOf(
            "reply" to str("What the coach says to the person"),
            "data_used" to mapOf(
                "type" to "array",
                "items" to str(),
                "description" to "Short references to the app data the reply relies on",
            ),
            "proposals" to mapOf(
                "type" to "array",
                "items" to mapOf("anyOf" to proposals),
                "description" to "Concrete actions the app can apply after the person confirms; usually zero or one, at most three",
            ),
        ),
    )
}
