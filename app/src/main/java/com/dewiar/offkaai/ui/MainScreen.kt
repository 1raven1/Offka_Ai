package com.dewiar.offkaai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

import com.dewiar.offkaai.engine.ModelManagerScreen
import com.dewiar.offkaai.engine.SettingsScreen

private enum class AppSection { CHAT, MODEL, SETTINGS }

/** Root screen: three tabs with simple in-app navigation (no Navigation library yet). */
@Composable
fun MainScreen() {
    val section = remember { mutableStateOf(AppSection.CHAT) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Text(
            text = "Offka AI",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )

        Row(modifier = Modifier.padding(horizontal = 8.dp)) {
            TabButton(title = "Chat", selected = section.value == AppSection.CHAT) {
                section.value = AppSection.CHAT
            }
            TabButton(title = "Model", selected = section.value == AppSection.MODEL) {
                section.value = AppSection.MODEL
            }
            TabButton(title = "Settings", selected = section.value == AppSection.SETTINGS) {
                section.value = AppSection.SETTINGS
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        when (section.value) {
            AppSection.CHAT -> ChatScreen()
            AppSection.MODEL -> ModelManagerScreen()
            AppSection.SETTINGS -> SettingsScreen()
        }
    }
}

@Composable
private fun TabButton(title: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Text(
            text = title,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

