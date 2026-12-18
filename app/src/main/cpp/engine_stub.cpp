// Offka_Ai native placeholder (Stage 1).
// Stage 2 replaces this file with the real MNN-LLM JNI bridge that links libMNN.so / libllm.so
// produced by llmexport.py.

#include <jni.h>
#include <android/log.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "offka_engine", __VA_ARGS__)

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    LOGI("offka_engine placeholder library loaded");
    return JNI_OK;
}

// Returns 0 while the engine is a stub. Stage 2 returns an mnn::Llm* handle.
JNIEXPORT jlong JNICALL
Java_com_dewiar_offkaai_engine_LlmBridge_nativeLoadModel(JNIEnv *env, jobject /*thiz*/, jstring model_dir) {
    const char *dir = env->GetStringUTFChars(model_dir, nullptr);
    LOGI("nativeLoadModel stub: model_dir=%s", dir);
    env->ReleaseStringUTFChars(model_dir, dir);
    return 0;
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmBridge_nativeUnloadModel(JNIEnv * /*env*/, jlong handle) {
    LOGI("nativeUnloadModel stub: handle=%lld", (long long) handle);
}

// JNI_FALSE until MNN is linked in.
JNIEXPORT jboolean JNICALL
Java_com_dewiar_offkaai_engine_LlmBridge_nativeIsEngineAvailable(JNIEnv * /*env*/, jobject /*thiz*/) {
    return JNI_FALSE;
}

}  // extern "C"
