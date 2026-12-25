package dev.diptyk.launcher.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.*
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShelfTouchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val library = LibraryMetadataStore(context)
    private val game = GameEntry("gc:a", SystemId.GC, "A", "A", File("a.rvz"))
    private val played = mutableListOf<GameEntry>()
    private val shelf = BottomShelfView(context, CoverCache(context.cacheDir), { played.add(it) }, library)
        .apply { setGames(listOf(game)) }

    @Test fun labeledButtonsAffectOnlyTheSelectedGame() {
        fun tap(name: Int) {
            val label = context.getString(name)
            val button = shelf.descendants.single { it.isClickable && it.contentDescription == label }
            assertTrue(button.performClick())
        }
        tap(R.string.shelf_favorite)
        assertTrue(library.isFavorite(game.id))
        tap(R.string.shelf_inspect)
        assertTrue(shelf.controller.isInspecting)
        tap(R.string.shelf_put_back)
        assertFalse(shelf.controller.isInspecting)
        tap(R.string.shelf_play)
        assertEquals(listOf(game), played)
    }

    @Test fun assistiveClickAndTouchEachTriggerExactlyOnce() {
        assertTrue(shelf.performClick())
        assertTrue(shelf.controller.isInspecting)
        fun event(target: View, action: Int) {
            val motion = MotionEvent.obtain(0, 0, action, 50f, 50f, 0)
            target.dispatchTouchEvent(motion)
            motion.recycle()
        }
        event(shelf, MotionEvent.ACTION_DOWN)
        event(shelf, MotionEvent.ACTION_CANCEL)
        assertTrue(shelf.controller.isInspecting)
        event(shelf, MotionEvent.ACTION_DOWN)
        event(shelf, MotionEvent.ACTION_UP)
        assertFalse(shelf.controller.isInspecting)
        val chosen = mutableListOf<String>()
        val switcher = ConsoleSwitcherView(context) { chosen += it }
        assertTrue(switcher.performClick())
        event(switcher, MotionEvent.ACTION_DOWN)
        event(switcher, MotionEvent.ACTION_UP)
        assertEquals(List(2) { switcher.activeConsoleId }, chosen)
        assertTrue(played.isEmpty())
    }
}
