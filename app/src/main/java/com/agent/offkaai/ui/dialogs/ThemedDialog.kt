package com.agent.offkaai.ui.dialogs

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agent.offkaai.ui.components.ThemedPanel
import com.agent.offkaai.ui.components.ThemedTitleBar

/** Modal window in the VPN style: a metal/glass plate with an engraved title and a close cross. */
@Composable
fun ThemedDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        ThemedPanel(
            modifier = Modifier.fillMaxWidth(),
            contentPaddingHorizontal = 14.dp,
            contentPaddingVertical = 14.dp,
            content = {
                ThemedTitleBar(title = title, onClose = onDismiss)
                content()
            },
        )
    }
}
