package com.fittrack.data.coach

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import com.fittrack.data.db.AppJson
import com.fittrack.domain.coach.CoachContext
import com.fittrack.domain.coach.CoachPrompt
import com.fittrack.domain.coach.CoachReply
import com.fittrack.domain.coach.CoachResult
import com.fittrack.domain.coach.CoachSchema
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.coach.CoachTurn
import com.fittrack.domain.coach.CoachUsage
import com.fittrack.domain.coach.FailureKind
import com.fittrack.domain.coach.PhotoCall
import com.fittrack.domain.nutrition.PhotoPrompt
import com.fittrack.domain.nutrition.PhotoReply
import com.fittrack.domain.nutrition.PhotoSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.time.Duration
import java.util.Base64

/** Everything model-specific lives here and in [CoachModels]; the domain never sees it (spec §12.1). */
data class ClaudeConfig(val apiKey: String, val model: String, val effort: String, val baseUrl: String)

/** Choices offered in settings. Prices are per million tokens and only used for the estimated spend shown in the app. */
data class ModelOption(val id: String, val label: String, val blurb: String)

object CoachModels {
    const val DEFAULT = "claude-opus-5-5"

    val options = listOf(
        ModelOption("claude-opus-5-5", "Claude Opus 5.5", "Most capable. Default."),
        ModelOption("claude-sonnet-5-5", "Claude Sonnet 5.5", "Faster, about half the cost."),
        ModelOption("claude-haiku-5-5", "Claude Haiku 5.5", "Fastest and cheapest; simpler answers."),
    )

    fun label(id: String) = options.firstOrNull { it.id == id }?.label ?: id

    /** Server-side refusal fallbacks are offered on these models (not Haiku). */
    fun supportsFallbacks(id: String) = id == "claude-opus-5-5" || id == "claude-sonnet-5-5"

    data class Price(val input: Double, val output: Double, val cacheRead: Double, val cacheWrite: Double)

    /** USD per million tokens (Anthropic list prices, Nov 2026). Unknown ids, e.g. a fallback model, use the Opus 5 rate. */
    fun price(id: String): Price = when {
        id.startsWith("claude-opus-5-5") -> Price(4.0, 20.0, 0.20, 5.0)
        id.startsWith("claude-sonnet-5-5") -> Price(2.0, 10.0, 0.10, 2.5)
        id.startsWith("claude-haiku-5-5") -> Price(0.10, 0.50, 0.01, 0.125)
        id.startsWith("claude-sonnet") -> Price(2.0, 10.0, 0.20, 2.5)
        else -> Price(5.0, 25.0, 0.50, 6.25)
    }

    fun cost(id: String, input: Long, output: Long, cacheRead: Long, cacheWrite: Long): Double {
        val p = price(id)
        return (input * p.input + output * p.output + cacheRead * p.cacheRead + cacheWrite * p.cacheWrite) / 1_000_000.0
    }
}

class ClaudeCoachProvider(private val config: suspend () -> ClaudeConfig?) : CoachBackend {
    @Volatile private var cached: Pair<String, AnthropicClient>? = null

    private fun client(cfg: ClaudeConfig): AnthropicClient {
        val cacheKey = cfg.apiKey + "|" + cfg.baseUrl
        cached?.takeIf { it.first == cacheKey }?.let { return it.second }
        val c = AnthropicOkHttpClient.builder()
            .apiKey(cfg.apiKey)
            .apply { if (cfg.baseUrl.isNotBlank()) baseUrl(cfg.baseUrl.trim().trimEnd('/')) }
            .timeout(Duration.ofSeconds(120))
            .maxRetries(2)
            .build()
        cached = cacheKey to c
        return c
    }

