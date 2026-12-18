package com.dewiar.offkaai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.dewiar.offkaai.engine.LlmEngine
import kotlinx.coroutines.launch

private data class ChatMessageUi(val role: String, val text: String)

/** One fenced block or a plain-text run of an assistant/user message. */
private data class TextChunk(val code: Boolean, val text: String)

/** Chat with live token streaming and monospace rendering of ``` fenced blocks. */
@Composable
fun ChatScreen() {
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<ChatMessageUi>() }
    val input = remember { mutableStateOf("") }
    val generating = remember { mutableStateOf(false) }
    val streaming by LlmEngine.streamingAnswer.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = when {
                !LlmEngine.isBridgeAvailable -> "MNN engine is not linked yet (build ml_tools first)"
                !LlmEngine.isModelLoaded -> "Model is not loaded - open the Model tab"
                else -> "Engine ready. Conversation is kept in RAM until 'Clear context'"
            },
            style = MaterialTheme.typography.bodySmall,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages) { message -> MessageBubble(message.role, message.text) }
            if (generating.value) {
                item { MessageBubble("assistant", streaming.ifEmpty { "..." }) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                LlmEngine.resetChat()
                messages.clear()
            }) { Text("Clear context") }
            if (generating.value) {
                OutlinedButton(onClick = { LlmEngine.stopGeneration() }) { Text("Stop") }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input.value,
                onValueChange = { input.value = it },
                label = { Text("Message") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(max = 160.dp),
            )
            Button(
                enabled = !generating.value && LlmEngine.isModelLoaded,
                onClick = {
                    val prompt: String = input.value.trim()
                    if (prompt.isEmpty()) {
                        return@Button
                    }
                    messages.add(ChatMessageUi("user", prompt))
                    input.value = ""
                    generating.value = true
                    scope.launch {
                        val outcome = LlmEngine.generate(prompt)
                        generating.value = false
                        if (outcome.success) {
                            messages.add(ChatMessageUi("assistant", outcome.text))
                        } else {
                            messages.add(ChatMessageUi("error", outcome.error ?: "generation failed"))
                        }
                    }
                },
            ) { Text("Send") }
        }
    }
}

@Composable
private fun MessageBubble(role: String, text: String) {
    val background = when (role) {
        "user" -> MaterialTheme.colorScheme.secondaryContainer
        "error" -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(background, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = role.uppercase(), style = MaterialTheme.typography.labelSmall)
        splitChunks(text).forEach { chunk ->
            if (chunk.code) {
                CodeBlock(chunk.text)
            } else if (chunk.text.isNotBlank()) {
                Text(text = chunk.text.trim(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun CodeBlock(code: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f), RoundedCornerShape(8.dp))
            .padding(10.dp),
    ) {
        Text(
            text = code.trim(),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Splits a message into plain-text and fenced-code chunks. An unterminated fence (mid-stream) is
 * rendered as code so the UI does not flash raw backticks while tokens arrive.
 */
private fun splitChunks(text: String): List<TextChunk> {
    val chunks = mutableListOf<TextChunk>()
    var index = 0

    while (index < text.length) {
        val fenceStart: Int = text.indexOf("```", index)
        if (fenceStart < 0) {
            chunks.add(TextChunk(code = false, text = text.substring(index)))
            break
        }
        if (fenceStart > index) {
            chunks.add(TextChunk(code = false, text = text.substring(index, fenceStart)))
        }

        var contentStart: Int = fenceStart + 3
        val fenceEnd: Int = text.indexOf("```", contentStart)
        if (fenceEnd < 0) {
            chunks.add(TextChunk(code = true, text = text.substring(contentStart)))
            break
        }

        // Drop the language tag of ```kotlin style fences.
        val lineBreak: Int = text.indexOf('\n', contentStart)
        if (lineStartOk(lineBreak, fenceEnd)) {
            contentStart = lineBreak + 1
        }

        chunks.add(TextChunk(code = true, text = text.substring(contentStart, fenceEnd)))
        index = fenceEnd + 3
    }

    return chunks
}

private fun lineStartOk(lineBreak: Int, fenceEnd: Int): Boolean = lineBreak >= 0 && lineBreak < fenceEnd
