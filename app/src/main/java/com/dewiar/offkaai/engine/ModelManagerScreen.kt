package com.dewiar.offkaai.engine

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dewiar.offkaai.downloader.AppPaths
import com.dewiar.offkaai.downloader.DownloadStateHolder
import com.dewiar.offkaai.downloader.DownloadStatus
import com.dewiar.offkaai.downloader.ModelDownloadService
import java.io.File

/** Model manager: model file list + VPS download with progress. */
@Composable
fun ModelManagerScreen() {
    val context = LocalContext.current
    val urlField = remember { mutableStateOf("") }
    val sha256Field = remember { mutableStateOf("") }
    val download = DownloadStateHolder.state.collectAsState().value

    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(text = "Engine available: ${LlmBridge.engineAvailable}")
        Text(text = "Loaded model dir: ${LlmBridge.activeModelDir ?: "none"}")
        Text(text = "Device folder: ${AppPaths.DEVICE_MODEL_PATH}")

        OutlinedTextField(
            value = urlField.value,
            onValueChange = { urlField.value = it },
            label = { Text("Model URL on the VPS") },
            modifier = Modifier.fillMaxWidth(),
        )

        Button(onClick = { startDownload(context, urlField.value, sha256Field.value) }) { Text(text = "Start download") }
        OutlinedButton(onClick = { cancelDownload(context) }) { Text(text = "Cancel download") }

        if (download.status == DownloadStatus.RUNNING) {
            LinearProgressIndicator(progress = { download.fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
        }
        Text(text = if (download.message.isEmpty()) "No active download" else download.message)

        ModelFileList(dir = AppPaths.modelsDir(context))

        Button(onClick = { LlmBridge.loadModel(AppPaths.modelsDir(context)?.absolutePath ?: "") }) {
            Text(text = "Load model into engine")
        }
    }
}

@Composable
private fun ModelFileList(dir: File?) {
    val modelFiles: List<File> = if (dir == null || !dir.exists()) emptyList() else dir.listFiles()?.toList() ?: emptyList()
    if (modelFiles.isEmpty()) {
        Text(text = "Model folder is empty")
    } else {
        modelFiles.forEach { file -> Text(text = "${file.name}  ${formatBytes(file.length())}") }
    }
}

private fun cancelDownload(context: Context) {
    context.startService(ModelDownloadService.stopIntent(context))
}

private fun startDownload(context: Context, url: String, sha256: String) {
    if (url.isBlank()) return
    context.startForegroundService(ModelDownloadService.startIntent(context, url, sha256.ifBlank { null }))
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1_048_576L -> "${bytes / 1024L} KB"
    else -> "${bytes / 1_048_576L} MB"
}
