# N3xLLM

Native Android (Kotlin + Jetpack Compose) hybrid LLM client supporting **on-device GGUF inference (`llama.cpp` JNI)** and **remote cloud / LAN APIs**.

## Features
- **On-Device Inference (`llama.cpp`):** KV-cache prefix reuse across turns, `mmap` loading, RAM guardrails with auto-capped `n_ctx`, configurable CPU threads & GPU offload layers (`n_gpu_layers`), and optional Vulkan CMake toggle (`-DN3XLLM_ENABLE_VULKAN=ON`).
- **1-Click Remote API Presets:** OpenAI, **GroqCloud**, Google Gemini, Anthropic Claude, OpenRouter, DeepSeek, Mistral AI, Together AI, xAI Grok, and Local Ollama — with **Android Keystore AES-256-GCM** encrypted API keys and live `/models` discovery.
- **Model Downloader & Manager:** Persistent `WorkManager` foreground downloads with HTTP `Range` resume, Pause/Resume/Cancel, free storage pre-checks, local `.gguf` import, and live **Hugging Face Hub** GGUF search.
- **Multimodal & Voice:** Vision image attachments (OpenAI/Groq/OpenRouter/Anthropic/Gemini), PDF & code document RAG chunking, live DuckDuckGo web search grounding toggle, Speech-to-Text voice input, and Text-to-Speech read-aloud.
- **Power-User Chat UI:** Streaming Markdown with syntax-highlighted code blocks, LaTeX math rendering, collapsible `<think>...</think>` blocks, tables, Prompt Library & Personas, per-chat system prompts, edit & resubmit, chat history search, live context/speed telemetry, and Markdown export.

## Building from Source
1. Clone `llama.cpp` into `app/src/main/cpp/llama.cpp`:
   ```bash
   git clone --depth 1 https://github.com/ggerganov/llama.cpp.git app/src/main/cpp/llama.cpp
   ```
2. Run unit tests and build compact ABI-split release APKs:
   ```bash
   ./gradlew testDebugUnitTest assembleRelease
   ```
   Output APKs are generated in `app/build/outputs/apk/release/` (`app-arm64-v8a-release.apk` and `app-x86_64-release.apk`).
