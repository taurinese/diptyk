package dev.diptyk.launcher.companion

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

/**
 * The private second-panel surface: what it renders, that it stays out of the controller's way,
 * that it never shows a note on the wrong (or a vanished) display, and that an intent delivered for
 * an older launch can never claim, resurrect or clear the newer one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class GameCompanionActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val session get() = CompanionSession.shared()
    private val originalProbe = GameCompanionActivity.displayProbe

    private val note = CompanionNote("Metroid Prime", "Boss final en deux essais\nPuis la caverne")

    @Before
    fun setUp() {
        CompanionSession.clearForTest()
        GameCompanionActivity.displayProbe = { CompanionPolicy.COMPANION_DISPLAY_ID }
    }

    @After
    fun tearDown() {
        CompanionSession.clearForTest()
        GameCompanionActivity.displayProbe = originalProbe
    }

    private fun start(nonce: String = requireNotNull(session.current()).nonce): GameCompanionActivity =
        Robolectric.buildActivity(
            GameCompanionActivity::class.java,
            GameCompanionActivity.launchIntent(context, nonce),
        ).setup().get()

    private fun surfaceOf(activity: GameCompanionActivity): ViewGroup =
        activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup

    @Test
    fun `renders the note and its title on a dark readable surface`() {
        session.open(CompanionKind.JOURNAL, note)

        val activity = start()

        assertFalse(activity.isFinishing)
        assertEquals("Metroid Prime", activity.findViewById<TextView>(android.R.id.title).text.toString())
        val body = activity.findViewById<TextView>(android.R.id.text1)
        assertEquals(note.body, body.text.toString())
        assertTrue("note text must be readable", Color.luminance(body.currentTextColor) > 0.5f)
        assertTrue("note text must be legible", body.textSize >= 14f)

        val surface = surfaceOf(activity).background as ColorDrawable
        assertEquals(255, Color.alpha(surface.color))
        assertTrue("companion surface must be dark", Color.luminance(surface.color) < 0.1f)
    }

    @Test
    fun `long notes scroll and the surface never takes controller focus`() {
        session.open(CompanionKind.JOURNAL, note)

        val activity = start()
        val surface = surfaceOf(activity)
        val scroll = (0 until surface.childCount)
            .map { surface.getChildAt(it) }
            .filterIsInstance<ScrollView>()
            .single()
        val body = activity.findViewById<View>(android.R.id.text1)
        assertTrue(scroll.isVerticalScrollBarEnabled)
        assertEquals(scroll, body.parent)

        val flags = activity.window.attributes.flags
        assertTrue(
            "window must not take focus from the game",
            flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0,
        )
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
        assertTrue("the note is private: no screenshots", flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        assertFalse(surface.isFocusable)
        assertFalse(scroll.isFocusable)
        assertFalse(body.isFocusable)
    }

    @Test
    fun `the close button ends the companion and releases its launch`() {
        session.open(CompanionKind.JOURNAL, note)
        val activity = start()

        activity.findViewById<View>(android.R.id.button1).performClick()

        assertTrue(activity.isFinishing)
        assertNull(session.current())
    }

    @Test
    fun `an English launcher gets an English close label`() {
        session.open(CompanionKind.JOURNAL, note)

        assertEquals("Close", start().findViewById<TextView>(android.R.id.button1).text.toString())
    }

    @Test
    @Config(sdk = [33], qualifiers = "fr")
    fun `a French launcher gets a French close label`() {
        session.open(CompanionKind.JOURNAL, note)

        assertEquals("Fermer", start().findViewById<TextView>(android.R.id.button1).text.toString())
    }

    @Test
    fun `nothing is rendered on a display other than the built-in second panel`() {
        session.open(CompanionKind.JOURNAL, note)
        GameCompanionActivity.displayProbe = { 1 }

        val activity = start()

        assertTrue(activity.isFinishing)
        assertNull(activity.findViewById<TextView>(android.R.id.text1))
        // The launch is still available for a legitimate surface.
        assertNotNull(session.current())
    }

    @Test
    fun `nothing is rendered when the display cannot be read`() {
        session.open(CompanionKind.JOURNAL, note)
        GameCompanionActivity.displayProbe = { null }

        assertTrue(start().isFinishing)
    }

    @Test
    fun `a delayed surface created after the launcher returned shows no note`() {
        val launch = session.open(CompanionKind.JOURNAL, note)
        session.close()

        val activity = start(launch.nonce)

        assertTrue(activity.isFinishing)
        assertNull(activity.findViewById<TextView>(android.R.id.text1))
    }

    @Test
    fun `a pending surface delivered after its launch closed never claims the newer launch`() {
        val older = session.open(CompanionKind.JOURNAL, CompanionNote("Metroid Prime", "note A"))
        session.release(older)
        val newer = session.open(CompanionKind.JOURNAL, CompanionNote("Wind Waker", "note B"))

        // A is delivered late, after B started: it must show nothing and leave B alone.
        val delayed = start(older.nonce)

        assertTrue(delayed.isFinishing)
        assertNull(delayed.findViewById<View>(android.R.id.text1))
        assertEquals("note B", session.current()?.note?.body)

        // B, delivered after A, is the surface that renders.
        val current = start(newer.nonce)
        assertFalse(current.isFinishing)
        assertEquals("note B", current.findViewById<TextView>(android.R.id.text1).text.toString())
    }

    @Test
    fun `an intent without a launch nonce shows nothing`() {
        session.open(CompanionKind.JOURNAL, note)

        val activity = Robolectric.buildActivity(GameCompanionActivity::class.java).setup().get()

        assertTrue(activity.isFinishing)
        assertNull(activity.findViewById<TextView>(android.R.id.text1))
        assertNotNull(session.current())
    }

    @Test
    fun `a replaced launch closes the visible surface without opening a second one`() {
        val first = session.open(CompanionKind.JOURNAL, note)
        val activity = start()
        assertFalse(activity.isFinishing)
        assertNotNull(activity.currentLaunch())

        session.open(CompanionKind.JOURNAL, CompanionNote("ICO", "Tour 3"))

        assertTrue(activity.isFinishing)
        assertNull(activity.currentLaunch())
        assertEquals("Tour 3", session.current()?.note?.body)
        assertNotNull(first.nonce)
    }

    @Test
    fun `display events keep the note up while this window is still on the built-in panel`() {
        session.open(CompanionKind.JOURNAL, note)
        val activity = start()
        assertFalse(activity.isFinishing)

        // Any display event re-checks the window's own panel, and it is still display 4.
        activity.handleCompanionDisplayEvent(1)
        activity.handleCompanionDisplayEvent(CompanionPolicy.COMPANION_DISPLAY_ID)
        assertFalse(activity.isFinishing)
        assertNotNull(session.current())
    }

    @Test
    fun `the companion is torn down when it moved even though display 4 still exists`() {
        session.open(CompanionKind.JOURNAL, note)
        val activity = start()
        assertFalse(activity.isFinishing)
        // The built-in panel is still enumerated...
        assertNotNull(activity.getSystemService(DisplayManager::class.java)?.getDisplay(0))

        // ...but this window has been moved elsewhere, then the platform reports a display change.
        GameCompanionActivity.displayProbe = { 5 }
        activity.handleCompanionDisplayEvent(CompanionPolicy.COMPANION_DISPLAY_ID)

        assertTrue(activity.isFinishing)
        assertNull(session.current())
    }

    @Test
    fun `a vanished display closes the companion`() {
        session.open(CompanionKind.JOURNAL, note)
        val activity = start()
        assertFalse(activity.isFinishing)

        GameCompanionActivity.displayProbe = { null }
        activity.handleCompanionDisplayEvent(1)

        assertTrue(activity.isFinishing)
        assertNull(session.current())
    }

    @Test
    fun `destroying the surface releases the session for the next launch`() {
        session.open(CompanionKind.JOURNAL, note)
        val controller = Robolectric.buildActivity(
            GameCompanionActivity::class.java,
            GameCompanionActivity.launchIntent(context, session.current()!!.nonce),
        )
        controller.setup()

        controller.pause().stop().destroy()

        assertNull(session.current())
    }

    @Test
    fun `the launch intent carries the nonce and nothing else`() {
        val launch = session.open(CompanionKind.JOURNAL, note)

        val intent = GameCompanionActivity.launchIntent(context, launch.nonce)

        assertEquals(GameCompanionActivity::class.java.name, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
        assertNull(intent.data)
        assertEquals(setOf(GameCompanionActivity.EXTRA_LAUNCH_NONCE), requireNotNull(intent.extras).keySet())
        assertEquals(launch.nonce, intent.getStringExtra(GameCompanionActivity.EXTRA_LAUNCH_NONCE))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS != 0)
        // A delayed or finishing task must never be brought forward instead of a new one.
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK != 0)
        // The single extra is opaque: no title, no note, no path, no game id.
        listOf("Metroid Prime", "Boss final", note.body, "/sdcard", "gc:").forEach {
            assertFalse("intent must not carry '$it'", intent.extras.toString().contains(it))
        }

        val options = GameCompanionActivity.launchOptions(CompanionPolicy.COMPANION_DISPLAY_ID)
        assertEquals(
            CompanionPolicy.COMPANION_DISPLAY_ID,
            options.getInt("android.activity.launchDisplayId"),
        )
    }
}
