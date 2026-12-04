package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoverCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `downloads cover once and serves offline cache on subsequent calls`() {
        val cacheDir = tmp.newFolder("covers")
        val romFile = tmp.newFile("Metroid Prime (USA).rvz")
        val game = GameEntry(
            id = "gc:Metroid Prime (USA)",
            systemId = SystemId.GC,
            title = "Metroid Prime",
            rawFileName = "Metroid Prime (USA)",
            romFile = romFile,
        )

        var networkCalls = 0
        val fakeDownloader = CoverDownloader { url ->
            networkCalls++
            assertTrue(url.contains("Nintendo_-_GameCube"))
            assertTrue(url.contains("Metroid%20Prime%20%28USA%29.png"))
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        }

        val cache = CoverCache(cacheDir, fakeDownloader)
        val first = cache.resolveCover(game)
        assertNotNull(first)
        assertTrue(first!!.exists())
        assertEquals(1, networkCalls)

        // Second call must hit local disk cache offline with 0 network calls
        val second = cache.resolveCover(game)
        assertEquals(first.absolutePath, second?.absolutePath)
        assertEquals(1, networkCalls)
    }

    @Test
    fun `prefers local sidecar png next to ROM without hitting network`() {
        val romDir = tmp.newFolder("gc")
        val romFile = File(romDir, "Wind Waker.rvz").apply { writeText("rom") }
        val sidecar = File(romDir, "Wind Waker.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val game = GameEntry(
            id = "gc:Wind Waker",
            systemId = SystemId.GC,
            title = "Wind Waker",
            rawFileName = "Wind Waker",
            romFile = romFile,
        )

        var networkCalls = 0
        val cache = CoverCache(tmp.newFolder("cache2")) {
            networkCalls++
            null
        }

        val resolved = cache.resolveCover(game)
        assertEquals(sidecar.absolutePath, resolved?.absolutePath)
        assertEquals(0, networkCalls)
    }

    @Test
    fun `returns null gracefully when download fails or system has no thumbnail repo`() {
        val romFile = tmp.newFile("Unknown.nsp")
        val game = GameEntry(
            id = "switch:Unknown",
            systemId = SystemId.SWITCH,
            title = "Unknown",
            rawFileName = "Unknown",
            romFile = romFile,
        )
        val cache = CoverCache(tmp.newFolder("cache3")) { null }
        assertNull(cache.resolveCover(game))
    }
}
