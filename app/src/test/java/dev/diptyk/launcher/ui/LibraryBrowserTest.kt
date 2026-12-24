package dev.diptyk.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.KeyEvent
import android.widget.EditText
import android.widget.ListView
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.GameProgressStore
import dev.diptyk.launcher.state.GameStatus
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LibraryBrowserTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val metadata by lazy { LibraryMetadataStore(context) }
    private val progress by lazy { GameProgressStore(context) }

    private fun game(name: String, system: SystemId) = GameEntry(
        "${system.folderName}:$name", system, name, name, File(system.folderName, name),
    )

    private val echo = game("Écho", SystemId.GC)
    private val alpha = game("Alpha", SystemId.GC)
    private val sonic = game("Sonic Adventure", SystemId.DREAMCAST)
    private val games = listOf(sonic, echo, alpha)
    private fun index() = LibraryBrowserIndex(games, metadata, progress)

    @Test
    fun globalSearchMatchesTitleAndSystemTokensAndFoldsAccents() {
        val catalog = index()
        assertEquals(listOf(alpha, echo, sonic), catalog.find(""))
        assertEquals(listOf(echo), catalog.find("echo GC"))
        assertEquals(listOf(alpha, echo), catalog.find(" GAMECUBE  "))
        assertEquals(listOf(sonic), catalog.find("dreamcast adv"))
        assertTrue(catalog.find("unknown").isEmpty())
        assertEquals(1, catalog.letters(catalog.find(""))["E"])
        assertEquals(mapOf("S" to 0), catalog.letters(catalog.find("sonic")))
    }

    @Test
    fun filtersAreGlobalAndRecentAndTimeUseIndependentOrder() {
        metadata.toggleFavorite(sonic.id)
        metadata.toggleFavorite(alpha.id)
        metadata.recordLaunch(sonic.id, 100)
        metadata.recordLaunch(echo.id, 200)
        metadata.addPlaytime(sonic.id, 3000)
        metadata.addPlaytime(echo.id, 1000)
        val catalog = index()
        assertEquals(listOf(alpha, sonic), catalog.find("", LibraryFilter.Favorites))
        assertEquals(listOf(echo, sonic), catalog.find("", LibraryFilter.Recent))
        assertEquals(listOf(sonic, echo, alpha), catalog.find("", LibraryFilter.Playtime))
        assertEquals(listOf(alpha), catalog.find("gc", LibraryFilter.Favorites))
    }

    @Test
    fun manualStatusOverridesLaunchHistoryAndCanBeCleared() {
        metadata.recordLaunch(alpha.id)
        assertNull(progress.status(alpha.id))
        for (status in GameStatus.entries) {
            progress.setStatus(alpha.id, status)
            assertEquals(status, GameProgressStore(context).status(alpha.id))
            assertEquals(listOf(alpha), index().find("", LibraryFilter.Status(status)))
        }
        progress.setStatus(alpha.id, null)
        assertNull(GameProgressStore(context).status(alpha.id))
    }

    @Test
    fun collectionMembershipSurvivesReopeningAndRemovingLastMemberPrunesFilter() {
        assertFalse(progress.toggle("  ", echo.id))
        assertTrue(progress.toggle("  Couch co-op  ", echo.id))
        assertTrue(progress.toggle("Couch co-op", sonic.id))
        assertTrue(progress.toggle("Wishlist", sonic.id))
        val reopened = GameProgressStore(context)
        assertEquals(listOf("Couch co-op", "Wishlist"), reopened.collections())
        val filter = LibraryFilter.Collection("Couch co-op")
        assertEquals(listOf(echo, sonic), index().find("", filter))
        assertFalse(reopened.toggle("Couch co-op", echo.id))
        assertEquals(listOf(sonic), index().find("", filter))
        assertFalse(reopened.toggle("Couch co-op", sonic.id))
        assertEquals(listOf("Wishlist"), progress.collections())
    }

    @Test
    fun searchScalesToTenThousandGames() {
        val many = List(10_000) { game("Title $it", SystemId.GC) }
        val catalog = LibraryBrowserIndex(many, metadata, progress)
        assertEquals(many.size, catalog.find("GC").size)
        assertEquals(listOf(many.last()), catalog.find("9999"))
    }

    @Test
    fun touchSearchAndLongPressCanEditStatusWithoutChoosingAGame() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var chosen: GameEntry? = null
        val dialog = LibraryBrowser(activity, games, metadata, { chosen = it }, Dispatchers.Main.immediate)
        dialog.show()
        val search = dialog.findViewById<EditText>(android.R.id.input)
        search.setText("echo")
        val results = dialog.findViewById<ListView>(android.R.id.list)
        assertEquals(1, results.count)
        assertEquals(echo, results.adapter.getItem(0))
        results.onItemLongClickListener!!.onItemLongClick(results, null, 0, 0)
        fun select(index: Int) {
            val list = (ShadowDialog.getLatestDialog() as AlertDialog).listView
            list.performItemClick(null, index, index.toLong())
        }
        select(1)
        select(GameStatus.FINISHED.ordinal)
        assertEquals(GameStatus.FINISHED, progress.status(echo.id))
        assertNull(chosen)
        assertTrue(dialog.isShowing)
        results.performItemClick(null, 0, 0)
        assertEquals(echo, chosen)
        assertFalse(dialog.isShowing)
    }

    @Test
    fun gamepadSelectsOnlyTheFocusedResultAndBackCancels() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val chosen = mutableListOf<GameEntry>()
        fun browser() = LibraryBrowser(activity, games, metadata, chosen::add, Dispatchers.Main.immediate)
        val dialog = browser()
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        assertEquals(games.size, rows.count)
        rows.requestFocusFromTouch()
        rows.setSelection(1)
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(listOf(echo), chosen)
        assertFalse(dialog.isShowing)
        val other = browser()
        other.show()
        other.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B))
        assertFalse(other.isShowing)
        assertEquals(listOf(echo), chosen)
    }

    @Test
    fun metadataEditorFromLongPressRetainsSourceAndChangesTheDisplayedTitle() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = LibraryBrowser(activity, games, metadata, {}, Dispatchers.Main.immediate)
        var edited: String? = null
        dialog.onMetadataChanged = { edited = it }
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 3, 3)
        val editor = ShadowDialog.getLatestDialog() as AlertDialog
        editor.findViewById<EditText>(android.R.id.edit).setText("  Renamed  ")
        editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(alpha.id, edited)
        val store = dev.diptyk.launcher.library.GameMetadataStore(activity)
        val result = store.applyTitles(games).single { it.id == alpha.id }
        assertEquals(alpha.copy(title = "Renamed"), result)
        store.clear(alpha.id)
        assertEquals(games, store.applyTitles(games))
    }

    @Test
    fun metadataSearchAndSortKeepUnknownValuesLast() {
        val store = dev.diptyk.launcher.library.GameMetadataStore(context)
        store.save(alpha.id, dev.diptyk.launcher.library.GameMetadata(
            year = 1995, genre = "Stratégie", developer = "Équipe", region = "PAL",
        ))
        store.save(sonic.id, dev.diptyk.launcher.library.GameMetadata(
            year = 1999, genre = "Arcade", publisher = "Studio", region = "JP",
        ))
        val catalog = LibraryBrowserIndex(games, metadata, progress, store.searchDetails())
        assertEquals(listOf(sonic, alpha, echo), catalog.find("", LibraryFilter.Year))
        assertEquals(listOf(sonic, alpha, echo), catalog.find("", LibraryFilter.Genre))
        assertEquals(listOf(alpha), catalog.find("equipe strategie 1995 pal gc"))
        assertEquals(listOf(sonic), catalog.find("studio JP", LibraryFilter.Year))
        assertEquals(listOf(alpha, echo, sonic), catalog.find(""))
        store.clear(sonic.id)
        assertEquals(listOf(sonic), catalog.find("studio"))
    }
}
