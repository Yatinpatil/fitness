package com.fittrack.data.coach

import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.LlmEndpoint

/**
 * Where the coach's requests go. Anthropic uses its own SDK ([ClaudeCoachProvider]); every other provider speaks the
 * OpenAI-style `/chat/completions` API ([OpenAiCoachProvider]), so one client covers them all.
 *
 * [keyRequired] is false only for self-hosted servers (Ollama, LM Studio…), which usually don't check a key.
 * [photos] is false where the API has no image input at all; elsewhere it depends on the model picked.
 */
enum class LlmProvider(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val keyHint: String,
    val keyHelp: String,
    val keyRequired: Boolean = true,
    val photos: Boolean = true,
    /** Sends `reasoning_effort` from the "thinking depth" setting. */
    val effort: Boolean = false,
) {
    ANTHROPIC("anthropic", "Anthropic Claude", "https://api.anthropic.com", "sk-ant-…", "Create one at console.anthropic.com → API keys."),
    OPENAI("openai", "OpenAI", "https://api.openai.com/v1", "sk-…", "Create one at platform.openai.com → API keys.", effort = true),
    GEMINI("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "AIza…",
        "Create one at aistudio.google.com → Get API key."),
    OPENROUTER("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "sk-or-…",
        "One key for models from many companies. Create one at openrouter.ai → Keys."),
    GROQ("groq", "Groq", "https://api.groq.com/openai/v1", "gsk_…", "Create one at console.groq.com → API keys."),
    MISTRAL("mistral", "Mistral", "https://api.mistral.ai/v1", "API key", "Create one at console.mistral.ai → API keys."),
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com", "sk-…",
        "Create one at platform.deepseek.com → API keys. Text only, so no photo estimates.", photos = false),
    XAI("xai", "xAI Grok", "https://api.x.ai/v1", "xai-…", "Create one at console.x.ai → API keys."),
    CUSTOM("custom", "Other (OpenAI-compatible)", "", "Optional",
        "Any server with an OpenAI-style /chat/completions endpoint over HTTPS, such as a company gateway, or Ollama or LM Studio " +
            "behind HTTPS (e.g. https://my-pc.example.com/v1). A server running on this phone can use http://localhost. " +
            "Leave the key empty if the server doesn't need one.",
        keyRequired = false);

    val openAiCompatible get() = this != ANTHROPIC

    companion object {
        fun of(id: String?): LlmProvider = entries.firstOrNull { it.id == id } ?: ANTHROPIC
    }
}

/** The endpoint settings for [p]. Anthropic keeps its original top-level fields so older settings files still work. */
fun AppSettings.endpoint(p: LlmProvider): LlmEndpoint =
    if (p == LlmProvider.ANTHROPIC) LlmEndpoint(model = coachModel.ifBlank { CoachModels.DEFAULT }, baseUrl = coachBaseUrl)
    else coachEndpoints[p.id] ?: LlmEndpoint()

fun AppSettings.withEndpoint(p: LlmProvider, e: LlmEndpoint): AppSettings =
    if (p == LlmProvider.ANTHROPIC) copy(coachModel = e.model, coachBaseUrl = e.baseUrl)
    else copy(coachEndpoints = coachEndpoints + (p.id to e))

val AppSettings.llmProvider: LlmProvider get() = LlmProvider.of(coachProvider)

/** Base URL actually used: the saved one, else the provider's default. */
fun LlmEndpoint.baseUrlFor(p: LlmProvider): String = baseUrl.trim().trimEnd('/').ifBlank { p.defaultBaseUrl }
