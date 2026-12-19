package com.agent.offkaai.ui.dialogs
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.agent.offkaai.ui.components.EngravedText
import com.agent.offkaai.ui.components.OffkaStyle
import com.agent.offkaai.ui.components.ThemedButton

private val HUE_STOPS = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000),
)

/** HSV colour picker used for the app text colour ("custom colour"). */
@Composable
fun ColorPickerDialog(
    initialArgb: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initialArgb, it) } }
    val hue = remember { mutableFloatStateOf(hsv[0]) }
    val sat = remember { mutableFloatStateOf(hsv[1]) }
    val value = remember { mutableFloatStateOf(hsv[2]) }
    val picked = remember { mutableIntStateOf(android.graphics.Color.HSVToColor(hsv)) }

    fun sync() {
        hsv[0] = hue.floatValue
        hsv[1] = sat.floatValue
        hsv[2] = value.floatValue
        picked.intValue = android.graphics.Color.HSVToColor(hsv)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .drawBehindBackground()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EngravedText(text = "Цвет текста", fontSize = 16.sp)
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .fillMaxWidth(0.35f)
                        .clip(RoundedCornerShape(8.dp))
                        .drawBehind { drawRect(color = argbColor(picked.intValue)) },
                ) {}
            }

            // Saturation / value square.
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .pointerInput(hue.floatValue) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun applyAt(offset: Offset) {
                                sat.floatValue = (offset.x / size.width).coerceIn(0f, 1f)
                                value.floatValue = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                                sync()
                            }
                            applyAt(down.position)
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                                applyAt(event.changes.first().position)
                            }
                        }
                    },
            ) {
                val hueColor = argbColor(android.graphics.Color.HSVToColor(floatArrayOf(hue.floatValue, 1f, 1f)))
                drawRect(brush = Brush.linearGradient(listOf(Color.White, hueColor), start = Offset.Zero, end = Offset(size.width, 0f)))
                drawRect(brush = Brush.verticalGradient(listOf(Color(0x00FFFFFF), Color(0xFFFFFFFF)), startY = 0f, endY = size.height))
                drawCircle(
                    color = Color.White,
                    radius = 8.dp.toPx(),
                    center = Offset(sat.floatValue * size.width, (1f - value.floatValue) * size.height),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            // Hue slider.
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun applyAt(x: Float) {
                                hue.floatValue = (x / size.width).coerceIn(0f, 1f) * 360f
                                sync()
                            }
                            applyAt(down.position.x)
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                                applyAt(event.changes.first().position.x)
                            }
                        }
                    },
            ) {
                drawRect(brush = Brush.horizontalGradient(HUE_STOPS))
                val x = (hue.floatValue / 360f) * size.width
                drawLine(
                    color = Color.White,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // "Apply" used to report the colour but left the dialog open, so its effect stayed hidden behind it.
                ThemedButton(
                    text = "Применить",
                    onClick = {
                        onPick(picked.intValue)
                        onDismiss()
                    },
                )
                ThemedButton(text = "Отмена", onClick = onDismiss)
            }
        }
    }
}

/** Metal/glass fill of a dialog body, shared with the other themed surfaces. */
@Composable
private fun Modifier.drawBehindBackground(): Modifier {
    val silver = com.agent.offkaai.ui.theme.AppThemeState.theme == com.agent.offkaai.ui.theme.UiTheme.SILVER
    return this.drawBehind {
        if (silver) {
            drawRect(brush = Brush.linearGradient(OffkaStyle.METAL))
            drawRect(brush = Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x00FFFFFF), Color(0x22000000))))
        } else {
            drawRect(brush = Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF), Color(0x59000000))))
        }
        drawRect(color = OffkaStyle.SILVER_BORDER.copy(alpha = if (silver) 0.7f else 0.22f), style = Stroke(width = 1.dp.toPx()))
    }
}

/** ARGB Int (as java/Android colours use it) to a Compose colour. */
private fun argbColor(argb: Int): Color = Color((argb.toLong() and 0xFFFFFFFFL))
