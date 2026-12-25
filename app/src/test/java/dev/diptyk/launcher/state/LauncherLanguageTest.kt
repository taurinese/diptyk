package dev.diptyk.launcher.state

import android.content.Context
import android.content.res.Configuration
import android.view.View
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.LaptopZoneView
import dev.diptyk.launcher.ui.ShelfFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LauncherLanguageTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private fun system(locale: Locale) = app.createConfigurationContext(Configuration().apply { setLocale(locale) })

    private fun View.containsText(text: String, flags: Int = View.FIND_VIEWS_WITH_TEXT): Boolean =
        ArrayList<View>().also { findViewsWithText(it, text, flags) }.isNotEmpty()

    @Test
    fun automaticUsesFrenchForCanadianFrenchAndEnglishForUnsupportedLocales() {
        assertEquals(LauncherLanguage.SYSTEM, LauncherLanguage.current(app))
        val french = system(Locale.CANADA_FRENCH)
        val unsupported = system(Locale.GERMAN)
        assertTrue(LaptopZoneView(french).containsText("Dossiers de jeux"))
        assertTrue(LaptopZoneView(unsupported).containsText("Game folders"))
    }

    @Test
    fun manualOverridePersistsAcrossFreshDisplayContextsAndResetsToSystem() {
        val us = system(Locale.US)
        LauncherLanguage.FRENCH.save(us)
        assertEquals(LauncherLanguage.FRENCH, LauncherLanguage.current(system(Locale.UK)))
        assertEquals("fr", LauncherLanguage.wrap(us).resources.configuration.locales[0].language)
        val laptop = LaptopZoneView(system(Locale.US))
        assertTrue(laptop.containsText("Dossiers de jeux"))
        assertFalse(laptop.containsText("Game folders"))
        laptop.setServerState(true, null, 8080, "246810")
        assertTrue(laptop.containsText("246810"))
        assertTrue(laptop.containsText("HTTP non chiffré"))
        LauncherLanguage.ENGLISH.save(us)
        val frenchDisplay = system(Locale.FRANCE)
        val switched = LaptopZoneView(frenchDisplay)
        assertTrue(switched.containsText("Game folders"))
        switched.setServerState(true, null, 8080, "654321")
        assertTrue(switched.containsText("Unencrypted HTTP"))
        LauncherLanguage.SYSTEM.save(us)
        assertTrue(LaptopZoneView(frenchDisplay).containsText("Dossiers de jeux"))
        assertEquals("en", us.resources.configuration.locales[0].language)
    }

    @Test
    fun actualShelfLabelsEmptyStatesAndAccessibilityFollowLanguage() {
        val french = system(Locale.FRANCE)
        LauncherLanguage.ENGLISH.save(french)
        val shelf = BottomShelfView(french, CoverCache(app.cacheDir), {})
        shelf.setGames(emptyList())
        assertTrue(shelf.containsText("No games found"))
        assertTrue(shelf.containsText("Library", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION))
        shelf.setFilterMode(ShelfFilterMode.FAVORITES)
        assertTrue(shelf.containsText("No favorites"))
        LauncherLanguage.FRENCH.save(french)
        val next = BottomShelfView(french, CoverCache(app.cacheDir), {})
        next.setGames(emptyList())
        assertTrue(next.containsText("Aucun jeu détecté"))
        assertTrue(next.containsText("Bibliothèque", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION))
        next.setFilterMode(ShelfFilterMode.RECENTS)
        assertTrue(next.containsText("Aucun jeu récent"))
    }

    @Test
    @Config(qualifiers = "fr-rFR", sdk = [33])
    fun manualEnglishOnFrenchDeviceReachesBackupDrawerAndStorage() {
        LauncherLanguage.ENGLISH.save(app)
        val owner = org.robolectric.Robolectric.buildActivity(dev.diptyk.launcher.display.MainActivity::class.java).setup()
        val activity = owner.get()
        fun latest() = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        dev.diptyk.launcher.library.StorageRoots(activity).edit(activity) {}
        assertTrue(latest().window!!.decorView.containsText("Access your games"))
        latest().dismiss()
        dev.diptyk.launcher.apps.AndroidAppsDialog(activity).show()
        assertTrue(latest().window!!.decorView.containsText("Android settings"))
        latest().dismiss()
        val laptop = dev.diptyk.launcher.ui.LaptopAction.BACKUP.ordinal
        val display = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        activity.handleDisplayChanged(display)
        val zone = activity.activeLaptopZoneView!!
        zone.moveFocus(laptop)
        zone.confirmAction()
        val list = (latest() as android.app.AlertDialog).listView
        assertEquals("Export", list.adapter.getItem(0))
        assertEquals("Restore", list.adapter.getItem(1))
        latest().dismiss()
        owner.pause().stop().destroy()
    }

    @Test
    fun fileAndGameCountsFollowTheActiveLocale() {
        val french = system(Locale.FRANCE).resources
        val english = system(Locale.US).resources
        fun counts(resources: android.content.res.Resources, id: Int) =
            (0..2).map { resources.getQuantityString(id, it, it) }
        assertEquals(listOf("0 jeu", "1 jeu", "2 jeux"), counts(french, R.plurals.game_count))
        assertEquals(listOf("0 games", "1 game", "2 games"), counts(english, R.plurals.game_count))
        assertEquals(listOf("0 fichier reçu", "1 fichier reçu", "2 fichiers reçus"),
            counts(french, R.plurals.received_files))
        assertEquals(listOf("0 files received", "1 file received", "2 files received"),
            counts(english, R.plurals.received_files))
    }
}
