package com.fittrack.data.coach

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Pure helpers for the OpenAI-style chat completions API that OpenAI, Gemini, OpenRouter, Groq, Mistral, DeepSeek,
 * xAI, Ollama and LM Studio all accept. No networking here, so it's unit-tested.
 *
 * Providers differ in how strictly they support JSON output, so a request can be sent in three [Format]s, from
 * schema-constrained to plain text. The schema is always written into the system prompt as well, and the reply is
 * pulled out of any code fences or chatter before it's parsed.
 */
object OpenAiCompat {
    enum class Format {
        SCHEMA, JSON_OBJECT, PLAIN;

        fun next(): Format? = entries.getOrNull(ordinal + 1)
    }

    /** For reading model output: tolerant of extra fields, nulls and loose syntax. */
    val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val compact = Json { prettyPrint = false }

    fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is JsonElement -> v
        is String -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to toJson(x) })
        is Iterable<*> -> JsonArray(v.map { toJson(it) })
        is Array<*> -> JsonArray(v.map { toJson(it) })
        else -> JsonPrimitive(v.toString())
    }

    /** Appended to the system prompt so models without schema-constrained output still know the exact shape. */
    fun schemaInstruction(schema: Map<String, Any>): String =
        "\n\n# Output format\nReply with exactly one JSON object and nothing else: no markdown, no code fences, no text before or after. " +
            "It must match this JSON Schema:\n" + compact.encodeToString(JsonElement.serializer(), toJson(schema))

    fun userText(text: String): JsonElement = JsonPrimitive(text)

    /** Image first, then the instruction text, as a data URL (accepted by every vision-capable compatible API). */
    fun userWithImage(text: String, jpegBase64: String): JsonElement = buildJsonArray {
        addJsonObject {
            put("type", "image_url")
            putJsonObject("image_url") { put("url", "data:image/jpeg;base64,$jpegBase64") }
        }
        addJsonObject { put("type", "text"); put("text", text) }
    }

    fun requestBody(
        model: String,
        system: String,
        user: JsonElement,
        schemaName: String,
        schema: Map<String, Any>,
        format: Format,
        reasoningEffort: String? = null,
        includeUsageCost: Boolean = false,
    ): JsonObject = buildJsonObject {
        put("model", model)
        putJsonArray("messages") {
            addJsonObject { put("role", "system"); put("content", system) }
            addJsonObject { put("role", "user"); put("content", user) }
        }
        when (format) {
            Format.SCHEMA -> putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", schemaName)
                    put("strict", true)
                    put("schema", toJson(schema))
                }
            }
            Format.JSON_OBJECT -> putJsonObject("response_format") { put("type", "json_object") }
            Format.PLAIN -> Unit
        }
        if (reasoningEffort != null) put("reasoning_effort", reasoningEffort)
        // OpenRouter reports the request's actual cost when asked.
        if (includeUsageCost) putJsonObject("usage") { put("include", true) }
    }

    data class Usage(val prompt: Long = 0, val completion: Long = 0, val cached: Long = 0, val reportedCostUsd: Double? = null)

    sealed interface Parsed {
        val model: String?
        val usage: Usage

        data class Text(val text: String, override val model: String?, override val usage: Usage) : Parsed
        data class Refused(val message: String?, override val model: String?, override val usage: Usage) : Parsed
        data class Truncated(override val model: String?, override val usage: Usage) : Parsed
        data class Unreadable(override val model: String? = null, override val usage: Usage = Usage()) : Parsed
    }

    fun parseResponse(body: String): Parsed {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return Parsed.Unreadable()
        val model = root["model"].str()
        val usage = parseUsage(root["usage"] as? JsonObject)
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return Parsed.Unreadable(model, usage)
        val message = choice["message"] as? JsonObject
        val finish = choice["finish_reason"].str()
        val refusal = message?.get("refusal").str()
        if (!refusal.isNullOrBlank() || finish == "content_filter") return Parsed.Refused(refusal, model, usage)
        val text = when (val c = message?.get("content")) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            is JsonArray -> c.mapNotNull { part -> (part as? JsonObject)?.get("text").str() }.joinToString("")
            else -> ""
        }
        if (finish == "length") return Parsed.Truncated(model, usage)
        if (text.isBlank()) return Parsed.Unreadable(model, usage)
        return Parsed.Text(text, model, usage)
    }

    private fun parseUsage(u: JsonObject?): Usage {
        u ?: return Usage()
        val details = u["prompt_tokens_details"] as? JsonObject
        return Usage(
            prompt = u["prompt_tokens"].long(),
            completion = u["completion_tokens"].long(),
            cached = details?.get("cached_tokens").long(),
            reportedCostUsd = (u["cost"] as? JsonPrimitive)?.doubleOrNull,
        )
    }

    /**
     * The JSON object inside a model's text: drops "thinking" blocks some local models print, code fences and any
     * words around the object.
     */
    fun extractJson(text: String): String {
        var t = text.replace(Regex("(?s)<think>.*?</think>"), "").trim()
        Regex("(?s)```(?:json|JSON)?\\s*(.*?)```").find(t)?.let { t = it.groupValues[1].trim() }
        val start = t.indexOf('{')
        val end = t.lastIndexOf('}')
        return if (start >= 0 && end > start) t.substring(start, end + 1) else t
    }

    /** The human-readable error from an error body, in the shapes OpenAI, Gemini, Mistral and others use. */
    fun errorMessage(body: String): String? {
        val el = runCatching { Json.parseToJsonElement(body) }.getOrNull() ?: return body.trim().take(300).ifBlank { null }
        val obj = when (el) {
            is JsonArray -> el.firstOrNull() as? JsonObject
            is JsonObject -> el
            else -> null
        } ?: return null
        val err = obj["error"]
        return when (err) {
            is JsonObject -> err["message"].str()
            is JsonPrimitive -> err.contentOrNull
            else -> null
        } ?: obj["message"].str() ?: (obj["detail"] as? JsonPrimitive)?.contentOrNull ?: obj["detail"]?.toString()?.take(300)
    }

    /** Error code from `{"error": {"code": "..."}}` or `{"error": {"type": "..."}}`, e.g. "insufficient_quota". */
    fun errorCode(body: String): String? {
        val obj = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val err = obj["error"] as? JsonObject ?: return null
        return err["code"].str() ?: err["type"].str()
    }

    fun mentionsFormat(msg: String): Boolean = msg.lowercase().let { m ->
        listOf("response_format", "json_schema", "json_object", "structured output", "schema", "strict").any { it in m }
    }

    fun mentionsEffort(msg: String): Boolean = msg.lowercase().let { "reasoning_effort" in it || "reasoning effort" in it || "reasoning" in it }

    fun mentionsImage(msg: String): Boolean = msg.lowercase().let { m ->
        listOf("image", "vision", "multimodal", "multi-modal").any { it in m }
    }

    private val nonChat = listOf(
        "embed", "tts", "whisper", "transcribe", "dall-e", "moderation", "audio", "realtime", "imagen", "image-generation",
        "veo", "aqa", "rerank", "babbage", "davinci", "guard", "speech", "search-preview",
    )

    /** Chat model ids from a `/models` listing, best guess at dropping embedding, audio and image models. */
    fun chatModels(body: String): List<String> {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val list = (root["data"] as? JsonArray) ?: (root["models"] as? JsonArray) ?: return emptyList()
        return list.mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            (o["id"].str() ?: o["name"].str())?.removePrefix("models/")
        }.filter { id -> id.isNotBlank() && nonChat.none { it in id.lowercase() } }.distinct().sorted()
    }

    /** Provider-reported cost if given, else from the person's prices; 0 when neither is known. */
    fun cost(u: Usage, priceInPerM: Double?, priceOutPerM: Double?): Double =
        u.reportedCostUsd ?: ((u.prompt * (priceInPerM ?: 0.0) + u.completion * (priceOutPerM ?: 0.0)) / 1_000_000.0)

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonElement?.long(): Long = (this as? JsonPrimitive)?.longOrNull ?: 0L
}
