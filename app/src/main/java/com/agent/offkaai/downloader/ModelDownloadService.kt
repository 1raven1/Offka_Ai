package com.agent.offkaai.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.agent.offkaai.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Foreground service (type=dataSync) that pulls model files from the VPS.
 * Progress goes into [DownloadStateHolder] so any Compose screen can render a progress bar.
 */
class ModelDownloadService : Service() {

    /** A crash in this scope used to take the whole app down; now it is logged and reported as a failed download. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, error ->
            val reason = error.message ?: error.javaClass.simpleName
            android.util.Log.w("OffkaAi", "download service crashed: $reason")
            DownloadStateHolder.update { it.copy(status = DownloadStatus.FAILED, message = "Сбой загрузки: $reason") }
        },
    )
    private var downloadJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val subDir = intent?.getStringExtra(EXTRA_TARGET_SUBDIR).orEmpty()
        when (intent?.action) {
            ACTION_START -> beginDownload(
                url = intent.getStringExtra(EXTRA_URL).orEmpty(),
                sha256 = intent.getStringExtra(EXTRA_SHA256),
                subDir = subDir,
            )
            ACTION_START_SET -> beginDownloadSet(
                urls = intent.getStringArrayExtra(EXTRA_URLS)?.toList() ?: emptyList(),
                subDir = subDir,
            )
            ACTION_STOP -> cancelDownload()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun beginDownload(url: String, sha256: String?, subDir: String = "") {
        if (url.isBlank()) return

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Preparing download", 0f),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        cancelDownload()

        val modelsDir = AppPaths.privateModelDir(this, subDir) ?: AppPaths.modelsDir(this, subDir)
        if (modelsDir == null) {
            DownloadStateHolder.update { state ->
                state.copy(status = DownloadStatus.FAILED, message = "External storage is unavailable")
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            return
        }

        downloadJob = scope.launch {
            val result = ModelDownloader().download(
                url = url,
                targetDir = modelsDir,
                expectedSha256 = sha256,
                onProgress = { state ->
                    DownloadStateHolder.set(state)
                    notifyProgress(state)
                },
            )

            when (result) {
                is DownloadResult.Success -> DownloadStateHolder.update { old ->
                    old.copy(
                        status = DownloadStatus.DONE,
                        fileName = result.file.name,
                        message = "OK sha256=${result.sha256.take(12)}",
                    )
                }
                is DownloadResult.Failed -> DownloadStateHolder.update { state ->
                    state.copy(status = DownloadStatus.FAILED, message = result.reason)
                }
            }

            ServiceCompat.stopForeground(this@ModelDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun beginDownloadSet(urls: List<String>, subDir: String = "") {
        if (urls.isEmpty()) {
            return
        }

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification("Model set: ${urls.size} files", 0f),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        cancelDownload()

        val modelsDir = AppPaths.privateModelDir(this, subDir) ?: AppPaths.modelsDir(this, subDir)
        if (modelsDir == null) {
            DownloadStateHolder.update { state -> state.copy(status = DownloadStatus.FAILED, message = "External storage is unavailable") }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            return
        }

        downloadJob = scope.launch {
            val result = ModelDownloader().downloadSet(
                urls = urls,
                targetDir = modelsDir,
                onProgress = { state ->
                    DownloadStateHolder.update { state }
                    notifyProgress(state)
                },
            )

            when (result) {
                is DownloadResult.Success -> DownloadStateHolder.update { state ->
                    state.copy(
                        status = DownloadStatus.DONE,
                        message = "Модель загружена полностью (sha256 ${result.sha256.take(12)}…)",
                    )
                }
                is DownloadResult.Failed -> DownloadStateHolder.update { state ->
                    state.copy(status = DownloadStatus.FAILED, message = result.reason)
                }
            }

            ServiceCompat.stopForeground(this@ModelDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        // A stopped run left half-written "<name>.part" files behind, and the next attempt resumed from them and
        // reported a wrong hash; leftovers are dropped here.
        runCatching {
            listOfNotNull(AppPaths.privateModelDir(this, ""), AppPaths.modelsDir(this, "")).forEach { dir ->
                dir.listFiles()?.forEach { file -> if (file.name.endsWith(".part")) file.delete() }
            }
        }
        DownloadStateHolder.update { state -> state.copy(status = DownloadStatus.CANCELLED, message = "Загрузка остановлена") }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun notifyProgress(state: DownloadState) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(state.message, state.fraction))
    }

    private fun buildNotification(text: String, progress: Float?): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
        if (progress != null) {
            builder.setProgress(100, (progress * 100f).toInt(), false)
        }
        return builder.build()
    }

    private fun createChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Model download", NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onDestroy() {
        cancelDownload()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "offka_model_download"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START: String = "com.agent.offkaai.action.START_MODEL_DOWNLOAD"
        const val ACTION_START_SET: String = "com.agent.offkaai.action.START_MODEL_DOWNLOAD_SET"
        const val ACTION_STOP: String = "com.agent.offkaai.action.STOP_MODEL_DOWNLOAD"
        const val EXTRA_URL: String = "extra_url"
        const val EXTRA_URLS: String = "extra_urls"
        const val EXTRA_SHA256: String = "extra_sha256"

        /** Folder inside files/ where the downloaded set is stored (empty = legacy files/models). */
        const val EXTRA_TARGET_SUBDIR: String = "extra_target_subdir"

