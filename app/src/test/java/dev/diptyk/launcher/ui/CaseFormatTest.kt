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
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
    fun `retro systems map to their own physical case formats`() {
        val sms = SystemRegistry.specFor(SystemId.MASTERSYSTEM).caseFormat
        val neoGeo = SystemRegistry.specFor(SystemId.NEOGEO).caseFormat
        val pcEngine = SystemRegistry.specFor(SystemId.PCENGINE).caseFormat
        val arcade = SystemRegistry.specFor(SystemId.ARCADE).caseFormat

        assertEquals(CaseFormat.CLAMSHELL_SMS, sms)
        assertEquals(CaseFormat.SHOCKBOX_AES, neoGeo)
        assertEquals(CaseFormat.HUCARD_PCE, pcEngine)
        assertEquals(CaseFormat.NEUTRAL_SLAB, arcade)

        // Sega clamshells are portrait like Mega Drive imports; AES shockboxes are landscape.
        assertTrue(sms.heightMeters > sms.widthMeters)
        assertTrue(neoGeo.widthMeters > neoGeo.heightMeters)
        // A HuCard jewel case is far smaller than a DVD case.
        assertTrue(pcEngine.widthMeters < sms.widthMeters)
        assertTrue(pcEngine.heightMeters < sms.heightMeters)
        assertTrue(pcEngine.depthMeters < neoGeo.depthMeters)
    }

    @Test
    fun `all case GLB models exist in APK assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bundled = context.assets.list("models")?.toSet().orEmpty()
        assertTrue(bundled.contains("shelf.glb"))
        CaseFormat.entries.forEach { fmt ->
            val fileName = fmt.modelAsset.substringAfter("models/")
            assertTrue("Missing GLB asset: $fileName", bundled.contains(fileName))
        }
    }

    @Test
    fun `every case GLB keeps the CaseShell and UV-mapped CoverArtwork contract`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        CaseFormat.entries.forEach { fmt ->
            val gltf = gltfJson(context, fmt.modelAsset)
            assertTrue(
                "${fmt.modelAsset} must name a CoverArtwork material so the shelf can bind live boxart",
                gltf.contains("\"CoverArtwork\""),
            )
            assertTrue(
                "${fmt.modelAsset} must expose TEXCOORD_0 on the cover plane",
                gltf.contains("TEXCOORD_0"),
            )
            assertTrue(
                "${fmt.modelAsset} must keep the CaseShell node name",
                gltf.contains("\"CaseShell\""),
            )
        }
    }

    /** Reads the JSON chunk of a binary glTF container without any Filament dependency. */
    private fun gltfJson(context: Context, assetPath: String): String {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("glTF", String(bytes, 0, 4, Charsets.US_ASCII))
        val jsonLength = buffer.getInt(12)
        val jsonChunk = ByteArray(jsonLength)
        buffer.position(20)
        buffer.get(jsonChunk)
        return String(jsonChunk, Charsets.UTF_8)
    }
}
