package com.dewiar.offkaai.downloader

import android.content.Context
import java.io.File

/** Where model files live on this device. */
object AppPaths {

    /** /sdcard/Android/data/com.dewiar.offkaai/files/models — no extra permission needed. */
    fun modelsDir(context: Context): File? {
        val dir = context.getExternalFilesDir("models") ?: return null
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Named model folder, e.g. files/models15b — same layout as `offka_subdir` in MainActivity. */
    fun modelsDir(context: Context, subDir: String): File? {
        val base = context.getExternalFilesDir(null) ?: return null
        if (subDir.isBlank()) return modelsDir(context)
        val dir = File(base, subDir)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Every external folder that really holds an MNN model (it has llm.mnn.weight). */
    fun listModelDirs(context: Context): List<String> {
        val base = context.getExternalFilesDir(null) ?: return emptyList()
        val children = base.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return children
            .filter { File(it, "llm.mnn.weight").isFile || File(it, "llm.mnn").isFile }
            .map { it.name }
            .sorted()
    }

    /** Writable folder for MNN mmap / prefix-cache files so weights stay out of RAM. */
    fun engineCacheDir(context: Context): File? {
        val dir = context.getExternalFilesDir("engine_cache") ?: return null
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Path used by push_model_test.bat when weights are pushed from the PC. */
    const val DEVICE_MODEL_PATH: String = "/sdcard/Android/data/com.dewiar.offkaai/files/models"
}
