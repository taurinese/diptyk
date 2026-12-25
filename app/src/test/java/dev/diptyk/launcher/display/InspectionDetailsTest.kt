package dev.diptyk.launcher.display

import android.content.Context
import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.*
import dev.diptyk.launcher.state.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class InspectionDetailsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val game = GameEntry("gc:a", SystemId.GC, "A", "A", File("a.rvz"))
    private fun View.matches(value: String, flags: Int = View.FIND_VIEWS_WITH_TEXT) =
        arrayListOf<View>().also { findViewsWithText(it, value, flags) }

    @Test fun inspectorOpensOnTheShelfAndClosesBeforePuttingTheBoxBack() {
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val owner = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = owner.get()
        val shelf = activity.activeShelfView!!
        GameMetadataStore(app).save(game.id, GameMetadata(
            year = 2007, developer = "Blue", players = "1–4", publisher = "Small", genre = "Racing",
            region = "Europe", description = "Racing across the ice.", coverOverridePath = "/private.png",
        ))
        activity.applyLibraryGames(listOf(game))
        fun press(key: Int) = assertTrue(activity.onKeyDown(key, null))
        press(KeyEvent.KEYCODE_BUTTON_Y)
        press(KeyEvent.KEYCODE_BUTTON_X)
        for (text in listOf("Racing across the ice.", "Blue", "2007", "Small", "1–4", "Europe")) {
            assertTrue(text, shelf.matches(text).isNotEmpty())
        }
        assertTrue(shelf.matches("private.png").isEmpty())
        assertFalse(LibraryMetadataStore(app).isFavorite(game.id))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue(shelf.matches("Racing across the ice.").isEmpty())
        assertTrue(shelf.controller.isInspecting)
        assertEquals(game.id, shelf.controller.selectedGame?.id)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFalse(shelf.controller.isInspecting)
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertTrue(LibraryMetadataStore(app).isFavorite(game.id))
        owner.pause().stop().destroy()
    }

    @Test fun swappedTouchShowsFrenchFallbackAndDropsStaleContent() {
        LauncherLanguage.FRENCH.save(app)
        LauncherSettings(app).swapScreens = true
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val owner = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = owner.get()
        val shelf = activity.activeShelfView!!
        activity.applyLibraryGames(listOf(game))
        shelf.toggleInspect()
        fun touch(label: String) {
            assertTrue(shelf.matches(label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                .single { it.contentDescription == label }.performClick())
        }
        val play = shelf.matches("Jouer", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION).single()
        assertTrue(play.isShown)
        touch("Fiche")
        assertFalse(play.isShown)
        assertTrue(shelf.matches("Aucune information").isNotEmpty())
        touch("Fermer")
        assertTrue(play.isShown)
        assertTrue(shelf.matches("Aucune information").isEmpty())
        touch("Fiche")
        activity.applyLibraryGames(emptyList())
        assertTrue(shelf.matches("Aucune information").isEmpty())
        owner.pause().stop().destroy()
    }
}
