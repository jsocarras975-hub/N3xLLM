#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define TAG "N3xLLM-JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct LlamaSession {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * batch = nullptr;
    int32_t n_ctx = 4096;
    int32_t n_threads = 4;
    std::vector<llama_token> cached_tokens;
    std::atomic<bool> stop_requested{false};
    std::mutex mutex;
};

static std::once_flag g_backend_init_flag;

void ensure_backend_initialized() {
    std::call_once(g_backend_init_flag, []() {
        llama_backend_init();
    });
}

// Checks if a UTF-8 buffer ends with a complete codepoint sequence.
bool is_valid_utf8_prefix(const std::string & s, size_t & complete_len) {
    complete_len = 0;
    size_t i = 0;
    while (i < s.size()) {
        unsigned char c = static_cast<unsigned char>(s[i]);
        size_t char_len = 1;
        if ((c & 0x80) == 0) {
            char_len = 1;
        } else if ((c & 0xE0) == 0xC0) {
            char_len = 2;
        } else if ((c & 0xF0) == 0xE0) {
            char_len = 3;
        } else if ((c & 0xF8) == 0xF0) {
            char_len = 4;
        } else {
            // Invalid leading byte; emit as-is to avoid stalling
            i += 1;
            complete_len = i;
            continue;
        }
        if (i + char_len > s.size()) {
            break;
        }
        i += char_len;
        complete_len = i;
    }
    return complete_len == s.size();
}

std::string format_chat_prompt(
    const llama_model * model,
    const std::vector<std::string> & roles,
    const std::vector<std::string> & contents
) {
    std::vector<llama_chat_message> messages;
    messages.reserve(roles.size());
    for (size_t i = 0; i < roles.size(); ++i) {
        messages.push_back({roles[i].c_str(), contents[i].c_str()});
    }

    const char * tmpl = llama_model_chat_template(model, nullptr);
    int32_t estimated = 0;
    for (const auto & c : contents) {
        estimated += static_cast<int32_t>(c.size()) + 32;
    }
    std::vector<char> buf(std::max(1024, estimated * 2));

    int32_t len = llama_chat_apply_template(
        tmpl,
        messages.data(),
        messages.size(),
        true,
        buf.data(),
        static_cast<int32_t>(buf.size())
    );

    if (len > static_cast<int32_t>(buf.size())) {
        buf.resize(len + 16);
        len = llama_chat_apply_template(
            tmpl,
            messages.data(),
            messages.size(),
            true,
            buf.data(),
            static_cast<int32_t>(buf.size())
        );
    }

    if (len > 0) {
        return std::string(buf.data(), len);
    }

    // Fallback ChatML formatting if model has no built-in template
    std::string fallback;
    for (size_t i = 0; i < roles.size(); ++i) {
        fallback += "<|im_start|>" + roles[i] + "\n" + contents[i] + "<|im_end|>\n";
    }
    fallback += "<|im_start|>assistant\n";
    return fallback;
}

