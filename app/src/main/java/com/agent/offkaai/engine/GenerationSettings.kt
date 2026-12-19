package com.agent.offkaai.engine

import android.content.Context
import com.agent.offkaai.agent.AgentLog

/**
 * Answer settings the user can change on the model screen: how long an answer may be, how much of the
 * conversation the engine keeps, and how creative it is. They are stored with the other UI preferences so
 * a loaded model picks them up after a restart too.
 */
object GenerationSettings {

    private const val PREFS = "offka_ui_prefs"
    private const val KEY_MAX_TOKENS = "offka_max_tokens"
    private const val KEY_CONTEXT_TOKENS = "offka_context_tokens"
    private const val KEY_TEMPERATURE = "offka_temperature"

    const val DEFAULT_MAX_TOKENS = 512
    const val DEFAULT_CONTEXT_TOKENS = 2048
    const val DEFAULT_TEMPERATURE = 0.7f

    /** MNN keeps at most this many tokens of conversation (llmconfig.hpp `max_all_tokens`). */
    private const val MAX_CONTEXT_LIMIT = 32768

    fun maxTokens(context: Context): Int = clamp(prefs(context).getInt(KEY_MAX_TOKENS, DEFAULT_MAX_TOKENS), 16, 4096)

    fun contextTokens(context: Context): Int =
        clamp(prefs(context).getInt(KEY_CONTEXT_TOKENS, DEFAULT_CONTEXT_TOKENS), 256, MAX_CONTEXT_LIMIT)

    fun temperature(context: Context): Float =
        clampFloat(prefs(context).getFloat(KEY_TEMPERATURE, DEFAULT_TEMPERATURE), 0f, 2f)

    /** Parameters handed to the sampler; the context window is a separate MNN option. */
    fun params(context: Context): GenerationParams =
        GenerationParams(maxNewTokens = maxTokens(context), temperature = temperature(context))

    fun saveMaxTokens(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_MAX_TOKENS, clamp(value, 16, 4096)).apply()
    }

    fun saveContextTokens(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_CONTEXT_TOKENS, clamp(value, 256, MAX_CONTEXT_LIMIT)).apply()
    }

    fun saveTemperature(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_TEMPERATURE, clampFloat(value, 0f, 2f)).apply()
    }

    /** Push the saved settings into a model that is already loaded. */
    fun applyToEngine(context: Context) {
        if (!LlmEngine.isModelLoaded) return
        LlmEngine.applyParams(params(context))
        val json = "{\"max_all_tokens\":${contextTokens(context)}}"
        if (!LlmEngine.applyRawConfig(json)) {
            AgentLog.w("generation settings were not accepted by the engine: $json")
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun clamp(value: Int, low: Int, high: Int): Int = if (value < low) low else if (value > high) high else value

    private fun clampFloat(value: Float, low: Float, high: Float): Float =
        if (value.isNaN() || value < low) low else if (value > high) high else value
}
