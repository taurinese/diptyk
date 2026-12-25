package dev.diptyk.launcher.wifidrop

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.ui.LaptopZoneView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "fr")
class TransferProgressTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var server: WifiDropServer
    private val payload = ByteArray(65536) { 12 }
    private val end = "\r\n--abc--\r\n".toByteArray()
    private val batches = mutableListOf<String>()

    @Before fun setup() {
        server = WifiDropServer(0, temp.root, onBatchReceived = { batch -> batches.addAll(batch.map { it.name }) })
        server.start()
    }
    @After fun close() = server.stop()

    private fun halfway(name: String): Socket {
        val start = "--abc\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n\r\n".toByteArray()
        val size = start.size + 2 * payload.size + end.size
        val headers = "POST /upload HTTP/1.1\r\nX-Diptyk-Code: ${server.sessionCode}\r\nContent-Type: multipart/form-data; boundary=abc\r\nContent-Length: $size\r\n\r\n"
        return Socket("127.0.0.1", server.boundPort).apply {
            soTimeout = 4000
            getOutputStream().write(headers.toByteArray() + start + payload)
        }
    }

    private fun awaitFile(name: String?) = runBlocking {
        withTimeout(4000) {
            server.progress.first { it?.filename == name && (it == null || it.percent == 50) }
        }
    }

    @Test fun cancellingOneTransferRestoresTheOtherThenCompletionClearsProgress() {
        halfway("Alpha.nds").use { first ->
            awaitFile("Alpha.nds")
            halfway("Beta.nds").use { second ->
                awaitFile("Beta.nds")
                second.shutdownOutput()
                assertTrue(second.getInputStream().bufferedReader().readText().contains("400"))
            }
            awaitFile("Alpha.nds")
            assertTrue(batches.isEmpty())
            first.getOutputStream().write(payload + end)
            assertTrue(first.getInputStream().bufferedReader().readText().contains("200 OK"))
        }
        awaitFile(null)
        assertEquals(listOf("Alpha.nds"), batches)
    }

    @Test fun laptopShowsAndClearsProgressSeparatelyFromTheLastBatch() {
        val laptop = LaptopZoneView(ApplicationProvider.getApplicationContext<Context>())
        fun has(value: String) = arrayListOf<View>().also {
            laptop.findViewsWithText(it, value, View.FIND_VIEWS_WITH_TEXT)
        }.isNotEmpty()
        laptop.setServerState(true, null, 8080, server.sessionCode)
        laptop.setLastTransfer("Archive reçue")
        halfway("Alpha.nds").use {
            laptop.setProgress(awaitFile("Alpha.nds"))
            assertTrue(has("Alpha.nds"))
            assertTrue(has("50"))
            server.stop()
            assertNull(server.progress.value)
            laptop.setServerState(false, null, 8080)
            assertFalse(has("Alpha.nds"))
            assertTrue(has("Archive reçue"))
            assertTrue(batches.isEmpty())
        }
    }
}
