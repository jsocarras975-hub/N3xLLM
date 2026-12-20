package com.n3xllm.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.GenerationConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "n3xllm_settings")

data class AppSettings(
    val activeBackend: BackendType = BackendType.REMOTE,
    val activeLocalModelId: String? = null,
    val activeRemoteProviderId: Long? = null,
    val webSearchEnabled: Boolean = false,
    val ttsAutoRead: Boolean = false,
    val generationConfig: GenerationConfig = GenerationConfig()
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val ACTIVE_BACKEND = stringPreferencesKey("active_backend")
        val ACTIVE_LOCAL_MODEL_ID = stringPreferencesKey("active_local_model_id")
        val ACTIVE_REMOTE_PROVIDER_ID = longPreferencesKey("active_remote_provider_id")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val TTS_AUTO_READ = booleanPreferencesKey("tts_auto_read")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val TOP_P = floatPreferencesKey("top_p")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val CONTEXT_LENGTH = intPreferencesKey("context_length")
        val THREADS = intPreferencesKey("threads")
        val GPU_LAYERS = intPreferencesKey("gpu_layers")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val backend = prefs[Keys.ACTIVE_BACKEND]?.let {
            runCatching { BackendType.valueOf(it) }.getOrNull()
        } ?: BackendType.REMOTE

        AppSettings(
            activeBackend = backend,
            activeLocalModelId = prefs[Keys.ACTIVE_LOCAL_MODEL_ID],
            activeRemoteProviderId = prefs[Keys.ACTIVE_REMOTE_PROVIDER_ID],
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: false,
            ttsAutoRead = prefs[Keys.TTS_AUTO_READ] ?: false,
            generationConfig = GenerationConfig(
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
                topP = prefs[Keys.TOP_P] ?: 0.9f,
                maxTokens = prefs[Keys.MAX_TOKENS] ?: 1024,
                contextLength = prefs[Keys.CONTEXT_LENGTH] ?: 4096,
                threads = prefs[Keys.THREADS] ?: 4,
                gpuLayers = prefs[Keys.GPU_LAYERS] ?: 0,
                systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: GenerationConfig.DEFAULT_SYSTEM_PROMPT
            )
        )
    }

    suspend fun setActiveLocalModel(modelId: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_BACKEND] = BackendType.LOCAL.name
            prefs[Keys.ACTIVE_LOCAL_MODEL_ID] = modelId
        }
    }

    suspend fun setActiveRemoteProvider(providerId: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_BACKEND] = BackendType.REMOTE.name
            prefs[Keys.ACTIVE_REMOTE_PROVIDER_ID] = providerId
        }
    }

    suspend fun setWebSearchEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WEB_SEARCH_ENABLED] = enabled
        }
    }

    suspend fun setTtsAutoRead(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TTS_AUTO_READ] = enabled
        }
    }

    suspend fun updateGenerationConfig(config: GenerationConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TEMPERATURE] = config.temperature
            prefs[Keys.TOP_P] = config.topP
            prefs[Keys.MAX_TOKENS] = config.maxTokens
            prefs[Keys.CONTEXT_LENGTH] = config.contextLength
            prefs[Keys.THREADS] = config.threads
            prefs[Keys.GPU_LAYERS] = config.gpuLayers
            prefs[Keys.SYSTEM_PROMPT] = config.systemPrompt
        }
    }
}