int32_t decode_tokens(
    LlamaSession * session,
    const llama_token * data,
    int32_t count,
    bool output_last_logit
) {
    llama_batch_ext_clear(session->batch);
    int32_t last_idx = -1;
    for (int32_t i = 0; i < count; ++i) {
        last_idx = llama_batch_ext_add_token(session->batch, 0, data[i]);
        if (last_idx < 0) {
            return last_idx;
        }
    }
    if (output_last_logit && last_idx >= 0) {
        llama_batch_ext_set_output_logits(session->batch, last_idx, true);
    }
    return llama_process(session->ctx, LLAMA_PROCESS_TYPE_DECODE, session->batch);
}

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_n3xllm_app_inference_local_LlamaBridge_nativeLoadModel(
    JNIEnv * env,
    jobject /* thiz */,
    jstring jModelPath,
    jint nCtx,
    jint nThreads,
    jint nGpuLayers
) {
    ensure_backend_initialized();

    const char * model_path = env->GetStringUTFChars(jModelPath, nullptr);
    if (!model_path) return 0;

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = std::max(0, static_cast<int32_t>(nGpuLayers));
    mparams.load_mode = LLAMA_LOAD_MODE_MMAP;

    llama_model * model = llama_model_load_from_file(model_path, mparams);
    env->ReleaseStringUTFChars(jModelPath, model_path);

    if (!model) {
        LOGE("Failed to load GGUF model");
        return 0;
    }

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(std::max(512, nCtx));
    cparams.n_batch = 512;
    cparams.n_threads = std::max(1, nThreads);
    cparams.n_threads_batch = std::max(1, nThreads);

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (!ctx) {
        LOGE("Failed to initialize llama_context");
        llama_model_free(model);
        return 0;
    }

    llama_batch_ext * batch = llama_batch_ext_init(ctx);
    if (!batch) {
        LOGE("Failed to initialize llama_batch_ext");
        llama_free(ctx);
        llama_model_free(model);
        return 0;
    }

    auto * session = new LlamaSession();
    session->model = model;
    session->ctx = ctx;
    session->vocab = llama_model_get_vocab(model);
    session->batch = batch;
    session->n_ctx = static_cast<int32_t>(cparams.n_ctx);
    session->n_threads = nThreads;

    LOGI("Loaded GGUF model successfully (ctx=%d, threads=%d, gpu_layers=%d)", session->n_ctx, session->n_threads, mparams.n_gpu_layers);
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT void JNICALL
Java_com_n3xllm_app_inference_local_LlamaBridge_nativeFreeModel(
    JNIEnv * /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) return;
    auto * session = reinterpret_cast<LlamaSession *>(handle);
    {
        std::lock_guard<std::mutex> lock(session->mutex);
        session->cached_tokens.clear();
        if (session->batch) {
            llama_batch_ext_free(session->batch);
            session->batch = nullptr;
        }
        if (session->ctx) {
            llama_free(session->ctx);
            session->ctx = nullptr;
        }
        if (session->model) {
            llama_model_free(session->model);
            session->model = nullptr;
        }
    }
    delete session;
    LOGI("Freed GGUF model session");
}

