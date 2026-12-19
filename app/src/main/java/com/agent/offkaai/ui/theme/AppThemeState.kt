package com.agent.offkaai.ui.theme

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/** Two interface themes, same names as in the VPN app: metal "Silver" and dark "Glass". */
enum class UiTheme(val key: String, val label: String) {
    SILVER("silver", "Серебро"),
    GLASS("glass", "Стекло"),
}

/**
 * Theme + text colour of the whole app, persisted in SharedPreferences.
 * Reading [theme], [fontColor] or [revision] inside a composable makes the screen repaint on change.
 */
object AppThemeState {

    private const val PREFS = "offka_ui_prefs"
    private const val KEY_THEME = "offka_theme"
    private const val KEY_FONT_COLOR = "offka_font_color"
    private const val KEY_FONT_COLOR_CUSTOM = "offka_font_color_custom"

    /** Text colours the user can pick without a full colour picker (same set as in the VPN app). */
    val PALETTE: List<Color> = listOf(
        Color(0xFF00FF00), Color(0xFF2A2F36), Color(0xFFFFFFFF), Color(0xFF000000),
        Color(0xFFFFC107), Color(0xFFFFB300), Color(0xFFFF3B30), Color(0xFFE91E63),
        Color(0xFFFF69B4), Color(0xFFB388FF), Color(0xFF2962FF), Color(0xFF33C1FF),
        Color(0xFF00B0FF), Color(0xFF00E5C3), Color(0xFF00BFA5), Color(0xFFB6FF00),
        Color(0xFF8BC34A), Color(0xFFFF8A00), Color(0xFFFF7043), Color(0xFFFFEB3B),
        Color(0xFFB39DDB), Color(0xFFFFF3E0), Color(0xFFFFB07C), Color(0xFFC0C0C0),
    )

    private val themeState = mutableStateOf(UiTheme.SILVER)
    private val fontColorState = mutableIntStateOf(0xFF000000.toInt())
    private var loadedFromPrefs = false

    val theme: UiTheme get() = themeState.value

    /** ARGB int of the current text colour (prefs friendly). */
    val fontColorArgb: Int get() = fontColorState.intValue

    val fontColor: Color
        // Color(Int) is the ARGB factory. The ULong form is a raw packed value: Compose reads the color space id
        // from its lowest 6 bits, so a stored ARGB produced index=54 of 18 and crashed NavBar on every screen.
        get() = Color(fontColorState.intValue)

    /** Colour of a custom (non palette) text colour, kept separately so a reset can undo it. */
    fun customFontColorArgb(context: Context): Int =
        prefs(context).getInt(KEY_FONT_COLOR_CUSTOM, 0)

    fun ensureLoaded(context: Context) {
        if (loadedFromPrefs) {
            return
        }
        loadedFromPrefs = true
        val p = prefs(context)
        themeState.value = UiTheme.values().firstOrNull { it.key == p.getString(KEY_THEME, null) } ?: UiTheme.SILVER
        // A colour stored by an older build can be unusable for Compose: fall back to the theme default instead of
        // keeping a value that makes every screen crash on start (that is why clearing the cache did not help).
        fontColorState.intValue = normalizeArgb(p.getInt(KEY_FONT_COLOR, 0), defaultArgb(themeState.value))
    }

    fun setTheme(context: Context, next: UiTheme) {
        ensureLoaded(context)
        themeState.value = next
        val previousCustom = customFontColorArgb(context)
        // Keep a picked custom colour only when the user chose one; otherwise follow the theme default.
        if (previousCustom == 0) {
            fontColorState.intValue = defaultArgb(next)
        }
        prefs(context).edit()
            .putString(KEY_THEME, next.key)
            .putInt(KEY_FONT_COLOR, fontColorState.intValue)
            .apply()
    }

    fun setFontColor(context: Context, argb: Int, custom: Boolean) {
        ensureLoaded(context)
        val fixed = normalizeArgb(argb, defaultArgb(themeState.value))
        fontColorState.intValue = fixed
        prefs(context).edit()
            .putInt(KEY_FONT_COLOR, fixed)
            .apply()
        if (custom) {
            prefs(context).edit().putInt(KEY_FONT_COLOR_CUSTOM, fixed).apply()
        } else {
            prefs(context).edit().remove(KEY_FONT_COLOR_CUSTOM).apply()
        }
    }

    fun resetFontColor(context: Context) {
        ensureLoaded(context)
        fontColorState.intValue = defaultArgb(themeState.value)
        prefs(context).edit()
            .putInt(KEY_FONT_COLOR, fontColorState.intValue)
            .remove(KEY_FONT_COLOR_CUSTOM)
            .apply()
    }

    /** Dark backdrop used when the user has not picked a background picture. */
    fun baseBackdropTop(theme: UiTheme): Color = if (theme == UiTheme.GLASS) Color(0xFF0A0D12) else Color(0xFF161B22)

    fun baseBackdropBottom(theme: UiTheme): Color = if (theme == UiTheme.GLASS) Color(0xFF141A22) else Color(0xFF07090C)

    // Silver text defaults to black, Glass text defaults to green 00FF00; both stay changeable by the user.
    private fun defaultArgb(theme: UiTheme): Int = when (theme) {
        UiTheme.SILVER -> 0xFF000000.toInt()
        UiTheme.GLASS -> 0xFF00FF00.toInt()
    }

    private fun defaultColorFor(theme: UiTheme): Color = Color(defaultArgb(theme))

    /**
     * Values written by older builds lost their alpha byte, and Compose then reads a color space id out of the
     * low bits of such a number. Anything that is not a plain opaque ARGB falls back to [fallback].
     */
    private fun normalizeArgb(argb: Int, fallback: Int): Int {
        val opaque = argb or 0xFF000000.toInt()
        return if (argb == 0 || argb != opaque) fallback else opaque
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
