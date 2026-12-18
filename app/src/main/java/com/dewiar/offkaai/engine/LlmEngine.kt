package com.dewiar.offkaai.engine

import com.dewiar.offkaai.agent.AgentLog
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.text.Charsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Generation parameters handed to the MNN sampler. */
data class GenerationParams(
    val maxNewTokens: Int = 512,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = -1,
)

/** Result of one generation request. */
data class GenerationOutcome(
    val success: Boolean,
    val text: String,
    val perfInfo: String,
    val error: String? = null,
)

/**
 * Kotlin facade over the MNN-LLM engine (app/src/main/cpp/mnn_jni.cpp + libMNN.so).
 *
 * Streaming model: native code pushes UTF-8 chunks into [onNativeChunk] while it decodes token by
 * token; the UI observes [streamingAnswer]. Generation runs on a worker thread and is serialized by
 * [engineMutex], so only one request is in flight at a time.
 */
object LlmEngine {

    private const val BRIDGE_LIBRARY = "offka_llm_jni"

    /** MNN's LLM engine reads the file that declares `llm_model` / `llm_weight`; exported packages call it `config.json`. */
    private const val ENGINE_CONFIG_FILE_NAME = "config.json"
    private const val LEGACY_CONFIG_FILE_NAME = "llm_config.json"
    private const val MAIN_MODEL_FILE_NAME = "llm.mnn"
    private const val WEIGHT_FILE_NAME = "llm.mnn.weight"

    /** Marker MNN emits for the end of the generated answer; it must not reach the UI. */
    private const val STOP_MARKER = "<eop>"

    @Volatile
    private var bridgeLoaded: Boolean = false

    private var handle: Long = 0L
    private var modelDirRef: File? = null

    @Volatile
    private var lastError: String? = null

    private val requestSeq = AtomicLong(1L)

    @Volatile
    private var activeRequest: Long = 0L

    private val streamBuilder = StringBuilder()
    private val _streamingAnswer = MutableStateFlow("")
    val streamingAnswer: StateFlow<String> = _streamingAnswer

    private val engineMutex = Mutex()

    init {
        bridgeLoaded = runCatching { System.loadLibrary(BRIDGE_LIBRARY) }.isSuccess
    }

    // ------------------------------------------------------------------ native surface

    external fun nativeCreate(
        configPath: String,
        mmapDir: String,
        threads: Int,
        useOpencl: Boolean,
        engineOverride: String,
        cachedMmap: Boolean,
        mmapSizeMb: Int,
    ): Long

    external fun nativeRelease(handle: Long)

    external fun nativeSetGenerationParams(handle: Long, maxNewTokens: Int, temperature: Float, topP: Float, topK: Int)

    external fun nativeApplyRawConfig(handle: Long, json: String): Boolean

    external fun nativeSetSystemPrompt(handle: Long, prompt: String)

    external fun nativeResetChat(handle: Long)

    external fun nativeStopGeneration(handle: Long)

    external fun nativeGenerate(handle: Long, requestId: Long, userText: String): String

    external fun nativePerfInfo(handle: Long): String

    /** Called from the native decode loop; returns false to cancel generation. */
    @JvmStatic
    fun onNativeChunk(requestId: Long, data: ByteArray): Boolean {
        if (requestId != activeRequest) {
            return false
        }
        val chunk = String(data, Charsets.UTF_8)
        val stopAt = chunk.indexOf(STOP_MARKER)
        val visible = if (stopAt >= 0) chunk.substring(0, stopAt) else chunk
        if (visible.isNotEmpty()) {
            synchronized(streamBuilder) {
                streamBuilder.append(visible)
                _streamingAnswer.value = streamBuilder.toString()
            }
        }
        return stopAt < 0
    }

    /** Cuts the answer at MNN's end-of-answer marker. */
    private fun stripStopMarker(text: String): String {
        val index = text.indexOf(STOP_MARKER)
        return if (index >= 0) text.substring(0, index) else text
    }

    // ------------------------------------------------------------------ state

    /** True when liboffka_llm_jni.so (the MNN bridge) is present in the APK. */
    val isBridgeAvailable: Boolean get() = bridgeLoaded

    val isModelLoaded: Boolean get() = handle != 0L

    val activeModelDir: File? get() = modelDirRef

    val errorText: String? get() = lastError

    /** Minimal file set that a converted MNN model must provide. */
    val requiredModelFiles: List<String> = listOf(MAIN_MODEL_FILE_NAME, WEIGHT_FILE_NAME)

    /** Config the engine is given: `config.json` (it declares llm_model/llm_weight), else `llm_config.json`. */
    fun engineConfigFile(modelDir: File): File? {
        val primary = File(modelDir, ENGINE_CONFIG_FILE_NAME)
        if (primary.isFile) return primary
        val legacy = File(modelDir, LEGACY_CONFIG_FILE_NAME)
        return if (legacy.isFile) legacy else null
    }

    fun modelDirectoryHasModel(modelDir: File): Boolean =
        requiredModelFiles.all { File(modelDir, it).isFile } && engineConfigFile(modelDir) != null

