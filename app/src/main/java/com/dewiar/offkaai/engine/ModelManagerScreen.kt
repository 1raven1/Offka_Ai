package com.dewiar.offkaai.engine

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dewiar.offkaai.agent.AgentLog
import com.dewiar.offkaai.downloader.AppPaths
import com.dewiar.offkaai.downloader.DownloadStateHolder
import com.dewiar.offkaai.downloader.DownloadStatus
import com.dewiar.offkaai.downloader.ModelDownloadService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Model manager: pick a model folder, download it from the VPS, check the files, load it into the engine. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelManagerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val customUrl = remember { mutableStateOf("") }
    val download = DownloadStateHolder.state.collectAsState().value
    val onDevice = remember(download.status, download.message) { AppPaths.listModelDirs(context) }
    val selectedDir = remember { mutableStateOf(ModelDownloadService.MODEL_PROFILES.first().localDir) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "MNN bridge linked: ${LlmEngine.isBridgeAvailable}")
        Text(text = "Model loaded: ${LlmEngine.isModelLoaded}")
        Text(text = "Device model root: ${AppPaths.DEVICE_MODEL_PATH}")

        Text(text = "Models on this device: ${if (onDevice.isEmpty()) "none yet" else onDevice.joinToString(", ")}",
            style = MaterialTheme.typography.bodySmall)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices(onDevice).forEach { choice ->
                if (choice.localDir == selectedDir.value) {
                    Button(onClick = { selectedDir.value = choice.localDir }) { Text(choice.label) }
                } else {
                    OutlinedButton(onClick = { selectedDir.value = choice.localDir }) { Text(choice.label) }
                }
            }
        }

        val modelDir: File? = AppPaths.resolveModelDir(context, selectedDir.value)
        Text(text = "Using folder: ${modelDir?.absolutePath ?: "unavailable"}", style = MaterialTheme.typography.bodySmall)
        ModelSetChecklist(modelDir)

        Button(
            onClick = { startModelSetDownload(context, selectedDir.value) },
            enabled = download.status != DownloadStatus.RUNNING,
        ) { Text("Download '${selectedDir.value}' from VPS") }

        OutlinedButton(onClick = { cancelDownload(context) }) { Text("Cancel download") }

        if (download.status == DownloadStatus.RUNNING) {
            LinearProgressIndicator(progress = { download.fraction ?: 0f }, modifier = Modifier.fillMaxWidth())
            Text(text = "Downloaded ${formatBytes(download.downloadedBytes)} of ${formatBytesOrUnknown(download.totalBytes)}")
        }
        if (download.message.isNotEmpty()) {
            Text(text = download.message, style = MaterialTheme.typography.bodySmall)
        }

        OutlinedTextField(
            value = customUrl.value,
            onValueChange = { customUrl.value = it },
            label = { Text("Single file URL (mirror)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { startSingleDownload(context, customUrl.value, selectedDir.value) },
            enabled = download.status != DownloadStatus.RUNNING && customUrl.value.isNotBlank(),
        ) { Text("Download this file") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { scope.launch(Dispatchers.IO) { loadModel(context, selectedDir.value) } }) {
                Text("Load into engine")
            }
            OutlinedButton(onClick = { LlmEngine.unloadModel() }) { Text("Unload") }
        }
        if (LlmEngine.errorText != null) {
            Text(text = "Engine error: ${LlmEngine.errorText}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Known VPS models plus whatever folders already exist on the phone. */
private data class Choice(val localDir: String, val vpsSubDir: String, val label: String)

private fun choices(onDevice: List<String>): List<Choice> {
    val known = ModelDownloadService.MODEL_PROFILES.map { Choice(it.localDir, it.vpsSubDir, it.label) }
    val extra = onDevice
        .filter { dir -> known.none { it.localDir == dir } && dir != "_stage" }
        .map { Choice(it, "", "$it (on device)") }
    return known + extra
}

@Composable
private fun ModelSetChecklist(modelDir: File?) {
    ModelDownloadService.MODEL_FILES.forEach { fileName ->
        val file: File? = modelDir?.let { File(it, fileName) }
        val present: Boolean = file != null && file.isFile
        Text(
            text = (if (present) "OK   " else "MISS ") + fileName + "  " +
                (if (present) formatBytes(file!!.length()) else "missing"),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun loadModel(context: Context, subDir: String) {
    AgentLog.i("UI: Load into engine clicked subDir=$subDir")
    val modelDir: File = AppPaths.resolveModelDir(context, subDir) ?: return
    AgentLog.i("UI: resolved model folder ${modelDir.absolutePath}")
    val cacheDir: File? = AppPaths.engineCacheDir(context)
    val loaded = LlmEngine.loadModel(modelDir = modelDir, cacheDir = cacheDir, threads = 4, useOpencl = true)
    if (!loaded) {
        AgentLog.w("UI: load failed - ${LlmEngine.errorText ?: "unknown error"}")
    }
}

private fun startModelSetDownload(context: Context, subDir: String) {
    val profile = ModelDownloadService.MODEL_PROFILES.firstOrNull { it.localDir == subDir }
    val vpsSubDir = profile?.vpsSubDir ?: ModelDownloadService.MODEL_SUBDIR
    AgentLog.i("UI: download requested subDir=$subDir vpsSubDir=$vpsSubDir")
    context.startForegroundService(
        ModelDownloadService.startSetIntent(
            context,
            ModelDownloadService.modelSetUrls(ModelDownloadService.MODEL_BASE_URL, vpsSubDir),
            subDir,
        ),
    )
}

private fun startSingleDownload(context: Context, url: String, subDir: String) {
    context.startForegroundService(ModelDownloadService.startIntent(context, url, null, subDir))
}

private fun cancelDownload(context: Context) {
    context.startService(ModelDownloadService.stopIntent(context))
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1_048_576L -> "${bytes / 1024L} KB"
    else -> "${bytes / 1_048_576L} MB"
}

private fun formatBytesOrUnknown(bytes: Long): String = if (bytes <= 0L) "unknown" else formatBytes(bytes)
