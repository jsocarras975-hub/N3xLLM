package com.n3xllm.app.inference.remote

import com.n3xllm.app.data.local.MessageEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.RemoteProviderType
import com.n3xllm.app.data.model.StreamChunk
import com.n3xllm.app.data.tools.DocumentRagHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class RemoteLlmEngine(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val activeEventSource = AtomicReference<EventSource?>(null)
    private val activeCall = AtomicReference<Call?>(null)

    fun stopGeneration() {
        activeEventSource.getAndSet(null)?.cancel()
        activeCall.getAndSet(null)?.cancel()
    }

    fun generateStream(
        provider: RemoteProviderEntity,
        history: List<MessageEntity>,
        config: GenerationConfig
    ): Flow<StreamChunk> = callbackFlow {
        val request = try {
            buildStreamingRequest(provider, history, config)
        } catch (t: Throwable) {
            trySend(StreamChunk.Error("Invalid provider configuration: ${t.message}", t))
            close()
            return@callbackFlow
        }

        val sb = StringBuilder()
        var approxTokens = 0
        val startNs = System.nanoTime()
        var completed = false

        val factory = EventSources.createFactory(client)
        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                if (data == "[DONE]") {
                    if (!completed) {
                        completed = true
                        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0f).coerceAtLeast(0.01f)
                        trySend(StreamChunk.Completed(sb.toString(), approxTokens, approxTokens / elapsed))
                    }
                    close()
                    return
                }

                val token = extractToken(provider.providerType, data)
                if (token != null && token.isNotEmpty()) {
                    sb.append(token)
                    approxTokens++
                    trySend(StreamChunk.Token(token))
                }

                if (provider.providerType == RemoteProviderType.ANTHROPIC && type == "message_stop") {
                    if (!completed) {
                        completed = true
                        val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0f).coerceAtLeast(0.01f)
                        trySend(StreamChunk.Completed(sb.toString(), approxTokens, approxTokens / elapsed))
                    }
                    close()
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (!completed) {
                    completed = true
                    val elapsed = ((System.nanoTime() - startNs) / 1_000_000_000.0f).coerceAtLeast(0.01f)
                    trySend(StreamChunk.Completed(sb.toString(), approxTokens, approxTokens / elapsed))
                }
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (!completed) {
                    val bodyText = runCatching { response?.body?.string() }.getOrNull()
                    val code = response?.code
                    val msg = buildString {
                        if (code != null) append("HTTP $code: ")
                        append(t?.message ?: bodyText?.take(300) ?: "Stream connection failed")
                    }
                    trySend(StreamChunk.Error(msg, t))
                }
                close()
            }
        }

        val eventSource = factory.newEventSource(request, listener)
        activeEventSource.set(eventSource)

        awaitClose {
            activeEventSource.compareAndSet(eventSource, null)
            eventSource.cancel()
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildStreamingRequest(
        provider: RemoteProviderEntity,
        history: List<MessageEntity>,
        config: GenerationConfig
    ): Request {
        val base = provider.baseUrl.trimEnd('/')
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val filteredHistory = history.filter { !it.isError && it.role != MessageRole.SYSTEM }

        return when {
            provider.providerType.isOpenAiCompatible -> {
                val payload = buildJsonObject {
                    put("model", JsonPrimitive(provider.modelId))
                    put("stream", JsonPrimitive(true))
                    put("temperature", JsonPrimitive(config.temperature))
                    put("top_p", JsonPrimitive(config.topP))
                    put("max_tokens", JsonPrimitive(config.maxTokens))
                    put("messages", buildJsonArray {
                        if (config.systemPrompt.isNotBlank()) {
                            add(buildJsonObject {
                                put("role", JsonPrimitive("system"))
                                put("content", JsonPrimitive(config.systemPrompt.trim()))
                            })
                        }
                        filteredHistory.forEach { msg ->
                            val b64 = msg.imagePath?.let { DocumentRagHelper.encodeImageBase64(it) }
                            add(buildJsonObject {
                                put("role", JsonPrimitive(if (msg.role == MessageRole.USER) "user" else "assistant"))
                                if (b64 != null) {
                                    put("content", buildJsonArray {
                                        if (msg.content.isNotBlank()) {
                                            add(buildJsonObject {
                                                put("type", JsonPrimitive("text"))
                                                put("text", JsonPrimitive(msg.content))
                                            })
                                        }
                                        add(buildJsonObject {
                                            put("type", JsonPrimitive("image_url"))
                                            put("image_url", buildJsonObject {
                                                put("url", JsonPrimitive("data:image/jpeg;base64,$b64"))
                                            })
                                        })
                                    })
                                } else {
                                    put("content", JsonPrimitive(msg.content))
                                }
                            })
                        }
                    })
                }
                Request.Builder()
                    .url("$base/chat/completions")
                    .apply {
                        if (provider.apiKey.isNotBlank()) {
                            header("Authorization", "Bearer ${provider.apiKey.trim()}")
                        }
                        if (provider.providerType == RemoteProviderType.OPENROUTER) {
                            header("HTTP-Referer", "https://github.com/jsocarras975-hub/N3xLLM")
                            header("X-Title", "N3xLLM")
                        }
                    }
                    .header("Accept", "text/event-stream")
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }

            provider.providerType == RemoteProviderType.ANTHROPIC -> {
                val payload = buildJsonObject {
                    put("model", JsonPrimitive(provider.modelId))
                    put("stream", JsonPrimitive(true))
                    put("max_tokens", JsonPrimitive(config.maxTokens))
                    put("temperature", JsonPrimitive(config.temperature))
                    if (config.systemPrompt.isNotBlank()) {
                        put("system", JsonPrimitive(config.systemPrompt.trim()))
                    }
                    put("messages", buildJsonArray {
                        filteredHistory.forEach { msg ->
                            val b64 = msg.imagePath?.let { DocumentRagHelper.encodeImageBase64(it) }
                            add(buildJsonObject {
                                put("role", JsonPrimitive(if (msg.role == MessageRole.USER) "user" else "assistant"))
                                if (b64 != null) {
                                    put("content", buildJsonArray {
                                        add(buildJsonObject {
                                            put("type", JsonPrimitive("image"))
                                            put("source", buildJsonObject {
                                                put("type", JsonPrimitive("base64"))
                                                put("media_type", JsonPrimitive("image/jpeg"))
                                                put("data", JsonPrimitive(b64))
                                            })
                                        })
                                        if (msg.content.isNotBlank()) {
                                            add(buildJsonObject {
                                                put("type", JsonPrimitive("text"))
                                                put("text", JsonPrimitive(msg.content))
                                            })
                                        }
                                    })
                                } else {
                                    put("content", JsonPrimitive(msg.content))
                                }
                            })
                        }
                    })
                }
                Request.Builder()
                    .url("$base/messages")
                    .header("x-api-key", provider.apiKey.trim())
                    .header("anthropic-version", "2023-06-01")
                    .header("Accept", "text/event-stream")
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }

            else -> { // GEMINI
                val payload = buildJsonObject {
                    if (config.systemPrompt.isNotBlank()) {
                        put("systemInstruction", buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", JsonPrimitive(config.systemPrompt.trim())) })
                            })
                        })
                    }
                    put("generationConfig", buildJsonObject {
                        put("temperature", JsonPrimitive(config.temperature))
                        put("topP", JsonPrimitive(config.topP))
                        put("maxOutputTokens", JsonPrimitive(config.maxTokens))
                    })
                    put("contents", buildJsonArray {
                        filteredHistory.forEach { msg ->
                            val b64 = msg.imagePath?.let { DocumentRagHelper.encodeImageBase64(it) }
                            add(buildJsonObject {
                                put("role", JsonPrimitive(if (msg.role == MessageRole.USER) "user" else "model"))
                                put("parts", buildJsonArray {
                                    if (b64 != null) {
                                        add(buildJsonObject {
                                            put("inline_data", buildJsonObject {
                                                put("mime_type", JsonPrimitive("image/jpeg"))
                                                put("data", JsonPrimitive(b64))
                                            })
                                        })
                                    }
                                    if (msg.content.isNotBlank()) {
                                        add(buildJsonObject { put("text", JsonPrimitive(msg.content)) })
                                    }
                                })
                            })
                        }
                    })
                }
                val url = "$base/models/${provider.modelId}:streamGenerateContent?alt=sse&key=${provider.apiKey.trim()}"
                Request.Builder()
                    .url(url)
                    .header("Accept", "text/event-stream")
                    .post(payload.toString().toRequestBody(mediaType))
                    .build()
            }
        }
    }

    internal fun extractToken(providerType: RemoteProviderType, data: String): String? {
        return runCatching {
            val root = json.parseToJsonElement(data).jsonObject
            when {
                providerType.isOpenAiCompatible -> {
                    val choices = root["choices"] as? JsonArray ?: return@runCatching null
                    val first = choices.firstOrNull() as? JsonObject ?: return@runCatching null
                    val delta = first["delta"] as? JsonObject ?: return@runCatching null
                    delta["content"]?.jsonPrimitive?.content
                }

                providerType == RemoteProviderType.ANTHROPIC -> {
                    val type = root["type"]?.jsonPrimitive?.content
                    if (type == "content_block_delta") {
                        root["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                    } else {
                        null
                    }
                }

                else -> { // GEMINI
                    val candidates = root["candidates"]?.jsonArray ?: return@runCatching null
                    val first = candidates.firstOrNull()?.jsonObject ?: return@runCatching null
                    val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return@runCatching null
                    parts.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
                }
            }
        }.getOrNull()
    }

    suspend fun testConnection(provider: RemoteProviderEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = buildModelsRequest(provider)
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    "Connected (${resp.code})"
                } else {
                    error("HTTP ${resp.code}: ${resp.message}")
                }
            }
        }
    }

    suspend fun fetchModels(provider: RemoteProviderEntity): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = buildModelsRequest(provider)
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${resp.message}")
                }
                val body = resp.body?.string() ?: error("Empty response body")
                parseModelList(provider.providerType, body)
            }
        }
    }

    private fun buildModelsRequest(provider: RemoteProviderEntity): Request {
        val base = provider.baseUrl.trimEnd('/')
        return when {
            provider.providerType.isOpenAiCompatible -> {
                Request.Builder()
                    .url("$base/models")
                    .apply {
                        if (provider.apiKey.isNotBlank()) {
                            header("Authorization", "Bearer ${provider.apiKey.trim()}")
                        }
                    }
                    .get()
                    .build()
            }
            provider.providerType == RemoteProviderType.ANTHROPIC -> {
                Request.Builder()
                    .url("$base/models")
                    .header("x-api-key", provider.apiKey.trim())
                    .header("anthropic-version", "2023-06-01")
                    .get()
                    .build()
            }
            else -> { // GEMINI
                Request.Builder()
                    .url("$base/models?key=${provider.apiKey.trim()}")
                    .get()
                    .build()
            }
        }
    }

    internal fun parseModelList(providerType: RemoteProviderType, body: String): List<String> {
        val root = json.parseToJsonElement(body).jsonObject
        return when {
            providerType.isOpenAiCompatible || providerType == RemoteProviderType.ANTHROPIC -> {
                root["data"]?.jsonArray?.mapNotNull { el ->
                    el.jsonObject["id"]?.jsonPrimitive?.content
                }?.sorted() ?: emptyList()
            }
            else -> { // GEMINI
                root["models"]?.jsonArray?.mapNotNull { el ->
                    el.jsonObject["name"]?.jsonPrimitive?.content?.removePrefix("models/")
                }?.sorted() ?: emptyList()
            }
        }
    }
}
