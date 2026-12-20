package com.n3xllm.app.data.model

enum class BackendType {
    LOCAL,
    REMOTE
}

enum class RemoteProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val isOpenAiCompatible: Boolean = true
) {
    OPENAI_COMPATIBLE("OpenAI / Compatible", "https://api.openai.com/v1", "gpt-4o-mini", true),
    GROQ("GroqCloud", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", true),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "meta-llama/llama-3.3-70b-instruct", true),
    TOGETHER("Together AI", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo", true),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", true),
    MISTRAL("Mistral AI", "https://api.mistral.ai/v1", "mistral-small-latest", true),
    XAI_GROK("xAI Grok", "https://api.x.ai/v1", "grok-2-latest", true),
    ANTHROPIC("Anthropic Claude", "https://api.anthropic.com/v1", "claude-3-5-sonnet-latest", false),
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", false),
    OLLAMA("Ollama (LAN / Local)", "http://10.0.2.2:11434/v1", "llama3.2:3b", true)
}

enum class MessageRole {
    SYSTEM,
    USER,
    ASSISTANT
}

data class GenerationConfig(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val maxTokens: Int = 1024,
    val contextLength: Int = 4096,
    val threads: Int = 4,
    val gpuLayers: Int = 0,
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are N3xLLM, a helpful, concise, and accurate AI assistant."
    }
}

data class CuratedModel(
    val id: String,
    val name: String,
    val parameterSize: String,
    val quantization: String,
    val estimatedSizeBytes: Long,
    val downloadUrl: String,
    val fileName: String,
    val description: String,
    val recommendedRamGb: Int
)

sealed interface StreamChunk {
    data class Token(val text: String) : StreamChunk
    data class Completed(
        val fullText: String,
        val tokenCount: Int,
        val tokensPerSecond: Float
    ) : StreamChunk
    data class Error(val message: String, val cause: Throwable? = null) : StreamChunk
}