    private val schema: BetaJsonOutputFormat.Schema by lazy {
        BetaJsonOutputFormat.Schema.builder()
            .apply { CoachSchema.schema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) } }
            .build()
    }

    override suspend fun answerQuestion(context: CoachContext, history: List<CoachTurn>, question: String) =
        respond(CoachTask.ANSWER, context, history, question)

    override suspend fun generatePlan(context: CoachContext, history: List<CoachTurn>, request: String) =
        respond(CoachTask.PLAN_WORKOUT, context, history, request)

    override suspend fun explainInsight(context: CoachContext, history: List<CoachTurn>, insight: String) =
        respond(CoachTask.EXPLAIN, context, history, insight)

    override suspend fun parseNaturalLog(context: CoachContext, history: List<CoachTurn>, text: String) =
        respond(CoachTask.PARSE_LOG, context, history, text)

    private val photoSchema: BetaJsonOutputFormat.Schema by lazy {
        BetaJsonOutputFormat.Schema.builder()
            .apply { PhotoSchema.schema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v)) } }
            .build()
    }

    /** Text of a successful structured reply, or the failure. Shared by chat and photo requests. */
    private sealed interface Raw {
        data class Text(val text: String, val usage: CoachUsage) : Raw
        data class Failed(val failure: CoachResult.Failure) : Raw
    }

    private suspend fun call(
        cfg: ClaudeConfig, system: String, cachedPrefix: String, format: BetaJsonOutputFormat.Schema,
        user: MessageCreateParams.Builder.() -> Unit,
    ): Raw = withContext(Dispatchers.IO) {
        try {
            val builder = MessageCreateParams.builder()
                .model(cfg.model)
                .maxTokens(MAX_TOKENS)
                .systemOfBetaTextBlockParams(
                    listOf(
                        BetaTextBlockParam.builder().text(system).build(),
                        // Instructions + stable data (profile, catalogs) form a prefix that is cached across requests.
                        BetaTextBlockParam.builder().text(cachedPrefix).cacheControl(BetaCacheControlEphemeral.builder().build()).build(),
                    ),
                )
                .outputConfig(
                    BetaOutputConfig.builder()
                        .effort(effort(cfg.effort))
                        .format(BetaJsonOutputFormat.builder().schema(format).build())
                        .build(),
                )
                .apply(user)
            if (CoachModels.supportsFallbacks(cfg.model)) {
                // If a safety classifier declines, the API retries on a suitable model instead of failing.
                builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
            }
            val response = client(cfg).beta().messages().create(builder.build())

            val modelUsed = response.model().asString()
            val u = response.usage()
            val cacheRead = u.cacheReadInputTokens().orElse(0L)
            val cacheWrite = u.cacheCreationInputTokens().orElse(0L)
            val usage = CoachUsage(
                model = modelUsed, inputTokens = u.inputTokens(), outputTokens = u.outputTokens(),
                cacheReadTokens = cacheRead, cacheWriteTokens = cacheWrite,
                costUsd = CoachModels.cost(modelUsed, u.inputTokens(), u.outputTokens(), cacheRead, cacheWrite),
            )
            when (response.stopReason().orElse(null)) {
                BetaStopReason.REFUSAL -> return@withContext Raw.Failed(
                    CoachResult.Failure(FailureKind.REFUSAL, "The coach couldn't help with that one. Try asking another way.", usage),
                )
                BetaStopReason.MAX_TOKENS -> return@withContext Raw.Failed(
                    CoachResult.Failure(FailureKind.TRUNCATED, "The reply ran too long and was cut off. Try a narrower question.", usage),
                )
                else -> Unit
            }
            Raw.Text(response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("").trim(), usage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Raw.Failed(failure(e, cfg))
        }
    }

    private fun <T> decode(raw: Raw.Text, parse: (String) -> T): Result<T> = try {
        Result.success(parse(raw.text))
    } catch (e: SerializationException) {
        Result.failure(e)
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    }

    private suspend fun respond(task: CoachTask, context: CoachContext, history: List<CoachTurn>, message: String): CoachResult {
        val cfg = config() ?: return CoachResult.Failure(FailureKind.NOT_CONFIGURED, "Add your Anthropic API key in coach settings first.")
        return when (val raw = call(cfg, CoachPrompt.SYSTEM, context.profileAndCatalog, schema) {
            addUserMessage(CoachPrompt.userMessage(context, history, task, message))
        }) {
            is Raw.Failed -> raw.failure
            is Raw.Text -> decode(raw) { AppJson.decodeFromString(CoachReply.serializer(), it) }.fold(
                onSuccess = { CoachResult.Reply(it, raw.text, raw.usage) },
                onFailure = { CoachResult.Failure(FailureKind.INVALID_RESPONSE, "The coach's reply couldn't be read. Try again.", raw.usage) },
            )
        }
    }

    override suspend fun estimateMealFromPhoto(foodList: String, jpeg: ByteArray, mealLabel: String?, note: String): PhotoCall {
        val cfg = config()
            ?: return PhotoCall.Failed(CoachResult.Failure(FailureKind.NOT_CONFIGURED, "Add your Anthropic API key in coach settings first."))
        val image = BetaContentBlockParam.ofImage(
            BetaBase64ImageSource.builder()
                .data(Base64.getEncoder().encodeToString(jpeg))
                .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                .build(),
        )
        return when (val raw = call(cfg, PhotoPrompt.SYSTEM, foodList, photoSchema) {
            // Image first, then the instruction text.
            addUserMessageOfContentBlockParams(listOf(image, BetaContentBlockParam.ofText(PhotoPrompt.userText(mealLabel, note))))
        }) {
            is Raw.Failed -> PhotoCall.Failed(raw.failure)
            is Raw.Text -> decode(raw) { AppJson.decodeFromString(PhotoReply.serializer(), it) }.fold(
                onSuccess = { PhotoCall.Ok(it, raw.usage) },
                onFailure = {
                    PhotoCall.Failed(CoachResult.Failure(FailureKind.INVALID_RESPONSE, "The estimate couldn't be read. Try again.", raw.usage))
                },
            )
        }
    }

    /** Claude models are picked from [CoachModels.options]. */
    override suspend fun listModels(): Result<List<String>> = Result.success(CoachModels.options.map { it.id })

    /** Checks the key and model without spending tokens (Models API). */
    override suspend fun testConnection(): Result<String> {
        val cfg = config() ?: return Result.failure(IllegalStateException("Add an API key first."))
        return withContext(Dispatchers.IO) {
            try {
                val info = client(cfg).models().retrieve(cfg.model)
                Result.success("Connected. ${info.displayName()} is available.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(IllegalStateException(failure(e, cfg).message))
            }
        }
    }

    private fun failure(e: Exception, cfg: ClaudeConfig): CoachResult.Failure = when (e) {
        is UnauthorizedException -> CoachResult.Failure(FailureKind.AUTH, "The API key was rejected. Check it in coach settings.")
        is PermissionDeniedException -> CoachResult.Failure(FailureKind.AUTH, "This API key can't use ${CoachModels.label(cfg.model)}.")
        is NotFoundException -> CoachResult.Failure(FailureKind.BAD_REQUEST, "Model ${cfg.model} wasn't found. Pick another in coach settings.")
        is RateLimitException -> CoachResult.Failure(FailureKind.RATE_LIMIT, "Too many requests right now. Wait a minute and retry.")
        is InternalServerException -> CoachResult.Failure(FailureKind.OVERLOADED, "Anthropic's service is busy. Retry in a moment.")
        is BadRequestException -> CoachResult.Failure(FailureKind.BAD_REQUEST, "The request was rejected: " + (e.apiMessage().orElse(null) ?: e.message ?: "bad request"))
        is AnthropicServiceException ->
            if (e.statusCode() == 402) CoachResult.Failure(FailureKind.BILLING, "Your Anthropic account is out of credit.")
            else CoachResult.Failure(FailureKind.OTHER, "Request failed (${e.statusCode()}): " + (e.apiMessage().orElse(null) ?: e.message ?: ""))
        is AnthropicIoException -> CoachResult.Failure(FailureKind.NETWORK, "Couldn't reach the coach. Check your connection and retry.")
        else -> CoachResult.Failure(FailureKind.OTHER, "Something went wrong: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun effort(e: String) = when (e) {
        "low" -> BetaOutputConfig.Effort.LOW
        "high" -> BetaOutputConfig.Effort.HIGH
        else -> BetaOutputConfig.Effort.MEDIUM
    }

    companion object {
        /** Covers adaptive thinking plus the JSON reply; non-streaming stays well inside the SDK's timeout. */
        const val MAX_TOKENS = 16_000L
    }
}
