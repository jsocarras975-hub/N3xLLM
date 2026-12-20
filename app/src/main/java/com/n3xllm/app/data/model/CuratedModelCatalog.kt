package com.n3xllm.app.data.model

object CuratedModelCatalog {
    val models: List<CuratedModel> = listOf(
        CuratedModel(
            id = "qwen2.5-0.5b-instruct-q4_k_m",
            name = "Qwen 2.5 0.5B Instruct",
            parameterSize = "0.5B",
            quantization = "Q4_K_M",
            estimatedSizeBytes = 491_000_000L,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            description = "Ultra-fast, lightweight model ideal for quick replies on any Android device.",
            recommendedRamGb = 2
        ),
        CuratedModel(
            id = "llama-3.2-1b-instruct-q4_k_m",
            name = "Llama 3.2 1B Instruct",
            parameterSize = "1B",
            quantization = "Q4_K_M",
            estimatedSizeBytes = 808_000_000L,
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            description = "Meta's compact mobile model with strong instruction following.",
            recommendedRamGb = 3
        ),
        CuratedModel(
            id = "qwen2.5-1.5b-instruct-q4_k_m",
            name = "Qwen 2.5 1.5B Instruct",
            parameterSize = "1.5B",
            quantization = "Q4_K_M",
            estimatedSizeBytes = 1_120_000_000L,
            downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            description = "Great balance of coding, reasoning, and speed on mid-range phones.",
            recommendedRamGb = 4
        ),
        CuratedModel(
            id = "gemma-2-2b-it-q4_k_m",
            name = "Gemma 2 2B Instruct",
            parameterSize = "2B",
            quantization = "Q4_K_M",
            estimatedSizeBytes = 1_710_000_000L,
            downloadUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            fileName = "gemma-2-2b-it-Q4_K_M.gguf",
            description = "Google's 2B open model with strong general knowledge and writing.",
            recommendedRamGb = 6
        ),
        CuratedModel(
            id = "llama-3.2-3b-instruct-q4_k_m",
            name = "Llama 3.2 3B Instruct",
            parameterSize = "3B",
            quantization = "Q4_K_M",
            estimatedSizeBytes = 2_020_000_000L,
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            fileName = "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            description = "High-quality 3B model for flagship devices (8GB+ RAM recommended).",
            recommendedRamGb = 8
        )
    )
}
