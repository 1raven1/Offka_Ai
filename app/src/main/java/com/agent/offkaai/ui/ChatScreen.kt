package com.agent.offkaai.ui
import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agent.offkaai.engine.LlmEngine
import com.agent.offkaai.ui.components.EngravedText
import com.agent.offkaai.ui.components.OffkaStyle
import com.agent.offkaai.ui.components.ThemedButton
import com.agent.offkaai.ui.components.ThemedPanel
import kotlinx.coroutines.launch

private data class ChatMessageUi(val role: String, val text: String)

/** One fenced block or a plain-text run of a message. */
private data class TextChunk(val code: Boolean, val text: String)

/** Chat with streaming answers, drawn on the Silver/Glass surfaces of the app theme. */
@Composable
fun ChatScreen() {
    val scope = rememberCoroutineScope()
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val messages = remember { mutableStateListOf<ChatMessageUi>() }
    var input by remember { mutableStateOf("") }
    var generating by remember { mutableStateOf(false) }
    val streaming: String = LlmEngine.streamingAnswer.collectAsState().value

    Column(
        modifier = Modifier
            .fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EngravedText(
            text = when {
                !LlmEngine.isBridgeAvailable -> "Мост MNN не подключён — сначала соберите libMNN.so"
                !LlmEngine.isModelLoaded -> "Модель не загружена — откройте раздел «Модели»"
                else -> "Движок готов. История чата хранится в памяти до кнопки «Очистить»"
            },
            fontSize = 12.sp,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            reverseLayout = true,
        ) {
            if (generating) {
                item { MessageBubble("model", streaming.ifEmpty { "..." }) }
            }
            items(messages.reversed()) { message -> MessageBubble(message.role, message.text) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(text = "Очистить", onClick = {
                LlmEngine.resetChat()
                messages.clear()
            })
            if (generating) {
                ThemedButton(text = "Стоп", onClick = { LlmEngine.stopGeneration() })
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemedPanel(modifier = Modifier.weight(1f)) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp),
                    textStyle = TextStyle(
                        color = OffkaStyle.textColor(),
                        fontSize = 15.sp,
                    ),
                    decorationBox = { inner ->
                        if (input.isEmpty()) {
                            EngravedText(text = "Спросите модель…", fontSize = 15.sp, color = OffkaStyle.textColor().copy(alpha = 0.45f))
                        }
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { inner() }
                    },
                )
            }
            ThemedButton(
                text = "Отправить",
                enabled = !generating && LlmEngine.isModelLoaded,
                onClick = {
                    val prompt: String = input.trim()
                    if (prompt.isEmpty()) {
                        return@ThemedButton
                    }
                    messages.add(ChatMessageUi("you", prompt))
                    input = ""
                    generating = true
                    scope.launch {
                        val outcome = LlmEngine.generate(
                            prompt,
                            com.agent.offkaai.engine.GenerationSettings.params(appContext),
                        )
                        generating = false
                        if (outcome.success) {
                            messages.add(ChatMessageUi("model", outcome.text))
                        } else {
                            messages.add(ChatMessageUi("error", outcome.error ?: "генерация не удалась"))
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun MessageBubble(role: String, text: String) {
    ThemedPanel(modifier = Modifier.fillMaxWidth()) {
        EngravedText(
            text = roleLabel(role).uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (role == "error") OffkaStyle.textColor().copy(alpha = 0.9f) else OffkaStyle.textColor().copy(alpha = 0.55f),
        )
        splitChunks(text).forEach { chunk ->
            if (chunk.code) {
                CodeBlock(chunk.text)
            } else if (chunk.text.isNotBlank()) {
                EngravedText(text = chunk.text.trim(), fontSize = 14.sp, fontWeight = FontWeight.Normal)
            }
        }
    }
}

/** Captions above a bubble are shown in Russian; the internal role keys ("you", "model", "error") stay as they are. */
private fun roleLabel(role: String): String = when (role) {
    "you" -> "вы"
    "model" -> "модель"
    else -> "ошибка"
}

@Composable
private fun CodeBlock(code: String) {
    ThemedPanel(modifier = Modifier.fillMaxWidth()) {
        androidx.compose.material3.Text(
            text = code.trim(),
            color = OffkaStyle.textColor(),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
        )
    }
}

/** Splits a message into plain-text and fenced-code chunks (an unterminated fence counts as code). */
private fun splitChunks(text: String): List<TextChunk> {
    val chunks = ArrayList<TextChunk>()
    var index = 0

    while (index < text.length) {
        val fenceStart: Int = text.indexOf("```", index)
        if (fenceStart < 0) {
            chunks.add(TextChunk(code = false, text = text.substring(index)))
            break
        }
        if (fenceStart > index) {
            chunks.add(TextChunk(code = false, text = text.substring(index, fenceEndSafe(fenceStart))))
        }

        var contentStart: Int = fenceStart + 3
        val fenceEnd: Int = text.indexOf("```", contentStart)
        if (fenceEnd < 0) {
            chunks.add(TextChunk(code = true, text = text.substring(contentStart)))
            break
        }

        // Drop the language tag of a ```kotlin style fence.
        val lineBreak: Int = text.indexOf('\n', contentStart)
        if (lineBreak in contentStart until fenceEnd) {
            contentStart = lineBreak + 1
        }

        chunks.add(TextChunk(code = true, text = text.substring(contentStart, fenceEnd)))
        index = fenceEnd + 3
    }

    return chunks
}

private fun fenceEndSafe(fenceStart: Int): Int = fenceStart
