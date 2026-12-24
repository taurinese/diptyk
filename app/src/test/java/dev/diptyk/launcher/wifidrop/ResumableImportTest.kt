package dev.diptyk.launcher.wifidrop

import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit

class ResumableImportTest {
    @TempDir lateinit var root: File
    private val saved get() = root.resolve("ROMs/nds/demo.nds")
    private val events = mutableListOf<List<File>>()
    private lateinit var server: WifiDropServer
    private val id = "0123456789abcdef0123456789abcdef"
    private val meta = "id=$id&name=demo.nds&total=8"
    private fun partials() = root.walk().filter { it.extension == "part" }.toList()

    @BeforeEach fun setup() {
        server = WifiDropServer(0, root, onBatchReceived = { events.add(it) })
        server.start()
    }
    @AfterEach fun cleanup() { server.stop() }

    private fun post(query: String, data: String = "", size: Int = data.length, code: String = server.sessionCode,
                     path: String = "/resume"): String {
        val headers = "POST $path?$query HTTP/1.1\r\nX-Diptyk-Code: $code\r\nContent-Length: $size\r\n\r\n"
        return Socket("127.0.0.1", server.boundPort).use { client ->
            client.soTimeout = 4000
            client.getOutputStream().write((headers + data).toByteArray())
            client.shutdownOutput()
            client.getInputStream().bufferedReader().readText()
        }
    }

    @Test fun interruptedReplacementResumesFromConfirmedBytesAndPublishesOnce() {
        saved.parentFile!!.mkdirs()
        saved.writeText("old")
        assertTrue(post(meta).contains("duplicate"))
        val job = "$meta&collision=replace&batch=1"
        assertTrue(post(job).contains("\"offset\":0"))
        assertTrue(post("$job&offset=0", "abc", 8).contains("400"))
        assertEquals("old", saved.readText())
        assertEquals("abc", partials().single().readText())
        assertTrue(post(job).contains("\"offset\":3"))
        assertTrue(post("$job&offset=3", "defgh").contains("\"complete\":true"))
        assertEquals("abcdefgh", saved.readText())
        assertTrue(partials().isEmpty())
        assertTrue(post(job).contains("\"complete\":true"))
        assertTrue(events.isEmpty())
        post("", path = "/finish")
        assertEquals(listOf(listOf(saved)), events)
    }

    @Test fun refusesWrongOffsetSizeOrTargetWithoutCorruptingThePartial() {
        assertTrue(post(meta, code = "bad").contains("403"))
        assertTrue(partials().isEmpty())
        assertTrue(post(meta).contains("200 OK"))
        post("$meta&offset=0", "abcd", 8)
        for (invalid in listOf("$meta&offset=2", "$meta&offset=4&total=9",
            "$meta&offset=4&name=other.nds", "$meta&offset=4&collision=keep", "$meta&offset=4&target=psx")) {
            assertFalse(post(invalid, "1234").contains("200 OK"))
        }
        assertFalse(post("$meta&offset=4", "12").contains("200 OK"))
        assertEquals("abcd", partials().single().readText())
        assertFalse(saved.exists())
        assertTrue(post("$meta&offset=4", "efgh").contains("200 OK"))
        assertEquals("abcdefgh", saved.readText())
        assertEquals(1, events.size)
    }

    @Test fun cancellationAndSessionShutdownRemoveStagingAndInvalidateTheOldOffset() {
        repeat(2) {
            assertTrue(post(meta).contains("200 OK"))
            post("$meta&offset=0", "123", 8)
            assertEquals(1, partials().size)
            if (it == 0) {
                assertTrue(post("id=$id&cancel=1", code = "bad").contains("403"))
                assertEquals(1, partials().size)
                assertTrue(post("id=$id&cancel=1").contains("200 OK"))
            } else {
                server.stop()
                server.start()
            }
            assertTrue(partials().isEmpty())
            assertFalse(post("$meta&offset=3", "45678").contains("200 OK"))
        }
        assertFalse(saved.exists())
        assertTrue(events.isEmpty())
    }

