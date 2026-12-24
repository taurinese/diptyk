package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.URL

class RomExtensionRouterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `routes unambiguous ROM and BIOS extensions to exact target folders`() {
        assertEquals(
            RouteDecision.Direct("ROMs/gc", SystemId.GC),
            RomExtensionRouter.route("Metroid Prime.rvz"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/switch", SystemId.SWITCH),
            RomExtensionRouter.route("Zelda.nsp"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/switch", SystemId.SWITCH),
            RomExtensionRouter.route("Mario.xci"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/n3ds", SystemId.N3DS),
            RomExtensionRouter.route("Ocarina.cci"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/nds", SystemId.NDS),
            RomExtensionRouter.route("Pokemon.nds"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/gba", SystemId.GBA),
            RomExtensionRouter.route("Minish Cap.gba"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/snes", SystemId.SNES),
            RomExtensionRouter.route("Chrono Trigger.sfc"),
        )
        assertEquals(
            RouteDecision.Direct("BIOS", null),
            RomExtensionRouter.route("scph5501.bin"),
        )
    }

    @Test
    fun `prompts for ambiguous chd extension and resolves when explicit target is provided`() {
        val ambiguous = RomExtensionRouter.route("Shadow of the Colossus.chd")
        assertTrue(ambiguous is RouteDecision.Ambiguous)
        val candidates = (ambiguous as RouteDecision.Ambiguous).candidates
        assertTrue(candidates.containsAll(listOf(SystemId.PS2, SystemId.PSX, SystemId.PSP, SystemId.DREAMCAST)))

        val resolved = RomExtensionRouter.route("Shadow of the Colossus.chd", explicitTarget = "ps2")
        assertEquals(RouteDecision.Direct("ROMs/ps2", SystemId.PS2), resolved)
    }

    @Test
    fun `sanitizes filenames against path traversal attacks`() {
        assertEquals("passwd.rvz", RomExtensionRouter.sanitizeFilename("../../etc/passwd.rvz"))
        assertEquals("game.nsp", RomExtensionRouter.sanitizeFilename("..\\..\\evil\\game.nsp"))
        assertEquals("clean.gba", RomExtensionRouter.sanitizeFilename("...//..//clean.gba"))

        val root = tempFolder.newFolder("sdcard")
        val dest = RomExtensionRouter.resolveDestinationFile(root, "../../escape/WindWaker.rvz")
        assertNotNull(dest)
        assertTrue(dest!!.canonicalPath.startsWith(root.canonicalPath + File.separator))
        assertEquals("WindWaker.rvz", dest.name)
        assertEquals("gc", dest.parentFile?.name)
    }

    @Test(timeout = 15_000)
    fun `WifiDropServer streams multipart uploads to disk and closes port on stop`() {
        val root = tempFolder.newFolder("drop_root")
        val received = mutableListOf<File>()
        val server = WifiDropServer(
            port = 0,
            storageRoot = root,
            onFileReceived = { file, _ -> received.add(file) },
        )
        server.start()
        val port = server.boundPort
        assertTrue("Expected bound ephemeral port > 0", port > 0)

        try {
            // 1. GET / serves multi-file batch dropzone UI
            val getConn = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            assertEquals(200, getConn.responseCode)
            val html = getConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("dip/tyk"))
            assertTrue(html.contains("multiple"))
            assertTrue(html.contains(".dropzone{display:block"))
            assertFalse("Global system dropdown should be removed in auto-only mode", html.contains("<select id=\"target\">"))
            assertTrue("Inline 409 candidate picker should be present", html.contains("candidates"))
            getConn.disconnect()

            // 2. POST /upload with .rvz streams directly to ROMs/gc/
            val payload = ByteArray(150_000) { (it % 251).toByte() }
            val rvzStatus = uploadMultipart(server, "/upload", "Metroid Prime.rvz", payload)
            assertEquals(200, rvzStatus)
            val expectedFile = File(root, "ROMs/gc/Metroid Prime.rvz")
            assertTrue("Uploaded file should exist on disk", expectedFile.exists())
            assertArrayEquals(payload, expectedFile.readBytes())
            assertEquals(1, received.size)

            // 3. POST /upload with ambiguous .chd without target returns 409
            val conflictStatus = uploadMultipart(server, "/upload", "SOTC.chd", "demo".toByteArray())
            assertEquals(409, conflictStatus)

            // 4. POST /upload?target=ps2 with .chd succeeds
            val ps2Status = uploadMultipart(server, "/upload?target=ps2", "SOTC.chd", "demo".toByteArray())
            assertEquals(200, ps2Status)
            assertTrue(File(root, "ROMs/ps2/SOTC.chd").exists())

            // 5. POST /upload with .zip containing a .3ds ROM auto-unzips to ROMs/n3ds/
            val zipOut = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(zipOut).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("Fire Emblem Awakening (Europe).3ds"))
                zos.write("3DS_DATA".toByteArray())
                zos.closeEntry()
            }
            val zipStatus = uploadMultipart(server, "/upload", "Fire Emblem.zip", zipOut.toByteArray())
            assertEquals(200, zipStatus)
            val extracted3ds = File(root, "ROMs/n3ds/Fire Emblem Awakening (Europe).3ds")
            assertTrue("Expected auto-extracted .3ds ROM", extracted3ds.exists())
            assertEquals("3DS_DATA", extracted3ds.readText())
        } finally {
            server.stop()
        }

        // 5. Port is closed after stop()
        assertFalse(server.isRunning)
        var refused = false
        try {
            java.net.Socket().use { sock ->
                sock.connect(java.net.InetSocketAddress("127.0.0.1", port), 500)
            }
        } catch (_: ConnectException) {
            refused = true
        } catch (_: java.io.IOException) {
            refused = true
        }
        assertTrue("Server port should refuse connections after stop()", refused)
    }

    private fun uploadMultipart(server: WifiDropServer, path: String, filename: String, bytes: ByteArray): Int {
        val boundary = "----DiptykTestBoundary98765"
        val conn = (URL("http://127.0.0.1:${server.boundPort}$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        conn.requestMethod = "POST"
        conn.setRequestProperty("X-Diptyk-Code", server.sessionCode)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.outputStream.use { out ->
            out.write("--$boundary\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"\r\n".toByteArray())
            out.write("Content-Type: application/octet-stream\r\n\r\n".toByteArray())
            out.write(bytes)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val code = conn.responseCode
        conn.disconnect()
        return code
    }
}
