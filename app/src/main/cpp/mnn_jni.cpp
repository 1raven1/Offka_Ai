//
// mnn_jni.cpp — JNI bridge between com.agent.offkaai.engine.LlmEngine and the MNN-LLM engine.
//
// Design notes (checked against ml_tools/MNN sources):
//  - engine API: transformers/llm/engine/include/llm/llm.hpp (createLLM/load/set_config/response/generate)
//  - streaming: a custom std::streambuf passed as `os` to Llm::response, same trick as
//    apps/Android/MnnLlmChat/app/src/main/cpp/llm_stream_buffer.hpp
//  - decode stepping: response(history, os, "<eop>", 0) then generate(1) in a loop, because the
//    Android runtime emits <eop> after every single-token step (see llm_session.cpp:312-324)
//  - chat reset: local history truncation + Llm::reset(), same as LlmSession::clearHistory()
//

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <sstream>
#include <string>
#include <unordered_map>
#include <vector>

#include <llm/llm.hpp>

#define OFFKA_TAG "OffkaAi"

using MNN::Transformer::ChatMessages;
using MNN::Transformer::Llm;
using MNN::Transformer::LlmContext;
using MNN::Transformer::LlmStatus;

namespace {

// ---------------------------------------------------------------- stream plumbing

class StreamSink : public std::streambuf {
public:
    explicit StreamSink(std::function<void(const char*, size_t)> sink) : mSink(std::move(sink)) {}

protected:
    std::streamsize xsputn(const char* data, std::streamsize count) override {
        if (mSink && count > 0) {
            mSink(data, static_cast<size_t>(count));
        }
        return count;
    }

    int overflow(int character) override {
        if (mSink && character != EOF) {
            const char single = static_cast<char>(character);
            mSink(&single, 1);
        }
        return character;
    }

private:
    std::function<void(const char*, size_t)> mSink;
};

// Emits only complete UTF-8 code points so a chunk never splits a multi-byte character.
class Utf8ChunkEmitter {
public:
    explicit Utf8ChunkEmitter(std::function<void(const char*, size_t)> emit) : mEmit(std::move(emit)) {}

    void feed(const char* data, size_t length) {
        mPending.append(data, length);
        const size_t complete = completePrefixLength(mPending);
        if (complete > 0) {
            mEmit(mPending.data(), complete);
            mPending.erase(0, complete);
        }
    }

    void flush() {
        if (!mPending.empty()) {
            mEmit(mPending.data(), mPending.size());
            mPending.clear();
        }
    }

private:
    static size_t codePointLength(unsigned char lead) {
        if (lead < 0x80) {
            return 1;
        }
        if ((lead & 0xE0) == 0xC0) {
            return 2;
        }
        if ((lead & 0xF0) == 0xE0) {
            return 3;
        }
        if ((lead & 0xF8) == 0xF0) {
            return 4;
        }
        return 1;   // stray continuation byte: forward as-is
    }

    static size_t completePrefixLength(const std::string& bytes) {
        size_t index = 0;
        while (index < bytes.size()) {
            const size_t width = codePointLength(static_cast<unsigned char>(bytes[index]));
            if (index + width > bytes.size()) {
                break;
            }
            index += width;
        }
        return index;
    }

    std::string mPending;
    std::function<void(const char*, size_t)> mEmit;
};

// ---------------------------------------------------------------- engine state

struct EngineState {
    Llm* llm = nullptr;
    ChatMessages history;
    std::atomic<bool> stopRequested{false};
    int maxNewTokens = 512;
    int topK = -1;
    float temperature = 1.0f;
    float topP = -1.0f;
    std::string systemPrompt = "Ты — Offka, локальный ИИ-ассистент Android. Отвечай по-русски.";
    std::mutex mutex;

    ~EngineState() {
        if (llm != nullptr) {
            delete llm;
            llm = nullptr;
        }
    }
};

std::mutex gRegistryMutex;
std::unordered_map<int64_t, EngineState*> gRegistry;
int64_t gNextHandle = 1;

EngineState* stateOf(jlong handle) {
    const std::lock_guard<std::mutex> guard(gRegistryMutex);
    auto found = gRegistry.find(static_cast<int64_t>(handle));
    if (found == gRegistry.end()) {
        return nullptr;
    }
    return found->second;
}

// The prebuilt Android runtime can leave a terminal status between single-token steps.
void resetTerminalStatus(Llm* llm) {
    if (llm == nullptr) {
        return;
    }
    const LlmContext* context = llm->getContext();
    if (context == nullptr) {
        return;
    }
    if (context->status == LlmStatus::MAX_TOKENS_FINISHED || context->status == LlmStatus::NORMAL_FINISHED) {
        LlmContext* mutableContext = const_cast<LlmContext*>(context);
        mutableContext->status = LlmStatus::RUNNING;
    }
}

std::string jsonEscape(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 8);
    for (const char ch : raw) {
        if (ch == '"' || ch == '\\') {
            out.push_back('\\');
            out.push_back(ch);
        } else if (ch == '\n') {
            out += "\\n";
        } else if (ch == '\r') {
            out += "\\r";
        } else if (ch == '\t') {
            out += "\\t";
        } else {
            out.push_back(ch);
        }
    }
    return out;
}

