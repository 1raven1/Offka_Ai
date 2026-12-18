package com.dewiar.offkaai.downloader

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class DownloadStatus { IDLE, RUNNING, DONE, FAILED, CANCELLED }

/** Single source of truth for the download UI (progress bar + status text). */
data class DownloadState(
    val status: DownloadStatus = DownloadStatus.IDLE,
    val url: String = "",
    val fileName: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val message: String = "",
) {
    /** null when the server did not report Content-Length. */
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
}

/** Download state shared between [ModelDownloadService] and the Compose screens. */
object DownloadStateHolder {
    private val flow = MutableStateFlow(DownloadState())

    val state: StateFlow<DownloadState> = flow

    fun update(transform: (DownloadState) -> DownloadState) {
        flow.value = transform(flow.value)
    }

    /** Replace the whole state (used by the service when a download step finishes). */
    fun set(state: DownloadState) {
        flow.value = state
    }
}
