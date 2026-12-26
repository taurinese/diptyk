package dev.diptyk.launcher.companion

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.display.MainActivity
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.state.SessionClock
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.GameJournal
import dev.diptyk.launcher.ui.LaptopAction
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowToast

/**
 * Start the companion before the emulator. Keep it alive while the launcher is stopped
 * and invalidate it on return, display loss, screen swap or a failed game launch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class CompanionIntegrationTest {

    private class TestEnvironment(private val activity: Activity) : CompanionEnvironment {
        var launcherDisplay: Int? = 0
        var displayAvailable: Boolean = true
        var startError: Throwable? = null
        val availabilityChecks = mutableListOf<Int>()
        val starts = mutableListOf<Int>()
        val nonces = mutableListOf<String>()
        val observedBeforeCompanion = mutableListOf<Intent?>()

        override fun launcherDisplayId(): Int? = launcherDisplay

        override fun companionDisplayAvailable(displayId: Int): Boolean {
            availabilityChecks += displayId
            return displayAvailable
        }

        override fun startCompanion(displayId: Int, nonce: String): Boolean {
            // Record whether an emulator intent was already pending.
            observedBeforeCompanion += shadowOf(activity).peekNextStartedActivity()
            starts += displayId
            nonces += nonce
            startError?.let { throw it }
            activity.startActivity(
                GameCompanionActivity.launchIntent(activity, nonce),
                GameCompanionActivity.launchOptions(displayId),
            )
            return true
        }
    }

    private class Launched(
        val controller: ActivityController<MainActivity>,
        val activity: MainActivity,
        val environment: TestEnvironment,
    )

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private val gcA = GameEntry(
        "gc:a",
        SystemId.GC,
        "Metroid Prime",
        "Metroid Prime",
        File("/sdcard/ROMs/gc/Metroid Prime.rvz"),
    )
    private val gcB = GameEntry(
        "gc:b",
        SystemId.GC,
        "Wind Waker",
        "Wind Waker",
        File("/sdcard/ROMs/gc/Wind Waker.rvz"),
    )
    private val ps2A = GameEntry(
        "ps2:a",
        SystemId.PS2,
        "ICO",
        "ICO",
        File("/sdcard/ROMs/ps2/ico.chd"),
    )
    private val ndsA = GameEntry(
        "nds:a",
        SystemId.NDS,
        "Metroid Prime Hunters",
        "Metroid Prime Hunters",
        File("/sdcard/ROMs/nds/Metroid Prime Hunters.nds"),
    )

    private class MutableClock(
        var elapsedMs: Long = 100_000L,
        var wallMs: Long = 1_700_000_000_000L,
        var bootCount: Int = 4,
    ) : SessionClock {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun wallTimeMs(): Long = wallMs
        override fun bootCount(): Int = bootCount
    }

    private val originalFactory = MainActivity.companionEnvironmentFactory
    private val originalClockFactory = MainActivity.sessionClockFactory
    private val originalProbe = GameCompanionActivity.displayProbe
    private var environment: TestEnvironment? = null
    private val clock = MutableClock()

    @Before
    fun setUp() {
        CompanionSession.clearForTest()
        MainActivity.sessionClockFactory = { clock }
        GameCompanionActivity.displayProbe = { CompanionPolicy.COMPANION_DISPLAY_ID }
        // The interaction surface (shelf, controller input) lives on the second display.
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        registerEmulator(
            "org.dolphinemu.dolphinemu",
            "org.dolphinemu.dolphinemu.ui.main.MainActivity",
            Intent.ACTION_MAIN,
            hasRomData = false,
        )
        registerEmulator(
            "me.magnum.melonds",
            "me.magnum.melonds.ui.emulator.EmulatorActivity",
            Intent.ACTION_VIEW,
            hasRomData = true,
        )
        MainActivity.companionEnvironmentFactory = { activity ->
            TestEnvironment(activity).also { environment = it }
        }
    }

    @After
    fun tearDown() {
        MainActivity.companionEnvironmentFactory = originalFactory
        MainActivity.sessionClockFactory = originalClockFactory
        GameCompanionActivity.displayProbe = originalProbe
        CompanionSession.clearForTest()
        listOf(gcA, gcB, ndsA, ps2A).forEach { game ->
            CompanionOptIn(context).setEnabled(game.id, false)
            GameJournal(context).clear(game.id)
        }
    }

    private fun registerEmulator(
        packageName: String,
        activityName: String,
        action: String,
        hasRomData: Boolean,
    ) {
        val component = ComponentName(packageName, activityName)
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(action).apply { if (hasRomData) addDataType("*/*") },
        )
    }

    /** Started intents in launch order (the shadow queue pops most recent first). */
    private fun startedChronologically(activity: Activity): List<Intent> =
        generateSequence { shadowOf(activity).nextStartedActivity }.toList().reversed()

    private fun optIn(game: GameEntry, note: String = "Boss final en deux essais") {
        CompanionOptIn(context).setEnabled(game.id, true)
        GameJournal(context).save(game.id, note)
    }

    private fun launch(game: GameEntry): Launched {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        activity.launcherState.selectConsole(game.systemId.folderName)
        activity.applyLibraryGames(listOf(game))
        assertEquals(game.id, activity.activeShelfView?.controller?.selectedGame?.id)
        assertTrue(activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))
        return Launched(controller, activity, requireNotNull(environment))
    }

    @Test
    fun `starts the journal on display 4 before the emulator and leaves the game last`() {
        optIn(gcA)

        val launched = launch(gcA)

        val started = startedChronologically(launched.activity)
        val companionIntent = started[0]
        val emulatorIntent = started[1]
        assertEquals(GameCompanionActivity::class.java.name, companionIntent.component?.className)
        assertEquals("org.dolphinemu.dolphinemu", emulatorIntent.component?.packageName)
        assertEquals(gcA.romFile.absolutePath, emulatorIntent.getStringExtra("AutoStartFile"))

        assertNull(companionIntent.data)
        assertEquals(
            setOf(GameCompanionActivity.EXTRA_LAUNCH_NONCE),
            requireNotNull(companionIntent.extras).keySet(),
        )
        assertTrue(companionIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(companionIntent.flags and Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(companionIntent.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK != 0)

        // The companion went first, so nothing was pending when it started.
        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), launched.environment.starts)
        assertNull(launched.environment.observedBeforeCompanion.single())

        val launch = requireNotNull(CompanionSession.shared().current())
        assertEquals("Metroid Prime", launch.note.title)
        assertEquals("Boss final en deux essais", launch.note.body)
        // The one extra is the launch nonce and carries no game data.
        assertEquals(launch.nonce, launched.environment.nonces.single())
        assertEquals(launch.nonce, companionIntent.getStringExtra(GameCompanionActivity.EXTRA_LAUNCH_NONCE))
        listOf(gcA.id, gcA.title, "Boss final", gcA.romFile.absolutePath).forEach {
            assertFalse("the intent must not carry '$it'", launch.nonce.contains(it))
        }

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `keeps play session accounting untouched`() {
        optIn(gcA)
        val metadata = LibraryMetadataStore(context)

        val launched = launch(gcA)

        assertTrue(metadata.lastPlayedAt(gcA.id) > 0L)
        assertEquals(0L, metadata.playtimeMs(gcA.id))
        assertNotNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `opens no companion without explicit opt in`() {
        val launched = launch(gcA)

        assertNotNull(shadowOf(launched.activity).nextStartedActivity)
        assertNull(shadowOf(launched.activity).nextStartedActivity)
        assertEquals(emptyList<Int>(), launched.environment.starts)
        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `opens no companion for a dual screen game even when opted in`() {
        optIn(ndsA)

        val launched = launch(ndsA)

        // The emulator still launched: the game keeps both panels.
        assertEquals(
            "me.magnum.melonds",
            shadowOf(launched.activity).nextStartedActivity.component?.packageName,
        )
        assertEquals(emptyList<Int>(), launched.environment.starts)
        assertEquals(emptyList<Int>(), launched.environment.availabilityChecks)
        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `opens no companion when the launcher is not on the main display`() {
        optIn(gcB)
        MainActivity.companionEnvironmentFactory = { activity ->
            TestEnvironment(activity).apply { launcherDisplay = 4 }.also { environment = it }
        }

        val launched = launch(gcB)

        assertEquals(emptyList<Int>(), launched.environment.starts)
        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `opens no companion for a blank note`() {
        optIn(gcA, note = "   ")

        val launched = launch(gcA)

        assertEquals(emptyList<Int>(), launched.environment.starts)
        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `opens no companion when the second panel is not attached`() {
        optIn(gcA)
        MainActivity.companionEnvironmentFactory = { activity ->
            TestEnvironment(activity).apply { displayAvailable = false }.also { environment = it }
        }

        val launched = launch(gcA)

        assertEquals(emptyList<Int>(), launched.environment.starts)
        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `a companion failure never blocks the emulator`() {
        optIn(gcA)
        MainActivity.companionEnvironmentFactory = { activity ->
            TestEnvironment(activity).apply { startError = IllegalStateException("display refused") }
                .also { environment = it }
        }

        val launched = launch(gcA)

        // The game still started, and it is still the last thing launched.
        val started = startedChronologically(launched.activity)
        assertEquals(1, started.size)
        assertEquals("org.dolphinemu.dolphinemu", started.single().component?.packageName)
        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), launched.environment.starts)
        assertNull(CompanionSession.shared().current())
        assertFalse(launched.activity.isFinishing)

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `an emulator failure rolls back the companion it started`() {
        // No emulator is registered for PS2, so the launch fails after the companion went first.
        optIn(ps2A)
        val launched = launch(ps2A)

        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), launched.environment.starts)
        // Nothing else was started: the emulator never launched.
        assertEquals(
            listOf(context.packageName),
            startedChronologically(launched.activity).map { it.component?.packageName },
        )
        // The pending companion is rolled back instead of appearing later.
        assertNull(CompanionSession.shared().current())
        assertNotNull(ShadowToast.getTextOfLatestToast())
        val rolledBack = Robolectric.buildActivity(
            GameCompanionActivity::class.java,
            GameCompanionActivity.launchIntent(context, launched.environment.nonces.single()),
        ).setup().get()
        assertTrue(rolledBack.isFinishing)
        assertNull(rolledBack.findViewById<View>(android.R.id.text1))
        assertFalse(launched.activity.isFinishing)

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `returning to the launcher closes the companion and blocks a delayed surface`() {
        optIn(gcA)
        val launched = launch(gcA)
        val delivered = requireNotNull(CompanionSession.shared().current())
        val closer = RecordingCloser()
        CompanionSession.shared().claim(delivered.nonce, closer)

        launched.controller.pause().resume()

        assertNull(CompanionSession.shared().current())
        assertEquals(1, closer.closed)

        // The user launches another game whose note opens a new companion, then A is delivered late.
        val newer = CompanionSession.shared()
            .open(CompanionKind.JOURNAL, CompanionNote("Wind Waker", "note B"))
        val delayed = Robolectric
            .buildActivity(
                GameCompanionActivity::class.java,
                GameCompanionActivity.launchIntent(context, delivered.nonce),
            )
            .setup()
            .get()

        assertTrue(delayed.isFinishing)
        assertNull(delayed.findViewById<View>(android.R.id.text1))
        assertEquals("note B", CompanionSession.shared().current()?.note?.body)

        val current = Robolectric
            .buildActivity(
                GameCompanionActivity::class.java,
                GameCompanionActivity.launchIntent(context, newer.nonce),
            )
            .setup()
            .get()
        assertFalse(current.isFinishing)
        assertEquals("note B", current.findViewById<TextView>(android.R.id.text1).text.toString())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `the companion stays on the second panel while the launcher is stopped`() {
        optIn(gcA)
        val launched = launch(gcA)
        val closer = RecordingCloser()
        CompanionSession.shared().claim(CompanionSession.shared().current()!!.nonce, closer)
        assertNotNull(launched.activity.activePresentation)

        // The full-screen emulator covers the launcher: everything else is torn down, not the note.
        launched.controller.pause().stop()

        assertNotNull(CompanionSession.shared().current())
        assertEquals(0, closer.closed)
        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), launched.environment.starts)
        // Normal stop teardown is untouched.
        assertNull(launched.activity.activePresentation)
        assertFalse(launched.activity.launcherState.uiState.value.secondaryDisplayConnected)
        assertTrue(launched.activity.activeInteractionHost == null)

        launched.controller.destroy()
    }

    @Test
    fun `restarting the launcher closes the companion once and counts playtime once`() {
        optIn(gcA)
        val closer = RecordingCloser()
        val metadata = LibraryMetadataStore(context)
        val launched = launch(gcA)
        CompanionSession.shared().claim(CompanionSession.shared().current()!!.nonce, closer)

        launched.controller.pause().stop()
        clock.elapsedMs += 18 * 60_000L
        launched.controller.start().resume()

        assertNull(CompanionSession.shared().current())
        assertEquals(1, closer.closed)
        assertEquals(18 * 60_000L, metadata.playtimeMs(gcA.id))

        // Another round trip closes nothing twice and counts nothing twice.
        launched.controller.pause().stop().start().resume()
        assertNull(CompanionSession.shared().current())
        assertEquals(1, closer.closed)
        assertEquals(18 * 60_000L, metadata.playtimeMs(gcA.id))

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `a companion delivered after the launcher restarted shows nothing`() {
        optIn(gcA)
        val launched = launch(gcA)
        val delivered = requireNotNull(CompanionSession.shared().current())

        launcherStaysAway(launched)   // stop: the note must still be up
        launched.controller.start().resume()

        // A newer game opens its own note before the delayed intent is finally created.
        val newer = CompanionSession.shared()
            .open(CompanionKind.JOURNAL, CompanionNote("Wind Waker", "note B"))
        val delayed = Robolectric.buildActivity(
            GameCompanionActivity::class.java,
            GameCompanionActivity.launchIntent(context, delivered.nonce),
        ).setup().get()

        assertTrue(delayed.isFinishing)
        assertNull(delayed.findViewById<View>(android.R.id.text1))
        assertEquals("note B", CompanionSession.shared().current()?.note?.body)

        val current = Robolectric.buildActivity(
            GameCompanionActivity::class.java,
            GameCompanionActivity.launchIntent(context, newer.nonce),
        ).setup().get()
        assertFalse(current.isFinishing)
        assertEquals("note B", current.findViewById<TextView>(android.R.id.text1).text.toString())

        launched.controller.pause().stop().destroy()
    }

    private fun launcherStaysAway(launched: Launched) {
        launched.controller.pause().stop()
        assertNotNull(CompanionSession.shared().current())
    }

    @Test
    fun `losing display 4 closes the companion`() {
        optIn(gcA)
        val launched = launch(gcA)
        val closer = RecordingCloser()
        CompanionSession.shared().claim(CompanionSession.shared().current()!!.nonce, closer)
        assertNotNull(CompanionSession.shared().current())

        launched.activity.handleDisplayRemoved(CompanionPolicy.COMPANION_DISPLAY_ID)

        assertNull(CompanionSession.shared().current())
        assertEquals(1, closer.closed)

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `a display change closes the companion only once the panel is gone`() {
        optIn(gcA)
        val launched = launch(gcA)
        // Make the built-in panel exist so a change event is about a real display.
        repeat(4) {
            if (launched.activity.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(CompanionPolicy.COMPANION_DISPLAY_ID) == null
            ) {
                ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
            }
        }
        assertNotNull(
            launched.activity.getSystemService(DisplayManager::class.java)
                ?.getDisplay(CompanionPolicy.COMPANION_DISPLAY_ID),
        )
        assertNotNull(CompanionSession.shared().current())

        // A mode change on a panel that is still attached keeps the journal up.
        launched.activity.handleDisplayChanged(CompanionPolicy.COMPANION_DISPLAY_ID)
        assertNotNull(CompanionSession.shared().current())

        // The panel goes away: the next event for it closes the companion.
        ShadowDisplayManager.removeDisplay(CompanionPolicy.COMPANION_DISPLAY_ID)
        launched.activity.handleDisplayChanged(CompanionPolicy.COMPANION_DISPLAY_ID)

        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `swapping screens closes the companion`() {
        optIn(gcA)
        val launched = launch(gcA)
        assertNotNull(CompanionSession.shared().current())

        launched.activity.launcherState.selectZone(StudioZone.PC)
        repeat(LaptopAction.SWAP_SCREENS.ordinal) {
            assertTrue(launched.activity.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null))
        }
        assertTrue(launched.activity.onKeyDown(KeyEvent.KEYCODE_BUTTON_A, null))

        assertNull(CompanionSession.shared().current())

        launched.controller.pause().stop().destroy()
    }

    @Test
    fun `the manifest keeps the companion private and excluded from recents`() {
        val pm = context.packageManager
        val companion = pm.getActivityInfo(ComponentName(context, GameCompanionActivity::class.java), 0)
        val main = pm.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertFalse("the companion must not be exported", companion.exported)
        assertTrue(companion.enabled)
        assertNotEquals(
            "the companion needs its own task affinity",
            main.taskAffinity,
            companion.taskAffinity,
        )
        val launchers = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).mapNotNull { it.activityInfo?.name }
        assertFalse(launchers.contains(GameCompanionActivity::class.java.name))
        assertEquals(
            "the companion must not need overlay permission",
            PackageManager.PERMISSION_DENIED,
            pm.checkPermission(Manifest.permission.SYSTEM_ALERT_WINDOW, context.packageName),
        )
    }

    @Test
    fun `the real environment refuses the second panel without the platform feature`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS, false)
        repeat(4) { ShadowDisplayManager.addDisplay("w1240dp-h1080dp") }

        assertFalse(
            AndroidCompanionEnvironment(activity)
                .companionDisplayAvailable(CompanionPolicy.COMPANION_DISPLAY_ID),
        )
    }

    @Test
    fun `the real environment fails closed when the platform gate denies or throws`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS, true)
        repeat(4) { ShadowDisplayManager.addDisplay("w1240dp-h1080dp") }
        assertNotNull(
            activity.getSystemService(DisplayManager::class.java)
                ?.getDisplay(CompanionPolicy.COMPANION_DISPLAY_ID),
        )

        val environment = AndroidCompanionEnvironment(activity)

        // The panel is valid and the feature is present, but the platform does not allow the start
        // on the host: no companion is attempted, and the verdict is never guessed as "allowed".
        assertFalse(environment.companionDisplayAvailable(CompanionPolicy.COMPANION_DISPLAY_ID))
        // No other display is ever offered to the companion.
        assertFalse(environment.companionDisplayAvailable(1))
    }

    @Test
    fun `the real environment reads the launcher display from its window`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        // The launcher window lives on the main display, the only place the gate accepts.
        assertEquals(
            Display.DEFAULT_DISPLAY,
            AndroidCompanionEnvironment(activity).launcherDisplayId(),
        )
        activity.finish()
    }

    private class RecordingCloser : CompanionCloser {
        var closed = 0
        override fun closeCompanion() {
            closed++
        }
    }
}
