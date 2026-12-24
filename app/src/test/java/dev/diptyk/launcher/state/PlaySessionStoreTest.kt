package dev.diptyk.launcher.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaySessionStoreTest {

    private class FakeSessionClock(
        var elapsedMs: Long = 100_000L,
        var wallMs: Long = 1_700_000_000_000L,
        var currentBootCount: Int = 5,
    ) : SessionClock {
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun wallTimeMs(): Long = wallMs
        override fun bootCount(): Int = currentBootCount
    }

    private fun game(id: String, systemId: SystemId, title: String, file: File) = GameEntry(
        id = id,
        systemId = systemId,
        title = title,
        rawFileName = file.nameWithoutExtension,
        romFile = file,
    )

    @Test
    fun `persists active session across process death and uses elapsedRealtime despite wall clock jumps`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_play_session_wall_jump"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val clock = FakeSessionClock(elapsedMs = 500_000L, wallMs = 1_700_000_500_000L, currentBootCount = 12)
        val store1 = PlaySessionStore(context, prefsName, clock)
        val metroid = game("gc:Metroid Prime", SystemId.GC, "Metroid Prime", File("/sdcard/ROMs/gc/Metroid Prime.rvz"))

        store1.startSession(metroid)
        assertNotNull(store1.activeSession())

        // Simulate 25 minutes elapsed monotonically while wall clock jumps backwards by 2 hours (NTP/DST)
        clock.elapsedMs += 25 * 60_000L
        clock.wallMs -= 2 * 3_600_000L

        // Recreate store to simulate process death while emulator was running
        val store2 = PlaySessionStore(context, prefsName, clock)
        val result = store2.finishActiveSession()
        assertEquals(
            SessionFinishResult.Completed("gc:Metroid Prime", 25 * 60_000L),
            result,
        )
        assertNull(store2.activeSession())

        // Subsequent finish must be a no-op (never double-count)
        assertEquals(SessionFinishResult.None, store2.finishActiveSession())
    }

    @Test
    fun `discards active session across reboot even when post-reboot elapsedRealtime is higher`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_play_session_reboot_bootcount"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val clock = FakeSessionClock(elapsedMs = 300_000L, wallMs = 1_700_000_000_000L, currentBootCount = 7)
        val store1 = PlaySessionStore(context, prefsName, clock)
        val sotc = game("ps2:SOTC", SystemId.PS2, "Shadow of the Colossus", File("/sdcard/ROMs/ps2/sotc.chd"))
        store1.startSession(sotc)

        // Reboot increments bootCount, and user opens launcher later when uptime > 300_000ms
        clock.currentBootCount = 8
        clock.elapsedMs = 900_000L

        val store2 = PlaySessionStore(context, prefsName, clock)
        val result = store2.finishActiveSession()
        assertEquals(
            SessionFinishResult.Discarded("ps2:SOTC", SessionDiscardReason.REBOOT_DETECTED),
            result,
        )
        assertNull(store2.activeSession())
    }

    @Test
    fun `discards session when bootCount is unavailable and elapsedRealtime rolls back or exceeds max`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_play_session_fallback_limits"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val clock = FakeSessionClock(elapsedMs = 600_000L, currentBootCount = SessionClock.UNKNOWN_BOOT_COUNT)
        val store = PlaySessionStore(context, prefsName, clock)
        val g = game("gc:Melee", SystemId.GC, "Melee", File("/sdcard/ROMs/gc/melee.rvz"))

        // Rollback detected as reboot
        store.startSession(g)
        clock.elapsedMs = 45_000L
        assertEquals(
            SessionFinishResult.Discarded("gc:Melee", SessionDiscardReason.REBOOT_DETECTED),
            store.finishActiveSession(),
        )

        // Zero duration discarded
        store.startSession(g)
        assertEquals(
            SessionFinishResult.Discarded("gc:Melee", SessionDiscardReason.NON_POSITIVE_DURATION),
            store.finishActiveSession(),
        )

        // Over 12h discarded
        store.startSession(g)
        clock.elapsedMs += 13 * 3_600_000L
        assertEquals(
            SessionFinishResult.Discarded("gc:Melee", SessionDiscardReason.EXCEEDED_MAX_DURATION),
            store.finishActiveSession(),
        )

        // Availability mismatch (UNKNOWN -> known boot count) discarded as reboot
        store.startSession(g)
        clock.currentBootCount = 3
        clock.elapsedMs += 60_000L
        assertEquals(
            SessionFinishResult.Discarded("gc:Melee", SessionDiscardReason.REBOOT_DETECTED),
            store.finishActiveSession(),
        )
    }

    @Test
    fun `resolves last played game from cache, disk before scan, missing rom, or legacy metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_play_session_resume"
        val metaPrefs = "test_play_session_resume_meta"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(metaPrefs, Context.MODE_PRIVATE).edit().clear().commit()

        val clock = FakeSessionClock()
        val store = PlaySessionStore(context, prefsName, clock)
        val metadata = LibraryMetadataStore(context, metaPrefs)

        val g1 = game("gc:Metroid", SystemId.GC, "Metroid Prime", File("/sdcard/ROMs/gc/metroid.rvz"))
        val g2 = game("ps2:SOTC", SystemId.PS2, "Shadow of the Colossus", File("/sdcard/ROMs/ps2/sotc.chd"))

        // Fresh state: None
        assertEquals(ResumeResolution.None, store.resolveLastGame(listOf(g1, g2), metadata))

        // Legacy fallback from LibraryMetadataStore when PlaySessionStore has no last game yet
        metadata.recordLaunch(g1.id, 1000L)
        metadata.recordLaunch(g2.id, 5000L)
        assertEquals(ResumeResolution.Ready(g2), store.resolveLastGame(listOf(g1, g2), metadata))

        // Explicitly launched via PlaySessionStore takes priority
        store.startSession(g1)
        assertEquals(ResumeResolution.Ready(g1), store.resolveLastGame(listOf(g1, g2), metadata))

        // Before scan completes (empty cache): succeeds if file exists on disk
        val coldHit = store.resolveLastGame(emptyList(), metadata, fileExists = { it.path == g1.romFile.path })
        assertTrue(coldHit is ResumeResolution.Ready)
        assertEquals(g1.id, (coldHit as ResumeResolution.Ready).game.id)

        // When ROM was removed from library (not in non-empty cache): reports MissingRom instead of launching g2
        val missing = store.resolveLastGame(listOf(g2), metadata, fileExists = { false })
        assertTrue(missing is ResumeResolution.MissingRom)
        assertEquals(g1.id, (missing as ResumeResolution.MissingRom).lastPlayed.gameId)
    }

    @Test
    fun `system SessionClock reads Android BOOT_COUNT and elapsedRealtime`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        android.provider.Settings.Global.putInt(
            context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT,
            19,
        )
        val systemClock = SessionClock.system(context)
        assertEquals(19, systemClock.bootCount())
        assertTrue(systemClock.elapsedRealtimeMs() >= 0L)
        assertTrue(systemClock.wallTimeMs() > 0L)
    }
}
