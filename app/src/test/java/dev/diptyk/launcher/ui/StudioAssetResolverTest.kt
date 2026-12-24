package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StudioAssetResolverTest {

    private val coreConsoles = listOf("gc", "ps2", "snes", "psx", "switch", "n3ds")

    @Test
    fun `every core console resolves all 3 lighting-state WebP assets under 250 KB`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        var totalBytes = 0L

        for (consoleId in coreConsoles) {
            for (zone in StudioZone.entries) {
                val expected = StudioAssetResolver.assetPath(consoleId, zone)
                val resolved = StudioAssetResolver.resolveExisting(assets, consoleId, zone)
                assertEquals("Expected bundled asset for $consoleId / $zone", expected, resolved)

                val bytes = assets.open(resolved).use { it.readBytes().size }
                assertTrue("Asset $resolved should be non-empty", bytes > 1_000)
                assertTrue("Asset $resolved ($bytes B) exceeds 250 KB budget", bytes < 250_000)
                totalBytes += bytes
            }
        }

        assertTrue(
            "Total bundled studio WebP assets ($totalBytes B) must stay under 5 MB",
            totalBytes < 5_000_000L,
        )
    }

    @Test
    fun `StudioAssetResolver exposes CORE_CONSOLES and falls back gracefully to gc`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(coreConsoles.toSet(), StudioAssetResolver.CORE_CONSOLES)

        val fallback = StudioAssetResolver.resolveExisting(context.assets, "unknown_console", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", fallback)
    }

    @Test
    fun `systems declaring a generic fallback never resolve a per-system render`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val retro = listOf("mastersystem", "neogeo", "pcengine", "arcade")

        val expected = mapOf(
            StudioZone.TV to "studio/gc_tv.webp",
            StudioZone.SHELF to "studio/gc_shelf.webp",
            StudioZone.PC to "studio/gc_pc.webp",
        )

        for (consoleId in retro) {
            for (zone in StudioZone.entries) {
                assertEquals(
                    "$consoleId / $zone must use the documented neutral plate",
                    expected.getValue(zone),
                    StudioAssetResolver.resolveExisting(assets, consoleId, zone),
                )
            }
        }
    }

    @Test
    fun `TopStudioView switches cleanly between CRT and OLED studio variants`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = TopStudioView(context) {}

        view.render("gc", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", view.currentAssetPath)

        view.render("switch", StudioZone.TV)
        assertEquals("studio/switch_tv.webp", view.currentAssetPath)

        view.render("ps2", StudioZone.SHELF)
        assertEquals("studio/ps2_shelf.webp", view.currentAssetPath)

        view.render("n3ds", StudioZone.PC)
        assertEquals("studio/n3ds_pc.webp", view.currentAssetPath)
    }
}
