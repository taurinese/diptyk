package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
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
            RomExtensionRouter.route("scph5501.bin", explicitTarget = "bios"),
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

    @Test
    fun `never defaults a bare bin to BIOS and lets the console define its folder`() {
        val bare = RomExtensionRouter.route("Ridge Racer.bin")
        assertTrue("A bare .bin must be disambiguated, not dumped into BIOS", bare is RouteDecision.Ambiguous)
        val candidates = (bare as RouteDecision.Ambiguous).candidates
        assertTrue(
            candidates.containsAll(listOf(SystemId.PSX, SystemId.SATURN, SystemId.MEGADRIVE, SystemId.DREAMCAST)),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/psx", SystemId.PSX),
            RomExtensionRouter.route("Ridge Racer.bin", explicitTarget = "psx"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/saturn", SystemId.SATURN),
            RomExtensionRouter.route("Ridge Racer.bin", explicitTarget = "SATURN"),
        )
        assertEquals(
            RouteDecision.Direct("ROMs/megadrive", SystemId.MEGADRIVE),
            RomExtensionRouter.route("Sonic.bin", explicitTarget = "megadrive"),
        )
        assertEquals(
            RouteDecision.Direct("BIOS", null),
            RomExtensionRouter.route("scph5501.bin", explicitTarget = "bios"),
        )
    }

    @Test
    fun `rejects an explicit target that cannot host the extension`() {
        val rejected = RomExtensionRouter.route("Metroid Fusion.gba", explicitTarget = "ps2")
        assertTrue(rejected is RouteDecision.InvalidTarget)
        val invalid = rejected as RouteDecision.InvalidTarget
        assertEquals("gba", invalid.extension)
        assertEquals("ps2", invalid.target)
        assertEquals(listOf(SystemId.GBA), invalid.candidates)
        assertEquals(
            RouteDecision.Direct("ROMs/gba", SystemId.GBA),
            RomExtensionRouter.route("Metroid Fusion.gba", explicitTarget = "gba"),
        )

        val cueForSnes = RomExtensionRouter.route("Ridge Racer.cue", explicitTarget = "snes")
        assertTrue(cueForSnes is RouteDecision.InvalidTarget)
        assertEquals(
            listOf(SystemId.PSX, SystemId.SATURN),
            (cueForSnes as RouteDecision.InvalidTarget).candidates,
        )

        val romPushedToBios = RomExtensionRouter.route("Pokemon.nds", explicitTarget = "bios")
        assertTrue("A console ROM must not be accepted as a BIOS file", romPushedToBios is RouteDecision.InvalidTarget)
        assertEquals(
            listOf(SystemId.NDS),
            (romPushedToBios as RouteDecision.InvalidTarget).candidates,
        )
        assertEquals(
            RouteDecision.Direct("BIOS", null),
            RomExtensionRouter.route("scph5501.ROM", explicitTarget = "bios"),
        )

        assertNull(
            RomExtensionRouter.resolveDestinationFile(tempFolder.newFolder("bad_target"), "Metroid Fusion.gba", "ps2"),
        )
        assertEquals(
            "An unknown target falls back to extension routing",
            RouteDecision.Direct("ROMs/gba", SystemId.GBA),
            RomExtensionRouter.route("Metroid Fusion.gba", explicitTarget = "neogeo-unhandled"),
        )
    }

    @Test
    fun `finds the console folder already holding a cue companion for a loose bin`() {
        val root = tempFolder.newFolder("companions")
        assertNull(RomExtensionRouter.existingTrackTarget(root, "Ridge Racer.bin"))
        java.io.File(root, "ROMs/saturn").mkdirs()
        java.io.File(root, "ROMs/saturn/Ridge Racer.cue").writeText("FILE \"track.bin\"")
        assertEquals("saturn", RomExtensionRouter.existingTrackTarget(root, "Ridge Racer.bin"))
        assertNull("Non-track uploads never look for companions", RomExtensionRouter.existingTrackTarget(root, "Zelda.z64"))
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

        // 5. Socket and pairing are released after stop(). A sibling test server may have
        // recycled the ephemeral port number, so assert what this server answers, not the OS verdict.
        assertFalse(server.isRunning)
        assertEquals("Stopped server must release its socket", -1, server.boundPort)
        assertTrue("Stopped server must revoke its pairing code", server.sessionCode.isEmpty())
        assertFalse("Stopped server must not serve its upload page", servesUploadPage(port))
    }

    /** True when something answers `GET /` on [port] with the Wi-Fi Drop page. */
    private fun servesUploadPage(port: Int): Boolean = runCatching {
        val conn = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).apply {
            connectTimeout = 500
            readTimeout = 500
        }
        try {
            conn.responseCode == 200 && conn.inputStream.bufferedReader().use { it.readText() }.contains("dip/tyk")
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    @Test(timeout = 20_000)
    fun `server refuses a mismatched target and keeps bin next to its cue`() {
        val root = tempFolder.newFolder("target_guard")
        val server = WifiDropServer(port = 0, storageRoot = root)
        server.start()
        try {
            val rejected = upload(server, "/upload?target=ps2", "Metroid Fusion.gba", "gba-rom".toByteArray())
            assertEquals(409, rejected.code)
            assertTrue(rejected.body.contains("invalid_target"))
            assertTrue(rejected.body.contains("\"gba\""))
            assertFalse(File(root, "ROMs/ps2/Metroid Fusion.gba").exists())

            assertEquals(200, upload(server, "/upload?target=gba", "Metroid Fusion.gba", "gba-rom".toByteArray()).code)
            assertTrue(File(root, "ROMs/gba/Metroid Fusion.gba").exists())

            assertEquals(200, upload(server, "/upload?target=psx", "Ridge Racer.cue", "FILE \"t.bin\"".toByteArray()).code)
            val track = upload(server, "/upload", "Ridge Racer.bin", ByteArray(4096) { 7 })
            assertEquals("A loose .bin must follow its cue", 200, track.code)
            assertTrue(File(root, "ROMs/psx/Ridge Racer.bin").exists())
            assertEquals(4096L, File(root, "ROMs/psx/Ridge Racer.bin").length())
            assertFalse(File(root, "BIOS/Ridge Racer.bin").exists())

            val orphan = upload(server, "/upload", "Orphan Track.bin", "track".toByteArray())
            assertEquals(409, orphan.code)
            assertTrue(orphan.body.contains("ambiguous"))
            assertTrue(orphan.body.contains("saturn"))
            assertFalse(File(root, "BIOS/Orphan Track.bin").exists())
        } finally {
            server.stop()
        }
    }

    @Test(timeout = 20_000)
    fun `server keeps a zip intact for a zip native console`() {
        val root = tempFolder.newFolder("intact_zip")
        val server = WifiDropServer(port = 0, storageRoot = root)
        server.start()
        val archive = zipOf("eboot.bin" to "VITA_PAYLOAD", "assets/data.dat" to "DATA")
        try {
            val response = upload(server, "/upload?target=psvita", "Gravity Rush.zip", archive)
            assertEquals(200, response.code)
            val stored = File(root, "ROMs/psvita/Gravity Rush.zip")
            assertTrue(stored.exists())
            assertArrayEquals(archive, stored.readBytes())
            assertFalse("Intact archive entries must not be extracted", File(root, "ROMs/psvita/eboot.bin").exists())
        } finally {
            server.stop()
        }
    }

    @Test(timeout = 20_000)
    fun `server reports skipped zip entries and disambiguates the archive`() {
        val root = tempFolder.newFolder("skips")
        val server = WifiDropServer(port = 0, storageRoot = root)
        server.start()
        try {
            val mixed = zipOf(
                "a/demo.nds" to "A",
                "b/demo.nds" to "B",
                "cover.png" to "IMG",
                "Ridge Racer.cue" to "CUE",
                "Ridge Racer.bin" to "BIN",
            )
            val partial = upload(server, "/upload", "mixed.zip", mixed)
            assertEquals(200, partial.code)
            assertEquals("A", File(root, "ROMs/nds/demo.nds").readText())
            assertTrue(partial.body.contains("\"skipped\":4"))
            assertTrue(partial.body.contains("skippedEntries"))
            assertTrue(partial.body.contains("duplicate"))
            assertTrue(partial.body.contains("unsupported_extension"))
            assertTrue(partial.body.contains("ambiguous_target"))
            assertFalse(File(root, "ROMs/nds/Ridge Racer.cue").exists())

            val tracksOnly = zipOf("Ridge Racer.cue" to "CUE", "Ridge Racer.bin" to "BIN")
            val ambiguous = upload(server, "/upload", "tracks.zip", tracksOnly)
            assertEquals(409, ambiguous.code)
            assertTrue(ambiguous.body.contains("\"error\":\"ambiguous\""))
            assertTrue(ambiguous.body.contains("psx"))
            assertTrue(ambiguous.body.contains("saturn"))
            assertTrue(ambiguous.body.contains("Ridge Racer.cue"))
        } finally {
            server.stop()
        }
    }

    @Test(timeout = 20_000)
    fun `server reports one received batch per upload for a single refresh`() {
        val root = tempFolder.newFolder("batch")
        val files = mutableListOf<String>()
        val batches = mutableListOf<List<String>>()
        val server = WifiDropServer(
            port = 0,
            storageRoot = root,
            onBatchReceived = { batch -> batches.add(batch.map { it.name }) },
            onFileReceived = { file, _ -> files.add(file.name) },
        )
        server.start()
        try {
            assertEquals(
                200,
                upload(server, "/upload?target=nds", "batch.zip", zipOf("one.nds" to "1", "two.nds" to "2")).code,
            )
            assertEquals(listOf("one.nds", "two.nds"), files)
            assertEquals(listOf(listOf("one.nds", "two.nds")), batches)

            assertEquals(200, upload(server, "/upload", "solo.rvz", "iso".toByteArray()).code)
            assertEquals(listOf("solo.rvz"), batches[1])
            assertEquals(2, batches.size)
        } finally {
            server.stop()
        }
    }

    @Test(timeout = 20_000)
    fun `upload page offers folder picker, cancel, eta and skip detail`() {
        val root = tempFolder.newFolder("page")
        val server = WifiDropServer(port = 0, storageRoot = root)
        server.start()
        try {
            val conn = (URL("http://127.0.0.1:${server.boundPort}/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            assertEquals(200, conn.responseCode)
            val html = conn.inputStream.bufferedReader().readText()
            conn.disconnect()
            assertTrue("Folder picker", html.contains("webkitdirectory"))
            assertTrue("Folder picker label", html.contains("Choisir un dossier"))
            assertTrue("Cancel control", html.contains("id=\"cancel\""))
            assertTrue("Cancel label", html.contains("Annuler"))
            assertTrue("ETA readout", html.contains("restant"))
            assertTrue("Skipped entry detail", html.contains("skippedEntries"))
            assertTrue("Invalid target disambiguation", html.contains("invalid_target"))
            assertTrue("Injected console folders", html.contains("psvita"))
        } finally {
            server.stop()
        }
    }

    private data class Upload(val code: Int, val body: String)

    private fun upload(server: WifiDropServer, path: String, filename: String, bytes: ByteArray): Upload {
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
        val body = runCatching {
            (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        conn.disconnect()
        return Upload(code, body)
    }

    private fun uploadMultipart(server: WifiDropServer, path: String, filename: String, bytes: ByteArray): Int =
        upload(server, path, filename, bytes).code

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(java.util.zip.ZipEntry(name))
                zos.write(data.toByteArray())
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
