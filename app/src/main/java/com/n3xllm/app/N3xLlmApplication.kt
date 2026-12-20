package com.n3xllm.app

import android.app.Application
import com.n3xllm.app.data.download.ModelDownloadManager
import com.n3xllm.app.data.local.N3xLlmDatabase
import com.n3xllm.app.data.local.PersonaEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.model.RemoteProviderType
import com.n3xllm.app.data.preferences.SettingsRepository
import com.n3xllm.app.data.security.SecureApiKeyStore
import com.n3xllm.app.data.tools.WebSearchTool
import com.n3xllm.app.inference.HybridInferenceManager
import com.n3xllm.app.inference.local.LocalLlamaEngine
import com.n3xllm.app.inference.remote.RemoteLlmEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class N3xLlmApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.seedDefaultsIfNeeded()
    }
}

class AppContainer(application: Application) {
    val database = N3xLlmDatabase.getInstance(application)
    val conversationDao = database.conversationDao()
    val messageDao = database.messageDao()
    val localModelDao = database.localModelDao()
    val remoteProviderDao = database.remoteProviderDao()
    val personaDao = database.personaDao()

    val apiKeyStore = SecureApiKeyStore(application)
    val settingsRepository = SettingsRepository(application)
    val webSearchTool = WebSearchTool()
    val inferenceManager = HybridInferenceManager(
        localEngine = LocalLlamaEngine(application),
        remoteEngine = RemoteLlmEngine()
    )
    val downloadManager = ModelDownloadManager(application, localModelDao)

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Returns a copy of [provider] with its API key decrypted from Android Keystore. */
    fun withDecryptedApiKey(provider: RemoteProviderEntity): RemoteProviderEntity {
        val stored = apiKeyStore.getApiKey(provider.id)
        return if (stored.isNotEmpty()) {
            provider.copy(apiKey = stored)
        } else {
            provider
        }
    }

    fun seedDefaultsIfNeeded() {
        appScope.launch {
            val existing = remoteProviderDao.getAll()
            existing.filter { it.apiKey.isNotBlank() }.forEach { provider ->
                apiKeyStore.saveApiKey(provider.id, provider.apiKey)
                remoteProviderDao.upsert(provider.copy(apiKey = ""))
            }

            val defaultPresets = listOf(
                Triple(RemoteProviderType.OPENAI_COMPATIBLE, "OpenAI (GPT-4o mini)", true),
                Triple(RemoteProviderType.GROQ, "GroqCloud (Llama 3.3 70B)", false),
                Triple(RemoteProviderType.GEMINI, "Google Gemini Flash", false),
                Triple(RemoteProviderType.ANTHROPIC, "Anthropic Claude", false),
                Triple(RemoteProviderType.OPENROUTER, "OpenRouter", false),
                Triple(RemoteProviderType.DEEPSEEK, "DeepSeek", false),
                Triple(RemoteProviderType.MISTRAL, "Mistral AI", false),
                Triple(RemoteProviderType.TOGETHER, "Together AI", false),
                Triple(RemoteProviderType.XAI_GROK, "xAI Grok", false),
                Triple(RemoteProviderType.OLLAMA, "Local Ollama (LAN / Emulator)", false)
            )

            val existingTypes = existing.map { it.providerType }.toSet()
            var firstInsertedId: Long? = null
            for ((type, label, isDefault) in defaultPresets) {
                if (type !in existingTypes) {
                    val id = remoteProviderDao.upsert(
                        RemoteProviderEntity(
                            name = label,
                            providerType = type,
                            baseUrl = type.defaultBaseUrl,
                            apiKey = "",
                            modelId = type.defaultModel,
                            isDefault = isDefault
                        )
                    )
                    if (firstInsertedId == null) firstInsertedId = id
                }
            }
            if (existing.isEmpty() && firstInsertedId != null) {
                settingsRepository.setActiveRemoteProvider(firstInsertedId)
            }

            if (personaDao.getAll().isEmpty()) {
                val defaultPersonas = listOf(
                    PersonaEntity(
                        name = "Default Assistant",
                        description = "Balanced, helpful, and concise",
                        systemPrompt = GenerationConfig.DEFAULT_SYSTEM_PROMPT,
                        temperature = 0.7f
                    ),
                    PersonaEntity(
                        name = "Senior Engineer",
                        description = "Idiomatic code, architecture, and debugging",
                        systemPrompt = "You are a principal software engineer. Give clean, idiomatic code with brief rationale and edge-case notes.",
                        temperature = 0.25f
                    ),
                    PersonaEntity(
                        name = "Research Analyst",
                        description = "Structured comparisons, tables, and citations",
                        systemPrompt = "You are an analytical researcher. Break down complex topics into structured summaries, comparison tables, and clear takeaways.",
                        temperature = 0.4f
                    ),
                    PersonaEntity(
                        name = "Creative Writer",
                        description = "Vivid storytelling and brainstorming",
                        systemPrompt = "You are a creative writer and brainstorming partner. Explore novel angles with vivid, engaging prose.",
                        temperature = 1.0f
                    )
                )
                defaultPersonas.forEach { personaDao.upsert(it) }
            }
        }
    }
}
