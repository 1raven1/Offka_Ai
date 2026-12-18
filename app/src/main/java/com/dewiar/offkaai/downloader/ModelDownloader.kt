package com.dewiar.offkaai.downloader

import java.io.File
import kotlin.coroutines.coroutineContext
import java.math.BigInteger
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Outcome of one model download. */
sealed class DownloadResult {
    data class Success(val file: File, val sha256: String) : DownloadResult()
    data class Failed(val reason: String) : DownloadResult()
}

/**
 * Downloads one model file from the VPS into [AppPaths.modelsDir].
 * Bytes go to "<name>.part" first; the file is renamed only after the SHA-256 check passes.
 */
class ModelDownloader {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun download(
        url: String,
        targetDir: File,
        expectedSha256: String? = null,
        onProgress: (DownloadState) -> Unit,
    ): DownloadResult {
        val name: String = fileNameOf(url)
        val partFile: File = File(targetDir, "$name.part")

        return withContext(Dispatchers.IO) {
            var failure: String = ""
            var writtenBytes: Long = 0L
            var totalBytes: Long = -1L

            // A folder created by adb/shell is not writable for the app; report it instead of crashing.
            if (!targetDir.isDirectory || !targetDir.canWrite()) {
                return@withContext DownloadResult.Failed("no write access to ${targetDir.absolutePath}")
            }

            val resumeFrom: Long = if (partFile.exists()) partFile.length() else 0L
            val requestBuilder = Request.Builder().url(url)
            if (resumeFrom > 0L) {
                requestBuilder.header("Range", "bytes=$resumeFrom-")
            }
            val response = client.newCall(requestBuilder.build()).execute()
            try {
                val body = response.body
                if (!response.isSuccessful) {
                    failure = "HTTP ${response.code} for $url"
                } else if (body == null) {
                    failure = "no response body"
                } else {
                    // A server that honours Range answers 206, then the .part file is continued.
                    val resumed: Boolean = response.code == 206 && resumeFrom > 0L
                    val startFrom: Long = if (resumed) resumeFrom else 0L
                    totalBytes = if (resumed) startFrom + body.contentLength() else body.contentLength()
                    writtenBytes = startFrom
                    val input = body.byteStream()
                    try {
                        val output = java.io.FileOutputStream(partFile, resumed)
                        try {
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read: Int = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                writtenBytes += read
                                onProgress(buildState(url, name, writtenBytes, totalBytes, DownloadStatus.RUNNING))
                            }
                        } finally {
                            output.close()
                        }
                    } catch (e: java.io.IOException) {
                        failure = "write error in ${targetDir.absolutePath}: ${e.message}"
                    } finally {
                        input.close()
                    }
                }
            } finally {
                response.close()
            }

            if (failure.isNotEmpty()) {
                return@withContext DownloadResult.Failed(failure)
            }

            val sha256: String = sha256Of(partFile)
            if (!expectedSha256.isNullOrBlank() && !sha256.equals(expectedSha256.trim(), ignoreCase = true)) {
                partFile.delete()
                return@withContext DownloadResult.Failed("SHA-256 mismatch, file rejected")
            }

            val savedFile: File = File(targetDir, name)
            if (savedFile.exists()) savedFile.delete()
            if (!partFile.renameTo(savedFile)) {
                return@withContext DownloadResult.Failed("cannot rename ${partFile.name}")
            }

            onProgress(buildState(url, name, savedFile.length(), savedFile.length(), DownloadStatus.DONE, "Saved ${savedFile.name}"))
            DownloadResult.Success(savedFile, sha256)
        }
    }

    /**
     * Downloads a whole model set (config + weights + tokenizer) file by file.
     * Each file keeps its own ".part" state, so an interrupted bundle continues where it stopped.
     */
    suspend fun downloadSet(
        urls: List<String>,
        targetDir: File,
        onProgress: (DownloadState) -> Unit,
    ): DownloadResult {
        if (urls.isEmpty()) {
            return DownloadResult.Failed("empty download list")
        }

        var lastSuccess: DownloadResult.Success? = null
        for ((index, url) in urls.withIndex()) {
            val label = "file ${index + 1}/${urls.size}: "
            val result = download(url = url, targetDir = targetDir, expectedSha256 = null) { state ->
                onProgress(state.copy(message = label + state.fileName))
            }
            when (result) {
                is DownloadResult.Success -> lastSuccess = result
                is DownloadResult.Failed ->
                    return DownloadResult.Failed("file ${index + 1}/${urls.size} - ${result.reason}")
            }
        }

        val finished: DownloadResult.Success = lastSuccess ?: return DownloadResult.Failed("nothing downloaded")
        onProgress(
            buildState(
                url = urls.last(),
                name = finished.file.name,
                writtenBytes = finished.file.length(),
                totalBytes = finished.file.length(),
                status = DownloadStatus.DONE,
                message = "model set ready (${urls.size} files)",
            ),
        )
        return finished
    }

    private fun buildState(
        url: String,
        name: String,
        writtenBytes: Long,
        totalBytes: Long,
        status: DownloadStatus,
        message: String = "",
    ): DownloadState = DownloadState(
        status = status,
        url = url,
        fileName = name,
        downloadedBytes = writtenBytes,
        totalBytes = totalBytes,
        message = message,
    )

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return BigInteger(digest.digest()).toString(16).padStart(64, '0')
    }

    private fun fileNameOf(url: String): String {
        val lastSegment = url.substringAfterLast('/').substringBefore('?')
        return if (lastSegment.isBlank()) "model.bin" else lastSegment
    }
}
