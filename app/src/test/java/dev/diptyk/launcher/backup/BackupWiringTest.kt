package dev.diptyk.launcher.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.R
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.EditionPreferenceStore
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime

/**
 * E14-12 wiring: the skipped device-game counts from the real export and restore path must reach
 * the document notifications. The regressions exercise the actual stream operations over real
 * bytes and seeded settings, and derive every expected count from the model itself — no hardcoded
 * counts, no mocks of [SettingsBackup].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class BackupWiringTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Seeds settings whose export must skip two distinct device-local ids. */
    private fun seedMixedSettings() {
        val device = "nes:@/sdcard/ROMs/nes/Dup (USA).iso"
        val suffixed = "$device#2"
        LibraryMetadataStore(context).toggleFavorite("gc:Portable Game")
        val library = context.getSharedPreferences(
            LibraryMetadataStore.DEFAULT_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        library.edit()
            .putStringSet("favorites", setOf("gc:Portable Game", device, suffixed))
            .putLong("last_played:$device", 1_000L)
            .commit()
        val editions = EditionPreferenceStore(context)
        val editionKey = "gc|sonic adventure|"
        editions.setPreferred(editionKey, "gc:@/sdcard/ROMs/gc/Sonic Adventure (USA).iso")
        ConsolePreferences(context).saveActiveConsoleId("gc")
    }

    @Test
    fun `export stream operation reports the model's skipped count in real bytes`() {
        seedMixedSettings()

        // Expected count derived from the model on the same seeded state.
        val expected = SettingsBackup(context).exportWithSummary()

        val output = ByteArrayOutputStream()
        val skipped = exportToEmptyDestination(context, output)

        assertEquals(expected.skippedDeviceGames, skipped)
        assertTrue("fixture must exercise skipping", skipped > 0)

        // The real bytes carry the same portable document the model produces (modulo the
        // live exportedAt timestamp).
        val actualPrefs = JSONObject(output.toString("UTF-8")).getJSONObject("preferences")
        val expectedPrefs = JSONObject(expected.json).getJSONObject("preferences")
        assertEquals(expectedPrefs.toString(), actualPrefs.toString())

        // The count reaches the notification: the plural message names the real number.
        val message = BackupDocuments.notificationMessage(context, restore = false, skipped)
        assertEquals(
            context.resources.getQuantityString(R.plurals.backup_created_skipped, skipped, skipped),
            message,
        )
        assertTrue(message.contains(skipped.toString()))
    }

    @Test
    fun `restore stream operation reports the model's skipped count from real bytes`() {
        seedMixedSettings()
        val output = ByteArrayOutputStream()
        exportToEmptyDestination(context, output)

        // A legacy document: the real export bytes with device-local references injected the way
        // version 1 documents carried them before export filtered them.
        val root = JSONObject(output.toString("UTF-8"))
        val preferences = root.getJSONObject("preferences")
        val device = "nes:@/sdcard/ROMs/nes/Dup (USA).iso"
        val otherDevice = "nes:@/storage/9C33-6BBD/Jeux/nes/Local.iso"
        preferences.getJSONObject(LibraryMetadataStore.DEFAULT_PREFS_NAME)
            .put("favorites", JSONArray(listOf("gc:Portable Game", device, otherDevice)))
        preferences.put(
            "diptyk_game_progress",
            JSONObject()
                .put("status:$device", "PLAYING")
                .put("collection:Legacy", JSONArray(listOf(device, otherDevice))),
        )
        val legacyBytes = root.toString().toByteArray()

        val restoreSkipped = restoreBackupDocument(context, ByteArrayInputStream(legacyBytes))

        // The skipped count is derived from the document alone, so a second import of the same
        // bytes through the model must agree.
        val modelSkipped = SettingsBackup(context).importJson(String(legacyBytes)).skippedDeviceGames
        assertEquals(modelSkipped, restoreSkipped)
        assertTrue("fixture must exercise skipping", restoreSkipped > 0)

        // The count reaches the restore notification with the real number.
        val message = BackupDocuments.notificationMessage(context, restore = true, restoreSkipped)
        assertEquals(
            context.resources.getQuantityString(R.plurals.backup_done_skipped, restoreSkipped, restoreSkipped),
            message,
        )
        assertTrue(message.contains(restoreSkipped.toString()))
    }

    @Test
    fun `clean export reports zero and the plain success notification`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")

        val output = ByteArrayOutputStream()
        val skipped = exportToEmptyDestination(context, output)

        assertEquals(0, skipped)
        assertEquals("Backup created", BackupDocuments.notificationMessage(context, restore = false, skipped))
    }

    @Test
    fun `failing export stream propagates after the opener ran`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        var openCount = 0
        val failing = object : OutputStream() {
            override fun write(b: Int) = throw IOException("device gone")
        }

        try {
            exportBackupDocument(
                context,
                openInput = { ByteArrayInputStream(ByteArray(0)) },
                openOutput = {
                    openCount++
                    failing
                },
            )
            fail("Expected the write failure to propagate to the failure notification path")
        } catch (_: IOException) {
            // Expected: perform() turns this into the error message.
        }
        assertEquals(1, openCount)
        assertEquals(
            context.getString(R.string.backup_error),
            BackupDocuments.notificationMessage(context, restore = false, skippedDeviceGames = null),
        )
    }

    @Test
    fun `failed export never opens or truncates the destination`() {
        // Real oversized settings: the favorites set exceeds the entry cap, so exportWithSummary
        // fails validation after serialization — the exact case where "wt" would truncate.
        val oversized = (0..SettingsBackup.MAX_SET_SIZE).map { "test:$it" }.toSet()
        context.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putStringSet("favorites", oversized).commit()

        val existing = "existing document contents"
        val destination = StringBuilder(existing)
        var readCount = 0
        var openCount = 0

        try {
            exportBackupDocument(
                context,
                openInput = {
                    readCount++
                    ByteArrayInputStream(ByteArray(0))
                },
                openOutput = {
                    openCount++
                    destination.setLength(0) // "wt" truncates the destination on open
                    object : OutputStream() {
                        override fun write(b: Int) {
                            destination.append(b.toChar())
                        }
                    }
                },
            )
            fail("Expected the oversized export to fail validation")
        } catch (_: SettingsBackupException) {
            // Expected: the real model validation failure.
        }

        // Validation runs before the destination is even read, so neither stream was opened.
        assertEquals(0, readCount)
        assertEquals(0, openCount)
        assertEquals(existing, destination.toString())
    }

    /** An export whose destination is proven empty, for tests that are not about the guard. */
    private fun exportToEmptyDestination(context: Context, output: OutputStream): Int =
        exportBackupDocument(
            context,
            openInput = { ByteArrayInputStream(ByteArray(0)) },
            openOutput = { output },
        )

    /** Runs an export whose destination check cannot succeed and asserts the write never opened. */
    private fun assertUnopened(openInput: () -> InputStream?) {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        var openCount = 0
        assertRefused {
            exportBackupDocument(
                context,
                openInput = openInput,
                openOutput = {
                    openCount++
                    ByteArrayOutputStream()
                },
            )
        }
        assertEquals(0, openCount)
    }

    /** Fails the test unless [block] refuses the destination through [BackupDestinationException]. */
    private fun assertRefused(block: () -> Unit) {
        try {
            block()
        } catch (_: BackupDestinationException) {
            return
        }
        fail("Expected the export to refuse the destination")
    }

    // --- E18-07: the selected document must be proven empty before the truncating write ---

    @Test
    fun `nonempty destination is refused after a single byte and never opened`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")

        val existing = "previous backup"
        val bytes = existing.toByteArray()
        var bytesRead = 0
        var closed = false
        val input = object : InputStream() {
            private var index = 0

            override fun read(): Int {
                bytesRead++
                return if (index < bytes.size) bytes[index++].toInt() and 0xFF else -1
            }

            override fun close() {
                closed = true
            }
        }
        val destination = StringBuilder(existing)
        var openCount = 0

        assertRefused {
            exportBackupDocument(
                context,
                openInput = { input },
                openOutput = {
                    openCount++
                    destination.setLength(0)
                    ByteArrayOutputStream()
                },
            )
        }

        // One byte is enough to reject the target, and the stream is closed instead of drained.
        assertEquals(1, bytesRead)
        assertTrue(closed)
        assertEquals(0, openCount)
        assertEquals(existing, destination.toString())
    }

    @Test
    fun `unreadable destination is refused before the write stream opens`() {
        assertUnopened { throw IOException("provider gone") }
    }

    @Test
    fun `provider failure other than IO is refused before the write stream opens`() {
        assertUnopened { throw IllegalArgumentException("unknown uri") }
    }

    @Test
    fun `cancellation during the destination read propagates and closes the stream`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        var closed = false
        val input = object : InputStream() {
            override fun read(): Int = throw CancellationException("scope cancelled")
            override fun close() {
                closed = true
            }
        }
        var openCount = 0

        try {
            exportBackupDocument(
                context,
                openInput = { input },
                openOutput = {
                    openCount++
                    ByteArrayOutputStream()
                },
            )
            fail("Expected cancellation to propagate instead of becoming a backup outcome")
        } catch (_: CancellationException) {
            // Expected: the caller's scope stays cancelled.
        }

        assertTrue("the provider stream must still be closed", closed)
        assertEquals(0, openCount)
    }

    @Test
    fun `provider security failure is refused before the write stream opens`() {
        assertUnopened { throw SecurityException("permission revoked") }
    }

    @Test
    fun `missing destination stream is refused before the write stream opens`() {
        assertUnopened { null }
    }

    @Test
    fun `destination that cannot be closed is refused even when the read reported EOF`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        val input = object : InputStream() {
            override fun read(): Int = -1
            override fun close() = throw IOException("close failed")
        }
        var openCount = 0

        assertRefused {
            exportBackupDocument(
                context,
                openInput = { input },
                openOutput = {
                    openCount++
                    ByteArrayOutputStream()
                },
            )
        }
        assertEquals(0, openCount)
    }

    @Test
    fun `empty destination receives a document that restores`() {
        seedMixedSettings()
        val output = ByteArrayOutputStream()

        val skipped = exportToEmptyDestination(context, output)
        assertTrue("fixture must exercise skipping", skipped > 0)

        // The document never names a device path, so a fresh installation can consume it.
        val json = output.toString("UTF-8")
        assertTrue("device paths must stay out of the document", !json.contains("/sdcard/"))

        context.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        val restored = restoreBackupDocument(context, ByteArrayInputStream(output.toByteArray()))

        assertEquals(0, restored)
        val favorites = context.getSharedPreferences(
            LibraryMetadataStore.DEFAULT_PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getStringSet("favorites", emptySet()).orEmpty()
        assertTrue("portable favorite must round-trip", "gc:Portable Game" in favorites)
    }

    @Test
    fun `flush failure is never reported as success`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        val failing = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun flush() = throw IOException("flush failed")
        }

        try {
            exportToEmptyDestination(context, failing)
            fail("Expected the flush failure to propagate to the failure notification path")
        } catch (_: IOException) {
            // Expected: perform() turns this into the error message.
        }
        assertEquals(
            context.getString(R.string.backup_error),
            BackupDocuments.notificationMessage(context, restore = false, skippedDeviceGames = null),
        )
    }

    @Test
    fun `partial write failure is never reported as success`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        var accepted = 0
        val failing = object : OutputStream() {
            override fun write(b: Int) {
                if (accepted++ >= PARTIAL_WRITE_BYTES) throw IOException("device full")
            }
        }

        try {
            exportToEmptyDestination(context, failing)
            fail("Expected the partial write failure to propagate to the failure notification path")
        } catch (_: IOException) {
            // Expected: a truncated document is a failure, not a success.
        }
        assertTrue("the fixture must have written before failing", accepted > PARTIAL_WRITE_BYTES)
    }

    @Test
    fun `close failure after a complete write is never reported as success`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        val written = ByteArrayOutputStream()
        val failing = object : OutputStream() {
            override fun write(b: Int) = written.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = written.write(b, off, len)
            override fun close() = throw IOException("close failed")
        }

        try {
            exportToEmptyDestination(context, failing)
            fail("Expected the close failure to propagate to the failure notification path")
        } catch (_: IOException) {
            // Expected.
        }
        // The bytes reached the provider but the operation still reports a failure.
        assertTrue(written.size() > 0)
    }

    @Test
    fun `content resolver export refuses a document that already holds content`() {
        ConsolePreferences(context).saveActiveConsoleId("gc")
        val resolver = context.contentResolver
        val uri = Uri.parse("content://dev.diptyk.test/export.json")
        shadowOf(resolver).registerInputStream(uri, ByteArrayInputStream("existing".toByteArray()))
        var written = 0
        shadowOf(resolver).registerOutputStream(
            uri,
            object : OutputStream() {
                override fun write(b: Int) {
                    written++
                }
            },
        )

        assertRefused { BackupDocuments.exportToDocument(context, resolver, uri) }

        assertEquals(0, written)
    }

    @Test
    fun `suggested export name stays distinct between two exports`() {
        assertEquals(
            "diptyk-20261226-153000.json",
            BackupDocuments.suggestedExportName(LocalDateTime.of(2026, 12, 26, 15, 30, 0)),
        )
        assertTrue(
            BackupDocuments.suggestedExportName(LocalDateTime.of(2026, 12, 26, 15, 30, 1)) !=
                BackupDocuments.suggestedExportName(LocalDateTime.of(2026, 12, 26, 15, 30, 0)),
        )
    }
}

/** Bytes accepted by the partial-write fixture before it reports a full device. */
private const val PARTIAL_WRITE_BYTES = 32