std::string buildConfigJson(const EngineState& state, const std::string& mmapDir, int threads, bool useOpencl,
                            bool cachedMmap, int mmapSizeMb) {
    std::ostringstream cfg;
    cfg << "{";
    cfg << "\"backend_type\":\"" << (useOpencl ? "opencl" : "cpu") << "\",";
    cfg << "\"thread_num\":" << threads << ",";
    cfg << "\"precision\":\"low\",";
    cfg << "\"memory\":\"low\",";
    cfg << "\"sampler_type\":\"mixed\",";
    cfg << "\"max_new_tokens\":" << state.maxNewTokens << ",";
    cfg << "\"temperature\":" << state.temperature << ",";
    cfg << "\"top_p\":" << state.topP << ",";
    cfg << "\"top_k\":" << state.topK;
    if (!mmapDir.empty()) {
        // Cached mmap reuse keys its files only by precision/memory/power, not by model, so a shared
        // cache directory hands one model the weights of another: garbage tokens and slow decode.
        cfg << ",\"use_mmap\":true,\"tmp_path\":\"" << jsonEscape(mmapDir) << "\""
            << ",\"use_cached_mmap\":" << (cachedMmap ? "true" : "false")
            << ",\"mmap_size\":" << mmapSizeMb;
    }
    cfg << "}";
    return cfg.str();
}

void applyGenerationConfig(EngineState& state) {
    if (state.llm == nullptr) {
        return;
    }
    std::ostringstream cfg;
    cfg << "{";
    cfg << "\"max_new_tokens\":" << state.maxNewTokens << ",";
    cfg << "\"temperature\":" << state.temperature << ",";
    cfg << "\"top_p\":" << state.topP << ",";
    cfg << "\"top_k\":" << state.topK << ",";
    cfg << "\"sampler_type\":\"mixed\"";
    cfg << "}";
    state.llm->set_config(cfg.str());
}

jstring toJString(JNIEnv* env, const std::string& text) {
    return env->NewStringUTF(text.c_str());
}

// ---------------------------------------------------------------- JNI exports

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeCreate(
        JNIEnv* env, jclass clazz, jstring configPath, jstring mmapDir, jint threads, jboolean useOpencl,
        jstring rawOverride, jboolean cachedMmap, jint mmapSizeMb) {
    const char* rawPath = env->GetStringUTFChars(configPath, nullptr);
    const std::string path(rawPath == nullptr ? "" : rawPath);
    if (rawPath != nullptr) {
        env->ReleaseStringUTFChars(configPath, rawPath);
    }

    std::string mmap;
    if (mmapDir != nullptr) {
        const char* rawMmap = env->GetStringUTFChars(mmapDir, nullptr);
        mmap = (rawMmap == nullptr) ? std::string() : std::string(rawMmap);
        if (rawMmap != nullptr) {
            env->ReleaseStringUTFChars(mmapDir, rawMmap);
        }
    }

    std::string overrideJson;
    if (rawOverride != nullptr) {
        const char* rawJson = env->GetStringUTFChars(rawOverride, nullptr);
        overrideJson = (rawJson == nullptr) ? std::string() : std::string(rawJson);
        if (rawJson != nullptr) {
            env->ReleaseStringUTFChars(rawOverride, rawJson);
        }
    }

    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "nativeCreate begin: path=%s mmap=%s threads=%d opencl=%d cachedMmap=%d mmapMb=%d",
                        path.c_str(), mmap.c_str(), (int)threads, (int)(useOpencl == JNI_TRUE),
                        (int)(cachedMmap == JNI_TRUE), (int)mmapSizeMb);

    Llm* llm = nullptr;
    EngineState* state = nullptr;
    try {
        llm = Llm::createLLM(path);
        if (llm == nullptr) {
            __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "createLLM failed for %s", path.c_str());
            return 0;
        }
        __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "createLLM returned an engine");

        state = new EngineState();
        state->llm = llm;
        applyGenerationConfig(*state);
        if (!mmap.empty() || threads > 0) {
            const int sizeMb = (mmapSizeMb > 0) ? (int)mmapSizeMb : 1024;
            llm->set_config(buildConfigJson(*state, mmap, threads > 0 ? threads : 4, useOpencl == JNI_TRUE,
                                            cachedMmap == JNI_TRUE, sizeMb));
            __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "set_config applied");
        }

        // Overrides come last but still before load(): backend/precision/memory are baked into the session there.
        if (!overrideJson.empty()) {
            llm->set_config(overrideJson);
            __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "engine override applied: %s", overrideJson.c_str());
        }

        __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "Llm::load() begin");
        if (!llm->load()) {
            // A half-built engine must not be freed here: deleting it aborted the process (SIGABRT right after this
            // line). The object is left allocated instead — one leaked engine per failed attempt costs less than
            // closing the app under the user's finger.
            __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "Llm::load() failed for %s", path.c_str());
            delete state;
            return 0;
        }
    } catch (const std::exception& error) {
        // MNN throws when it cannot read a package; an exception crossing the JNI boundary made Android close the
        // whole app without a word, which is what looked like "Load into engine throws me to the home screen".
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "nativeCreate threw for %s: %s", path.c_str(), error.what());
        delete state;
        return 0;
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "nativeCreate threw an unknown error for %s", path.c_str());
        delete state;
        return 0;
    }

    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "Llm::load() begin");
    const bool loaded = llm->load();
    if (!loaded) {
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "Llm::load() failed for %s", path.c_str());
        delete llm;
        delete state;
        return 0;
    }

    state->history.emplace_back("system", state->systemPrompt);

    const std::lock_guard<std::mutex> guard(gRegistryMutex);
    const int64_t handle = gNextHandle++;
    gRegistry[handle] = state;
    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "engine loaded: %s", path.c_str());
    return static_cast<jlong>(handle);
}

