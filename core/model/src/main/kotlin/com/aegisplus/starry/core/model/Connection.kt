package com.aegisplus.starry.core.model

/** Chat Completion (list of role messages) or Text Completion (one prompt string). */
enum class ApiFamily { ChatCompletion, TextCompletion }

/**
 * A backend Starry can talk to. [stSource] is SillyTavern's id for it
 * (`chat_completion_source` or `textgen type`), used when importing/exporting ST settings.
 */
enum class ApiProvider(
    val family: ApiFamily,
    val stSource: String,
    val defaultBaseUrl: String,
    val needsApiKey: Boolean,
) {
    // Chat Completion, OpenAI-compatible
    OpenAI(ApiFamily.ChatCompletion, "openai", "https://api.openai.com/v1", true),
    OpenRouter(ApiFamily.ChatCompletion, "openrouter", "https://openrouter.ai/api/v1", true),
    DeepSeek(ApiFamily.ChatCompletion, "deepseek", "https://api.deepseek.com", true),
    Groq(ApiFamily.ChatCompletion, "groq", "https://api.groq.com/openai/v1", true),
    XAi(ApiFamily.ChatCompletion, "xai", "https://api.x.ai/v1", true),
    Mistral(ApiFamily.ChatCompletion, "mistralai", "https://api.mistral.ai/v1", true),
    CustomOpenAI(ApiFamily.ChatCompletion, "custom", "", false),

    // Chat Completion, own formats
    Claude(ApiFamily.ChatCompletion, "claude", "https://api.anthropic.com/v1", true),
    Gemini(ApiFamily.ChatCompletion, "makersuite", "https://generativelanguage.googleapis.com", true),

    // Text Completion
    KoboldCpp(ApiFamily.TextCompletion, "koboldcpp", "http://127.0.0.1:5001", false),
    LlamaCpp(ApiFamily.TextCompletion, "llamacpp", "http://127.0.0.1:8080", false),
    Ollama(ApiFamily.TextCompletion, "ollama", "http://127.0.0.1:11434", false),
    Ooba(ApiFamily.TextCompletion, "ooba", "http://127.0.0.1:5000", false),
    Tabby(ApiFamily.TextCompletion, "tabby", "http://127.0.0.1:5000", false),
}

/**
 * A saved connection: which backend, model, and generation settings.
 * The API key is NOT here: it lives in SecretStore under [apiKeySecretName].
 */
data class ConnectionProfile(
    val id: String,
    val name: String,
    val provider: ApiProvider,
    val baseUrl: String = provider.defaultBaseUrl,
    val model: String = "",
    val sampler: SamplerSettings = SamplerSettings(),
    /** Text Completion: name of the instruct template (core:prompt built-ins), null = none. */
    val instructTemplate: String? = null,
    /** Text Completion: name of the context template (story string), null = ST "Default". */
    val contextTemplate: String? = null,
    /** Name of the Chat Completion prompt preset (Prompt Manager), null = ST "Default". */
    val promptPreset: String? = null,
    /** Main system prompt override; null = preset's. */
    val systemPrompt: String? = null,
    /**
     * Claude / Gemini: send leading system messages as the API's system prompt
     * (ST `use_sysprompt`, off by default). Added by agent B.
     */
    val useSystemPrompt: Boolean = false,
    /** Request and show the API's separate reasoning (ST `show_thoughts`, on by default). Added by agent B. */
    val showReasoning: Boolean = true,
) {
    val apiKeySecretName: String get() = "api_key_$id"
}
