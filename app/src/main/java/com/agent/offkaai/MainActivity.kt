package com.agent.offkaai

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.agent.offkaai.agent.AgentLog
import com.agent.offkaai.engine.GenerationParams
import com.agent.offkaai.engine.LlmEngine
import com.agent.offkaai.ui.MainScreen
import com.agent.offkaai.ui.theme.AppThemeState
import com.agent.offkaai.ui.theme.OffkaAiTheme
import java.io.File
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppThemeState.ensureLoaded(applicationContext)
        maybeAutoloadFromIntent()
        setContent {
            OffkaAiTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    MainScreen()
                }
            }
        }
    }

    /**
     * Smoke-test hook: `adb shell am start -n com.agent.offkaai/.MainActivity --es offka_autoload 1`
     * loads the engine without touching the UI. Add `--es offka_internal 1` to read the model from the
     * app-private directory (`filesDir/models`) instead of the external one.
     */
    private fun maybeAutoloadFromIntent() {
        val flag = intent?.getStringExtra(EXTRA_AUTOLOAD)
        if (flag.isNullOrEmpty() || flag == "0") {
            return
        }
        // Without this the screen times out, Samsung's freezer suspends the process and generation stalls.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val useInternal = intent?.getStringExtra(EXTRA_INTERNAL) == "1"
        val subDir = intent?.getStringExtra(EXTRA_SUBDIR).takeUnless { it.isNullOrEmpty() } ?: "models"
        val base = if (useInternal) applicationContext.filesDir else applicationContext.getExternalFilesDir(null)
        val modelDir = File(base, subDir)
        val cacheDir = if (useInternal) {
            File(base, "engine_cache").apply { mkdirs() }
        } else {
            applicationContext.externalCacheDir
        }
        val engineOverride = engineConfigJson(intent?.getStringExtra(EXTRA_CONFIG).orEmpty())
        AgentLog.i("ENGINE autoload begin dir=${modelDir.absolutePath} present=${modelDir.isDirectory} internal=$useInternal override=$engineOverride")
        val prompt = intent?.getStringExtra(EXTRA_PROMPT)
        val loader = Thread {
            val ok = LlmEngine.loadModel(
                modelDir = modelDir,
                cacheDir = if (intent?.getStringExtra(EXTRA_NOMMAP) == "1") null else cacheDir,
                threads = 4,
                useOpencl = false,
                params = com.agent.offkaai.engine.GenerationSettings.params(applicationContext),
                engineOverride = engineOverride,
                cachedMmap = intent?.getStringExtra(EXTRA_CACHED_MMAP) == "1",
            )
            AgentLog.i("ENGINE autoload ok=$ok dir=${modelDir.absolutePath} error=${LlmEngine.errorText}")
            if (ok && !prompt.isNullOrEmpty()) {
                com.agent.offkaai.engine.GenerationSettings.applyToEngine(applicationContext)
                val started = System.currentTimeMillis()
                val params = GenerationParams(
                    maxNewTokens = intent?.getStringExtra(EXTRA_TOKENS)?.toIntOrNull()
                        ?: com.agent.offkaai.engine.GenerationSettings.maxTokens(applicationContext),
                )
                val outcome = runBlocking { LlmEngine.generate(prompt, params) }
                val tookMs = System.currentTimeMillis() - started
                AgentLog.i(
                    "ENGINE generate success=${outcome.success} tookMs=$tookMs perf=${outcome.perfInfo} " +
                        "error=${outcome.error} answer=${outcome.text.take(400).replace('\n', ' ')}",
                )
            }
        }.apply {
            // A crash here used to end the process silently.
            setUncaughtExceptionHandler { _, error ->
                AgentLog.w("ENGINE autoload thread crashed: ${error.message ?: error.javaClass.simpleName}")
            }
            start()
        }
    }

    /** `precision=normal,memory=high` becomes `{"precision":"normal","memory":"high"}`; a JSON body is passed through. */
    private fun engineConfigJson(spec: String): String {
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("{")) return trimmed
        val entries = trimmed.split(',', ';').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val key = parts[0].trim()
            val value = parts[1].trim()
            if (key.isEmpty()) return@mapNotNull null
            val rendered = when {
                value.matches(Regex("^-?\\d+$")) -> value
                value.matches(Regex("^-?\\d*\\.\\d+$")) -> value
                value.equals("true", ignoreCase = true) || value.equals("false", ignoreCase = true) -> value.lowercase()
                else -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            }
            "\"$key\":$rendered"
        }
        return entries.joinToString(separator = ",", prefix = "{", postfix = "}")
    }

    private companion object {
        const val EXTRA_AUTOLOAD = "offka_autoload"
        const val EXTRA_INTERNAL = "offka_internal"
        const val EXTRA_SUBDIR = "offka_subdir"
        const val EXTRA_PROMPT = "offka_prompt"
        const val EXTRA_TOKENS = "offka_tokens"
        const val EXTRA_CONFIG = "offka_cfg"
        const val EXTRA_NOMMAP = "offka_nommap"
        const val EXTRA_CACHED_MMAP = "offka_cached_mmap"
    }
}
