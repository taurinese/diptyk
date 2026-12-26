package dev.diptyk.launcher.companion

import dev.diptyk.launcher.library.SystemId
import java.lang.ref.WeakReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ownership rules of an in-game companion launch: one launch at a time, one surface per launch,
 * and a surface delivered for an older launch can neither claim, resurrect nor clear a newer one.
 */
class CompanionSessionTest {

    private class RecordingCloser : CompanionCloser {
        var closed = 0
        override fun closeCompanion() {
            closed++
        }
    }

    private val session = CompanionSession()

    private fun note(title: String = "Metroid Prime", body: String = "Boss final en deux essais") =
        CompanionNote(title, body)

    @After
    fun tearDown() {
        session.close()
        CompanionSession.clearForTest()
    }

    @Test
    fun `every launch has its own nonce and replaces the previous one`() {
        val first = session.open(CompanionKind.JOURNAL, note(body = "premier"))
        val second = session.open(CompanionKind.JOURNAL, note(body = "second"))

        assertNotEquals(first.nonce, second.nonce)
        assertSame(second, session.current())
        assertEquals("second", session.current()?.note?.body)
    }

    @Test
    fun `opening a launch closes the surface it replaces`() {
        val closer = RecordingCloser()
        session.open(CompanionKind.JOURNAL, note())
        session.claim(session.current()!!.nonce, closer)

        session.open(CompanionKind.JOURNAL, note(body = "suivant"))

        assertEquals(1, closer.closed)
    }

    @Test
    fun `claim hands the active launch to exactly one live surface`() {
        val launch = session.open(CompanionKind.JOURNAL, note())
        val owner = RecordingCloser()
        val other = RecordingCloser()

        assertSame(launch, session.claim(launch.nonce, owner))
        assertNull(session.claim(launch.nonce, other))
        // The owner may re-claim; a second window must never open on the same launch.
        assertSame(launch, session.claim(launch.nonce, owner))
    }

    @Test
    fun `a surface delivered with the wrong nonce claims nothing`() {
        val launch = session.open(CompanionKind.JOURNAL, note())

        assertNull(session.claim("", RecordingCloser()))
        assertNull(session.claim(launch.nonce + "x", RecordingCloser()))
        assertSame(launch, session.current())
    }

    @Test
    fun `a pending surface delivered after its launch closed cannot claim the newer launch`() {
        // A opens, the user cancels it (release, surface not yet created), B opens, then A arrives.
        val a = session.open(CompanionKind.JOURNAL, note(body = "note A"))
        session.release(a)
        val b = session.open(CompanionKind.JOURNAL, note(body = "note B"))

        val delayedA = RecordingCloser()
        assertNull(session.claim(a.nonce, delayedA))
        assertSame(b, session.current())
        assertEquals(0, delayedA.closed)

        // B, delivered after A, still owns the session.
        val ownerB = RecordingCloser()
        assertSame(b, session.claim(b.nonce, ownerB))
        assertSame(b, session.current())
    }

    @Test
    fun `a nonce from a previous process never claims the current launch`() {
        val restarted = CompanionSession()
        val previous = restarted.open(CompanionKind.JOURNAL, note(body = "avant redémarrage"))
        CompanionSession.clearForTest()

        val current = session.open(CompanionKind.JOURNAL, note(body = "après redémarrage"))

        assertNotEquals(previous.nonce, current.nonce)
        assertNull(session.claim(previous.nonce, RecordingCloser()))
        assertSame(current, session.current())
    }

    @Test
    fun `a stale launch can neither clear nor replace the current one`() {
        val stale = session.open(CompanionKind.JOURNAL, note(body = "ancien"))
        session.release(stale)
        assertNull(session.current())

        val staleSurface = session.open(CompanionKind.JOURNAL, note(body = "ancien"))
        session.claim(staleSurface.nonce, RecordingCloser())
        val current = session.open(CompanionKind.JOURNAL, note(body = "courant"))

        session.release(staleSurface)

        assertSame(current, session.current())
        assertEquals("courant", session.current()?.note?.body)
    }

    @Test
    fun `close clears the launch and notifies the visible surface only once`() {
        val closer = RecordingCloser()
        val launch = session.open(CompanionKind.JOURNAL, note())
        session.claim(launch.nonce, closer)

        session.close()
        assertNull(session.current())
        assertEquals(1, closer.closed)

        // The hook is dropped with the launch: a repeated close cannot reach a dead surface.
        session.close()
        assertEquals(1, closer.closed)
    }

    @Test
    fun `a delayed surface created after close finds nothing to resurrect`() {
        val launch = session.open(CompanionKind.JOURNAL, note(body = "secret"))
        session.claim(launch.nonce, RecordingCloser())
        session.close()

        assertNull(session.claim(launch.nonce, RecordingCloser()))
        assertNull(session.current())
    }

    @Test
    fun `a cleared shared session drops the note so process recreation cannot replay it`() {
        val shared = CompanionSession.shared()
        val launch = shared.open(CompanionKind.JOURNAL, note(body = "secret"))

        CompanionSession.clearForTest()

        assertNull(shared.current())
        assertNull(shared.claim(launch.nonce, RecordingCloser()))
    }

    @Test
    fun `the surface hook is weak so a closed companion never leaks its Activity`() {
        val holdsSurfaceWeakly = CompanionSession::class.java.declaredFields.any { field ->
            WeakReference::class.java.isAssignableFrom(field.type)
        }
        assertTrue("CompanionSession must keep its surface in a WeakReference", holdsSurfaceWeakly)
    }

    @Test
    fun `the shared session is one process wide instance`() {
        assertSame(CompanionSession.shared(), CompanionSession.shared())
    }

    @Test
    fun `nonces are opaque and never encode the game`() {
        val launch = session.open(
            CompanionKind.JOURNAL,
            CompanionNote("Metroid Prime", "Boss final en deux essais"),
        )

        listOf("Metroid", "Boss", "gc:", "secret").forEach {
            assertFalse("nonce must not contain '$it'", launch.nonce.contains(it))
        }
        assertTrue(
            "nonce must be a random identifier",
            Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(launch.nonce),
        )
    }

    @Test
    fun `ostensibly equal launches still differ by nonce`() {
        val first = session.open(CompanionKind.JOURNAL, CompanionNote("ICO", "Tour 3"))
        val second = session.open(CompanionKind.JOURNAL, CompanionNote("ICO", "Tour 3"))

        assertNotEquals(first.nonce, second.nonce)
        assertNotEquals(first, CompanionLaunch(second.nonce, second.kind, second.note))
    }
}
