package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShelfFilterTest {

    @Test
    fun `filters FAVORITES and sorts RECENTS by most recent launch`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LibraryMetadataStore(context, "test_shelf_filter_prefs")

        val g1 = GameEntry("gc:a", SystemId.GC, "Alpha", "a", File("/sdcard/ROMs/gc/a.rvz"))
        val g2 = GameEntry("gc:b", SystemId.GC, "Beta", "b", File("/sdcard/ROMs/gc/b.rvz"))
        val g3 = GameEntry("gc:c", SystemId.GC, "Gamma", "c", File("/sdcard/ROMs/gc/c.rvz"))
        val all = listOf(g1, g2, g3)

        store.toggleFavorite(g2.id)
        store.recordLaunch(g1.id, 1000L)
        store.recordLaunch(g3.id, 5000L)

        assertEquals(all, ShelfFilter.apply(all, ShelfFilterMode.ALL, store))
        assertEquals(listOf(g2), ShelfFilter.apply(all, ShelfFilterMode.FAVORITES, store))
        assertEquals(listOf(g3, g1), ShelfFilter.apply(all, ShelfFilterMode.RECENTS, store))
    }
}
