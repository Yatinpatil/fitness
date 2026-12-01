package com.fittrack.data.coach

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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Settings for one OpenAI-compatible endpoint, resolved from the person's choices. [apiKey] may be null for local servers. */
data class OpenAiConfig(
    val provider: LlmProvider,
    val apiKey: String?,
    val baseUrl: String,
    val model: String,
    val effort: String,
    val priceInPerM: Double?,
    val priceOutPerM: Double?,
)

/**
 * The coach on any OpenAI-style chat completions API (OpenAI, Gemini, OpenRouter, Groq, Mistral, DeepSeek, xAI,
 * Ollama, LM Studio…). Same prompts, schema and validation as the Claude provider; only the transport differs.
 *
 * Structured output support varies, so requests start schema-constrained and step down to JSON mode and then plain
 * text when a provider rejects the format. What worked is remembered per endpoint and model.
 */
class OpenAiCoachProvider(private val settings: suspend () -> OpenAiConfig?) : CoachBackend {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()

    private val formatMemo = ConcurrentHashMap<String, OpenAiCompat.Format>()
    private val noEffort = ConcurrentHashMap.newKeySet<String>()

    private data class HttpResult(val code: Int, val body: String)

    private sealed interface Raw {
        data class Text(val json: String, val usage: CoachUsage) : Raw
        data class Failed(val failure: CoachResult.Failure) : Raw
    }

    override suspend fun answerQuestion(context: CoachContext, history: List<CoachTurn>, question: String) =
        respond(CoachTask.ANSWER, context, history, question)

    override suspend fun generatePlan(context: CoachContext, history: List<CoachTurn>, request: String) =
        respond(CoachTask.PLAN_WORKOUT, context, history, request)

    override suspend fun explainInsight(context: CoachContext, history: List<CoachTurn>, insight: String) =
        respond(CoachTask.EXPLAIN, context, history, insight)

    override suspend fun parseNaturalLog(context: CoachContext, history: List<CoachTurn>, text: String) =
        respond(CoachTask.PARSE_LOG, context, history, text)

    private suspend fun respond(task: CoachTask, context: CoachContext, history: List<CoachTurn>, message: String): CoachResult {
        val cfg = resolve() ?: return CoachResult.Failure(FailureKind.NOT_CONFIGURED, NOT_SET_UP)
        val user = OpenAiCompat.userText(CoachPrompt.userMessage(context, history, task, message))
        return when (val raw = call(cfg, CoachPrompt.SYSTEM, context.profileAndCatalog, "coach_reply", CoachSchema.schema, user)) {
            is Raw.Failed -> raw.failure
            is Raw.Text -> runCatching { OpenAiCompat.lenientJson.decodeFromString(CoachReply.serializer(), raw.json) }.fold(
                // Stored in the app's own encoding so later reads never depend on how this model formatted it.
                onSuccess = { CoachResult.Reply(it, AppJson.encodeToString(CoachReply.serializer(), it), raw.usage) },
                onFailure = { CoachResult.Failure(FailureKind.INVALID_RESPONSE, "The coach's reply couldn't be read. Try again, or pick a stronger model.", raw.usage) },
            )
        }
    }

    override suspend fun estimateMealFromPhoto(foodList: String, jpeg: ByteArray, mealLabel: String?, note: String): PhotoCall {
        val cfg = resolve() ?: return PhotoCall.Failed(CoachResult.Failure(FailureKind.NOT_CONFIGURED, NOT_SET_UP))
        if (!cfg.provider.photos) {
            return PhotoCall.Failed(CoachResult.Failure(FailureKind.BAD_REQUEST,
                "${cfg.provider.label} can't read photos. Pick a provider and model that accept images in coach settings."))
        }
        val user = OpenAiCompat.userWithImage(PhotoPrompt.userText(mealLabel, note), Base64.getEncoder().encodeToString(jpeg))
        return when (val raw = call(cfg, PhotoPrompt.SYSTEM, foodList, "meal_estimate", PhotoSchema.schema, user, photo = true)) {
            is Raw.Failed -> PhotoCall.Failed(raw.failure)
            is Raw.Text -> runCatching { OpenAiCompat.lenientJson.decodeFromString(PhotoReply.serializer(), raw.json) }.fold(
                onSuccess = { PhotoCall.Ok(it, raw.usage) },
                onFailure = { PhotoCall.Failed(CoachResult.Failure(FailureKind.INVALID_RESPONSE, "The estimate couldn't be read. Try again.", raw.usage)) },
            )
        }
    }

