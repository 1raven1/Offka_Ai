package com.agent.offkaai.engine
import androidx.compose.foundation.layout.fillMaxSize

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.agent.offkaai.agent.AgentLog
import com.agent.offkaai.downloader.AppPaths
import com.agent.offkaai.downloader.DownloadStateHolder
import com.agent.offkaai.downloader.DownloadStatus
import com.agent.offkaai.downloader.ModelDownloadService
import com.agent.offkaai.ui.components.EngravedText
import com.agent.offkaai.ui.components.OffkaStyle
import com.agent.offkaai.ui.components.ThemedButton
import com.agent.offkaai.ui.components.ThemedPanel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Model section: pick a model folder, fetch it from the VPS, check the files, load it into the engine. */
@Composable
fun ModelManagerScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var importMessage by remember { mutableStateOf<String?>(null) }
    var importTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val download = DownloadStateHolder.state.collectAsState().value
    val onDevice: List<String> =
        remember(download.downloadedBytes, download.status, importTick) { AppPaths.listModelDirs(context) }
    var selectedDir by remember { mutableStateOf(ModelDownloadService.MODEL_PROFILES.first().localDir) }
    var loadingModel by remember { mutableStateOf(false) }

    // Answer settings (todo.md item 10 Е): how long an answer may be, how much conversation is kept, how creative.
    var maxTokensText by remember { mutableStateOf(GenerationSettings.maxTokens(context).toString()) }
    var contextTokensText by remember { mutableStateOf(GenerationSettings.contextTokens(context).toString()) }
    var temperatureText by remember { mutableStateOf(GenerationSettings.temperature(context).toString()) }
    var settingsMessage by remember { mutableStateOf<String?>(null) }

    // "Обзор": the user picks any folder that holds model weights. Android does not show /data, so the app copies
    // what it needs into its own model folder and selects it.
    val pickModelFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scope.launch(engineErrorHandler()) {
            importMessage = "Копирую выбранную папку в приложение…"
            val result = runCatching { importModelFolder(context, treeUri) }
            importMessage = result.getOrElse { error ->
                AgentLog.w("UI: model import failed - ${error.message ?: error.javaClass.simpleName}")
                "Не удалось скопировать модель: ${error.message ?: error.javaClass.simpleName}"
            }
            if (result.isSuccess) {
                selectedDir = IMPORTED_SUBDIR
                importTick++
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EngravedText(
            text = "Выберите модель и нажмите «Скачать».",
            fontSize = 13.sp,
            color = OffkaStyle.textColor().copy(alpha = 0.8f),
        )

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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(
                text = "Скачать",
                enabled = download.status != DownloadStatus.RUNNING,
                onClick = { startModelSetDownload(context, selectedDir) },
            )
            ThemedButton(
                text = "Отменить",
                enabled = download.status == DownloadStatus.RUNNING,
                onClick = { cancelDownload(context) },
            )
            ThemedButton(
                text = "Обзор",
                enabled = download.status != DownloadStatus.RUNNING && !loadingModel,
                onClick = { pickModelFolder.launch(null) },
            )
        }

        if (download.status == DownloadStatus.RUNNING) {
            ProgressBar(fraction = download.fraction ?: 0f)
            EngravedText(
                text = "Загружено ${formatBytes(download.downloadedBytes)} из ${formatBytesOrUnknown(download.totalBytes)}",
                fontSize = 12.sp,
            )
        }
        if (download.message.isNotEmpty()) {
            EngravedText(text = download.message, fontSize = 12.sp)
        }
        importMessage?.let { EngravedText(text = it, fontSize = 12.sp) }

        ThemedPanel(modifier = Modifier.fillMaxWidth()) {
            EngravedText(text = "Настройки ответов", fontSize = 14.sp)
            SettingField(label = "Максимум токенов в ответе", value = maxTokensText, onChange = { maxTokensText = digitsOnly(it) })
            SettingField(label = "Размер окна контекста (токенов)", value = contextTokensText, onChange = { contextTokensText = digitsOnly(it) })
            SettingField(label = "Температура (0…2)", value = temperatureText, onChange = { temperatureText = numberOnly(it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemedButton(
                    text = "Применить настройки",
                    onClick = {
                        val maxTokens = maxTokensText.toIntOrNull()
                        val contextTokens = contextTokensText.toIntOrNull()
                        val temperature = temperatureText.replace(',', '.').toFloatOrNull()
                        if (maxTokens == null || contextTokens == null || temperature == null) {
                            settingsMessage = "Проверьте числа: токены — целые, температура — от 0 до 2."
                        } else {
                            GenerationSettings.saveMaxTokens(context, maxTokens)
                            GenerationSettings.saveContextTokens(context, contextTokens)
                            GenerationSettings.saveTemperature(context, temperature)
                            GenerationSettings.applyToEngine(context)
                            settingsMessage = "Настройки сохранены: токены $maxTokens, контекст $contextTokens, температура $temperature."
                        }
                    },
                )
            }
            settingsMessage?.let { EngravedText(text = it, fontSize = 12.sp) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemedButton(
                text = "Загрузить в движок",
                enabled = !loadingModel && !LlmEngine.isLoading,
                onClick = {
                    loadingModel = true
                    scope.launch(engineErrorHandler()) {
                        try {
                            loadModel(context, selectedDir)
                        } finally {
                            loadingModel = false
                        }
                    }
                },
            )
            ThemedButton(text = "Выгрузить", enabled = LlmEngine.isModelLoaded, onClick = { LlmEngine.unloadModel() })
        }
        if (loadingModel || LlmEngine.isLoading) {
            EngravedText(text = "Загружаю модель в движок… это может занять около минуты.", fontSize = 12.sp)
        }
        val engineError: String? by LlmEngine.errorFlow.collectAsState()
        engineError?.let {
            EngravedText(text = "Ошибка движка: $it", fontSize = 12.sp, color = OffkaStyle.textColor().copy(alpha = 0.85f))
        }
    }
}

/** Folder name the app uses for a model brought in through "Обзор". */
private const val IMPORTED_SUBDIR = "imported"

private data class Choice(val localDir: String, val vpsSubDir: String, val label: String)

private fun choices(onDevice: List<String>): List<Choice> {
    val known = ModelDownloadService.MODEL_PROFILES.map { Choice(it.localDir, it.vpsSubDir, it.label) }
    val other = onDevice
        .filter { dir -> known.none { it.localDir == dir } && dir != "_stage" && dir != "models" }
        .map { dir -> Choice(dir, "", "Своя модель: $dir") }
    return known + other
}

/** One labelled input line of the answer-settings panel. */
@Composable
private fun SettingField(label: String, value: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        EngravedText(text = label, fontSize = 12.sp, color = OffkaStyle.textColor().copy(alpha = 0.75f))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(color = OffkaStyle.textColor(), fontSize = 14.sp),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { inner() }
            },
        )
    }
}

