package com.n3xllm.app.inference.local

import android.content.Context
import com.n3xllm.app.data.local.MessageEntity
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.model.MessageRole
import com.n3xllm.app.data.model.StreamChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class LocalLlamaEngine(
    private val appContext: Context? = null
) {
    private val loadMutex = Mutex()
    private var currentHandle: Long = 0L
    private var loadedPath: String? = null
    private var loadedCtx: Int = 0
    private var loadedThreads: Int = 0
    private var loadedGpuLayers: Int = 0

    private val _isModelLoading = MutableStateFlow(false)
    val isModelLoading: StateFlow<Boolean> = _isModelLoading.asStateFlow()

    private val _loadedModelPath = MutableStateFlow<String?>(null)
    val loadedModelPath: StateFlow<String?> = _loadedModelPath.asStateFlow()

    private val _memoryWarning = MutableStateFlow<String?>(null)
    val memoryWarning: StateFlow<String?> = _memoryWarning.asStateFlow()

    suspend fun ensureModelLoaded(
        modelPath: String,
        nCtx: Int,
        nThreads: Int,
        nGpuLayers: Int = 0
    ): Result<Long> =
        loadMutex.withLock {
            val file = File(modelPath)
            if (!file.exists()) {
                return@withLock Result.failure(IllegalStateException("Model file not found at $modelPath"))
            }

            val effectiveCtx = appContext?.let { ctx ->
                val memInfo = DeviceMemoryHelper.getMemoryInfo(ctx)
                _memoryWarning.value = memInfo.checkModelFitWarning(file.length())
                memInfo.recommendedContextLength(nCtx, file.length())
            } ?: nCtx

            if (currentHandle != 0L &&
                loadedPath == modelPath &&
                loadedCtx == effectiveCtx &&
                loadedThreads == nThreads &&
                loadedGpuLayers == nGpuLayers
            ) {
                return@withLock Result.success(currentHandle)
            }

            _isModelLoading.value = true
            try {
                if (currentHandle != 0L) {
                    LlamaBridge.nativeFreeModel(currentHandle)
                    currentHandle = 0L
                    loadedPath = null
                    _loadedModelPath.value = null
                }

                val handle = LlamaBridge.nativeLoadModel(modelPath, effectiveCtx, nThreads, nGpuLayers)
                if (handle == 0L) {
                    Result.failure(IllegalStateException("Failed to load GGUF model into memory"))
                } else {
                    currentHandle = handle
                    loadedPath = modelPath
                    loadedCtx = effectiveCtx
                    loadedThreads = nThreads
                    loadedGpuLayers = nGpuLayers
                    _loadedModelPath.value = modelPath
                    Result.success(handle)
                }
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                _isModelLoading.value = false
            }
        }

    fun unloadModel() {
        if (currentHandle != 0L) {
            LlamaBridge.nativeFreeModel(currentHandle)
            currentHandle = 0L
            loadedPath = null
            _loadedModelPath.value = null
            _memoryWarning.value = null
        }
    }

    fun stopGeneration() {
        if (currentHandle != 0L) {
            LlamaBridge.nativeStopGeneration(currentHandle)
        }
    }

    fun generateStream(
        modelPath: String,
        history: List<MessageEntity>,
        config: GenerationConfig
    ): Flow<StreamChunk> = callbackFlow {
        val handleResult = ensureModelLoaded(modelPath, config.contextLength, config.threads, config.gpuLayers)
        val handle = handleResult.getOrElse { err ->
            trySend(StreamChunk.Error(err.message ?: "Failed to load local model", err))
            close()
            return@callbackFlow
        }

        val roles = mutableListOf<String>()
        val contents = mutableListOf<String>()
        if (config.systemPrompt.isNotBlank()) {
            roles.add("system")
            contents.add(config.systemPrompt.trim())
        }
        history.filter { !it.isError && it.role != MessageRole.SYSTEM }.forEach { msg ->
            roles.add(
                when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "system"
                }
            )
            contents.add(msg.content)
        }

        val sb = StringBuilder()
        var tokenCount = 0
        val startNs = System.nanoTime()

        val result = LlamaBridge.nativeGenerateStream(
            handle = handle,
            roles = roles.toTypedArray(),
            contents = contents.toTypedArray(),
            maxTokens = config.maxTokens,
            temperature = config.temperature,
            topP = config.topP,
            callback = LlamaBridge.TokenCallback { token ->
                sb.append(token)
                tokenCount++
                trySend(StreamChunk.Token(token))
            }
        )

        if (result < 0) {
            trySend(StreamChunk.Error("Local inference failed (code $result)"))
        } else {
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0f).coerceAtLeast(0.01f)
            val tps = tokenCount / elapsedSec
            trySend(
                StreamChunk.Completed(
                    fullText = sb.toString(),
                    tokenCount = tokenCount,
                    tokensPerSecond = tps
                )
            )
        }

        close()
        awaitClose {
            LlamaBridge.nativeStopGeneration(handle)
        }
    }.flowOn(Dispatchers.IO)
}
