// Offka_Ai native stub. Compiled only when the MNN libraries are missing
// (see app/src/main/cpp/CMakeLists.txt: OFFKA_ENGINE_AVAILABLE / OFFKA_FORCE_STUB), so the APK still builds
// and every engine call reports "no engine" instead of crashing with UnsatisfiedLinkError.

#include <jni.h>
#include <android/log.h>

#define STUB_TAG "OffkaAi"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, STUB_TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    LOGI("offka engine stub loaded (MNN libraries were not available at build time)");
    return JNI_OK;
}

JNIEXPORT jlong JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeCreate(
        JNIEnv* env, jclass clazz, jstring configPath, jstring mmapDir, jint threads, jboolean useOpencl,
        jstring engineOverride, jboolean cachedMmap, jint mmapSizeMb) {
    LOGI("stub nativeCreate: no MNN libraries available");
    return 0;
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeRelease(JNIEnv* env, jclass clazz, jlong handle) {
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeSetGenerationParams(
        JNIEnv* env, jclass clazz, jlong handle, jint maxNewTokens, jfloat temperature, jfloat topP, jint topK) {
}

JNIEXPORT jboolean JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeApplyRawConfig(JNIEnv* env, jclass clazz, jlong handle, jstring json) {
    return JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeSetSystemPrompt(JNIEnv* env, jclass clazz, jlong handle, jstring prompt) {
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeResetChat(JNIEnv* env, jclass clazz, jlong handle) {
}

JNIEXPORT void JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeStopGeneration(JNIEnv* env, jclass clazz, jlong handle) {
}

JNIEXPORT jstring JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeGenerate(
        JNIEnv* env, jclass clazz, jlong handle, jlong requestId, jstring userText) {
    return env->NewStringUTF("");
}

JNIEXPORT jstring JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativePerfInfo(JNIEnv* env, jclass clazz, jlong handle) {
    return env->NewStringUTF("");
}

JNIEXPORT jboolean JNICALL
Java_com_dewiar_offkaai_engine_LlmEngine_nativeIsEngineAvailable(JNIEnv* env, jclass clazz) {
    return JNI_FALSE;
}

}  // extern "C"
