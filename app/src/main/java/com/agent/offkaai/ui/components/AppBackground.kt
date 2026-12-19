package com.agent.offkaai.ui.components
import androidx.compose.ui.draw.drawBehind

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.agent.offkaai.ui.theme.AppThemeState
import com.agent.offkaai.ui.theme.UiTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How the user's wallpaper is fitted into the screen. */
enum class BgScaleMode(val key: String, val label: String) {
    FILL("fill", "Растянуть на весь экран"),
    FIT("fit", "Вписать, сохранить пропорции"),
    CENTER("center", "По центру, исходный размер"),
}

/**
 * User selectable wallpaper, same idea as in the VPN app: the picked image is copied into the app private
 * folder and remembered in SharedPreferences; without it a dark metal gradient is drawn.
 */
object AppBackgroundState {

    private const val PREFS = "offka_bg"
    private const val KEY_PATH = "custom_path"
    private const val KEY_MODE = "scale_mode"
    private const val FILE_NAME = "user_bg.png"
    private const val MAX_DIM = 2048

    /** Changing it repaints every screen that draws the wallpaper. */
    private val versionState = mutableIntStateOf(0)
    val version: Int get() = versionState.intValue

    @Volatile
    var bitmap: Bitmap? = null
        private set

    fun scaleMode(context: Context): BgScaleMode {
        val key = prefs(context).getString(KEY_MODE, BgScaleMode.FILL.key)
        return BgScaleMode.values().firstOrNull { it.key == key } ?: BgScaleMode.FILL
    }

    fun setScaleMode(context: Context, mode: BgScaleMode) {
        prefs(context).edit().putString(KEY_MODE, mode.key).apply()
        bump()
    }

    /** Copies the SAF-picked image into the app folder and shows it immediately. */
    fun saveFromUri(context: Context, uri: Uri): Boolean {
        val target = File(context.filesDir, FILE_NAME)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: false
            prefs(context).edit().putString(KEY_PATH, target.absolutePath).apply()
            decodeIntoCache(target)
            bump()
            bitmap != null
        } catch (e: Exception) {
            prefs(context).edit().remove(KEY_PATH).apply()
            bitmap = null
            bump()
            false
        }
    }

    fun clear(context: Context) {
        val target = File(context.filesDir, FILE_NAME)
        if (target.isFile) {
            target.delete()
        }
        prefs(context).edit().remove(KEY_PATH).apply()
        bitmap = null
        bump()
    }

    /** Loads the remembered wallpaper once (called from a coroutine at app start). */
    suspend fun ensureLoaded(context: Context) {
        if (bitmap != null) {
            return
        }
        val path: String? = prefs(context).getString(KEY_PATH, null)
        val candidate: File? = path?.let { File(it) }?.takeIf { it.isFile } ?: File(context.filesDir, FILE_NAME).takeIf { it.isFile }
        if (candidate != null) {
            withContext(Dispatchers.IO) { decodeIntoCache(candidate) }
            bump()
        }
    }

    private fun decodeIntoCache(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var step = 1
        while (bounds.outWidth / step > MAX_DIM || bounds.outHeight / step > MAX_DIM) {
            step *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = step }
        bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
    }

    fun bump() {
        versionState.intValue += 1
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Full screen wallpaper: the user image when set, otherwise a dark metal gradient. */
@Composable
fun AppBackgroundImage(modifier: Modifier = Modifier) {
    val appContext = androidx.compose.ui.platform.LocalContext.current
    // Reading the version here subscribes this composable to wallpaper changes (bump() repaints).
    val version: Int = AppBackgroundState.version
    LaunchedEffect(version) {
        AppBackgroundState.ensureLoaded(appContext)
    }
    val current: Bitmap? = AppBackgroundState.bitmap
    val mode: BgScaleMode = remember(version) { AppBackgroundState.scaleMode(appContext) }

    if (current != null && !current.isRecycled) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = null,
            modifier = modifier.fillMaxSize(),
            contentScale = when (mode) {
                BgScaleMode.FILL -> ContentScale.Crop
                BgScaleMode.FIT -> ContentScale.Fit
                BgScaleMode.CENTER -> ContentScale.None
            },
        )
    } else {
        val theme: UiTheme = AppThemeState.theme
        Box(
            modifier = modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                AppThemeState.baseBackdropTop(theme),
                                Color(0xFF1A2027),
                                AppThemeState.baseBackdropBottom(theme),
                            ),
                            start = androidx.compose.ui.geometry.Offset.Zero,
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                        ),
                    )
                    drawRect(color = Color.Black.copy(alpha = 0.18f))
                },
        ) {
            // Hairline frame so the empty wallpaper still looks like a metal plate.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            color = OffkaStyle.SILVER_BORDER.copy(alpha = 0.18f),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    },
            )
        }
    }
}
