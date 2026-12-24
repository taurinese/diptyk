package dev.diptyk.launcher.library

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class CoverFetcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `candidateNames normalizes underscores, strips revision and language tags, and adds region fallbacks`() {
        val candidates = CoverFetcher.candidateNames("Metroid_Prime (Europe) (En,Fr,De) (Rev 1)")

        assertTrue(candidates.contains("Metroid_Prime (Europe) (En,Fr,De) (Rev 1)"))
        assertTrue(candidates.contains("Metroid Prime (Europe)"))
        assertTrue(candidates.contains("Metroid Prime (USA)"))
        assertTrue(candidates.contains("Metroid Prime (World)"))
        assertTrue(
            "Exact or cleaned Europe candidate should precede USA fallback",
            candidates.indexOf("Metroid Prime (Europe)") < candidates.indexOf("Metroid Prime (USA)"),
        )
    }

    @Test
    fun `candidateNames converts forbidden Libretro characters like colon and ampersand`() {
        val candidates = CoverFetcher.candidateNames("The Legend of Zelda: Wind Waker (USA)")
        assertTrue(candidates.contains("The Legend of Zelda_ Wind Waker (USA)"))
    }

    @Test
    fun `fetchMissingCovers tries fuzzy candidates, caches result, and notifies callback`() = runTest {
        val cacheDir = tempFolder.newFolder("covers")
        val romFile = File(tempFolder.newFolder("roms"), "Metroid_Prime (Europe) (Rev 1).rvz").apply {
            writeText("rom")
        }
        val game = GameEntry(
            id = "gc:Metroid_Prime (Europe) (Rev 1)",
            systemId = SystemId.GC,
            title = "Metroid Prime",
            rawFileName = "Metroid_Prime (Europe) (Rev 1)",
            romFile = romFile,
        )

        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val calls = AtomicInteger(0)
        val downloader = CoverDownloader { url ->
            calls.incrementAndGet()
            if (url.contains("Metroid%20Prime%20%28USA%29.png")) pngBytes else null
        }

        val cache = CoverCache(cacheDir, downloader)
        assertNull("Local-only lookup should be null before download", cache.resolveLocalOnly(game))

        val fetcher = CoverFetcher(cache)
        val ready = mutableListOf<Pair<GameEntry, File>>()
        fetcher.fetchMissingCovers(listOf(game)) { entry, file ->
            ready.add(entry to file)
        }

        assertEquals(1, ready.size)
        assertEquals(game.id, ready.first().first.id)
        assertTrue(ready.first().second.exists())
        assertNotNull(cache.resolveLocalOnly(game))

        // Second fetch should hit disk cache and make 0 additional network calls
        val beforeCalls = calls.get()
        fetcher.fetchMissingCovers(listOf(game)) { _, _ -> }
        assertEquals(beforeCalls, calls.get())
    }

    private fun games() = (1..4).map { i ->
        GameEntry("gc:$i", SystemId.GC, "Test $i", "Test $i (Europe)", File(tempFolder.root, "test$i.rvz"))
    }

    @Test fun cancelDuringLookupStopsFallbacksAndRemainingGames() = runTest {
        var requests = 0
        val job = launch(start = CoroutineStart.LAZY) {
            val current = coroutineContext[kotlinx.coroutines.Job]!!
            CoverFetcher(CoverCache(tempFolder.newFolder()) {
                requests++
                current.cancel()
                null
            }).fetchMissingCovers(games()) { _, _ -> error("Callback after cancellation") }
        }
        job.start()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, requests)
    }

    @Test fun unwritableCacheDoesNotCrashTheLauncher() = runTest {
        val file = tempFolder.newFile("no-directory")
        CoverFetcher(CoverCache(file) { byteArrayOf(1) }).fetchMissingCovers(games()) { _, _ ->
            error("Must not report a cover that was not written")
        }
        assertTrue(file.isFile)
    }

    @Test fun unknownLengthHttpResponseIsBoundedEvenIfItNeverEnds() {
        var count = 0
        val stream = object : java.io.InputStream() {
            override fun read(): Int { check(++count < 1000); return 42 }
        }
        assertNull(HttpCoverDownloader.readBounded(stream, 64))
        assertEquals(65, count)
        val valid = byteArrayOf(1, 2, 3)
        assertTrue(valid.contentEquals(HttpCoverDownloader.readBounded(valid.inputStream(), 3)))
    }
}