    @Test fun selectionAndDuplicateHandlingHappenBeforeLargeUploads() {
        assertTrue(post(meta.replace("demo.nds", "disc.iso")).contains("ambiguous"))
        assertTrue(post(meta.replace("demo.nds", "bad.zip")).contains("415"))
        saved.parentFile!!.mkdirs()
        saved.writeText("old")
        val job = "$meta&collision=keep"
        assertTrue(post(job).contains("\"offset\":0"))
        assertTrue(post("$job&offset=0", "abcdefgh").contains("200 OK"))
        assertEquals("old", saved.readText())
        assertEquals("abcdefgh", saved.resolveSibling("demo (2).nds").readText())
        assertTrue(post(job).contains("\"complete\":true"))
        assertEquals(1, events.size)
    }

    @Test fun staleAbandonedPartialsFreeSlotsAfterTheDocumentedIdleTimeout() {
        server.stop()
        var now = 0L
        server = WifiDropServer(0, root, clock = { now }).also { it.start() }
        val ids = listOf("a", "b", "c", "d", "e").map { it.repeat(32) }
        ids.dropLast(1).forEachIndexed { i, stale ->
            assertTrue(post("id=$stale&name=file$i.nds&total=8").contains("\"offset\":0"))
        }
        val limit = post("id=${ids[4]}&name=e.nds&total=8")
        assertTrue(limit.contains("\"error\":\"limit\""), limit)
        assertTrue(limit.contains("idleMinutes"), limit)
        now += TimeUnit.MINUTES.toNanos(31)
        assertTrue(post("id=${ids[4]}&name=e.nds&total=8").contains("\"offset\":0"))
        assertTrue(post("id=${ids[0]}&name=file0.nds&total=8").contains("\"offset\":0"))
        assertEquals(2, partials().size)
    }

    @Test fun busyPartialsAreNeverReclaimedAndBusyIsDistinctFromChanged() {
        server.stop()
        var now = 0L
        server = WifiDropServer(0, root, clock = { now }).also { it.start() }
        val busyId = "a".repeat(32)
        val busyMeta = "id=$busyId&name=busy.nds&total=8"
        assertTrue(post(busyMeta).contains("\"offset\":0"))
        for (i in 1..3) assertTrue(post("id=${("abcde"[i] + "").repeat(32)}&name=file$i.nds&total=8").contains("\"offset\":0"))
        val held = Socket("127.0.0.1", server.boundPort)
        held.use { client ->
            client.soTimeout = 4000
            client.getOutputStream().write(
                ("POST /resume?$busyMeta&offset=0 HTTP/1.1\r\nX-Diptyk-Code: ${server.sessionCode}\r\n" +
                    "Content-Length: 8\r\n\r\n").toByteArray(),
            )
            client.getOutputStream().write("ab".toByteArray())
            client.getOutputStream().flush()
            var busy = false
            repeat(50) {
                if (busy) return@repeat
                if (post(busyMeta).contains("\"error\":\"busy\"")) busy = true else Thread.sleep(20)
            }
            assertTrue(busy)
            now += TimeUnit.MINUTES.toNanos(31)
            assertTrue(post("id=${"e".repeat(32)}&name=e.nds&total=8").contains("\"offset\":0"))
            assertEquals(2, partials().size)
            assertTrue(partials().any { it.readText() == "ab" })
            assertTrue(post(busyMeta).contains("\"error\":\"busy\""))
            client.getOutputStream().write("cdefgh".toByteArray())
            client.shutdownOutput()
            assertTrue(client.getInputStream().bufferedReader().readText().contains("\"complete\":true"))
        }
        assertEquals("abcdefgh", root.resolve("ROMs/nds/busy.nds").readText())
    }

