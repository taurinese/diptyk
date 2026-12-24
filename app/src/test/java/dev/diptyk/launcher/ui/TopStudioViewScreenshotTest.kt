package dev.diptyk.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameMetadata
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TopStudioViewScreenshotTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `shows screenshot in TV zone when metadata has local screenshot path`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        // Create a simple bitmap file
        val screenshotFile = tmp.newFile("screenshot.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        screenshotFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        view.render("gc", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", view.currentAssetPath)

        val metadata = GameMetadata(localScreenshotPath = screenshotFile.absolutePath)
        view.showGameScreenshot(metadata)

        // The screenshot should be visible inside the TV.
        assertTrue(view.hasScreenshotVisible())
    }

    @Test
    fun `does nothing when metadata has no screenshot path`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        view.render("gc", StudioZone.TV)
        val metadata = GameMetadata(title = "Test Game")
        view.showGameScreenshot(metadata)

        assertTrue(!view.hasScreenshotVisible())
    }

    @Test
    fun `does nothing when screenshot file does not exist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        view.render("gc", StudioZone.TV)
        val metadata = GameMetadata(localScreenshotPath = "/nonexistent/screenshot.png")
        view.showGameScreenshot(metadata)

        assertTrue(!view.hasScreenshotVisible())
    }

    @Test
    fun `clears screenshot when showGameScreenshot called with null metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        val screenshotFile = tmp.newFile("screenshot2.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        screenshotFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        view.render("gc", StudioZone.TV)
        val metadata = GameMetadata(localScreenshotPath = screenshotFile.absolutePath)
        view.showGameScreenshot(metadata)
        assertTrue(view.hasScreenshotVisible())

        view.showGameScreenshot(null)
        assertTrue(!view.hasScreenshotVisible())
    }

    @Test
    fun `screenshot does not interfere with zone rendering`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        val screenshotFile = tmp.newFile("screenshot3.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        screenshotFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        view.render("gc", StudioZone.TV)
        val metadata = GameMetadata(localScreenshotPath = screenshotFile.absolutePath)
        view.showGameScreenshot(metadata)

        // Rendering a different zone should still work
        view.render("gc", StudioZone.SHELF)
        assertEquals("studio/gc_shelf.webp", view.currentAssetPath)
    }

    @Test
    fun `screenshot is cleared when passing null metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) { }.apply { screenshotWorker = kotlinx.coroutines.Dispatchers.Main.immediate }

        val screenshotFile = tmp.newFile("screenshot4.png")
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        screenshotFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        view.render("gc", StudioZone.TV)
        val metadata = GameMetadata(localScreenshotPath = screenshotFile.absolutePath)
        view.showGameScreenshot(metadata)
        assertTrue(view.hasScreenshotVisible())

        view.showGameScreenshot(null)
        assertTrue(!view.hasScreenshotVisible())
    }

    @Test
    fun projectionAccountsForCenterCropOnSwappedDisplays() {
        val crt = TvProjection.corners(1920, 1080, false)
        val oled = TvProjection.corners(1920, 1080, true)
        val swapped = TvProjection.corners(1240, 1080, false)
        assertEquals(8, crt.size)
        assertTrue(crt[0] in 250f..350f)
        assertTrue(oled[0] < crt[0])
        assertTrue(oled[2] > crt[2])
        assertTrue(oled[1] < crt[1])
        for (index in crt.indices) {
            assertEquals(crt[index] - (if (index % 2 == 0) 340f else 0f), swapped[index], 0.1f)
        }
    }
}