private fun digitsOnly(text: String): String = text.filter { it.isDigit() }.take(5)

private fun numberOnly(text: String): String = text.filter { it.isDigit() || it == '.' || it == ',' }.take(4)

/** An exception in this worker used to close the app with no message; now it is logged and the button frees up. */
private fun engineErrorHandler(): kotlinx.coroutines.CoroutineExceptionHandler =
    kotlinx.coroutines.CoroutineExceptionHandler { _, error ->
        AgentLog.w("UI: model action failed - ${error.message ?: error.javaClass.simpleName}")
    }

/**
 * Copy what a picked folder (Android document tree) holds into the app's own model folder. The user cannot open
 * /data from Android, so this is how weights that live elsewhere become usable.
 */
private fun importModelFolder(context: Context, treeUri: Uri): String {
    val resolver = context.contentResolver
    val target = AppPaths.privateModelDir(context, IMPORTED_SUBDIR) ?: return "Не удалось создать папку модели в приложении."
    val wanted = (ModelDownloadService.MODEL_FILES + ModelDownloadService.MODEL_IMPORT_EXTRA).toSet()
    var copied = 0
    for (docUri in listTreeDocuments(resolver, treeUri)) {
        val name = documentName(resolver, docUri) ?: continue
        if (!wanted.contains(name)) continue
        runCatching {
            resolver.openInputStream(docUri)?.use { input ->
                File(target, name).outputStream().use { output -> input.copyTo(output, 1 shl 20) }
            }
        }.onSuccess { copied++ }.onFailure { error ->
            AgentLog.w("UI: import of $name failed - ${error.message}")
        }
    }
    val hasEngineFiles = File(target, "llm.mnn").isFile && File(target, "llm.mnn.weight").isFile &&
        (File(target, "config.json").isFile || File(target, "llm_config.json").isFile)
    if (!hasEngineFiles) {
        return "В выбранной папке нет llm.mnn и llm.mnn.weight с config.json — это не готовая модель MNN."
    }
    AgentLog.i("UI: imported $copied model files into ${target.absolutePath}")
    return "Модель скопирована в приложение: ${formatBytes(File(target, "llm.mnn.weight").length())} весов."
}

/** Files of a picked document tree, one level deep so a folder inside the picked folder also works. */
private fun listTreeDocuments(resolver: android.content.ContentResolver, treeUri: Uri): List<Uri> {
    val out = ArrayList<Uri>()
    collectChildren(resolver, treeUri, DocumentsContract.getTreeDocumentId(treeUri), out, 0)
    return out
}

private fun collectChildren(
    resolver: android.content.ContentResolver,
    treeUri: Uri,
    parentDocumentId: String,
    out: ArrayList<Uri>,
    depth: Int,
) {
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
    val cursor = resolver.query(
        childrenUri,
        arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE),
        null, null, null,
    ) ?: return
    cursor.use {
        while (it.moveToNext()) {
            val documentId = it.getString(0) ?: continue
            val mime = it.getString(1)
            if (DocumentsContract.Document.MIME_TYPE_DIR == mime) {
                if (depth < 2) collectChildren(resolver, treeUri, documentId, out, depth + 1)
            } else {
                out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId))
            }
        }
    }
}

private fun documentName(resolver: android.content.ContentResolver, docUri: Uri): String? {
    val cursor = resolver.query(docUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null) ?: return null
    cursor.use { return if (it.moveToFirst()) it.getString(0) else null }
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
    AgentLog.i("UI: «Загрузить в движок» clicked subDir=$subDir")
    val modelDir: File = AppPaths.resolveModelDir(context, subDir) ?: return
    AgentLog.i("UI: resolved model folder ${modelDir.absolutePath}")
    val cacheDir: File? = AppPaths.engineCacheDir(context)
    // OpenCL is not reachable for this app (the linker refuses libOpenCL.so) and asking for it is what made the
    // engine fall over on some phones; the CPU path is the one that works here.
    val loaded = LlmEngine.loadModel(
        modelDir = modelDir,
        cacheDir = cacheDir,
        threads = 4,
        useOpencl = false,
        params = GenerationSettings.params(context),
    )
    if (loaded) {
        GenerationSettings.applyToEngine(context)
    } else {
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

private fun cancelDownload(context: Context) {
    context.startService(ModelDownloadService.stopIntent(context))
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1_048_576L -> "${bytes / 1024L} KB"
    else -> "${bytes / 1_048_576L} MB"
}

private fun formatBytesOrUnknown(bytes: Long): String = if (bytes <= 0L) "unknown" else formatBytes(bytes)
