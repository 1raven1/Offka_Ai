package com.dewiar.offkaai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = OffkaTeal,
    secondary = OffkaNavy,
    tertiary = OffkaAmber,
)

private val DarkColors = darkColorScheme(
    primary = OffkaTeal,
    secondary = OffkaAmber,
    surface = OffkaSurfaceDark,
)

/** Material 3 theme for the whole app. */
@Composable
fun OffkaAiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