    private suspend fun call(
        cfg: OpenAiConfig, system: String, stablePrefix: String, schemaName: String, schema: Map<String, Any>, user: JsonElement,
        photo: Boolean = false,
    ): Raw = withContext(Dispatchers.IO) {
        val memoKey = "${cfg.provider.id}|${cfg.baseUrl}|${cfg.model}"
        // Stable text first so providers with automatic prefix caching can reuse it.
        val systemText = system + "\n\n" + stablePrefix + OpenAiCompat.schemaInstruction(schema)
        var format = formatMemo[memoKey] ?: OpenAiCompat.Format.SCHEMA
        var effort = cfg.provider.effort && memoKey !in noEffort
        try {
            while (true) {
                val body = OpenAiCompat.requestBody(
                    cfg.model, systemText, user, schemaName, schema, format,
                    reasoningEffort = if (effort) cfg.effort else null,
                    includeUsageCost = cfg.provider == LlmProvider.OPENROUTER,
                )
                val res = post(cfg, "/chat/completions", body)
                if (res.code in 200..299) {
                    formatMemo[memoKey] = format
                    return@withContext read(res.body, cfg)
                }
                val msg = OpenAiCompat.errorMessage(res.body).orEmpty()
                if (res.code == 400 || res.code == 422) {
                    if (photo && OpenAiCompat.mentionsImage(msg) && !OpenAiCompat.mentionsFormat(msg)) {
                        return@withContext Raw.Failed(CoachResult.Failure(FailureKind.BAD_REQUEST,
                            "${cfg.model} can't read photos. Pick a model that accepts images in coach settings."))
                    }
                    if (effort && OpenAiCompat.mentionsEffort(msg)) { effort = false; noEffort += memoKey; continue }
                    // Most 400s from these APIs are about the output format; try the next, simpler one.
                    format.next()?.let { format = it; continue }
                }
                return@withContext Raw.Failed(httpFailure(res, msg, cfg))
            }
            @Suppress("UNREACHABLE_CODE")
            Raw.Failed(CoachResult.Failure(FailureKind.OTHER, "Something went wrong."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Raw.Failed(CoachResult.Failure(FailureKind.NETWORK, "Couldn't reach ${cfg.provider.label}. Check your connection and the server address, then retry."))
        } catch (e: Exception) {
            Raw.Failed(CoachResult.Failure(FailureKind.OTHER, "Something went wrong: ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    private fun read(body: String, cfg: OpenAiConfig): Raw {
        val p = OpenAiCompat.parseResponse(body)
        val u = p.usage
        val usage = CoachUsage(
            model = p.model ?: cfg.model,
            inputTokens = (u.prompt - u.cached).coerceAtLeast(0), outputTokens = u.completion,
            cacheReadTokens = u.cached, cacheWriteTokens = 0,
            costUsd = OpenAiCompat.cost(u, cfg.priceInPerM, cfg.priceOutPerM),
        )
        return when (p) {
            is OpenAiCompat.Parsed.Text -> Raw.Text(OpenAiCompat.extractJson(p.text), usage)
            is OpenAiCompat.Parsed.Refused -> Raw.Failed(CoachResult.Failure(FailureKind.REFUSAL, "The coach couldn't help with that one. Try asking another way.", usage))
            is OpenAiCompat.Parsed.Truncated -> Raw.Failed(CoachResult.Failure(FailureKind.TRUNCATED, "The reply ran too long and was cut off. Try a narrower question.", usage))
            is OpenAiCompat.Parsed.Unreadable -> Raw.Failed(CoachResult.Failure(FailureKind.INVALID_RESPONSE, "The reply came back empty or unreadable. Try again.", usage))
        }
    }

    private fun httpFailure(res: HttpResult, msg: String, cfg: OpenAiConfig): CoachResult.Failure {
        val detail = msg.ifBlank { "HTTP ${res.code}" }.take(240)
        val code = OpenAiCompat.errorCode(res.body).orEmpty()
        return when {
            res.code == 401 -> CoachResult.Failure(FailureKind.AUTH, "${cfg.provider.label} rejected the API key. Check it in coach settings.")
            res.code == 403 -> CoachResult.Failure(FailureKind.AUTH, "This key can't use ${cfg.model}: $detail")
            res.code == 402 || code == "insufficient_quota" ->
                CoachResult.Failure(FailureKind.BILLING, "Your ${cfg.provider.label} account is out of credit or quota.")
            res.code == 404 -> CoachResult.Failure(FailureKind.BAD_REQUEST,
                "Model \"${cfg.model}\" or the server address wasn't found. Check both in coach settings. ($detail)")
            res.code == 429 -> CoachResult.Failure(FailureKind.RATE_LIMIT, "Too many requests right now. Wait a minute and retry.")
            res.code >= 500 -> CoachResult.Failure(FailureKind.OVERLOADED, "${cfg.provider.label} is busy or having trouble. Retry in a moment.")
            res.code == 400 || res.code == 422 -> CoachResult.Failure(FailureKind.BAD_REQUEST, "The request was rejected: $detail")
            else -> CoachResult.Failure(FailureKind.OTHER, "Request failed (${res.code}): $detail")
        }
    }

    /** Lists the models this key can use, filtered to chat models. */
    override suspend fun listModels(): Result<List<String>> {
        val cfg = resolve(requireModel = false) ?: return Result.failure(IllegalStateException(NOT_SET_UP))
        return withContext(Dispatchers.IO) {
            try {
                val res = get(cfg, "/models")
                if (res.code in 200..299) {
                    val models = OpenAiCompat.chatModels(res.body)
                    if (models.isEmpty()) Result.failure(IllegalStateException("The server didn't list any models. Type the model name instead."))
                    else Result.success(models)
                } else {
                    Result.failure(IllegalStateException(httpFailure(res, OpenAiCompat.errorMessage(res.body).orEmpty(), cfg).message))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Result.failure(IllegalStateException("Couldn't reach ${cfg.provider.label}: ${e.message ?: "network error"}"))
            }
        }
    }

    /** Checks the key and model with the model list (free); servers without one get a one-word test message. */
    override suspend fun testConnection(): Result<String> {
        val cfg = resolve(requireModel = false) ?: return Result.failure(IllegalStateException(NOT_SET_UP))
        return withContext(Dispatchers.IO) {
            try {
                val res = get(cfg, "/models")
                when {
                    res.code in 200..299 -> {
                        val models = OpenAiCompat.chatModels(res.body)
                        when {
                            cfg.model.isBlank() -> Result.success("Connected to ${cfg.provider.label}. Now pick a model.")
                            models.isEmpty() || cfg.model in models -> Result.success("Connected. ${cfg.model} is available.")
                            else -> Result.failure(IllegalStateException("Connected, but \"${cfg.model}\" isn't in this key's model list. Tap “Choose from your account”."))
                        }
                    }
                    (res.code == 404 || res.code == 405) && cfg.model.isNotBlank() -> ping(cfg)
                    else -> Result.failure(IllegalStateException(httpFailure(res, OpenAiCompat.errorMessage(res.body).orEmpty(), cfg).message))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Result.failure(IllegalStateException("Couldn't reach ${cfg.provider.label}: ${e.message ?: "network error"}"))
            }
        }
    }

    private fun ping(cfg: OpenAiConfig): Result<String> {
        val body = OpenAiCompat.requestBody(cfg.model, "Reply with the single word OK.", OpenAiCompat.userText("Test"), "ping",
            emptyMap(), OpenAiCompat.Format.PLAIN)
        val res = post(cfg, "/chat/completions", body)
        return if (res.code in 200..299) Result.success("Connected. ${cfg.model} answered.")
        else Result.failure(IllegalStateException(httpFailure(res, OpenAiCompat.errorMessage(res.body).orEmpty(), cfg).message))
    }

    private suspend fun resolve(requireModel: Boolean = true): OpenAiConfig? = settings()?.takeIf { !requireModel || it.model.isNotBlank() }

    private fun post(cfg: OpenAiConfig, path: String, body: JsonObject): HttpResult =
        execute(request(cfg, path).post(body.toString().toRequestBody(jsonType)).build())

    private fun get(cfg: OpenAiConfig, path: String): HttpResult = execute(request(cfg, path).get().build())

    private fun request(cfg: OpenAiConfig, path: String): Request.Builder =
        Request.Builder().url(cfg.baseUrl.trimEnd('/') + path)
            .header("Accept", "application/json")
            .apply { cfg.apiKey?.let { header("Authorization", "Bearer $it") } }

    private fun execute(r: Request): HttpResult = http.newCall(r).execute().use { HttpResult(it.code, it.body?.string().orEmpty()) }

    companion object {
        const val NOT_SET_UP = "Finish setting up the coach first: provider, API key and model are in coach settings."
    }
}
