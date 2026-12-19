package com.agent.offkaai.engine
import androidx.compose.foundation.clickable
import com.agent.offkaai.ui.components.AppBackgroundState
import androidx.compose.foundation.layout.fillMaxSize

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agent.offkaai.ui.components.EngravedText
import com.agent.offkaai.ui.components.OffkaStyle
import com.agent.offkaai.ui.components.ThemedButton
import com.agent.offkaai.ui.components.ThemedPanel
import com.agent.offkaai.ui.dialogs.ColorPickerDialog
import com.agent.offkaai.ui.components.BgScaleMode
import com.agent.offkaai.ui.theme.AppThemeState
import com.agent.offkaai.ui.theme.UiTheme

/** Settings section: engine defaults, the look of the app (theme, text colour, wallpaper) and shortcuts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val params = GenerationParams()
    var showColorPicker by remember { mutableStateOf(false) }

    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            AppBackgroundState.saveFromUri(context, uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemedPanel(modifier = Modifier.fillMaxWidth()) {
            EngravedText(text = "Уровень Android API: ${android.os.Build.VERSION.SDK_INT}", fontSize = 12.sp)
            EngravedText(text = "Основной ABI: ${android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}", fontSize = 12.sp)
            EngravedText(
                text = "Настройки ответов по умолчанию: макс. токенов=${params.maxNewTokens} | температура=${params.temperature} | topP=${params.topP} | topK=${params.topK}",
                fontSize = 12.sp,
            )
        }

        ThemedPanel(modifier = Modifier.fillMaxWidth()) {
            EngravedText(text = "Внешний вид", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UiTheme.values().forEach { theme ->
                    ThemedButton(
                        text = theme.label,
                        selected = AppThemeState.theme == theme,
                        onClick = { AppThemeState.setTheme(context, theme) },
                    )
                }
            }

            EngravedText(text = "Цвет текста", fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppThemeState.PALETTE.forEach { swatch ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(swatch)
                            .clickable { AppThemeState.setFontColor(context, colorToArgb(swatch), custom = false) }
                            .padding(1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Compare the ARGB ints: comparing Color objects compared packed values before and picked
                        // the wrong swatch (black looked selected as a light colour).
                        if (colorToArgb(swatch) == AppThemeState.fontColorArgb) {
                            EngravedText(text = "✓", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemedButton(text = "Свой цвет", onClick = { showColorPicker = true })
                ThemedButton(text = "Сбросить цвет", onClick = { AppThemeState.resetFontColor(context) })
            }
        }

        ThemedPanel(modifier = Modifier.fillMaxWidth()) {
            EngravedText(text = "Фон экрана", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            EngravedText(
                text = if (AppBackgroundState.bitmap != null) "Используется ваша картинка" else "Картинки ещё нет — рисуется металлический градиент",
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemedButton(text = "Выбрать картинку", onClick = { pickWallpaper.launch("image/*") })
                ThemedButton(text = "Убрать", onClick = { AppBackgroundState.clear(context) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BgScaleMode.values().forEach { mode ->
                    ThemedButton(
                        text = mode.label,
                        selected = AppBackgroundState.scaleMode(context) == mode,
                        onClick = { AppBackgroundState.setScaleMode(context, mode) },
                    )
                }
            }
        }

        ThemedButton(text = "Открыть настройки специальных возможностей", onClick = { openAccessibilitySettings(context) })
    }

    if (showColorPicker) {
        ColorPickerDialog(
            initialArgb = AppThemeState.fontColorArgb,
            onPick = { argb -> AppThemeState.setFontColor(context, argb, custom = true) },
            onDismiss = { showColorPicker = false },
        )
    }
}

private fun openAccessibilitySettings(context: android.content.Context) {
    context.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

private fun colorToArgb(color: Color): Int {
    val r: Int = (color.red * 255f).toInt().coerceIn(0, 255)
    val g: Int = (color.green * 255f).toInt().coerceIn(0, 255)
    val b: Int = (color.blue * 255f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}