extern "C" JNIEXPORT void JNICALL
Java_com_n3xllm_app_inference_local_LlamaBridge_nativeStopGeneration(
    JNIEnv * /* env */,
    jobject /* thiz */,
    jlong handle
) {
    if (handle == 0) return;
    auto * session = reinterpret_cast<LlamaSession *>(handle);
    session->stop_requested.store(true);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_n3xllm_app_inference_local_LlamaBridge_nativeGenerateStream(
    JNIEnv * env,
    jobject /* thiz */,
    jlong handle,
    jobjectArray jRoles,
    jobjectArray jContents,
    jint maxTokens,
    jfloat temperature,
    jfloat topP,
    jobject jCallback
) {
    if (handle == 0) return -1;
    auto * session = reinterpret_cast<LlamaSession *>(handle);
    std::lock_guard<std::mutex> lock(session->mutex);
    session->stop_requested.store(false);

    jclass cbClass = env->GetObjectClass(jCallback);
    jmethodID onTokenMethod = env->GetMethodID(cbClass, "onToken", "(Ljava/lang/String;)V");
    if (!onTokenMethod) return -2;

    jsize msgCount = env->GetArrayLength(jRoles);
    std::vector<std::string> roles;
    std::vector<std::string> contents;
    roles.reserve(msgCount);
    contents.reserve(msgCount);

    for (jsize i = 0; i < msgCount; ++i) {
        auto jRole = static_cast<jstring>(env->GetObjectArrayElement(jRoles, i));
        auto jContent = static_cast<jstring>(env->GetObjectArrayElement(jContents, i));
        const char * r = env->GetStringUTFChars(jRole, nullptr);
        const char * c = env->GetStringUTFChars(jContent, nullptr);
        roles.emplace_back(r ? r : "user");
        contents.emplace_back(c ? c : "");
        if (r) env->ReleaseStringUTFChars(jRole, r);
        if (c) env->ReleaseStringUTFChars(jContent, c);
        env->DeleteLocalRef(jRole);
        env->DeleteLocalRef(jContent);
    }

    std::string prompt = format_chat_prompt(session->model, roles, contents);

    // Tokenize prompt
    int32_t n_prompt_tokens = -llama_tokenize(
        session->vocab,
        prompt.c_str(),
        static_cast<int32_t>(prompt.size()),
        nullptr,
        0,
        true,
        true
    );
    if (n_prompt_tokens <= 0) {
        LOGE("Tokenization failed");
        return -3;
    }

    std::vector<llama_token> tokens(n_prompt_tokens);
    if (llama_tokenize(
            session->vocab,
            prompt.c_str(),
            static_cast<int32_t>(prompt.size()),
            tokens.data(),
            static_cast<int32_t>(tokens.size()),
            true,
            true) < 0) {
        LOGE("Tokenization pass 2 failed");
        return -3;
    }

    // Truncate oldest tokens if prompt exceeds context window
    const int32_t max_prompt = std::max(64, session->n_ctx - 128);
    if (static_cast<int32_t>(tokens.size()) > max_prompt) {
        tokens.erase(tokens.begin(), tokens.end() - max_prompt);
    }

    // Reuse KV cache prefix across turns
    size_t common_prefix = 0;
    const size_t min_len = std::min(session->cached_tokens.size(), tokens.size());
    while (common_prefix < min_len && session->cached_tokens[common_prefix] == tokens[common_prefix]) {
        common_prefix++;
    }

    // Ensure at least one token is decoded to produce logits for sampling
    if (common_prefix == tokens.size() && common_prefix > 0) {
        common_prefix--;
    }

    llama_memory_t mem = llama_get_memory(session->ctx);
    if (common_prefix > 0) {
        bool trimmed = llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(common_prefix), -1);
        if (!trimmed) {
            LOGI("KV partial trim unsupported; clearing full KV cache");
            llama_memory_clear(mem, true);
            common_prefix = 0;
            session->cached_tokens.clear();
        } else {
            session->cached_tokens.resize(common_prefix);
            LOGI("KV cache hit: reused %zu / %zu prompt tokens", common_prefix, tokens.size());
        }
    } else {
        llama_memory_clear(mem, true);
        session->cached_tokens.clear();
    }

    // Decode remaining prompt tokens in chunks of n_batch (512)
    const int32_t batch_size = 512;
    const int32_t total_tokens = static_cast<int32_t>(tokens.size());
    for (int32_t i = static_cast<int32_t>(common_prefix); i < total_tokens; i += batch_size) {
        if (session->stop_requested.load()) return 0;
        int32_t n_eval = std::min(batch_size, total_tokens - i);
        bool is_last = (i + n_eval) == total_tokens;
        if (decode_tokens(session, tokens.data() + i, n_eval, is_last) != 0) {
            LOGE("llama_process failed during prompt eval");
            session->cached_tokens.clear();
            return -4;
        }
        session->cached_tokens.insert(
            session->cached_tokens.end(),
            tokens.begin() + i,
            tokens.begin() + i + n_eval
        );
    }

    // Setup sampler chain
    auto sparams = llama_sampler_chain_default_params();
    llama_sampler * sampler = llama_sampler_chain_init(sparams);
    if (temperature <= 0.01f) {
        llama_sampler_chain_add(sampler, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(sampler, llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    int32_t generated_count = 0;
    const int32_t n_ctx_limit = session->n_ctx - static_cast<int32_t>(tokens.size());
    const int32_t limit = std::min(static_cast<int32_t>(maxTokens), std::max(1, n_ctx_limit));
    std::string utf8_buffer;
    char piece_buf[256];

    for (int32_t step = 0; step < limit; ++step) {
        if (session->stop_requested.load()) break;

        llama_token next_token = llama_sampler_sample(sampler, session->ctx, -1);
        if (llama_vocab_is_eog(session->vocab, next_token)) {
            break;
        }

        int32_t piece_len = llama_token_to_piece(
            session->vocab,
            next_token,
            piece_buf,
            sizeof(piece_buf),
            0,
            false
        );

        if (piece_len > 0) {
            utf8_buffer.append(piece_buf, piece_len);
            size_t complete_len = 0;
            is_valid_utf8_prefix(utf8_buffer, complete_len);
            if (complete_len > 0) {
                std::string emit = utf8_buffer.substr(0, complete_len);
                utf8_buffer.erase(0, complete_len);
                jstring jToken = env->NewStringUTF(emit.c_str());
                env->CallVoidMethod(jCallback, onTokenMethod, jToken);
                env->DeleteLocalRef(jToken);
            }
        }

        generated_count++;

        if (decode_tokens(session, &next_token, 1, true) != 0) {
            LOGE("llama_process failed during generation");
            session->cached_tokens.clear();
            break;
        }
        session->cached_tokens.push_back(next_token);
    }

    if (!utf8_buffer.empty()) {
        jstring jToken = env->NewStringUTF(utf8_buffer.c_str());
        env->CallVoidMethod(jCallback, onTokenMethod, jToken);
        env->DeleteLocalRef(jToken);
    }

    llama_sampler_free(sampler);
    return generated_count;
}
