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

    /** Path used by push_model_test.bat when weights are pushed from the PC. */
    const val DEVICE_MODEL_PATH: String = "/sdcard/Android/data/com.dewiar.offkaai/files/models"
}