        /** VPS endpoint that serves /var/www/offka_models (nginx server_name offagent.online; the bare IP has no vhost). */
        const val MODEL_BASE_URL: String = "https://offagent.online/models/"

        /** Model folder on the VPS: several models live side by side under /models/<MODEL_SUBDIR>. */
        const val MODEL_SUBDIR: String = "qwen25-coder-15b"

        /** A downloadable model: local folder name + its subfolder on the VPS. */
        data class ModelProfile(
            val localDir: String,
            val vpsSubDir: String,
            val label: String,
        )

        val MODEL_PROFILES: List<ModelProfile> = listOf(
            ModelProfile("models15b", "qwen25-coder-15b", "Qwen2.5-Coder 1.5B (Быстрая)"),
            ModelProfile("models7b", "qwen25-coder-7b", "Qwen2.5-Coder 7B (Умная, но медленная)"),
        )

        /** File set of an MNN LLM package (what llmexport.py / taobao-mnn exports). */
        val MODEL_FILES: List<String> = listOf(
            "config.json",
            "llm.mnn",
            "llm.mnn.weight",
            "tokenizer.mtok",
        )

        // The engine reads llm_config.json next to config.json and needs the embedding tensor as a separate file:
        // without embeddings_bf16.bin Llm::load() fails with "Cannot read model resource". Packages that do not
        // publish that file (the official 1.5B one) have to be re-exported before they can load on the phone.
        val MODEL_EXTRA_FILES: Map<String, List<String>> = mapOf(
            "qwen25-coder-7b" to listOf("embeddings_bf16.bin", "llm_config.json"),
            "qwen25-coder-15b" to listOf("llm_config.json"),
        )

        /** Extra files worth copying when the user imports a folder by hand. */
        val MODEL_IMPORT_EXTRA: List<String> = listOf("embeddings_bf16.bin", "llm_config.json")

        fun modelSetUrls(baseUrl: String = MODEL_BASE_URL, subDir: String = MODEL_SUBDIR): List<String> {
            val head = baseUrl.trimEnd('/')
            val names = MODEL_FILES + (MODEL_EXTRA_FILES[subDir] ?: emptyList())
            return names.map { if (subDir.isEmpty()) "$head/$it" else "$head/$subDir/$it" }
        }

        fun startSetIntent(context: Context, urls: List<String>, targetSubDir: String = ""): Intent {
            return Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_START_SET
                putExtra(EXTRA_URLS, urls.toTypedArray())
                putExtra(EXTRA_TARGET_SUBDIR, targetSubDir)
            }
        }

        fun startIntent(context: Context, url: String, sha256: String?, targetSubDir: String = ""): Intent {
            return Intent(context, ModelDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_SHA256, sha256)
                putExtra(EXTRA_TARGET_SUBDIR, targetSubDir)
            }
        }

        fun stopIntent(context: Context): Intent =
            Intent(context, ModelDownloadService::class.java).apply { action = ACTION_STOP }
    }
}