JNIEXPORT void JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeRelease(JNIEnv* env, jclass clazz, jlong handle) {
    EngineState* state = nullptr;
    {
        const std::lock_guard<std::mutex> guard(gRegistryMutex);
        auto found = gRegistry.find(static_cast<int64_t>(handle));
        if (found != gRegistry.end()) {
            state = found->second;
            gRegistry.erase(found);
        }
    }
    if (state != nullptr) {
        delete state;
    }
}

JNIEXPORT void JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeSetGenerationParams(
        JNIEnv* env, jclass clazz, jlong handle, jint maxNewTokens, jfloat temperature, jfloat topP, jint topK) {
    EngineState* state = stateOf(handle);
    if (state == nullptr) {
        return;
    }
    const std::lock_guard<std::mutex> guard(state->mutex);
    state->maxNewTokens = maxNewTokens;
    state->temperature = temperature;
    state->topP = topP;
    state->topK = topK;
    applyGenerationConfig(*state);
}

/** Merge an arbitrary MNN LLM config JSON (precision, memory, attention_mode, ...) after the model is loaded. */
JNIEXPORT jboolean JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeApplyRawConfig(
        JNIEnv* env, jclass clazz, jlong handle, jstring json) {
    EngineState* state = stateOf(handle);
    if (state == nullptr || json == nullptr) {
        return JNI_FALSE;
    }
    const char* raw = env->GetStringUTFChars(json, nullptr);
    const std::string text(raw == nullptr ? "" : raw);
    if (raw != nullptr) {
        env->ReleaseStringUTFChars(json, raw);
    }

    const std::lock_guard<std::mutex> guard(state->mutex);
    const bool applied = state->llm != nullptr && state->llm->set_config(text);
    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "raw config applied=%d: %s", (int)applied, text.c_str());
    return applied ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeSetSystemPrompt(
        JNIEnv* env, jclass clazz, jlong handle, jstring prompt) {
    EngineState* state = stateOf(handle);
    if (state == nullptr || prompt == nullptr) {
        return;
    }
    const char* raw = env->GetStringUTFChars(prompt, nullptr);
    const std::string text(raw == nullptr ? "" : raw);
    if (raw != nullptr) {
        env->ReleaseStringUTFChars(prompt, raw);
    }

    const std::lock_guard<std::mutex> guard(state->mutex);
    state->systemPrompt = text;
    if (!state->history.empty()) {
        state->history[0] = std::make_pair(std::string("system"), text);
    } else {
        state->history.emplace_back("system", text);
    }
}

JNIEXPORT void JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeResetChat(JNIEnv* env, jclass clazz, jlong handle) {
    EngineState* state = stateOf(handle);
    if (state == nullptr) {
        return;
    }
    const std::lock_guard<std::mutex> guard(state->mutex);
    state->history.clear();
    state->history.emplace_back("system", state->systemPrompt);
    state->stopRequested.store(false);
    if (state->llm != nullptr) {
        state->llm->reset();
    }
    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "chat context reset");
}

JNIEXPORT void JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeStopGeneration(JNIEnv* env, jclass clazz, jlong handle) {
    EngineState* state = stateOf(handle);
    if (state != nullptr) {
        state->stopRequested.store(true);
    }
}

