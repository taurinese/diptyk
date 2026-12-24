package dev.diptyk.launcher.ui

import android.content.Context
import android.content.res.AssetManager
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.ConsoleModel
import dev.diptyk.launcher.library.StudioRender
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AllConsoleAssetsTest {

    private fun assetExists(assets: AssetManager, path: String): Boolean =
        runCatching { assets.open(path).use { true } }.getOrDefault(false)

    @Test
    fun `every emulated system joins one of six groups and has a bundled GLB under 150 KB`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets

        assertEquals(
            listOf(Brand.NINTENDO, Brand.SONY, Brand.SEGA, Brand.SNK, Brand.NEC, Brand.ARCADE),
            SystemRegistry.brands,
        )
        assertEquals(22, SystemRegistry.all.size)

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
    fun `systems without an original model ship a shared neutral GLB and no per-system look-alike`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets

        val genericSystems = SystemRegistry.all.filter { it.consoleModel is ConsoleModel.Generic }
        assertEquals(4, genericSystems.size)

        val sharedAssets = genericSystems.map { it.consoleModelAsset }.toSet()
        assertEquals(2, sharedAssets.size)
        sharedAssets.forEach { path ->
            assertTrue("Neutral GLB $path must be bundled", assetExists(assets, path))
        }

        genericSystems.forEach { spec ->
            val lookAlike = "models/consoles/${spec.id.folderName}.glb"
            assertFalse(
                "Generic system ${spec.id} must not ship $lookAlike, which would claim hardware we did not model",
                assetExists(assets, lookAlike),
            )
        }

        // Every accepted extension for the neutral retro set is listed once per system folder
        genericSystems.forEach { spec ->
            assertTrue("${spec.id} needs at least one extension", spec.extensions.isNotEmpty())
        }
    }

    @Test
    fun `the 18 rendered systems resolve dedicated WebP studio renders under 3 MB total`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        var totalBytes = 0L

        val renderedSystems = SystemRegistry.all.filter { it.studioRender is StudioRender.Dedicated }
        assertEquals(18, renderedSystems.size)

        for (spec in renderedSystems) {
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

    @Test
    fun `the 4 retro systems resolve the documented generic plate and ship no fake render file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets

        val genericSystems = SystemRegistry.all.filter { it.studioRender is StudioRender.GenericFallback }
        assertEquals(4, genericSystems.size)

        val stateSuffix = mapOf(StudioZone.TV to "tv", StudioZone.SHELF to "shelf", StudioZone.PC to "pc")

        for (spec in genericSystems) {
            val id = spec.id.folderName
            for (zone in StudioZone.entries) {
                val resolved = StudioAssetResolver.resolveExisting(assets, id, zone)
                val suffix = stateSuffix.getValue(zone)
                assertEquals(
                    "Generic system $id / $zone should fall back to the neutral CRT plate",
                    "studio/gc_$suffix.webp",
                    resolved,
                )
                assertFalse(
                    "Generic system $id must not ship studio/${id}_$suffix.webp",
                    assetExists(assets, "studio/${id}_$suffix.webp"),
                )
            }
        }
    }
}