    /**
     * mmap cache directory for one concrete model. MNN names its cached weight files after
     * precision/memory/power only, so two models sharing one directory read each other's weights
     * and answer with garbage; the key carries the model name and the weight size.
     */
    private fun modelCacheDir(modelDir: File, cacheRoot: File?): File? {
        if (cacheRoot == null) return null
        val rawKey = modelDir.name + "_" + File(modelDir, WEIGHT_FILE_NAME).length()
        val key = rawKey.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        val dir = File(cacheRoot, key)
        dir.mkdirs()
        return dir
    }

    // ------------------------------------------------------------------ lifecycle

    /**
     * Loads a converted MNN model directory (`config.json` + `llm.mnn` + `llm.mnn.weight`).
     * [cacheDir] enables mmap so weights are read from disk instead of being fully copied to RAM; each model
     * gets its own subdirectory because MNN's cached weight files are not named after the model.
     * [engineOverride] is extra engine JSON (for example `{"precision":"high"}`) merged before `load()`,
     * because backend/precision/memory are baked into the session there.
     * [cachedMmap] reuses mmap files written by an earlier process; keep it off unless that cache is trusted.
     */
    fun loadModel(
        modelDir: File,
        cacheDir: File? = null,
        threads: Int = 4,
        useOpencl: Boolean = true,
        params: GenerationParams = GenerationParams(),
        engineOverride: String = "",
        cachedMmap: Boolean = false,
        mmapSizeMb: Int = 0,
    ): Boolean {
        lastError = null
        AgentLog.i("loadModel request dir=${modelDir.absolutePath} bridge=$bridgeLoaded threads=$threads")
        if (!bridgeLoaded) {
            lastError = "MNN bridge not loaded (liboffka_llm_jni.so missing)"
            return false
        }
        if (!modelDirectoryHasModel(modelDir)) {
            lastError = "model folder incomplete: ${modelDir.absolutePath}"
            return false
        }
        unloadModel()

        val weightBytes = File(modelDir, WEIGHT_FILE_NAME).length()
        val mmapMb = if (mmapSizeMb > 0) mmapSizeMb else maxOf(1024, (weightBytes / (1024L * 1024L)).toInt() + 512)
        AgentLog.i("loadModel begin dir=${modelDir.absolutePath} threads=$threads opencl=$useOpencl mmapMb=$mmapMb cachedMmap=$cachedMmap")
        val created = runCatching {
            nativeCreate(
                engineConfigFile(modelDir)?.absolutePath ?: "",
                modelCacheDir(modelDir, cacheDir)?.absolutePath ?: "",
                threads,
                useOpencl,
                engineOverride,
                cachedMmap,
                mmapMb,
            )
        }.getOrElse { error ->
            lastError = error.message ?: "nativeCreate failed"
            0L
        }

        if (created == 0L) {
            lastError = lastError ?: "engine could not load the model"
            AgentLog.w("loadModel FAILED: $lastError")
            return false
        }
        AgentLog.i("loadModel OK handle=$created weights=${weightBytes}B")

        handle = created
        modelDirRef = modelDir
        applyParams(params)
        return true
    }

    fun unloadModel() {
        if (handle != 0L) {
            runCatching { nativeRelease(handle) }
            handle = 0L
            modelDirRef = null
            clearStream()
        }
    }

    /** Merge extra MNN engine options (`{"precision":"high","memory":"high","attention_mode":0}` and so on). */
    fun applyRawConfig(json: String): Boolean {
        if (handle == 0L) {
            return false
        }
        return runCatching { nativeApplyRawConfig(handle, json) }.getOrDefault(false)
    }

    // ------------------------------------------------------------------ generation

    fun applyParams(params: GenerationParams) {
        if (handle == 0L) {
            return
        }
        runCatching {
            nativeSetGenerationParams(handle, params.maxNewTokens, params.temperature, params.topP, params.topK)
        }
    }

    fun setSystemPrompt(prompt: String) {
        if (handle == 0L) {
            return
        }
        runCatching { nativeSetSystemPrompt(handle, prompt) }
    }

    /** Drops the whole conversation from the KV cache and starts a fresh context. */
    fun resetChat() {
        if (handle == 0L) {
            clearStream()
            return
        }
        runCatching { nativeResetChat(handle) }
        clearStream()
    }

    /** Safe to call from the UI while generation is running: stops after the current token. */
    fun stopGeneration() {
        if (handle != 0L) {
            runCatching { nativeStopGeneration(handle) }
        }
    }

    suspend fun generate(prompt: String, params: GenerationParams = GenerationParams()): GenerationOutcome {
        if (!bridgeLoaded || handle == 0L) {
            return GenerationOutcome(false, "", "", error = lastError ?: "model is not loaded")
        }
        return engineMutex.withLock {
            clearStream()
            applyParams(params)

            val requestId = requestSeq.getAndIncrement()
            activeRequest = requestId

            val fullText = withContext(Dispatchers.Default) {
                runCatching { nativeGenerate(handle, requestId, prompt) }.getOrElse { error ->
                    lastError = error.message ?: "generation failed"
                    null
                }
            }

            activeRequest = 0L
            if (fullText == null) {
                GenerationOutcome(false, "", "", error = lastError ?: "generation failed")
            } else {
                val perf = runCatching { nativePerfInfo(handle) }.getOrDefault("")
                GenerationOutcome(true, stripStopMarker(fullText), perf)
            }
        }
    }

    private fun clearStream() {
        synchronized(streamBuilder) {
            streamBuilder.setLength(0)
            _streamingAnswer.value = ""
        }
    }
}
