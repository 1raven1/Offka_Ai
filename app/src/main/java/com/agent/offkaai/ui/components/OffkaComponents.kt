package com.agent.offkaai.ui.components
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.CornerRadius

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agent.offkaai.ui.theme.AppThemeState
import com.agent.offkaai.ui.theme.UiTheme

/** Metal palette of the "Silver" theme (same values as in the VPN app). */
object OffkaStyle {
    val METAL = listOf(
        Color(0xFF7C828C),
        Color(0xFFD7DCE3),
        Color(0xFFF6F8FA),
        Color(0xFFAEB4BD),
        Color(0xFF868C96),
    )
    val SILVER_BORDER = Color(0xFFE9EDF2)
    val GLASS_FILL = listOf(
        Color(0x44FFFFFF),
        Color(0x22FFFFFF),
        Color(0x11FFFFFF),
        Color(0x22FFFFFF),
        Color(0x33000000),
    )
    val GLASS_SHADE = listOf(Color(0x66FFFFFF), Color(0x00FFFFFF), Color(0x33000000))

    /** Everything is drawn as an outline instead of a shadow, so text stays readable on any wallpaper. */
    fun textColor(): Color = AppThemeState.fontColor
}

/** Text with a dark and a light offset copy: the "engraved" look used across the VPN app. */
@Composable
fun EngravedText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    color: Color = OffkaStyle.textColor(),
    fontWeight: FontWeight = FontWeight.Medium,
    maxLines: Int = Int.MAX_VALUE,
) {
    Box(modifier = modifier) {
        Text(
            text = text,
            color = Color.Black.copy(alpha = 0.85f),
            fontSize = fontSize,
            fontWeight = fontWeight,
            maxLines = maxLines,
            modifier = Modifier.offset(x = 1.dp, y = 1.dp).clearAndSetSemantics { },
        )
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.75f),
            fontSize = fontSize,
            fontWeight = fontWeight,
            maxLines = maxLines,
            modifier = Modifier.offset(x = (-1).dp, y = (-1).dp).clearAndSetSemantics { },
        )
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            maxLines = maxLines,
        )
    }
}

/** Pill button: metal capsule (Silver) or glass capsule (Glass), pressed with a short squash. */
@Composable
fun ThemedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    fontSize: TextUnit = 14.sp,
) {
    val glass: Boolean = AppThemeState.theme == UiTheme.GLASS
    val shape = RoundedCornerShape(percent = 50)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 280f),
        label = "buttonScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(shape)
            .drawBehind {
                val radius: Float = size.minDimension / 2f
                if (glass) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(OffkaStyle.GLASS_FILL),
                        cornerRadius = CornerRadius(radius),
                    )
                    drawOval(
                        color = Color.White.copy(alpha = 0.28f),
                        topLeft = Offset(size.width * 0.12f, 0f),
                        size = Size(size.width * 0.76f, size.height * 0.45f),
                    )
                } else {
                    drawRoundRect(
                        brush = Brush.linearGradient(OffkaStyle.METAL, start = Offset.Zero, end = Offset(size.width, size.height)),
                        cornerRadius = CornerRadius(radius),
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x00FFFFFF), Color(0x22000000))),
                        cornerRadius = CornerRadius(radius),
                    )
                }
                if (selected) {
                    drawRoundRect(
                        color = OffkaStyle.textColor().copy(alpha = 0.35f),
                        topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                        cornerRadius = CornerRadius(radius),
                    )
                }
                // Dark contour outside, light hairline inside.
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (glass) 0.55f else 0.45f),
                    style = Stroke(width = (if (glass) 2.5f else 2f).dp.toPx(), cap = StrokeCap.Round),
                    cornerRadius = CornerRadius(radius),
                )
                drawRoundRect(
                    color = if (glass) Color.White.copy(alpha = 0.55f) else OffkaStyle.SILVER_BORDER.copy(alpha = 0.8f),
                    topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                    size = Size(size.width - 3.dp.toPx(), size.height - 3.dp.toPx()),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = OffkaStyle.textColor().copy(alpha = if (enabled) 1f else 0.35f),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.06.sp,
        )
    }
}

/** Flat panel used for lists and readouts: translucent plate with a hairline border. */
@Composable
fun ThemedPanel(
    modifier: Modifier = Modifier,
    contentPaddingHorizontal: Dp = 12.dp,
    contentPaddingVertical: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass: Boolean = AppThemeState.theme == UiTheme.GLASS
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                drawRoundRect(
                    color = if (glass) Color(0x33FFFFFF) else Color(0xCCF2F5F8),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Color(0x44FFFFFF), Color(0x00FFFFFF), Color(0x22000000))),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                )
                drawRoundRect(
                    color = if (glass) Color.White.copy(alpha = 0.35f) else OffkaStyle.SILVER_BORDER.copy(alpha = 0.8f),
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius(15.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical),
    ) { content() }
}

/** Title plate of a screen or dialog (Silver: metal plate, Glass: engraved text only). */
@Composable
fun ThemedTitleBar(
    title: String,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 18.sp,
) {
    val glass: Boolean = AppThemeState.theme == UiTheme.GLASS
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (glass) {
            EngravedText(
                text = title,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .drawBehind {
                        drawRoundRect(
                            brush = Brush.linearGradient(OffkaStyle.METAL, start = Offset.Zero, end = Offset(size.width, size.height)),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                        )
                        drawRoundRect(
                            color = OffkaStyle.SILVER_BORDER.copy(alpha = 0.7f),
                            topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                            size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                            cornerRadius = CornerRadius(7.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                EngravedText(text = title, fontSize = fontSize, fontWeight = FontWeight.Bold)
            }
        }
        if (onClose != null) {
            CloseButton(onClick = onClose)
        }
    }
}

/** Small round "X" button of dialogs. */
@Composable
fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .widthIn(min = 40.dp)
            .clip(shape)
            .drawBehind {
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.35f),
                    cornerRadius = CornerRadius(size.minDimension / 2f),
                )
                drawRoundRect(
                    color = OffkaStyle.SILVER_BORDER.copy(alpha = 0.7f),
                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                    size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius((size.minDimension - 2.dp.toPx()) / 2f),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            .clickable(onClick = onClick)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "×", color = OffkaStyle.textColor(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

/** Row of pill buttons that stays inside the screen width. */
@Composable
fun ThemedButtonRow(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
    content: @Composable () -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = horizontalArrangement) { content() }
}

/** Column with fixed gaps, themed spacing of a screen body. */
@Composable
fun ThemedColumn(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.foundation.layout.Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = spacing) { content() }
}
