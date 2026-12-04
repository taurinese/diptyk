package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.CaseFormat
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CaseFormatTest {

    @Test
    fun `systems map to authentic physical case formats and dimensions`() {
        val gc = SystemRegistry.specFor(SystemId.GC).caseFormat
        val ps2 = SystemRegistry.specFor(SystemId.PS2).caseFormat
        val sw = SystemRegistry.specFor(SystemId.SWITCH).caseFormat
        val ds3 = SystemRegistry.specFor(SystemId.N3DS).caseFormat
        val ps1 = SystemRegistry.specFor(SystemId.PSX).caseFormat
        val snes = SystemRegistry.specFor(SystemId.SNES).caseFormat

        assertEquals(CaseFormat.DVD_GC, gc)
        assertEquals(CaseFormat.DVD_PS2, ps2)
        assertEquals(CaseFormat.SWITCH_SLIM, sw)
        assertEquals(CaseFormat.SQUARE_3DS, ds3)
        assertEquals(CaseFormat.JEWEL_PS1, ps1)
        assertEquals(CaseFormat.LANDSCAPE_SNES, snes)

        // Switch case must be slimmer than DVD; SNES box must be landscape (width > height)
        assertTrue(sw.widthMeters < gc.widthMeters)
        assertTrue(sw.depthMeters < gc.depthMeters)
        assertTrue(snes.widthMeters > snes.heightMeters)
        assertTrue(gc.heightMeters > gc.widthMeters)
    }

    @Test
    fun `all 6 Blender GLB models exist in APK assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bundled = context.assets.list("models")?.toSet().orEmpty()
        assertTrue(bundled.contains("shelf.glb"))
        CaseFormat.entries.forEach { fmt ->
            val fileName = fmt.modelAsset.substringAfter("models/")
            assertTrue("Missing GLB asset: $fileName", bundled.contains(fileName))
        }
    }
}
