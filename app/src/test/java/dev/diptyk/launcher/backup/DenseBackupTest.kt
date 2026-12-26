package dev.diptyk.launcher.backup

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LibraryMetadataStore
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
import java.io.InputStream
import java.util.Arrays

/**
 * E14-13 (issue 117): a real library — ten thousand games with favorites, launch times, playtime
 * and metadata — produces version 1 documents well past the original 1 MiB cap. The cap must grow
 * to the measured dense size while every read, parse and write stays bounded, so an oversized or
 * malformed document is rejected before preferences change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DenseBackupTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun libraryPrefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)

    private fun metadataPrefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(GameMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)

    private fun progressPrefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PROGRESS_PREFS, Context.MODE_PRIVATE)

    /** A portable game id shaped like the scanner's: canonical folder, 35 characters, no path. */
    private fun gameId(index: Int): String = "gc:Portable Library Game %05d (EU)".format(index)

    private fun lastPlayed(index: Int): Long = 1_700_000_000_000L + index * 1_000L

    private fun playtime(index: Int): Long = (index + 1) * 60_000L

    private fun title(index: Int): String = "Dense Metadata Title %05d Edition".format(index).padEnd(40, 'x')

    private fun description(index: Int): String =
        "Description for game %05d. ".format(index).repeat(14).take(340)

    private fun genre(index: Int): String = "Adventures %04d".format(index)

    private fun year(index: Int): Int = 1990 + index % 30

    /** Deterministic batched writes: one commit per [BATCH] keys instead of one giant edit. */
    private fun seedBatches(
        prefs: SharedPreferences,
        count: Int,
        put: (SharedPreferences.Editor, Int) -> Unit,
    ) {
        var index = 0
        while (index < count) {
            val end = minOf(index + BATCH, count)
            val editor = prefs.edit()
            for (i in index until end) put(editor, i)
            assertTrue("batch $index..$end must commit", editor.commit())
            index = end
        }
    }

    /** Profile A: one favorites set plus 10,000 launch timestamps and 10,000 playtime totals. */
    private fun seedLibraryProfile(ctx: Context) {
        assertEquals(35, gameId(0).length)
        assertEquals(35, gameId(GAME_COUNT - 1).length)
        val prefs = libraryPrefs(ctx)
        prefs.edit().putStringSet("favorites", (0 until GAME_COUNT).map(::gameId).toSet()).commit()
        seedBatches(prefs, GAME_COUNT) { editor, index ->
            editor.putLong("last_played:${gameId(index)}", lastPlayed(index))
            editor.putLong("playtime_ms:${gameId(index)}", playtime(index))
        }
        assertEquals(GAME_COUNT, prefs.getStringSet("favorites", null)?.size)
        assertEquals(GAME_COUNT * 2 + 1, prefs.all.size)
    }

    /** Profile B: 10,000 metadata records — title, description, genre and year per game. */
    private fun seedMetadataProfile(ctx: Context) {
        assertEquals(40, title(0).length)
        assertEquals(340, description(GAME_COUNT - 1).length)
        assertEquals(15, genre(GAME_COUNT - 1).length)
        val prefs = metadataPrefs(ctx)
        seedBatches(prefs, GAME_COUNT) { editor, index ->
            val id = gameId(index)
            editor.putString("$id:title", title(index))
            editor.putString("$id:description", description(index))
            editor.putString("$id:genre", genre(index))
            editor.putInt("$id:year", year(index))
        }
        assertEquals(GAME_COUNT * 4, prefs.all.size)
    }

    /** Exports through the production document operation and returns the written UTF-8 bytes. */
    private fun export(ctx: Context): ByteArray {
        val output = ByteArrayOutputStream()
        assertEquals(
            0,
            exportBackupDocument(
                ctx,
                openInput = { ByteArrayInputStream(ByteArray(0)) },
                openOutput = { output },
            ),
        )
        return output.toByteArray()
    }

    private fun restore(ctx: Context, bytes: ByteArray): Int =
        restoreBackupDocument(ctx, ByteArrayInputStream(bytes))

    @Test
    fun `the document cap covers the measured dense profile at eight mebibytes`() {
        assertEquals(DENSE_CAP_BYTES.toLong(), SettingsBackup.MAX_BACKUP_BYTES.toLong())
    }

    @Test
    fun `dense library profile exports and restores every favorite launch and playtime`() {
        val ctx = context()
        seedLibraryProfile(ctx)

        val bytes = export(ctx)
        println("E14-13 profile A UTF-8 bytes = ${bytes.size}")
        assertTrue("a dense library exceeds the original cap: ${bytes.size}", bytes.size > LEGACY_CAP_BYTES)
        assertTrue(
            "the document stays inside the dense cap: ${bytes.size}",
            bytes.size <= DENSE_CAP_BYTES,
        )

        libraryPrefs(ctx).edit().clear().commit()
        assertEquals(0, libraryPrefs(ctx).all.size)

        assertEquals(0, restore(ctx, bytes))

        val restored = libraryPrefs(ctx)
        assertEquals(GAME_COUNT * 2 + 1, restored.all.size)
        val favorites = restored.getStringSet("favorites", null).orEmpty()
        assertEquals(GAME_COUNT, favorites.size)
        for (index in 0 until GAME_COUNT) {
            val id = gameId(index)
            assertTrue("favorite $id", id in favorites)
            assertEquals(lastPlayed(index), restored.getLong("last_played:$id", -1L))
            assertEquals(playtime(index), restored.getLong("playtime_ms:$id", -1L))
        }
    }

    @Test
    fun `dense metadata profile exports and restores every title description genre and year`() {
        val ctx = context()
        seedMetadataProfile(ctx)

        val bytes = export(ctx)
        println("E14-13 profile B UTF-8 bytes = ${bytes.size}")
        assertTrue("a dense metadata set exceeds the original cap: ${bytes.size}", bytes.size > LEGACY_CAP_BYTES)
        assertTrue(
            "the document stays inside the dense cap: ${bytes.size}",
            bytes.size <= DENSE_CAP_BYTES,
        )

        metadataPrefs(ctx).edit().clear().commit()
        assertEquals(0, metadataPrefs(ctx).all.size)

        assertEquals(0, restore(ctx, bytes))

        val restored = metadataPrefs(ctx)
        assertEquals(GAME_COUNT * 4, restored.all.size)
        for (index in 0 until GAME_COUNT) {
            val id = gameId(index)
            assertEquals(title(index), restored.getString("$id:title", null))
            assertEquals(description(index), restored.getString("$id:description", null))
            assertEquals(genre(index), restored.getString("$id:genre", null))
            assertEquals(year(index), restored.getInt("$id:year", -1))
        }
    }

    @Test
    fun `legacy version one document below the original cap still restores`() {
        val ctx = context()
        val records = 1_800
        val doc = buildString {
            append("""{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{""")
            append(JSONObject.quote(GameMetadataStore.DEFAULT_PREFS_NAME)).append(":{")
            for (index in 0 until records) {
                if (index > 0) append(',')
                val id = gameId(index)
                append(JSONObject.quote("$id:title")).append(':').append(JSONObject.quote(title(index)))
                append(',').append(JSONObject.quote("$id:description")).append(':')
                    .append(JSONObject.quote(description(index)))
            }
            append("}}}")
        }
        val bytes = doc.toByteArray(Charsets.UTF_8)
        assertTrue("the fixture must stay inside the original cap: ${bytes.size}", bytes.size < LEGACY_CAP_BYTES)

        assertEquals(0, restore(ctx, bytes))

        val restored = metadataPrefs(ctx)
        assertEquals(records * 2, restored.all.size)
        assertEquals(title(0), restored.getString("${gameId(0)}:title", null))
        assertEquals(description(records - 1), restored.getString("${gameId(records - 1)}:description", null))
    }

    /**
     * A short portable id, distinct for every [index]: five base-36 characters, so 120,000 of them
     * still fit inside the original 1 MiB cap.
     */
    private fun shortId(index: Int): String = index.toString(36).padStart(SHORT_ID_LENGTH, '0')

    /**
     * Builds a version 1 document whose collections hold [perSet] distinct members each. [id]
     * receives a global index so sets stay distinct where the test verifies every value.
     */
    private fun collectionDocument(sets: Int, perSet: Int, id: (Int) -> String): String = buildString {
        append("""{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{""")
        append(JSONObject.quote(PROGRESS_PREFS)).append(":{")
        repeat(sets) { setIndex ->
            if (setIndex > 0) append(',')
            append(JSONObject.quote("collection:Set$setIndex")).append(":[")
            repeat(perSet) { item ->
                if (item > 0) append(',')
                append(JSONObject.quote(id(setIndex * perSet + item)))
            }
            append(']')
        }
        append("}}}")
    }

    private fun assertEveryCollectionMember(
        ctx: Context,
        sets: Int,
        perSet: Int,
        id: (Int) -> String,
    ) {
        val prefs = progressPrefs(ctx)
        assertEquals(sets, prefs.all.size)
        for (setIndex in 0 until sets) {
            val restored = prefs.getStringSet("collection:Set$setIndex", null)
            assertEquals("members of set $setIndex", perSet, restored?.size)
            for (item in 0 until perSet) {
                val member = id(setIndex * perSet + item)
                assertTrue("$member in set $setIndex", restored.orEmpty().contains(member))
            }
        }
    }

    @Test
    fun `legacy documents under the original cap keep every set member`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        val sets = 6
        val perSet = SettingsBackup.MAX_SET_SIZE
        val doc = collectionDocument(sets, perSet, ::shortId)
        val bytes = doc.toByteArray(Charsets.UTF_8)

        // The document the previous version accepted: inside 1 MiB, yet beyond 100,000 members.
        assertTrue("the legacy fixture must fit the original cap: ${bytes.size}", bytes.size <= LEGACY_CAP_BYTES)
        assertTrue("the fixture must exceed the aggregate cap", sets * perSet > 100_000)

        assertEquals(sets, SettingsBackup(ctx).importJson(doc).restoredEntries)
        assertEveryCollectionMember(ctx, sets, perSet, ::shortId)
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `accepts exactly one hundred thousand set members in a large document`() {
        val ctx = context()
        val sets = 5
        val perSet = SettingsBackup.MAX_SET_SIZE
        val doc = collectionDocument(sets, perSet, ::gameId)
        val bytes = doc.toByteArray(Charsets.UTF_8)

        assertEquals(100_000, sets * perSet)
        assertTrue("the fixture must exceed the original cap: ${bytes.size}", bytes.size > LEGACY_CAP_BYTES)
        assertTrue("the fixture must fit the dense cap: ${bytes.size}", bytes.size <= DENSE_CAP_BYTES)

        assertEquals(sets, SettingsBackup(ctx).importJson(doc).restoredEntries)
        assertEveryCollectionMember(ctx, sets, perSet, ::gameId)
    }

    @Test
    fun `rejects more than one hundred thousand set members past the original cap`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        metadataPrefs(ctx).edit().putString("${gameId(0)}:title", "Kept").commit()
        val sets = 6
        val perSet = SettingsBackup.MAX_SET_SIZE
        val doc = collectionDocument(sets, perSet, ::gameId)
        val bytes = doc.toByteArray(Charsets.UTF_8)

        assertTrue("the fixture must exceed the original cap: ${bytes.size}", bytes.size > LEGACY_CAP_BYTES)
        assertTrue("the fixture must fit the dense cap: ${bytes.size}", bytes.size <= DENSE_CAP_BYTES)

        try {
            SettingsBackup(ctx).importJson(doc)
            fail("Expected the aggregate set member budget to reject the document")
        } catch (_: SettingsBackupException) {
            // Expected.
        }
        assertEquals(0, progressPrefs(ctx).all.size)
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        assertEquals("Kept", metadataPrefs(ctx).getString("${gameId(0)}:title", null))
    }

    @Test
    fun `keeps the total setting key cap and writes nothing`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        val keys = SettingsBackup.MAX_TOTAL_ENTRIES + 1

        val doc = buildString {
            append("""{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{""")
            append(JSONObject.quote(PROGRESS_PREFS)).append(":{")
            for (index in 0 until keys) {
                if (index > 0) append(',')
                append(JSONObject.quote("status:${gameId(index)}")).append(":\"PLAYING\"")
            }
            append("}}}")
        }
        assertTrue("the fixture exceeds the key cap", keys > SettingsBackup.MAX_TOTAL_ENTRIES)

        try {
            SettingsBackup(ctx).importJson(doc)
            fail("Expected the total setting key cap to reject the document")
        } catch (_: SettingsBackupException) {
            // Expected.
        }
        assertEquals(0, progressPrefs(ctx).all.size)
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `rejects a document past the dense size cap before any write`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        metadataPrefs(ctx).edit().putString("${gameId(0)}:title", "Kept").commit()

        val doc = """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{}}""" +
            " ".repeat(SettingsBackup.MAX_BACKUP_BYTES)
        assertTrue(doc.length > SettingsBackup.MAX_BACKUP_BYTES)

        try {
            SettingsBackup(ctx).importJson(doc)
            fail("Expected the size cap to reject the document")
        } catch (_: SettingsBackupException) {
            // Expected.
        }
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        assertEquals("Kept", metadataPrefs(ctx).getString("${gameId(0)}:title", null))
    }

    @Test
    fun `rejects an oversize stream after at most one byte past the cap`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        var read = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 'a'.code

            override fun read(byteArray: ByteArray, offset: Int, length: Int): Int {
                Arrays.fill(byteArray, offset, offset + length, 'a'.code.toByte())
                read += length
                return length
            }
        }

        try {
            restoreBackupDocument(ctx, endless)
            fail("Expected the size cap to stop the read")
        } catch (_: SettingsBackupException) {
            // Expected.
        }
        assertTrue("read $read bytes past the cap", read <= SettingsBackup.MAX_BACKUP_BYTES + 1)
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `rejects invalid UTF-8 before writing preferences`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        metadataPrefs(ctx).edit().putString("${gameId(0)}:title", "Kept").commit()

        val valid = """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{}}"""
            .toByteArray(Charsets.UTF_8)
        // A lone lead byte is never valid UTF-8; the decoder must reject it, not replace it.
        val invalid = valid + byteArrayOf(0xC3.toByte())

        try {
            restore(ctx, invalid)
            fail("Expected invalid UTF-8 to be rejected")
        } catch (_: SettingsBackupException) {
            // Expected.
        }
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        assertEquals("Kept", metadataPrefs(ctx).getString("${gameId(0)}:title", null))
    }

    @Test
    fun `a tiny document never asks the stream to fill the size cap`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        metadataPrefs(ctx).edit().putString("${gameId(0)}:title", "Tiny").commit()
        val bytes = export(ctx)

        var largest = 0
        val probe = object : ByteArrayInputStream(bytes) {
            override fun read(byteArray: ByteArray, offset: Int, length: Int): Int {
                if (length > largest) largest = length
                return super.read(byteArray, offset, length)
            }
        }

        assertEquals(0, restoreBackupDocument(ctx, probe))
        assertTrue("largest read request was $largest bytes", largest <= 64 * 1024)
        assertEquals("Tiny", metadataPrefs(ctx).getString("${gameId(0)}:title", null))
    }

    private companion object {
        const val GAME_COUNT = 10_000
        const val BATCH = 2_000
        const val LEGACY_CAP_BYTES = 1024 * 1024
        const val DENSE_CAP_BYTES = 8 * 1024 * 1024
        const val SHORT_ID_LENGTH = 5
        const val PROGRESS_PREFS = "diptyk_game_progress"
    }
}
