package dev.diptyk.launcher.wifidrop

import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.Socket
import java.net.URL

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

    @Test fun browserOffersResumeOnTheSameFileAndAnExplicitCancel() {
        val page = URL("http://127.0.0.1:${server.boundPort}/").readText()
        for (marker in listOf("/resume?", "Reprendre", "file.slice(", "getRandomValues", "cancel=1")) {
            assertTrue(page.contains(marker), marker)
        }
    }
}
