package com.agent.offkaai.downloader

import android.content.Context
import java.io.File

/** Where model files live on this device. */
object AppPaths {

    /** /sdcard/Android/data/com.agent.offkaai/files/models — no extra permission needed. */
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

    /** Private folder the app can always write to: /data/.../files/<subDir> (adb-created external folders are not writable). */
    fun privateModelDir(context: Context, subDir: String): File? {
        val name = if (subDir.isBlank()) "models" else subDir
        val dir = File(context.filesDir, name)
        if (!dir.exists() && !dir.mkdirs()) return null
        return dir
    }

    /** Folders that may hold a model: external files/<subDir> and the app-private files/<subDir>. */
    fun modelCandidates(context: Context, subDir: String): List<File> {
        val name = if (subDir.isBlank()) "models" else subDir
        val out = ArrayList<File>()
        context.getExternalFilesDir(null)?.let { out.add(File(it, name)) }
        out.add(File(context.filesDir, name))
        return out
    }

    /** The folder that really has the weights; falls back to the external one so downloads have a target. */
    fun resolveModelDir(context: Context, subDir: String): File? =
        modelCandidates(context, subDir).firstOrNull { File(it, "llm.mnn.weight").isFile } ?: modelsDir(context, subDir)

    /** Model folder names present on the device (external and app-private). */
    fun listModelDirs(context: Context): List<String> {
        val bases = listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
        val names = sortedSetOf<String>()
        for (base in bases) {
            base.listFiles()?.forEach { child ->
                if (child.isDirectory && (File(child, "llm.mnn.weight").isFile || File(child, "llm.mnn").isFile)) {
                    names.add(child.name)
                }
            }
        }
        return names.toList()
    }

    /**
     * Folder for MNN mmap / prefix-cache files so weights stay out of RAM. It used to be the external folder while
     * MainActivity used the private one, and both held a copy of the same weights (4.5 GB + 3.7 GB for one model);
     * now there is a single private cache folder and the leftover external one is dropped.
     */
    fun engineCacheDir(context: Context): File? {
        val dir = File(context.filesDir, "engine_cache")
        if (!dir.exists() && !dir.mkdirs()) return null
        runCatching { context.getExternalFilesDir("engine_cache")?.deleteRecursively() }
        return dir
    }

    /** Path used by push_model_test.bat when weights are pushed from the PC. */
    const val DEVICE_MODEL_PATH: String = "/sdcard/Android/data/com.agent.offkaai/files/models"
}
