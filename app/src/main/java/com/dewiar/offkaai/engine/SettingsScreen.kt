package com.dewiar.offkaai.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Settings screen: engine defaults plus a shortcut to the accessibility-service switch. */
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val params = GenerationParams()

    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "Android API level: ${Build.VERSION.SDK_INT}")
        Text(text = "ABI in the APK: arm64-v8a only")
        Text(text = "Engine loaded: ${LlmEngine.isModelLoaded}")
        Text(text = "Bridge linked: ${LlmEngine.isBridgeAvailable}")
        Text(text = "Defaults: maxNewTokens=${params.maxNewTokens} temperature=${params.temperature} topP=${params.topP} topK=${params.topK}")

        Button(onClick = { openAccessibilitySettings(context) }) {
            Text(text = "Open accessibility settings")
        }
    }
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
}
