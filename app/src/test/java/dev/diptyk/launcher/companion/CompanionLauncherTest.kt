package dev.diptyk.launcher.companion

import dev.diptyk.launcher.library.SystemId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Orchestration of one companion launch: the gate runs before any start, the note never leaves the
 * process, and a failed start leaves no session able to resurrect a note later.
 */
class CompanionLauncherTest {

    private class FakeEnvironment(
        var launcherDisplay: Int? = 0,
        var displayAvailable: Boolean = true,
        var startResult: Boolean = true,
        var startError: Throwable? = null,
    ) : CompanionEnvironment {
        val availabilityChecks = mutableListOf<Int>()
        val starts = mutableListOf<Int>()
        val nonces = mutableListOf<String>()

        override fun launcherDisplayId(): Int? = launcherDisplay

        override fun companionDisplayAvailable(displayId: Int): Boolean {
            availabilityChecks += displayId
            return displayAvailable
        }

        override fun startCompanion(displayId: Int, nonce: String): Boolean {
            starts += displayId
            nonces += nonce
            startError?.let { throw it }
            return startResult
        }
    }

    private val session = CompanionSession()
    private val environment = FakeEnvironment()
    private val launcher = CompanionLauncher(environment, session)

    /** Counts reads so a test can prove an opted-out game never has its note loaded. */
    private class NoteSource(var text: String) {
        var reads = 0

        fun read(): String {
            reads++
            return text
        }
    }

    private fun request(
        systemId: SystemId = SystemId.GC,
        note: String = "Boss final en deux essais",
        optedIn: Boolean = true,
        title: String = "Metroid Prime",
        source: NoteSource = NoteSource(note),
    ) = CompanionRequest(title, systemId, optedIn, source::read)

    private fun shown(outcome: CompanionOutcome): CompanionLaunch {
        assertTrue("expected a shown companion, got $outcome", outcome is CompanionOutcome.Shown)
        return (outcome as CompanionOutcome.Shown).launch
    }

    private fun skipped(outcome: CompanionOutcome, reason: CompanionSkip) {
        assertEquals(CompanionOutcome.Skipped(reason), outcome)
    }

    @After
    fun tearDown() {
        launcher.close()
    }

    @Test
    fun `an opted in game with a note opens the journal on display 4`() {
        val launch = shown(launcher.show(request()))

        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), environment.starts)
        assertEquals(CompanionKind.JOURNAL, launch.kind)
        assertEquals("Metroid Prime", launch.note.title)
        assertEquals("Boss final en deux essais", launch.note.body)
        assertEquals(listOf(launch.nonce), environment.nonces)
        assertEquals(launch, session.current())
    }

    @Test
    fun `a game without explicit opt in never opens a companion`() {
        val source = NoteSource("note privée")
        skipped(launcher.show(request(optedIn = false, source = source)), CompanionSkip.NOT_OPTED_IN)

        assertEquals(emptyList<Int>(), environment.starts)
        assertNull(session.current())
        assertEquals("an opted-out game must never have its note loaded", 0, source.reads)
    }

    @Test
    fun `the note is loaded once per accepted launch`() {
        val source = NoteSource("Boss final en deux essais")

        val launch = shown(launcher.show(request(source = source)))

        assertEquals(1, source.reads)
        assertEquals("Boss final en deux essais", launch.note.body)
    }

    @Test
    fun `a blank or whitespace only note never opens a companion`() {
        skipped(launcher.show(request(note = "")), CompanionSkip.BLANK_NOTE)
        skipped(launcher.show(request(note = "  \n\t ")), CompanionSkip.BLANK_NOTE)

        assertEquals(emptyList<Int>(), environment.starts)
        assertNull(session.current())
    }

    @Test
    fun `dual screen games never open a companion even when opted in`() {
        skipped(launcher.show(request(systemId = SystemId.NDS)), CompanionSkip.SYSTEM_EXCLUDED)
        skipped(launcher.show(request(systemId = SystemId.N3DS)), CompanionSkip.SYSTEM_EXCLUDED)

        assertEquals(emptyList<Int>(), environment.starts)
        assertEquals(emptyList<Int>(), environment.availabilityChecks)
    }

    @Test
    fun `the launcher must itself be on the main display`() {
        environment.launcherDisplay = 1
        skipped(launcher.show(request()), CompanionSkip.LAUNCHER_NOT_ON_DISPLAY_0)

        environment.launcherDisplay = null
        skipped(launcher.show(request()), CompanionSkip.LAUNCHER_NOT_ON_DISPLAY_0)

        assertEquals(emptyList<Int>(), environment.starts)
    }

    @Test
    fun `only the built-in second panel is ever considered`() {
        shown(launcher.show(request()))

        assertEquals(listOf(CompanionPolicy.COMPANION_DISPLAY_ID), environment.availabilityChecks)
    }

    @Test
    fun `an attached but unusable panel is not attempted`() {
        environment.displayAvailable = false
        skipped(launcher.show(request()), CompanionSkip.DISPLAY_UNAVAILABLE)

        assertEquals(emptyList<Int>(), environment.starts)
        assertNull(session.current())
    }

    @Test
    fun `a refused start leaves no note behind`() {
        environment.startResult = false
        skipped(launcher.show(request()), CompanionSkip.START_FAILED)

        assertNull(session.current())
    }

    @Test
    fun `a crashing start is contained and leaves no note behind`() {
        environment.startError = IllegalStateException("no such display")

        skipped(launcher.show(request()), CompanionSkip.START_FAILED)

        assertNull(session.current())
    }

    @Test
    fun `an ineligible launch closes the companion shown earlier`() {
        val closer = object : CompanionCloser {
            var closed = 0
            override fun closeCompanion() {
                closed++
            }
        }
        shown(launcher.show(request()))
        session.claim(session.current()!!.nonce, closer)

        skipped(launcher.show(request(systemId = SystemId.NDS)), CompanionSkip.SYSTEM_EXCLUDED)

        assertNull(session.current())
        assertEquals(1, closer.closed)
    }

    @Test
    fun `each launch is started with its own opaque nonce`() {
        val first = shown(launcher.show(request()))
        launcher.close()
        val second = shown(launcher.show(request()))

        assertNotEquals(first.nonce, second.nonce)
        assertEquals(listOf(first.nonce, second.nonce), environment.nonces)
        listOf("gc:", "Metroid", "Boss").forEach {
            assertFalse("nonce must carry no game data", first.nonce.contains(it))
        }
    }

    @Test
    fun `close releases a running companion`() {
        shown(launcher.show(request()))
        assertNotNull(session.current())

        launcher.close()

        assertNull(session.current())
    }
}
