package dev.diptyk.launcher.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.R
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.EditionPreferenceStore
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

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
        val skipped = exportBackupDocument(context) { output }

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
        exportBackupDocument(context) { output }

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
        val skipped = exportBackupDocument(context) { output }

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
            exportBackupDocument(context) {
                openCount++
                failing
            }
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
        var openCount = 0
        val openOutput: () -> OutputStream = {
            openCount++
            destination.setLength(0) // "wt" truncates the destination on open
            object : OutputStream() {
                override fun write(b: Int) {
                    destination.append(b.toChar())
                }
            }
        }

        try {
            exportBackupDocument(context, openOutput)
            fail("Expected the oversized export to fail validation")
        } catch (_: SettingsBackupException) {
            // Expected: the real model validation failure.
        }

        // The destination was never opened, so its previous contents survive.
        assertEquals(0, openCount)
        assertEquals(existing, destination.toString())
    }
}