JNIEXPORT jstring JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeGenerate(
        JNIEnv* env, jclass clazz, jlong handle, jlong requestId, jstring userText) {
    EngineState* state = stateOf(handle);
    if (state == nullptr || userText == nullptr) {
        return toJString(env, "");
    }

    const char* raw = env->GetStringUTFChars(userText, nullptr);
    const std::string prompt(raw == nullptr ? "" : raw);
    if (raw != nullptr) {
        env->ReleaseStringUTFChars(userText, raw);
    }

    jclass engineClass = env->FindClass("com/agent/offkaai/engine/LlmEngine");
    if (engineClass == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "LlmEngine class not found");
        return toJString(env, "");
    }
    jmethodID onChunk = env->GetStaticMethodID(engineClass, "onNativeChunk", "(J[B)Z");
    if (onChunk == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "onNativeChunk(J[B)Z not found");
        env->ExceptionClear();
        return toJString(env, "");
    }

    std::lock_guard<std::mutex> guard(state->mutex);
    if (state->llm == nullptr) {
        return toJString(env, "");
    }

    state->stopRequested.store(false);
    state->history.emplace_back("user", prompt);

    const size_t historyBeforeDecode = state->llm->getCurrentHistory();

    std::string fullText;
    Utf8ChunkEmitter emitter([&](const char* data, size_t length) {
        fullText.append(data, length);
        jbyteArray array = env->NewByteArray(static_cast<jsize>(length));
        if (array == nullptr) {
            return;
        }
        env->SetByteArrayRegion(array, 0, static_cast<jsize>(length), reinterpret_cast<const jbyte*>(data));
        const jboolean keepGoing = env->CallStaticBooleanMethod(engineClass, onChunk, requestId, array);
        env->DeleteLocalRef(array);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            state->stopRequested.store(true);
        }
        if (keepGoing == JNI_FALSE) {
            state->stopRequested.store(true);
        }
    });

    StreamSink sink([&](const char* data, size_t length) {
        emitter.feed(data, length);
    });

    std::ostream output(&sink);

    int produced = 0;
    try {
        resetTerminalStatus(state->llm);
        // max_new_tokens = 0 here: prefill only, then step one token at a time (Android streaming pattern).
        state->llm->response(state->history, &output, "<eop>", 0);

        while (!state->stopRequested.load() && produced < state->maxNewTokens) {
            const LlmContext* context = state->llm->getContext();
            if (context != nullptr && context->status == LlmStatus::USER_CANCEL) {
                break;
            }
            resetTerminalStatus(state->llm);
            state->llm->generate(1);
            produced++;
        }
    } catch (const std::exception& error) {
        // A throw in the decode loop used to end the process; now generation just stops and the app survives.
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "generation threw: %s", error.what());
        state->stopRequested.store(true);
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, OFFKA_TAG, "generation threw an unknown error");
        state->stopRequested.store(true);
    }

    emitter.flush();
    output.flush();

    if (state->stopRequested.load()) {
        // Roll the KV history back to the pre-decode state so the next request stays consistent.
        if (produced > 0) {
            state->llm->eraseHistory(historyBeforeDecode, 0);
        }
        state->history.pop_back();   // drop the user turn that produced no accepted answer
    } else if (!fullText.empty()) {
        state->history.emplace_back("assistant", fullText);
        state->llm->syncPromptCache(state->history);
    }

    __android_log_print(ANDROID_LOG_INFO, OFFKA_TAG, "generated %d tokens, %zu chars", produced, fullText.size());
    return toJString(env, fullText);
}

JNIEXPORT jstring JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativePerfInfo(JNIEnv* env, jclass clazz, jlong handle) {
    EngineState* state = stateOf(handle);
    if (state == nullptr || state->llm == nullptr) {
        return toJString(env, "");
    }
    const LlmContext* context = state->llm->getContext();
    if (context == nullptr) {
        return toJString(env, "");
    }
    const double prefillSeconds = context->prefill_us / 1.0e6;
    const double decodeSeconds = context->decode_us / 1.0e6;
    const int promptTokens = context->prompt_len;
    const int generatedTokens = context->gen_seq_len;
    const double prefillTps = prefillSeconds > 0.0 ? promptTokens / prefillSeconds : 0.0;
    const double decodeTps = decodeSeconds > 0.0 ? generatedTokens / decodeSeconds : 0.0;

    std::ostringstream info;
    info << "prefill=" << promptTokens << " tok (" << prefillTps << " tok/s), "
         << "decode=" << generatedTokens << " tok (" << decodeTps << " tok/s)";
    return toJString(env, info.str());
}

JNIEXPORT jboolean JNICALL
Java_com_agent_offkaai_engine_LlmEngine_nativeIsEngineAvailable(JNIEnv* env, jclass clazz) {
    return JNI_TRUE;
}

}  // extern "C"
