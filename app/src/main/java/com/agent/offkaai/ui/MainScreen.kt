package com.agent.offkaai.ui
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.sp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agent.offkaai.engine.ModelManagerScreen
import com.agent.offkaai.engine.SettingsScreen
import com.agent.offkaai.ui.components.AppBackgroundImage
import com.agent.offkaai.ui.components.EngravedText
import com.agent.offkaai.ui.components.OffkaStyle
import com.agent.offkaai.ui.theme.AppThemeState
import com.agent.offkaai.ui.theme.UiTheme

private enum class AppSection(val label: String) {
    CHAT("Чат"),
    MODEL("Модели"),
    SETTINGS("Настройки"),
}

/** Root screen: wallpaper, engraved title, one metal capsule for navigation and the section body. */
@Composable
fun MainScreen() {
    var section: AppSection by remember { mutableStateOf(AppSection.CHAT) }

    Box(modifier = Modifier.fillMaxSize()) {
        AppBackgroundImage()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenTitle(text = "Offka AI")

            // The section body takes all the free space and the navigation capsule always sits at the bottom,
            // on every screen (it used to be placed above the body).
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (section) {
                    AppSection.CHAT -> ChatScreen()
                    AppSection.MODEL -> ModelManagerScreen()
                    AppSection.SETTINGS -> SettingsScreen()
                }
            }

            NavBar(selected = section, onSelect = { section = it })
        }
    }
}

/** Title plate of the app: metal bar in Silver, plain engraved text in Glass. */
@Composable
private fun ScreenTitle(text: String) {
    val silver: Boolean = AppThemeState.theme == UiTheme.SILVER
    if (silver) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .drawBehind { MetalSurface(this, cornerRadiusPx = 10.dp.toPx()) },
            contentAlignment = Alignment.Center,
        ) {
            EngravedText(text = text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            EngravedText(text = text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** One capsule with three sections and hairline separators (the VPN nav bar shape). */
@Composable
private fun NavBar(selected: AppSection, onSelect: (AppSection) -> Unit) {
    val silver: Boolean = AppThemeState.theme == UiTheme.SILVER
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .graphicsLayer(scaleX = 1f, scaleY = 1f)
            .clip(RoundedCornerShape(percent = 50))
            .drawBehind {
                MetalSurface(this, cornerRadiusPx = size.minDimension / 2f)
                val hair: Float = 1.2.dp.toPx()
                val dark = Color(0x55000000)
                val light = Color(0x44FFFFFF)
                for (fraction in floatArrayOf(1f / 3f, 2f / 3f)) {
                    val x: Float = size.width * fraction
                    drawLine(color = dark, start = Offset(x - hair, 6.dp.toPx()), end = Offset(x - hair, size.height - 6.dp.toPx()), strokeWidth = hair)
                    drawLine(color = light, start = Offset(x, 6.dp.toPx()), end = Offset(x, size.height - 6.dp.toPx()), strokeWidth = 0.8.dp.toPx())
                }
            },
    ) {
        AppSection.values().forEach { section ->
            val isSelected: Boolean = section == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable { onSelect(section) },
                contentAlignment = Alignment.Center,
            ) {
                EngravedText(
                    text = section.label,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) OffkaStyle.textColor() else OffkaStyle.textColor().copy(alpha = 0.6f),
                )
            }
        }
    }
}

/** Metal (Silver) or glass (Glass) fill plus the double outline used by every surface. */
private fun MetalSurface(scope: androidx.compose.ui.graphics.drawscope.DrawScope, cornerRadiusPx: Float) {
    val silver: Boolean = AppThemeState.theme == UiTheme.SILVER
    if (silver) {
        scope.drawRect(brush = Brush.linearGradient(OffkaStyle.METAL, start = Offset.Zero, end = Offset(scope.size.width, scope.size.height)))
        scope.drawRect(brush = Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x00FFFFFF), Color(0x22000000))))
    } else {
        scope.drawRect(brush = Brush.linearGradient(OffkaStyle.GLASS_FILL, start = Offset.Zero, end = Offset(scope.size.width, scope.size.height)))
        scope.drawRect(brush = Brush.verticalGradient(OffkaStyle.GLASS_SHADE))
    }
    val inset: Float = 1.5f * scope.density
    scope.drawRect(color = Color.Black.copy(alpha = if (silver) 0.45f else 0.55f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * scope.density))
    scope.drawRect(
        color = if (silver) OffkaStyle.SILVER_BORDER.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.45f),
        topLeft = Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(scope.size.width - 2f * inset, scope.size.height - 2f * inset),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f * scope.density),
    )
}
