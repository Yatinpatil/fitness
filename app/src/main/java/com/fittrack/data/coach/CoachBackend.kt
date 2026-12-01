package com.fittrack.data.coach

import com.fittrack.domain.coach.CoachContext
import com.fittrack.domain.coach.CoachTurn
import com.fittrack.domain.coach.FitnessCoachProvider

/** A coach provider plus the settings-screen helpers. */
interface CoachBackend : FitnessCoachProvider {
    /** A short "Connected…" message, or a failure with a readable reason. */
    suspend fun testConnection(): Result<String>

    /** Model ids this key can use. */
    suspend fun listModels(): Result<List<String>>
}

/** Sends each request to whichever provider is selected in settings at that moment. */
class SwitchingCoachProvider(
    private val claude: CoachBackend,
    private val openAi: CoachBackend,
    private val current: suspend () -> LlmProvider,
) : CoachBackend {
    private suspend fun pick(): CoachBackend = if (current() == LlmProvider.ANTHROPIC) claude else openAi

    override suspend fun answerQuestion(context: CoachContext, history: List<CoachTurn>, question: String) =
        pick().answerQuestion(context, history, question)

    override suspend fun generatePlan(context: CoachContext, history: List<CoachTurn>, request: String) =
        pick().generatePlan(context, history, request)

    override suspend fun explainInsight(context: CoachContext, history: List<CoachTurn>, insight: String) =
        pick().explainInsight(context, history, insight)

    override suspend fun parseNaturalLog(context: CoachContext, history: List<CoachTurn>, text: String) =
        pick().parseNaturalLog(context, history, text)

    override suspend fun estimateMealFromPhoto(foodList: String, jpeg: ByteArray, mealLabel: String?, note: String) =
        pick().estimateMealFromPhoto(foodList, jpeg, mealLabel, note)

    override suspend fun testConnection() = pick().testConnection()
    override suspend fun listModels() = pick().listModels()
}
