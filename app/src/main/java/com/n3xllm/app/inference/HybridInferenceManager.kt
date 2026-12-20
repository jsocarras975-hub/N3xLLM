package com.n3xllm.app.inference

import com.n3xllm.app.data.local.LocalModelEntity
import com.n3xllm.app.data.local.MessageEntity
import com.n3xllm.app.data.local.RemoteProviderEntity
import com.n3xllm.app.data.model.BackendType
import com.n3xllm.app.data.model.GenerationConfig
import com.n3xllm.app.data.model.StreamChunk
import com.n3xllm.app.inference.local.LocalLlamaEngine
import com.n3xllm.app.inference.remote.RemoteLlmEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class HybridInferenceManager(
    val localEngine: LocalLlamaEngine = LocalLlamaEngine(),
    val remoteEngine: RemoteLlmEngine = RemoteLlmEngine()
) {
    fun generateStream(
        backendType: BackendType,
        localModel: LocalModelEntity?,
        remoteProvider: RemoteProviderEntity?,
        history: List<MessageEntity>,
        config: GenerationConfig
    ): Flow<StreamChunk> {
        return when (backendType) {
            BackendType.LOCAL -> {
                if (localModel == null) {
                    flowOf(StreamChunk.Error("No local GGUF model selected. Download or import one in Models."))
                } else {
                    localEngine.generateStream(localModel.filePath, history, config)
                }
            }
            BackendType.REMOTE -> {
                if (remoteProvider == null) {
                    flowOf(StreamChunk.Error("No remote API provider selected. Configure one in Models."))
                } else {
                    remoteEngine.generateStream(remoteProvider, history, config)
                }
            }
        }
    }

    fun stopAll() {
        localEngine.stopGeneration()
        remoteEngine.stopGeneration()
    }
}
