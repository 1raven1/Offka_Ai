package com.dewiar.offkaai.engine

/** Generation parameters used by the MNN engine (Stage 2). */
data class GenerationParams(
    val maxNewTokens: Int = 512,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val repetitionPenalty: Float = 1.0f,
)

/**
 * Kotlin facade over the native MNN-LLM engine (liboffka_engine.so).
 *
 * Stage 1 fixes the JNI surface so that Stage 2 only touches this file plus app/src/main/cpp/:
 * linking libMNN.so / libllm.so then requires no changes in ui/ or downloader/.
 * Token streaming is intentionally not exposed yet - it arrives with the real MNN bridge.
 */
object LlmBridge {

    private var handle: Long = 0L
    private var loadedDir: String? = null

    external fun nativeLoadModel(modelDir: String): Long

    external fun nativeUnloadModel(handle: Long)

    external fun nativeIsEngineAvailable(): Boolean

    /** True when the native library is present and reports a working engine. */
    val engineAvailable: Boolean
        get() = runCatching { nativeIsEngineAvailable() }.getOrDefault(false)

    val isModelLoaded: Boolean get() = handle != 0L

    val activeModelDir: String? get() = loadedDir

    /**
     * Loads a model directory (the folder holding config/ and the .mnn weights).
     * Returns false while the engine is still the Stage-1 stub.
     */
    fun loadModel(modelDir: String): Boolean {
        if (handle != 0L) return true
        val loaded = runCatching { nativeLoadModel(modelDir) }.getOrDefault(0L)
        if (loaded == 0L) return false
        handle = loaded
        loadedDir = modelDir
        return true
    }

    fun unloadModel() {
        if (handle != 0L) {
            runCatching { nativeUnloadModel(handle) }
            handle = 0L
            loadedDir = null
        }
    }

    init {
        // Single ABI in the APK thanks to ndk.abiFilters = arm64-v8a.
        runCatching { System.loadLibrary("offka_engine") }
    }
}
