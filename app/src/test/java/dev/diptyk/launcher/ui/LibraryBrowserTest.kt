package dev.diptyk.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.KeyEvent
import android.widget.EditText
import android.widget.ListView
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.RegionalEditionIndex
import dev.diptyk.launcher.library.RomScanner
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.EditionPreferenceStore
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

    private fun regional(stem: String, system: SystemId = SystemId.GC, dir: String = "") = GameEntry(
        "${system.folderName}:${if (dir.isEmpty()) "$stem.iso" else "$dir/$stem.iso"}",
        system, RomScanner.cleanDisplayTitle(stem), stem,
        File(system.folderName, if (dir.isEmpty()) "$stem.iso" else "$dir/$stem.iso"),
        if (dir.isEmpty()) "$stem.iso" else "$dir/$stem.iso",
    )

    @Test
    fun longPressShowsRegionalEditionsActionOnlyWhenGrouped() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val solo = game("Solo Game", SystemId.GC)
        val withEditions = LibraryBrowser(activity, listOf(usa, japan), metadata, {}, Dispatchers.Main.immediate)
        withEditions.show()
        val rows = withEditions.findViewById<ListView>(android.R.id.list)
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(6, menu.listView.count)
        withEditions.dismiss()

        val withoutEditions = LibraryBrowser(activity, listOf(solo), metadata, {}, Dispatchers.Main.immediate)
        withoutEditions.show()
        val soloRows = withoutEditions.findViewById<ListView>(android.R.id.list)
        soloRows.onItemLongClickListener!!.onItemLongClick(soloRows, null, 0, 0)
        val soloMenu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(5, soloMenu.listView.count)
        withoutEditions.dismiss()
    }

    @Test
    fun chooseSelectsExactRowIdRegardlessOfPreferredEdition() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        // Press A on each row: each must select its own exact ID, never the preferred one
        for (position in 0 until 2) {
            val chosen = mutableListOf<GameEntry>()
            val dialog = LibraryBrowser(activity, regionalGames, metadata, chosen::add, Dispatchers.Main.immediate)
            dialog.show()
            val rows = dialog.findViewById<ListView>(android.R.id.list)
            rows.requestFocusFromTouch()
            rows.setSelection(position)
            val expected = rows.adapter.getItem(position) as GameEntry
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
            assertEquals("Row $position must select its own ID", listOf(expected.id), chosen.map { it.id })
            assertFalse(dialog.isShowing)
        }
    }

    @Test
    fun individualFavoriteRowSelectsItsOwnIdNotThePreferred() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        metadata.toggleFavorite(usa.id)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        val chosen = mutableListOf<GameEntry>()
        val dialog = LibraryBrowser(activity, regionalGames, metadata, chosen::add, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        rows.requestFocusFromTouch()

        // Find the USA row (the favorite) and press A on it
        for (position in 0 until rows.count) {
            if ((rows.adapter.getItem(position) as GameEntry).id == usa.id) {
                rows.setSelection(position)
                break
            }
        }
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A))
        assertEquals(listOf(usa.id), chosen.map { it.id })
        assertTrue(metadata.isFavorite(usa.id))
    }

    @Test
    fun rowsShowRegionLabelsAndPreferredIndicatorSeparatelyFromFavorite() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        metadata.toggleFavorite(usa.id)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        val dialog = LibraryBrowser(activity, regionalGames, metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)

        for (position in 0 until rows.count) {
            val game = rows.adapter.getItem(position) as GameEntry
            val view = rows.adapter.getView(position, null, rows) as android.widget.TextView
            val text = view.text.toString()
            // Region label must appear since the scanner strips it from the display title
            if (game.id == usa.id) {
                assertTrue("USA row should show [USA]: $text", text.contains("USA"))
                assertTrue("USA row is favorite: $text", text.contains("★"))
                assertFalse("USA row is not preferred: $text", text.contains("▶"))
            } else {
                assertTrue("Japan row should show [Japan]: $text", text.contains("Japan"))
                assertTrue("Japan row is preferred: $text", text.contains("▶"))
                assertFalse("Japan row is not favorite: $text", text.contains("★"))
            }
        }
        dialog.dismiss()
    }

    @Test
    fun editionsDialogSetsAndClearsPersistentPreference() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        val prefs = EditionPreferenceStore(activity)
        val dialog = LibraryBrowser(activity, regionalGames, metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)

        // Long-press first row, open Regional editions (index 4)
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)

        // Editions dialog lists both members, no Open preferred or Clear rows yet
        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(2, editions.listView.count)

        // Pick the second member (sorted by region label: Japan=0, USA=1)
        editions.listView.performItemClick(null, 1, 1)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        assertEquals(usa.id, prefs.preferred(key))

        // Reopen editions dialog: 2 members + Open preferred + Clear preference
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)
        val editions2 = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(4, editions2.listView.count)

        // Clear preference (last row)
        editions2.listView.performItemClick(null, 3, 3)
        assertNull(prefs.preferred(key))
        dialog.dismiss()
    }

    @Test
    fun editionsDialogOpenPreferredActionOpensThePreferredFile() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        val chosen = mutableListOf<GameEntry>()
        val dialog = LibraryBrowser(activity, regionalGames, metadata, chosen::add, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)

        // Long-press any row, open Regional editions
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)

        // Dialog: [Japan, USA, Open preferred, Clear preference]
        // Members sorted by region label: Japan=0, USA=1. Open preferred=2, Clear=3.
        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(4, editions.listView.count)
        editions.listView.performItemClick(null, 2, 2)

        // The preferred file (Japan) is opened, not the long-pressed one
        assertEquals(listOf(japan.id), chosen.map { it.id })
        assertFalse(dialog.isShowing)
    }

    @Test
    fun openPreferredValidatesMembershipAndHandlesStalePreference() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val europe = regional("Sonic Adventure (Europe)")
        val allThree = listOf(usa, japan, europe)
        val key = RegionalEditionIndex(allThree).groupOf(usa.id)!!.key
        // Set preference to a game ID that is NOT in the current group (stale/renamed)
        EditionPreferenceStore(activity).setPreferred(key, "gc:Nonexistent (Japan).iso")

        val chosen = mutableListOf<GameEntry>()
        val dialog = LibraryBrowser(activity, allThree, metadata, chosen::add, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)

        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)

        // The stale preferred ID is not a group member: no "Open preferred" row appears
        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        // 3 members + Clear preference (stale ID exists in store) = 4, but NO Open preferred
        // because the preferred ID is not a valid member
        val itemTexts = (0 until editions.listView.count).map {
            editions.listView.adapter.getItem(it).toString()
        }
        assertFalse("No Open preferred for stale ID: $itemTexts",
            itemTexts.any { it.contains("Open preferred") || it.contains("Ouvrir") })
        dialog.dismiss()
    }

    @Test
    fun gamepadXOpensEditionsDialogForGroupedGame() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val dialog = LibraryBrowser(activity, listOf(usa, japan), metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        rows.requestFocusFromTouch()
        rows.setSelection(0)
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_X))
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(6, menu.listView.count)
        dialog.dismiss()
    }

    @Test
    fun gamepadOpensPreferredViaEditionsDialog() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        val chosen = mutableListOf<GameEntry>()
        val dialog = LibraryBrowser(activity, regionalGames, metadata, chosen::add, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        rows.requestFocusFromTouch()
        rows.setSelection(0)

        // X opens the edit menu, select Regional editions (index 4)
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_X))
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        menu.listView.performItemClick(null, 4, 4)

        // In the editions dialog, select "Open preferred" (index 2: after 2 members)
        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        editions.listView.performItemClick(null, 2, 2)

        assertEquals(listOf(japan.id), chosen.map { it.id })
        assertFalse(dialog.isShowing)
    }

    @Test
    fun preferredEditionNeverAffectsIndividualFavoritesOrProgress() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)

        metadata.toggleFavorite(usa.id)
        progress.setStatus(usa.id, GameStatus.FINISHED)
        metadata.addPlaytime(usa.id, 60_000)

        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)

        assertTrue(metadata.isFavorite(usa.id))
        assertEquals(GameStatus.FINISHED, progress.status(usa.id))
        assertEquals(60_000, metadata.playtimeMs(usa.id))
        assertFalse(metadata.isFavorite(japan.id))
        assertNull(progress.status(japan.id))

        EditionPreferenceStore(activity).clear(key)
        assertTrue(metadata.isFavorite(usa.id))
        assertEquals(GameStatus.FINISHED, progress.status(usa.id))
    }

    @Test
    fun editionsDialogUsesPlayMarkerForPreferredNotFavoriteStar() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val regionalGames = listOf(usa, japan)
        val key = RegionalEditionIndex(regionalGames).groupOf(usa.id)!!.key
        EditionPreferenceStore(activity).setPreferred(key, japan.id)
        // USA is a favorite; Japan is the preferred edition
        metadata.toggleFavorite(usa.id)

        val dialog = LibraryBrowser(activity, regionalGames, metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)

        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)

        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        val itemTexts = (0 until editions.listView.count).map {
            editions.listView.adapter.getItem(it).toString()
        }
        // The preferred edition (Japan) must use ▶, not ★, in the editions menu
        val japanItem = itemTexts.first { it.contains("Japan") }
        assertTrue("Preferred must use ▶ in menu: $japanItem", japanItem.contains("▶"))
        assertFalse("Preferred must not use ★ in menu: $japanItem", japanItem.contains("★"))
        // The non-preferred edition (USA) must have neither marker in the menu
        val usaItem = itemTexts.first { it.contains("USA") }
        assertFalse("Non-preferred must not use ▶ in menu: $usaItem", usaItem.contains("▶"))
        assertFalse("Non-preferred must not use ★ in menu: $usaItem", usaItem.contains("★"))
        dialog.dismiss()
    }

    @Test
    fun browserHandlesTenThousandGamesWithRegionalEditions() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val many = mutableListOf<GameEntry>()
        for (i in 0 until 5_000) {
            many += regional("Game $i (USA)")
            many += regional("Game $i (Japan)")
        }
        val chosen = mutableListOf<GameEntry>()
        val dialog = LibraryBrowser(activity, many, metadata, chosen::add, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        assertEquals(10_000, rows.count)

        // Search still works
        val search = dialog.findViewById<EditText>(android.R.id.input)
        search.setText("Game 4999")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(2, rows.count)

        // Long-press shows editions action
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(6, menu.listView.count)
        dialog.dismiss()
    }

    @Test
    fun journalActionOpensTheNoteAndKeepsExistingIndicesWithRegionalEditions() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Sonic Adventure (USA)")
        val japan = regional("Sonic Adventure (Japan)")
        val dialog = LibraryBrowser(activity, listOf(usa, japan), metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        val target = rows.getItemAtPosition(0) as GameEntry
        val other = if (target.id == usa.id) japan else usa

        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(6, menu.listView.count)
        assertEquals("Regional editions", menu.listView.adapter.getItem(4).toString())
        assertEquals("Journal", menu.listView.adapter.getItem(5).toString())

        menu.listView.performItemClick(null, 5, 5)
        val journalDialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals("", journalDialog.findViewById<EditText>(android.R.id.edit).text.toString())
        journalDialog.findViewById<EditText>(android.R.id.edit).setText("Boss final en deux essais")
        journalDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("Boss final en deux essais", GameJournal(activity).note(target.id))
        assertEquals("", GameJournal(activity).note(other.id))

        // Journal kept every pre-existing action index: 4 still opens regional editions.
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)
        val editions = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(2, editions.listView.count)
        dialog.dismiss()
    }

    @Test
    fun journalNotesStayWithTheirOwnGameEvenForIdenticalTitles() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val usa = regional("Metroid Prime (USA)")
        val backup = regional("Metroid Prime (USA)", dir = "backup")
        val dialog = LibraryBrowser(activity, listOf(usa, backup), metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        assertEquals(2, rows.count)
        val target = rows.getItemAtPosition(0) as GameEntry
        val other = if (target.id == usa.id) backup else usa

        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        val menu = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(5, menu.listView.count)
        assertEquals("Journal", menu.listView.adapter.getItem(4).toString())
        menu.listView.performItemClick(null, 4, 4)
        val journalDialog = ShadowDialog.getLatestDialog() as AlertDialog
        journalDialog.findViewById<EditText>(android.R.id.edit).setText("disque rayé, garder la copie")
        journalDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals("disque rayé, garder la copie", GameJournal(activity).note(target.id))
        assertEquals("", GameJournal(activity).note(other.id))
        // Save, reopen, then clear: the neighbouring identical title is never touched.
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)
        val reopened = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(
            "disque rayé, garder la copie",
            reopened.findViewById<EditText>(android.R.id.edit).text.toString(),
        )
        reopened.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("disque rayé, garder la copie", GameJournal(activity).note(target.id))
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)
        val clearing = ShadowDialog.getLatestDialog() as AlertDialog
        clearing.findViewById<EditText>(android.R.id.edit).setText("")
        clearing.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(GameJournal(activity).hasNote(target.id))
        assertEquals("", GameJournal(activity).note(other.id))
        dialog.dismiss()
    }

    @Test
    fun journalDialogIsDismissedWithTheBrowser() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = LibraryBrowser(activity, games, metadata, {}, Dispatchers.Main.immediate)
        dialog.show()
        val rows = dialog.findViewById<ListView>(android.R.id.list)
        rows.onItemLongClickListener!!.onItemLongClick(rows, null, 0, 0)
        (ShadowDialog.getLatestDialog() as AlertDialog).listView.performItemClick(null, 4, 4)
        val journalDialog = ShadowDialog.getLatestDialog()
        assertTrue(journalDialog.isShowing)
        dialog.dismiss()
        assertFalse(journalDialog.isShowing)
    }
}
