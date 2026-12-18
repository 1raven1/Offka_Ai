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

            val response = client.newCall(Request.Builder().url(url).build()).execute()
            try {
                val body = response.body
                if (!response.isSuccessful) {
                    failure = "HTTP ${response.code} for $url"
                } else if (body == null) {
                    failure = "no response body"
                } else {
                    totalBytes = body.contentLength()
                    val input = body.byteStream()
                    val output = partFile.outputStream()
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
