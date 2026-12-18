package com.dewiar.offkaai.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dewiar.offkaai.MainActivity
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of the app tabs, rendered on the JVM - no phone and no adb needed.
 *
 *   record:  gradlew recordRoborazziDebug
 *   check:   gradlew verifyRoborazziDebug     (fails when a screen changed)
 *
 * Frames go to F:/Dewiar/Projects/AI/Ai_screenshots/roborazzi (OFFKA_SCREENSHOT_DIR in app/build.gradle.kts).
 * The simulated device matches the test phone SM-A736B: 1080x2400 px at 480 dpi = 360x800 dp.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class ScreensVisualTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /** Anti-aliasing must not fail a verify run. */
    private val options = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    private fun shotPath(name: String): String {
        val dir = File(System.getProperty("offka.screenshot.dir") ?: "build/roborazzi")
        dir.mkdirs()
        return File(dir, "$name.png").absolutePath
    }

    @Test
    fun chatTab() {
        rule.waitForIdle()
        captureScreenRoboImage(shotPath("01_chat"), options)
    }

    @Test
    fun modelTabTop() {
        rule.onNodeWithText("Model").performClick()
        rule.waitForIdle()
        captureScreenRoboImage(shotPath("02_model_top"), options)
    }

    /** Engine buttons live at the bottom of a scrollable column - scroll so they are inside the frame. */
    @Test
    fun modelTabEngineControls() {
        rule.onNodeWithText("Model").performClick()
        rule.waitForIdle()
        runCatching { rule.onNodeWithText("Single file URL (mirror)").performScrollTo() }
        rule.waitForIdle()
        captureScreenRoboImage(shotPath("03_model_engine_controls"), options)
    }

    @Test
    fun settingsTab() {
        rule.onNodeWithText("Settings").performClick()
        rule.waitForIdle()
        captureScreenRoboImage(shotPath("04_settings"), options)
    }

    /** Modal window check: the mirror URL dialog opened from the Model section. */
    @Test
    fun modelTabMirrorDialog() {
        rule.onNodeWithText("Model").performClick()
        rule.waitForIdle()
        runCatching { rule.onNodeWithText("Single file URL (mirror)").performScrollTo() }
        rule.onNodeWithText("Single file URL (mirror)").performClick()
        // The dialog holds a text field: its blinking cursor keeps the app from ever going idle.
        rule.mainClock.advanceTimeBy(600)
        captureScreenRoboImage(shotPath("05_mirror_dialog"), options)
    }
}
