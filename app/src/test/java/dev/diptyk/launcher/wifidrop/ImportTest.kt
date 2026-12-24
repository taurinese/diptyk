package dev.diptyk.launcher.wifidrop

import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.Socket
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportTest {
    @TempDir lateinit var root: File
    private val game get() = root.resolve("ROMs/nds/demo.nds")
    private val received = mutableListOf<File>()
    private lateinit var server: WifiDropServer

    @BeforeEach fun setup() {
        server = WifiDropServer(0, root) { file, _ -> received.add(file) }
        server.start()
    }
    @AfterEach fun cleanup() = server.stop()

    private fun send(query: String = "", data: String = "new", truncate: Boolean = false, code: String = server.sessionCode): String {
        val body = "--abc\r\nContent-Disposition: form-data; name=\"file\"; filename=\"demo.nds\"\r\n\r\n$data\r\n--abc--\r\n"
        val headers = "POST /upload$query HTTP/1.1\r\nX-Diptyk-Code: $code\r\nContent-Type: multipart/form-data; boundary=abc\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n"
        return Socket("127.0.0.1", server.boundPort).use { s ->
            s.soTimeout = 4000
            s.getOutputStream().write((headers + if (truncate) body.dropLast(10) else body).toByteArray())
            s.shutdownOutput()
            s.getInputStream().bufferedReader().readText()
        }
    }

    @Test fun sessionCodeIsPrivateAndRevoked() {
        val firstCode = server.sessionCode
        assertTrue(firstCode.matches(Regex("[0-9]{8}")))
        val page = java.net.URL("http://127.0.0.1:${server.boundPort}/").readText()
        assertFalse(page.contains(firstCode))
        assertTrue(send(code = "").startsWith("HTTP/1.1 403"))
        server.stop()
        server.start()
        assertTrue(send(code = firstCode).startsWith("HTTP/1.1 403"))
        assertFalse(game.exists())
        assertTrue(send().startsWith("HTTP/1.1 200"))
    }

    @Test fun interruptedReplacement() {
        game.parentFile!!.mkdirs()
        game.writeText("old")
        assertFalse(send("?collision=replace", truncate = true).startsWith("HTTP/1.1 200"))
        assertEquals("old", game.readText())
        assertEquals(listOf(game), root.walk().filter { it.isFile }.toList())
        assertTrue(received.isEmpty())
    }

    @Test fun duplicateRequiresChoice() {
        assertTrue(send(data = "original").startsWith("HTTP/1.1 200"))
        assertTrue(send().contains("duplicate"))
        assertEquals("original", game.readText())
        assertTrue(send("?collision=keep").startsWith("HTTP/1.1 200"))
        assertEquals("new", game.resolveSibling("demo (2).nds").readText())
        assertTrue(send("?collision=replace").startsWith("HTTP/1.1 200"))
        assertEquals("new", game.readText())
        assertEquals(3, received.size)
    }

    @Test fun binaryBoundaryPrefixDoesNotTruncate() {
        val bytes = "a".repeat(65535) + "\r\n--abc1234\r\nremaining"
        assertTrue(send(data = bytes).startsWith("HTTP/1.1 200"))
        assertTrue(bytes == game.readText())
    }

    @Test fun duplicateArchiveNamesAreSkipped() {
        val zip = root.resolve("games.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            for (prefix in listOf("a", "b")) {
                out.putNextEntry(ZipEntry("$prefix/demo.nds"))
                out.write(prefix.toByteArray())
                out.closeEntry()
            }
        }
        assertEquals(1, ZipRomExtractor.extract(zip, root).size)
        assertEquals("a", game.readText())
        assertTrue(ZipRomExtractor.extract(zip, root).isEmpty())
    }
}
