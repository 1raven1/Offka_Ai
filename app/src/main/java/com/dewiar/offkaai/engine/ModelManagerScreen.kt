package com.dewiar.offkaai.engine
import com.dewiar.offkaai.ui.dialogs.ThemedDialog
import androidx.compose.foundation.layout.fillMaxSize

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dewiar.offkaai.agent.AgentLog
import com.dewiar.offkaai.downloader.AppPaths
import com.dewiar.offkaai.downloader.DownloadStateHolder
import com.dewiar.offkaai.downloader.DownloadStatus
import com.dewiar.offkaai.downloader.ModelDownloadService
import com.dewiar.offkaai.ui.components.EngravedText
import com.dewiar.offkaai.ui.components.OffkaStyle
import com.dewiar.offkaai.ui.components.ThemedButton
import com.dewiar.offkaai.ui.components.ThemedPanel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Model section: pick a model folder, fetch it from the VPS, check the files, load it into the engine. */
@Composable
fun ModelManagerScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var customUrl by remember { mutableStateOf("") }
    var showMirror by remember { mutableStateOf(false) }
    val download = DownloadStateHolder.state.collectAsState().value
    val onDevice: List<String> = remember(download.downloadedBytes, download.status) { AppPaths.listModelDirs(context) }
    var selectedDir by remember { mutableStateOf(ModelDownloadService.MODEL_PROFILES.first().localDir) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemedPanel(modifier = Modifier.fillMaxWidth()) {
            val modelDir: File? = AppPaths.resolveModelDir(context, selectedDir)
            EngravedText(text = "MNN bridge linked: ${LlmEngine.isBridgeAvailable}", fontSize = 13.sp)
            EngravedText(text = "Model loaded: ${LlmEngine.isModelLoaded}", fontSize = 13.sp)
            val shownPath: String = modelDir?.absolutePath?.let { full ->
                if (full.length <= 46) full else full.substring(0, 12) + "..." + full.takeLast(30)
            } ?: "not found"
            EngravedText(
                text = "Folder on the phone: $shownPath",
                fontSize = 12.sp,
                color = OffkaStyle.textColor().copy(alpha = 0.7f),
            )
            LlmEngine.errorText?.let { EngravedText(text = "Engine error: $it", fontSize = 12.sp) }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices(onDevice).forEach { choice ->
                ThemedButton(
                    text = choice.label,
                    selected = choice.localDir == selectedDir,
                    onClick = { selectedDir = choice.localDir },
                )
            }
        }

        ModelSetChecklist(AppPaths.resolveModelDir(context, selectedDir))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(
                text = "Download from VPS",
                enabled = download.status != DownloadStatus.RUNNING,
                onClick = { startModelSetDownload(context, selectedDir) },
            )
            ThemedButton(text = "Cancel", onClick = { cancelDownload(context) })
        }

        if (download.status == DownloadStatus.RUNNING) {
            ProgressBar(fraction = download.fraction ?: 0f)
            EngravedText(
                text = "Downloaded ${formatBytes(download.downloadedBytes)} of ${formatBytesOrUnknown(download.totalBytes)}",
                fontSize = 12.sp,
            )
        }
        if (download.message.isNotEmpty()) {
            EngravedText(text = download.message, fontSize = 12.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(text = "Single file URL (mirror)", onClick = { showMirror = true })
            ThemedButton(
                text = "Download this file",
                enabled = download.status != DownloadStatus.RUNNING && customUrl.isNotBlank(),
                onClick = { startSingleDownload(context, customUrl, selectedDir) },
            )
        }

        if (showMirror) {
            ThemedDialog(title = "Single file URL (mirror)", onDismiss = { showMirror = false }) {
                EngravedText(
                    text = "Direct link to one model file. It lands in the private app folder.",
                    fontSize = 12.sp,
                    color = OffkaStyle.textColor().copy(alpha = 0.7f),
                )
                ThemedPanel(
                    modifier = Modifier.fillMaxWidth(),
                    contentPaddingHorizontal = 10.dp,
                    contentPaddingVertical = 8.dp,
                ) {
                    BasicTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(color = OffkaStyle.textColor(), fontSize = 14.sp),
                        decorationBox = { inner ->
                            if (customUrl.isEmpty()) {
                                EngravedText(text = "https://host/model.mnn", fontSize = 14.sp, color = OffkaStyle.textColor().copy(alpha = 0.45f))
                            }
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { inner() }
                        },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemedButton(text = "Apply", enabled = customUrl.isNotBlank(), onClick = { showMirror = false })
                    ThemedButton(text = "Cancel", onClick = { customUrl = ""; showMirror = false })
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(text = "Load into engine", onClick = { scope.launch(Dispatchers.IO) { loadModel(context, selectedDir) } })
            ThemedButton(text = "Unload", onClick = { LlmEngine.unloadModel() })
        }
    }
}

private data class Choice(val localDir: String, val vpsSubDir: String, val label: String)

private fun choices(onDevice: List<String>): List<Choice> {
    val known = ModelDownloadService.MODEL_PROFILES.map { Choice(it.localDir, it.vpsSubDir, it.label) }
    val extra = onDevice
        .filter { dir -> known.none { it.localDir == dir } && dir != "_stage" }
        .map { Choice(it, "", "$it (phone)") }
    return known + extra
}

@Composable
private fun ModelSetChecklist(modelDir: File?) {
    ThemedPanel(modifier = Modifier.fillMaxWidth()) {
        ModelDownloadService.MODEL_FILES.forEach { fileName ->
            val file: File? = modelDir?.let { File(it, fileName) }
            val present: Boolean = file != null && file.isFile
            EngravedText(
                text = (if (present) "OK   " else "MISS ") + fileName + "  " +
                    (if (present) formatBytes(file!!.length()) else "missing"),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(androidx.compose.ui.graphics.Color(0x33000000L)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(14.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(OffkaStyle.textColor().copy(alpha = 0.85f)),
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
