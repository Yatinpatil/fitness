package com.fittrack.data

import com.fittrack.data.coach.CoachModels
import com.fittrack.data.coach.CoachStatus
import com.fittrack.data.coach.LlmProvider
import com.fittrack.data.coach.OpenAiCompat
import com.fittrack.data.coach.OpenAiCompat.Format
import com.fittrack.data.coach.OpenAiCompat.Parsed
import com.fittrack.data.coach.baseUrlFor
import com.fittrack.data.coach.endpoint
import com.fittrack.data.coach.llmProvider
import com.fittrack.data.coach.withEndpoint
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.LlmEndpoint
import com.fittrack.domain.coach.CoachReply
import com.fittrack.domain.coach.CoachSchema
import com.fittrack.domain.nutrition.PhotoReply
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiCompatTest {
    private val schema = mapOf("type" to "object", "additionalProperties" to false, "required" to listOf("a"), "properties" to mapOf("a" to mapOf("type" to "string")))

    @Test fun requestFormats() {
        val s = OpenAiCompat.requestBody("m", "sys", OpenAiCompat.userText("hi"), "coach_reply", schema, Format.SCHEMA)
        val rf = s["response_format"]!!.jsonObject
        assertEquals("json_schema", rf["type"]!!.jsonPrimitive.content)
        val js = rf["json_schema"]!!.jsonObject
        assertEquals("coach_reply", js["name"]!!.jsonPrimitive.content)
        assertTrue(js["strict"]!!.jsonPrimitive.boolean)
        assertFalse(js["schema"]!!.jsonObject["additionalProperties"]!!.jsonPrimitive.boolean)
        val msgs = s["messages"]!!.jsonArray
        assertEquals("system", msgs[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("hi", msgs[1].jsonObject["content"]!!.jsonPrimitive.content)
        assertNull(s["reasoning_effort"])
        assertNull(s["usage"])

        val j = OpenAiCompat.requestBody("m", "sys", OpenAiCompat.userText("hi"), "x", schema, Format.JSON_OBJECT, reasoningEffort = "high", includeUsageCost = true)
        assertEquals("json_object", j["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("high", j["reasoning_effort"]!!.jsonPrimitive.content)
        assertTrue(j["usage"]!!.jsonObject["include"]!!.jsonPrimitive.boolean)

        val p = OpenAiCompat.requestBody("m", "sys", OpenAiCompat.userText("hi"), "x", schema, Format.PLAIN)
        assertNull(p["response_format"])
        assertEquals(Format.JSON_OBJECT, Format.SCHEMA.next())
        assertEquals(Format.PLAIN, Format.JSON_OBJECT.next())
        assertNull(Format.PLAIN.next())
    }

    @Test fun imageGoesFirstAsDataUrl() {
        val parts = OpenAiCompat.userWithImage("what is this", "QUJD") as JsonArray
        assertEquals("image_url", parts[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,QUJD", parts[0].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals("what is this", parts[1].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test fun schemaInstructionCarriesTheRealSchema() {
        val text = OpenAiCompat.schemaInstruction(CoachSchema.schema)
        assertTrue(text.contains("\"proposals\""))
        assertTrue(text.contains("\"additionalProperties\":false"))
        assertTrue(text.contains("JSON Schema"))
    }

    @Test fun parsesReplies() {
        val ok = OpenAiCompat.parseResponse(
            """{"model":"gpt-x","choices":[{"message":{"role":"assistant","content":"{\"a\":1}"},"finish_reason":"stop"}],
               "usage":{"prompt_tokens":1000,"completion_tokens":200,"prompt_tokens_details":{"cached_tokens":600}}}""",
        )
        assertTrue(ok is Parsed.Text)
        assertEquals("{\"a\":1}", (ok as Parsed.Text).text)
        assertEquals("gpt-x", ok.model)
        assertEquals(OpenAiCompat.Usage(1000, 200, 600, null), ok.usage)

        val parts = OpenAiCompat.parseResponse("""{"choices":[{"message":{"content":[{"type":"text","text":"{\"a\""},{"type":"text","text":":2}"}]},"finish_reason":"stop"}]}""")
        assertEquals("{\"a\":2}", (parts as Parsed.Text).text)

        assertTrue(OpenAiCompat.parseResponse("""{"choices":[{"message":{"content":null,"refusal":"I can't help with that."},"finish_reason":"stop"}]}""") is Parsed.Refused)
        assertTrue(OpenAiCompat.parseResponse("""{"choices":[{"message":{"content":""},"finish_reason":"content_filter"}]}""") is Parsed.Refused)
        assertTrue(OpenAiCompat.parseResponse("""{"choices":[{"message":{"content":"{\"a\":"},"finish_reason":"length"}]}""") is Parsed.Truncated)
        assertTrue(OpenAiCompat.parseResponse("""{"choices":[]}""") is Parsed.Unreadable)
        assertTrue(OpenAiCompat.parseResponse("not json") is Parsed.Unreadable)

        val routed = OpenAiCompat.parseResponse("""{"choices":[{"message":{"content":"{}"},"finish_reason":"stop"}],"usage":{"prompt_tokens":10,"completion_tokens":5,"cost":0.0123}}""")
        assertEquals(0.0123, routed.usage.reportedCostUsd!!, 1e-9)
    }

    @Test fun extractsJsonFromChattyOutput() {
        assertEquals("{\"a\":1}", OpenAiCompat.extractJson("```json\n{\"a\":1}\n```"))
        assertEquals("{\"a\":1}", OpenAiCompat.extractJson("<think>let me {plan} this</think>\nSure! {\"a\":1} Hope that helps."))
        assertEquals("{\"a\":{\"b\":2}}", OpenAiCompat.extractJson("{\"a\":{\"b\":2}}"))
        assertEquals("no json here", OpenAiCompat.extractJson("no json here"))
    }

    @Test fun readsErrorBodies() {
        assertEquals("Invalid schema for response_format", OpenAiCompat.errorMessage("""{"error":{"message":"Invalid schema for response_format","type":"invalid_request_error"}}"""))
        assertEquals("API key not valid", OpenAiCompat.errorMessage("""[{"error":{"code":400,"message":"API key not valid","status":"INVALID_ARGUMENT"}}]"""))
        assertEquals("Bad things", OpenAiCompat.errorMessage("""{"message":"Bad things"}"""))
        assertEquals("plain text error", OpenAiCompat.errorMessage("plain text error"))
        assertEquals("insufficient_quota", OpenAiCompat.errorCode("""{"error":{"message":"x","code":"insufficient_quota"}}"""))
        assertTrue(OpenAiCompat.mentionsFormat("response_format json_schema is not supported"))
        assertTrue(OpenAiCompat.mentionsEffort("Unrecognized request argument: reasoning_effort"))
        assertTrue(OpenAiCompat.mentionsImage("This model does not support image input"))
        assertFalse(OpenAiCompat.mentionsFormat("model not found"))
    }

    @Test fun filtersModelLists() {
        val openAiStyle = """{"object":"list","data":[{"id":"text-embedding-3-small"},{"id":"chat-b"},{"id":"whisper-1"},{"id":"chat-a"},{"id":"tts-1"},{"id":"chat-a"}]}"""
        assertEquals(listOf("chat-a", "chat-b"), OpenAiCompat.chatModels(openAiStyle))
        val geminiStyle = """{"data":[{"id":"models/gemini-x-flash"},{"id":"models/text-embedding-004"},{"id":"models/imagen-3"}]}"""
        assertEquals(listOf("gemini-x-flash"), OpenAiCompat.chatModels(geminiStyle))
        val ollamaStyle = """{"models":[{"name":"llama3.1:8b"},{"name":"nomic-embed-text"}]}"""
        assertEquals(listOf("llama3.1:8b"), OpenAiCompat.chatModels(ollamaStyle))
        assertEquals(emptyList<String>(), OpenAiCompat.chatModels("<html>"))
    }

    @Test fun costFromReportOrPrices() {
        val u = OpenAiCompat.Usage(prompt = 2_000_000, completion = 1_000_000)
        assertEquals(0.0, OpenAiCompat.cost(u, null, null), 1e-12)
        assertEquals(2 * 1.5 + 1 * 6.0, OpenAiCompat.cost(u, 1.5, 6.0), 1e-9)
        assertEquals(0.42, OpenAiCompat.cost(u.copy(reportedCostUsd = 0.42), 1.5, 6.0), 1e-12)
    }

    @Test fun lenientDecodingSurvivesLooseModels() {
        val reply = OpenAiCompat.lenientJson.decodeFromString(
            CoachReply.serializer(),
            """{"reply":"Hi","data_used":null,"extra":"ignored","proposals":[{"kind":"log_water","date":"2026-12-01","amount_ml":250,"why":null}]}""",
        )
        assertEquals("Hi", reply.reply)
        assertEquals(emptyList<String>(), reply.dataUsed)
        assertEquals(250, reply.proposals.single().amountMl)
        assertEquals("", reply.proposals.single().why)

        val photo = OpenAiCompat.lenientJson.decodeFromString(
            PhotoReply.serializer(),
            """{"is_food":true,"description":"Dal and rice","items":[{"name":"Dal","food_id":"dal_fry","quantity":1,"unit":"katori","grams":150,"kcal":195,"protein_g":9,"carbs_g":21,"fat_g":8,"fiber_g":4,"confidence":"medium"}],"uncertainty":"oil","follow_up":""}""",
        )
        assertEquals(1, photo.items.size)
    }

    @Test fun jsonConversionOfSchemaMaps() {
        val el = OpenAiCompat.toJson(mapOf("a" to listOf(1, "x", true, null), "b" to mapOf("c" to 2.5))) as JsonObject
        assertEquals(4, (el["a"] as JsonArray).size)
        assertEquals(JsonPrimitive(2.5), el["b"]!!.jsonObject["c"])
    }

    @Test fun providerSettings() {
        assertEquals(LlmProvider.ANTHROPIC, LlmProvider.of(null))
        assertEquals(LlmProvider.ANTHROPIC, LlmProvider.of("nope"))
        assertEquals(LlmProvider.GEMINI, LlmProvider.of("gemini"))
        assertFalse(LlmProvider.ANTHROPIC.openAiCompatible)
        assertTrue(LlmProvider.entries.filter { it != LlmProvider.CUSTOM }.all { it.defaultBaseUrl.startsWith("https://") })
        assertFalse(LlmProvider.CUSTOM.keyRequired)

        val s = AppSettings()
        assertEquals(LlmProvider.ANTHROPIC, s.llmProvider)
        assertEquals(CoachModels.DEFAULT, s.endpoint(LlmProvider.ANTHROPIC).model)
        assertEquals("", s.endpoint(LlmProvider.OPENAI).model)

        val s2 = s.withEndpoint(LlmProvider.OPENAI, LlmEndpoint(model = "chat-a", priceInPerM = 1.0))
            .withEndpoint(LlmProvider.ANTHROPIC, LlmEndpoint(model = "claude-haiku-5-5"))
        assertEquals("chat-a", s2.endpoint(LlmProvider.OPENAI).model)
        assertEquals("claude-haiku-5-5", s2.coachModel)
        assertEquals("", s2.endpoint(LlmProvider.GROQ).model)

        assertEquals("https://api.openai.com/v1", LlmEndpoint().baseUrlFor(LlmProvider.OPENAI))
        assertEquals("http://pc:11434/v1", LlmEndpoint(baseUrl = " http://pc:11434/v1/ ").baseUrlFor(LlmProvider.CUSTOM))
        assertEquals("", LlmEndpoint().baseUrlFor(LlmProvider.CUSTOM))
    }

    @Test fun statusLabels() {
        assertEquals("Claude Opus 5.5", CoachStatus(true, true, "claude-opus-5-5").modelLabel)
        assertEquals("OpenAI · chat-a", CoachStatus(true, true, "chat-a", LlmProvider.OPENAI).modelLabel)
        assertEquals("llama3.1", CoachStatus(true, true, "llama3.1", LlmProvider.CUSTOM).modelLabel)
        assertFalse(CoachStatus(true, false, "", LlmProvider.GEMINI).ready)
        assertEquals("Google Gemini", CoachStatus(true, false, "", LlmProvider.GEMINI).modelLabel)
    }
}
