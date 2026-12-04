package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AllConsoleAssetsTest {

    @Test
    fun `every emulated system belongs to Nintendo Sony or Sega and has a bundled GLB under 150 KB`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets

        assertEquals(listOf(Brand.NINTENDO, Brand.SONY, Brand.SEGA), SystemRegistry.brands)
        assertEquals(18, SystemRegistry.all.size)

        val groupedCount = SystemRegistry.brands.sumOf { SystemRegistry.byBrand(it).size }
        assertEquals(SystemRegistry.all.size, groupedCount)

        for (spec in SystemRegistry.all) {
            val path = spec.consoleModelAsset
            assertTrue("Expected models/consoles/*.glb for ${spec.id}", path.startsWith("models/consoles/") && path.endsWith(".glb"))
            val bytes = assets.open(path).use { it.readBytes() }
            assertTrue("GLB $path should be non-empty", bytes.size > 500)
            assertTrue("GLB $path (${bytes.size} B) exceeds 150 KB budget", bytes.size < 150_000)
            // Verify glTF binary magic header "glTF"
            assertEquals('g'.code.toByte(), bytes[0])
            assertEquals('l'.code.toByte(), bytes[1])
            assertEquals('T'.code.toByte(), bytes[2])
            assertEquals('F'.code.toByte(), bytes[3])
        }
    }

    @Test
    fun `all 18 emulated systems resolve dedicated WebP studio renders without fallback under 3 MB total`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        var totalBytes = 0L

        for (spec in SystemRegistry.all) {
            val id = spec.id.folderName
            for (zone in StudioZone.entries) {
                val expected = StudioAssetResolver.assetPath(id, zone)
                val resolved = StudioAssetResolver.resolveExisting(assets, id, zone)
                assertEquals("System $id / $zone should resolve its own studio render without fallback", expected, resolved)

                val size = assets.open(resolved).use { it.readBytes().size }
                assertTrue("Studio asset $resolved should be non-empty", size > 1_000)
                assertTrue("Studio asset $resolved ($size B) exceeds 250 KB budget", size < 250_000)
                totalBytes += size
            }
        }

        assertTrue("Total 54 studio WebP assets ($totalBytes B) must stay under 3 MB", totalBytes < 3_000_000L)
    }
}
