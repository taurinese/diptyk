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
class TopStudioViewTest {

    @Test
    fun `StudioAssetResolver builds expected WebP asset paths for gc`() {
        assertEquals("studio/gc_tv.webp", StudioAssetResolver.assetPath("gc", StudioZone.TV))
        assertEquals("studio/gc_shelf.webp", StudioAssetResolver.assetPath("gc", StudioZone.SHELF))
        assertEquals("studio/gc_pc.webp", StudioAssetResolver.assetPath("gc", StudioZone.PC))
    }

    @Test
    fun `StudioAssetResolver falls back to gc when console asset is missing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolved = StudioAssetResolver.resolveExisting(context.assets, "unknown_console", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", resolved)
    }

    @Test
    fun `all 3 bundled gc Cycles WebP assets exist in APK assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = context.assets.list("studio")?.toSet().orEmpty()
        assertTrue(files.contains("gc_tv.webp"))
        assertTrue(files.contains("gc_shelf.webp"))
        assertTrue(files.contains("gc_pc.webp"))
    }

    @Test
    fun `TopStudioView renders all 3 zones cleanly without error`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val selected = mutableListOf<StudioZone>()
        val view = TopStudioView(context) { selected.add(it) }

        view.render("gc", StudioZone.TV)
        assertEquals("studio/gc_tv.webp", view.currentAssetPath)

        view.render("gc", StudioZone.SHELF)
        assertEquals("studio/gc_shelf.webp", view.currentAssetPath)

        view.render("gc", StudioZone.PC)
        assertEquals("studio/gc_pc.webp", view.currentAssetPath)
    }
}
