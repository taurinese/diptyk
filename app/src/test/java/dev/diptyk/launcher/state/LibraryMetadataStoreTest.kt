package dev.diptyk.launcher.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LibraryMetadataStoreTest {

    @Test
    fun `persists favorites, recent timestamps, and cumulative playtime across restarts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store1 = LibraryMetadataStore(context, "test_meta_prefs_1")

        assertFalse(store1.isFavorite("gc:Metroid Prime"))
        assertTrue(store1.toggleFavorite("gc:Metroid Prime"))
        assertTrue(store1.isFavorite("gc:Metroid Prime"))

        store1.recordLaunch("gc:Metroid Prime", 1_700_000_000_000L)
        store1.addPlaytime("gc:Metroid Prime", 12 * 60_000L)
        store1.addPlaytime("gc:Metroid Prime", 123 * 60_000L)

        // Guard against negative or absurd clock jumps (> 12h)
        store1.addPlaytime("gc:Metroid Prime", -5_000L)
        store1.addPlaytime("gc:Metroid Prime", 24 * 3_600_000L)

        val store2 = LibraryMetadataStore(context, "test_meta_prefs_1")
        assertTrue(store2.isFavorite("gc:Metroid Prime"))
        assertEquals(1_700_000_000_000L, store2.lastPlayedAt("gc:Metroid Prime"))
        assertEquals(135 * 60_000L, store2.playtimeMs("gc:Metroid Prime"))
        assertEquals("2h 15m", LibraryMetadataStore.formatPlaytime(store2.playtimeMs("gc:Metroid Prime")))

        assertFalse(store2.toggleFavorite("gc:Metroid Prime"))
        assertFalse(store2.isFavorite("gc:Metroid Prime"))
    }

    @Test
    fun `formatPlaytime formats minutes and hours cleanly`() {
        assertEquals("", LibraryMetadataStore.formatPlaytime(0L))
        assertEquals("", LibraryMetadataStore.formatPlaytime(30_000L))
        assertEquals("1 min", LibraryMetadataStore.formatPlaytime(60_000L))
        assertEquals("45 min", LibraryMetadataStore.formatPlaytime(45 * 60_000L))
        assertEquals("1h 00m", LibraryMetadataStore.formatPlaytime(60 * 60_000L))
        assertEquals("3h 05m", LibraryMetadataStore.formatPlaytime(185 * 60_000L))
    }
}
