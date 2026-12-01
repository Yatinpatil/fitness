package com.fittrack.domain.coach

import com.fittrack.domain.nutrition.PhotoReply
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * AI coach contract (spec §12.1). The domain only knows tasks, text and validated proposals;
 * which model or provider answers is configured in the data layer.
 */
interface FitnessCoachProvider {
    suspend fun answerQuestion(context: CoachContext, history: List<CoachTurn>, question: String): CoachResult
    suspend fun generatePlan(context: CoachContext, history: List<CoachTurn>, request: String): CoachResult
    suspend fun explainInsight(context: CoachContext, history: List<CoachTurn>, insight: String): CoachResult
    suspend fun parseNaturalLog(context: CoachContext, history: List<CoachTurn>, text: String): CoachResult

    /** Spec §6.9 later phase: estimate a meal from a photo. [foodList] lets the model pick catalog foods. */
    suspend fun estimateMealFromPhoto(foodList: String, jpeg: ByteArray, mealLabel: String?, note: String): PhotoCall
}

sealed interface PhotoCall {
    data class Ok(val reply: PhotoReply, val usage: CoachUsage) : PhotoCall
    data class Failed(val failure: CoachResult.Failure) : PhotoCall
}

/** What the person asked for. Changes the instructions, never the response shape. PHOTO_MEAL is only used for usage records. */
@Serializable
enum class CoachTask { ANSWER, PLAN_WORKOUT, EXPLAIN, PARSE_LOG, PHOTO_MEAL }

/** Who a stored chat message is from. NOTICE = an app message, e.g. an error or a limit. */
@Serializable
enum class CoachRole { USER, COACH, NOTICE }

/**
 * The bounded context packet (spec §12.2).
 * [profileAndCatalog] changes rarely and is sent where it can be cached; [current] is rebuilt per message.
 * [plannedRefs] maps the short refs shown to the model ("P1") to planned workout ids.
 */
data class CoachContext(
    val profileAndCatalog: String,
    val current: String,
    val plannedRefs: Map<String, String>,
)

data class CoachTurn(val fromUser: Boolean, val text: String)

data class CoachUsage(
    val model: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val cacheReadTokens: Long,
    val cacheWriteTokens: Long,
    val costUsd: Double,
)

@Serializable
enum class FailureKind { NOT_CONFIGURED, LIMIT_REACHED, AUTH, BILLING, RATE_LIMIT, OVERLOADED, NETWORK, REFUSAL, TRUNCATED, INVALID_RESPONSE, BAD_REQUEST, OTHER }

sealed interface CoachResult {
    data class Reply(val reply: CoachReply, val rawJson: String, val usage: CoachUsage) : CoachResult
    data class Failure(val kind: FailureKind, val message: String, val usage: CoachUsage? = null) : CoachResult
}

/** The JSON object the model must return (see [CoachSchema]). Fields are flat so parsing never depends on a discriminator. */
@Serializable
data class CoachReply(
    val reply: String,
    @SerialName("data_used") val dataUsed: List<String> = emptyList(),
    val proposals: List<RawProposal> = emptyList(),
)

@Serializable
data class RawProposal(
    val kind: String,
    val why: String = "",
    // workout
    val title: String? = null,
    val date: String? = null,
    @SerialName("workout_kind") val workoutKind: String? = null,
    @SerialName("target_minutes") val targetMinutes: Int? = null,
    val exercises: List<RawExercise>? = null,
    // log_activity
    val activity: String? = null,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("duration_min") val durationMin: Int? = null,
    @SerialName("distance_km") val distanceKm: Double? = null,
    val note: String? = null,
    // log_water
    @SerialName("amount_ml") val amountMl: Int? = null,
    // log_weight
    val weight: Double? = null,
    val unit: String? = null,
    // move_workout
    @SerialName("planned_ref") val plannedRef: String? = null,
    @SerialName("new_date") val newDate: String? = null,
    // set_targets
    @SerialName("step_goal") val stepGoal: Int? = null,
    @SerialName("active_minutes_goal") val activeMinutesGoal: Int? = null,
    @SerialName("water_goal_ml") val waterGoalMl: Int? = null,
    @SerialName("protein_goal_g") val proteinGoalG: Int? = null,
    // log_meal (also uses date and note)
    @SerialName("meal_type") val mealType: String? = null,
    @SerialName("meal_name") val mealName: String? = null,
    val time: String? = null,
    val items: List<RawFoodItem>? = null,
)

@Serializable
data class RawFoodItem(
    @SerialName("food_id") val foodId: String,
    val quantity: Double = 1.0,
    val unit: String = "",
)

@Serializable
data class RawExercise(
    @SerialName("exercise_id") val exerciseId: String,
    val sets: Int = 3,
    @SerialName("reps_min") val repsMin: Int = 0,
    @SerialName("reps_max") val repsMax: Int = 0,
    val seconds: Int = 0,
    @SerialName("rest_sec") val restSec: Int = 60,
)

/** Where a proposal stands after the person has seen it. Stored per proposal on the message. */
@Serializable
enum class ProposalStatus { PENDING, APPLIED, DISMISSED }
