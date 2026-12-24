package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class CoverImportTest {
    @get:Rule val temp = TemporaryFolder()
    private val batches = mutableListOf<List<File>>()
    private lateinit var server: WifiDropServer
    private val rom get() = temp.root.resolve("ROMs/gc/Demo.rvz")
    private val cover get() = rom.resolveSibling("Demo.png")

    @Before fun setup() {
        rom.parentFile!!.mkdirs()
        rom.writeText("test")
        server = WifiDropServer(0, temp.root, onBatchReceived = { batches.add(it) })
        server.start()
    }

    @After fun close() = server.stop()

    private fun image(format: String = "png") = ByteArrayOutputStream().also {
        val bitmap = Bitmap.createBitmap(13, 24, Bitmap.Config.ARGB_8888)
        check(bitmap.compress(Bitmap.CompressFormat.valueOf(format.uppercase()), 90, it))
        bitmap.recycle()
    }.toByteArray()

    private fun send(name: String, data: ByteArray, query: String = "", code: String = server.sessionCode): String {
        val body = "--abc\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n\r\n".toByteArray() +
            data + "\r\n--abc--\r\n".toByteArray()
        val headers = "POST /upload$query HTTP/1.1\r\nX-Diptyk-Code: $code\r\nContent-Type: multipart/form-data; boundary=abc\r\nContent-Length: ${body.size}\r\n\r\n"
        return Socket("127.0.0.1", server.boundPort).use { client ->
            client.soTimeout = 4000
            client.getOutputStream().write(headers.toByteArray() + body)
            client.shutdownOutput()
            client.getInputStream().bufferedReader().readText()
        }
    }

    @Test fun pairedArtworkBecomesTheOfflineCoverAndRefreshesTheBatch() {
        val bytes = image()
        assertTrue(send("Demo.PNG", bytes, code = "bad").contains("403"))
        assertFalse(cover.exists())
        assertTrue(send("Demo.PNG", bytes).contains("200 OK"))
        val game = GameEntry("gc:demo", SystemId.GC, "Demo", "Demo", rom)
        assertEquals(cover, CoverCache(temp.root.resolve("cache")).resolveLocalOnly(game))
        assertArrayEquals(bytes, cover.readBytes())
        assertEquals(listOf(cover), batches.single())
        assertTrue(send("Demo.png", bytes).contains("409 Conflict"))
        assertEquals(1, batches.size)
    }

    @Test fun chooseBetweenSystemsAndRefuseUnmatchedUploads() {
        val second = temp.root.resolve("ROMs/nds/Demo.nds")
        second.parentFile!!.mkdirs()
        second.writeText("test")
        val bytes = image("jpeg")
        val ambiguous = send("Demo.jpg", bytes)
        assertTrue(ambiguous.contains("ambiguous") && ambiguous.contains("gc") && ambiguous.contains("nds"))
        assertFalse(send("Demo.jpg", bytes, "?target=psp").contains("200 OK"))
        assertFalse(send("Other.jpg", bytes).contains("200 OK"))
        assertTrue(send("Demo.jpg", bytes, "?target=nds").contains("200 OK"))
        assertArrayEquals(bytes, second.resolveSibling("Demo.jpg").readBytes())
        assertEquals(1, batches.size)
    }

    @Test fun invalidArtworkCannotReplaceAnExistingFile() {
        cover.writeText("original")
        for (invalid in listOf("invalid".toByteArray(), image("jpeg"))) {
            assertFalse(send("Demo.png", invalid, "?target=gc&collision=replace").contains("200 OK"))
            assertEquals("original", cover.readText())
            assertTrue(batches.isEmpty())
        }
        assertFalse(rom.parentFile!!.listFiles()!!.any { it.name.endsWith(".part") })
        assertTrue(send("Demo.png", image(), "?target=gc&collision=replace").contains("200 OK"))
    }

    @Test fun refusesToSilentlyShadowAnExistingCoverInADifferentFormat() {
        cover.writeText("original")
        assertTrue(send("Demo.jpg", image("jpeg")).contains("existing_cover"))
        assertEquals("original", cover.readText())
        assertFalse(rom.resolveSibling("Demo.jpg").exists())
        assertTrue(batches.isEmpty())
    }

    @Test fun webpIsSupportedAndLargeArtworkIsRefused() {
        val bytes = image("webp_lossless")
        assertTrue(send("Demo.webp", bytes).contains("200 OK"))
        val file = rom.resolveSibling("Demo.webp")
        assertArrayEquals(bytes, file.readBytes())
        java.io.RandomAccessFile(file, "rw").use { it.setLength(4L * 1024 * 1024 + 1) }
        assertThrows(java.io.IOException::class.java) { CoverImport.validate(file, "webp") }
    }
}
