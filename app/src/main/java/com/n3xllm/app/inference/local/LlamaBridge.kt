package com.n3xllm.app.inference.local

object LlamaBridge {
    init {
        System.loadLibrary("n3xllm_llama")
    }

    fun interface TokenCallback {
        fun onToken(token: String)
    }

    external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int, nGpuLayers: Int): Long
    external fun nativeFreeModel(handle: Long)
    external fun nativeStopGeneration(handle: Long)
    external fun nativeGenerateStream(
        handle: Long,
        roles: Array<String>,
        contents: Array<String>,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        callback: TokenCallback
    ): Int
}