    @Test fun cancelReportsCompleteCancelledOrExpiredExplicitly() {
        assertTrue(post("id=${"f".repeat(32)}&cancel=1").contains("\"error\":\"expired\""))
        assertTrue(post(meta).contains("\"offset\":0"))
        val cancelled = post("id=$id&cancel=1")
        assertTrue(cancelled.contains("\"cancelled\":true"), cancelled)
        assertTrue(partials().isEmpty())
        saved.parentFile!!.mkdirs()
        saved.writeText("old")
        val job = "$meta&collision=replace&batch=1"
        assertTrue(post(job).contains("\"offset\":0"))
        assertTrue(post("$job&offset=0", "abcdefgh").contains("\"complete\":true"))
        events.clear()
        val afterPublished = post("id=$id&cancel=1")
        assertTrue(afterPublished.contains("\"complete\":true"), afterPublished)
        assertFalse(afterPublished.contains("\"cancelled\":true"))
        assertEquals("abcdefgh", saved.readText())
        assertTrue(events.isEmpty())
    }

    @Test fun aTimedOutReprobeNeverRevivesTheStaleBytes() {
        server.stop()
        var now = 0L
        server = WifiDropServer(0, root, clock = { now }).also { it.start() }
        assertTrue(post(meta).contains("\"offset\":0"))
        post("$meta&offset=0", "abc", 8)
        assertEquals("abc", partials().single().readText())
        now += TimeUnit.MINUTES.toNanos(31)
        val reprobe = post(meta)
        assertTrue(reprobe.contains("\"offset\":0"), reprobe)
        assertEquals("", partials().single().readText())
        assertTrue(post("$meta&offset=0", "abcdefgh").contains("\"complete\":true"))
        assertEquals("abcdefgh", saved.readText())
    }

    @Test fun aDirectOffsetWriteAfterTheIdleTimeoutExpiresInsteadOfRevivingStaleBytes() {
        server.stop()
        var now = 0L
        server = WifiDropServer(0, root, clock = { now }).also { it.start() }
        assertTrue(post(meta).contains("\"offset\":0"))
        post("$meta&offset=0", "abc", 8)
        assertEquals("abc", partials().single().readText())
        now += TimeUnit.MINUTES.toNanos(31)
        val direct = post("$meta&offset=3", "defgh")
        assertFalse(direct.contains("200 OK"), direct)
        assertTrue(direct.contains("\"error\":\"expired\""), direct)
        assertFalse(saved.exists())
        assertTrue(post(meta).contains("\"offset\":0"))
        assertEquals("", partials().single().readText())
    }

    @Test fun startupAndStopNeverTouchForeignFilesOrDirectories() {
        val lookalike = root.resolve("ROMs/nds/.diptyk-foreign.part").apply {
            parentFile!!.mkdirs()
            writeText("foreign")
            assertTrue(setLastModified(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(60)))
        }
        val emptyDir = root.resolve("ROMs/nds/somedir").apply { mkdirs() }
        val otherDir = root.resolve("unrelated").apply { mkdirs() }
        val link = root.resolve(".diptyk_resume_link")
        java.nio.file.Files.createSymbolicLink(link.toPath(), root.resolve("ROMs").toPath())
        repeat(2) {
            server.stop()
            server = WifiDropServer(0, root).also { it.start() }
        }
        assertTrue(lookalike.exists())
        assertEquals("foreign", lookalike.readText())
        assertTrue(emptyDir.isDirectory)
        assertTrue(otherDir.isDirectory)
        assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
        assertEquals(listOf(lookalike.canonicalPath), partials().map { it.canonicalPath }.distinct())
    }

    @Test fun browserOffersResumeOnTheSameFileAndAnExplicitCancel() {
        val page = URL("http://127.0.0.1:${server.boundPort}/").readText()
        for (marker in listOf("/resume?", "Reprendre", "file.slice(", "getRandomValues", "cancel=1")) {
            assertTrue(page.contains(marker), marker)
        }
    }
}
