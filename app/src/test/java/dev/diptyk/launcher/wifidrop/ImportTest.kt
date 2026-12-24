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

    @Test fun supportsNewConsoleTypesAndIntactArcadeSets() {
        for ((extension, console) in mapOf("sms" to "mastersystem", "pce" to "pcengine", "sgx" to "pcengine")) {
            val decision = RomExtensionRouter.route("game.$extension") as RouteDecision.Direct
            assertEquals("ROMs/$console", decision.relativeDir)
        }
        for (console in listOf("arcade", "neogeo")) {
            assertFalse(ZipRomExtractor.shouldAutoUnzip("set.zip", console))
            assertTrue(RomExtensionRouter.route("set.zip", console) is RouteDecision.Direct)
        }
    }

    @Test fun browserBatchHasSingleAuthenticatedFinish() {
        val batches = mutableListOf<List<File>>()
        server.stop()
        server = WifiDropServer(0, root, onBatchReceived = { batches.add(it) })
        server.start()
        assertTrue(send("?batch=1").contains("200 OK"))
        assertTrue(send("?batch=1&collision=keep").contains("200 OK"))
        assertTrue(batches.isEmpty())
        fun finish(code: String) = Socket("127.0.0.1", server.boundPort).use { client ->
            client.getOutputStream().write("POST /finish HTTP/1.1\r\nX-Diptyk-Code: $code\r\nContent-Length: 0\r\n\r\n".toByteArray())
            client.getInputStream().bufferedReader().readText()
        }
        assertTrue(finish("wrong").contains("403"))
        assertTrue(batches.isEmpty())
        assertTrue(finish(server.sessionCode).contains("200"))
        assertEquals(2, batches.single().size)
        assertTrue(finish(server.sessionCode).contains("200"))
        assertEquals(1, batches.size)
    }

    @Test fun excessiveArchiveIsRejectedBeforePublishingTheFirstFile() {
        val zip = root.resolve("huge.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            repeat(10_001) { index ->
                out.putNextEntry(ZipEntry(if (index == 0) "demo.nds" else "skip$index.txt"))
                out.write(42)
                out.closeEntry()
            }
        }
        assertThrows(java.io.IOException::class.java) { ZipRomExtractor.extractDetailed(zip, root) }
        assertFalse(game.exists())
    }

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

    @Test fun abortedUploadLeavesNoArtifacts() {
        val boundary = "abc"
        val head = "POST /upload HTTP/1.1\r\nX-Diptyk-Code: ${server.sessionCode}\r\n" +
            "Content-Type: multipart/form-data; boundary=$boundary\r\nContent-Length: 2000000\r\n\r\n"
        Socket("127.0.0.1", server.boundPort).use { s ->
            val out = s.getOutputStream()
            out.write(head.toByteArray())
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"demo.nds\"\r\n\r\n".toByteArray())
            out.write(ByteArray(120_000))
            out.flush()
            Thread.sleep(200)
        }
        Thread.sleep(500)
        assertEquals(
            emptyList<File>(),
            root.walk().filter { it.isFile }.toList(),
            "An aborted upload must leave no partial file",
        )
        assertTrue(received.isEmpty())
    }

    @Test fun oneBatchIsReportedPerUpload() {
        val files = mutableListOf<String>()
        val batches = mutableListOf<List<String>>()
        val other = WifiDropServer(
            port = 0,
            storageRoot = root,
            onBatchReceived = { batch -> batches.add(batch.map { it.name }) },
            onFileReceived = { file, _ -> files.add(file.name) },
        )
        other.start()
        try {
            val archive = java.io.ByteArrayOutputStream().also { out ->
                ZipOutputStream(out).use { zos ->
                    for (name in listOf("one.nds", "two.nds")) {
                        zos.putNextEntry(ZipEntry(name))
                        zos.write(name.toByteArray())
                        zos.closeEntry()
                    }
                }
            }.toByteArray()
            assertEquals(200, post(other, "?target=nds", "batch.zip", archive))
            assertEquals(listOf("one.nds", "two.nds"), files)
            assertEquals(listOf(listOf("one.nds", "two.nds")), batches)
            assertEquals(200, post(other, "", "solo.rvz", "iso".toByteArray()))
            assertEquals(listOf("solo.rvz"), batches[1])
            assertEquals(2, batches.size)
        } finally {
            other.stop()
        }
    }

    private fun post(target: WifiDropServer, query: String, filename: String, bytes: ByteArray): Int {
        val boundary = "abc"
        val body = java.io.ByteArrayOutputStream().also { out ->
            out.write("--$boundary\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"\r\n\r\n".toByteArray())
            out.write(bytes)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        val head = "POST /upload$query HTTP/1.1\r\nX-Diptyk-Code: ${target.sessionCode}\r\n" +
            "Content-Type: multipart/form-data; boundary=$boundary\r\nContent-Length: ${body.size}\r\n\r\n"
        return Socket("127.0.0.1", target.boundPort).use { s ->
            s.soTimeout = 4000
            s.getOutputStream().write(head.toByteArray() + body)
            s.shutdownOutput()
            s.getInputStream().bufferedReader().readText().substringAfter(' ').substringBefore(' ').toInt()
        }
    }
}
