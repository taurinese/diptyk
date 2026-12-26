package dev.diptyk.launcher.backup

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.library.RegionalEditionIndex
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.launch.LaunchOverrideStore
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.EditionPreferenceStore
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.ShelfStateStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * E14-12 (issue 111): scanner collision ids (`<system>:@/absolute/path`, optionally suffixed with
 * `#<n>`) are device-local. They must stay out of exported backup documents, be skipped on import
 * of legacy documents, and never erase the local-only data they cannot describe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PortableBackupTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun gameProgressPrefs(context: Context) =
        context.getSharedPreferences(GAME_PROGRESS_PREFS, Context.MODE_PRIVATE)

    /**
     * The edition group key the library builds for [fileName], derived from the real grouping so
     * the backup allowlist is tested against production shapes.
     */
    private fun editionKey(systemId: SystemId, fileName: String, vararg siblingNames: String): String {
        fun entry(name: String) = GameEntry(
            id = "${systemId.folderName}:$name",
            systemId = systemId,
            title = name,
            rawFileName = name,
            romFile = File("/sdcard/ROMs/${systemId.folderName}/$name.iso"),
        )
        val games = listOf(entry(fileName)) + siblingNames.map(::entry)
        val id = "${systemId.folderName}:$fileName"
        return checkNotNull(RegionalEditionIndex(games).groupOf(id)) { "no edition group for $id" }.key
    }

    /** Builds a version 1 document with the given store sections. */
    private fun document(vararg stores: Pair<String, JSONObject>): String {
        val preferences = JSONObject()
        for ((name, entries) in stores) preferences.put(name, entries)
        return JSONObject()
            .put("format", SettingsBackup.FORMAT_ID)
            .put("schemaVersion", SettingsBackup.SCHEMA_VERSION)
            .put("preferences", preferences)
            .toString()
    }

    private fun JSONArray.stringList(): List<String> =
        (0 until length()).map { getString(it) }

    @Test
    fun `device id matcher accepts only scanner collision shapes`() {
        assertTrue(PortableGameIds.isDeviceLocalId("nes:@/sdcard/ROMs/nes/Dup.iso"))
        assertTrue(PortableGameIds.isDeviceLocalId("nes:@/sdcard/ROMs/nes/Dup.iso#2"))
        assertTrue(PortableGameIds.isDeviceLocalId("n3ds:@/storage/9C33-6BBD/Jeux/x.3ds"))
        assertFalse(PortableGameIds.isDeviceLocalId("gc:@Home (USA)"))
        assertFalse(PortableGameIds.isDeviceLocalId("gc:backup/Disc 1"))
        assertFalse(PortableGameIds.isDeviceLocalId("gc:Portable"))
        assertFalse(PortableGameIds.isDeviceLocalId("@/sdcard/ROMs/x.iso"))
        assertFalse(PortableGameIds.isDeviceLocalId("unknown:@/sdcard/ROMs/x.iso"))
        assertFalse(PortableGameIds.isDeviceLocalId("NES:@/sdcard/ROMs/x.iso"))
    }

    @Test
    fun `export excludes device path ids from every store and counts distinct skipped games`() {
        val ctx = context()
        val base = "nes:@/sdcard/ROMs/nes/Dup (USA).iso"
        val suffixed = "$base#2"
        val portable = "gc:Portable Game"

        val meta = LibraryMetadataStore(ctx)
        meta.toggleFavorite(base)
        meta.toggleFavorite(suffixed)
        meta.toggleFavorite(portable)
        meta.recordLaunch(base, 1_700_000_000_000L)

        gameProgressPrefs(ctx).edit()
            .putString("status:$base", "PLAYING")
            .putStringSet("collection:MiXed", setOf(base, portable))
            .commit()

        ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("selected_game:nes", base).commit()

        ctx.getSharedPreferences(LaunchOverrideStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("game:$base", "standalone|dev.example.emu").commit()

        ctx.getSharedPreferences(GameMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("$base:title", "Dup").commit()

        val editionKey = editionKey(SystemId.GC, "Sonic Adventure (USA)", "Sonic Adventure (Europe)")
        EditionPreferenceStore(ctx).setPreferred(
            editionKey,
            "gc:@/sdcard/ROMs/gc/Sonic Adventure (USA).iso",
        )

        val summary = SettingsBackup(ctx).exportWithSummary()

        // The same path id is referenced by favorites, history, status, an override key, a
        // metadata key, the shelf selection and a collection; the suffixed duplicate and the
        // edition path are distinct. All three count once each.
        assertEquals(3, summary.skippedDeviceGames)

        val json = summary.json
        // org.json escapes '/' as "\/", so assert both the raw marker and the escaped form.
        assertFalse(json.contains("@/"))
        assertFalse(json.contains("\\/sdcard"))
        assertFalse(json.contains("Dup"))
        assertFalse(json.contains("selected_game"))
        assertFalse(json.contains("status:nes:@"))

        val preferences = JSONObject(json).getJSONObject("preferences")
        val libraryJson = preferences.getJSONObject(LibraryMetadataStore.DEFAULT_PREFS_NAME)
        assertEquals(listOf(portable), libraryJson.getJSONArray("favorites").stringList())
        assertFalse(libraryJson.has("last_played:$base"))
        val progressJson = preferences.getJSONObject(GAME_PROGRESS_PREFS)
        assertEquals(listOf(portable), progressJson.getJSONArray("collection:MiXed").stringList())
        assertFalse(progressJson.has("status:$base"))

        // Stores whose only entries were device-local are omitted entirely.
        assertFalse(preferences.has(ShelfStateStore.DEFAULT_PREFS_NAME))
        assertFalse(preferences.has(LaunchOverrideStore.DEFAULT_PREFS_NAME))
        assertFalse(preferences.has(GameMetadataStore.DEFAULT_PREFS_NAME))
        assertFalse(preferences.has(EditionPreferenceStore.DEFAULT_PREFS_NAME))

        // Filtered entries stay on the device.
        assertEquals(
            setOf(base, suffixed, portable),
            meta.favoriteIds(),
        )
        assertEquals(
            "gc:@/sdcard/ROMs/gc/Sonic Adventure (USA).iso",
            EditionPreferenceStore(ctx).preferred(editionKey),
        )
    }

    @Test
    fun `export keeps at-sign home ids and nested relative ids portable`() {
        val ctx = context()
        val editions = EditionPreferenceStore(ctx)
        val homeKey = editionKey(SystemId.GC, "@Home (USA)", "@Home (Europe)")
        val homeId = "gc:@Home (USA)"
        val nested = "gc:backup/Disc 1"
        editions.setPreferred(homeKey, homeId)
        ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("selected_game:gc", nested).commit()

        val summary = SettingsBackup(ctx).exportWithSummary()

        assertEquals(0, summary.skippedDeviceGames)
        val preferences = JSONObject(summary.json).getJSONObject("preferences")
        assertEquals(homeId, preferences.getJSONObject(EditionPreferenceStore.DEFAULT_PREFS_NAME)
            .getString("edition:$homeKey"))
        assertEquals(nested, preferences.getJSONObject(ShelfStateStore.DEFAULT_PREFS_NAME)
            .getString("selected_game:gc"))

        editions.clear(homeKey)
        ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        SettingsBackup(ctx).importJson(summary.json)
        assertEquals(homeId, editions.preferred(homeKey))
        assertEquals(nested, ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .getString("selected_game:gc", null))
    }

    @Test
    fun `exportJson delegates to exportWithSummary and defaults skipped count to zero`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        // A fixed clock makes two exports byte-identical, so delegation is observable.
        val backup = SettingsBackup(ctx, clock = { 1_700_000_000_000L })

        val summary = backup.exportWithSummary()
        assertEquals(summary.json, backup.exportJson())
        assertEquals(0, summary.skippedDeviceGames)
        assertEquals(
            0,
            ImportSummary(schemaVersion = 1, restoredStores = 0, restoredEntries = 0)
                .skippedDeviceGames,
        )
    }

    @Test
    fun `legacy import restores portable data skips device references and reports the count`() {
        val ctx = context()
        val base = "nes:@/sdcard/ROMs/nes/Dup (USA).iso"
        val suffixed = "$base#2"
        val localDevice = "nes:@/storage/9C33-6BBD/Jeux/nes/Local.iso"
        val portable = "gc:Portable Game"
        val choice = "retroarch|com.retroarch.aarch64|bsnes_libretro_android.so"

        // Existing local-only data the legacy document cannot describe.
        val shelf = ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val library = ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val overrides = ctx.getSharedPreferences(LaunchOverrideStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val metadata = ctx.getSharedPreferences(GameMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val progress = gameProgressPrefs(ctx)
        shelf.edit()
            .putString("selected_game:nes", localDevice)
            .putString("selected_game:gc", "gc:StalePortable")
            .commit()
        library.edit()
            .putStringSet("favorites", setOf(localDevice))
            .putLong("last_played:$localDevice", 55L)
            .commit()
        progress.edit()
            .putStringSet("collection:MiXed", setOf(localDevice, "gc:LocalPortable"))
            .commit()

        val doc = document(
            ConsolePreferences.DEFAULT_PREFS_NAME to JSONObject().put("active_console_id", "nes"),
            LibraryMetadataStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("favorites", JSONArray(listOf(portable, base, suffixed)))
                .put("last_played:$portable", 1_000L)
                .put("last_played:$base", 2_000L),
            GAME_PROGRESS_PREFS to JSONObject()
                .put("status:$base", "PLAYING")
                .put("status:$portable", "FINISHED")
                .put("collection:MiXed", JSONArray(listOf(portable, base))),
            ShelfStateStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("selected_game:nes", base)
                .put("filter:nes", "RECENTS"),
            LaunchOverrideStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("game:$base", "standalone|dev.example.emu")
                .put("system:snes", choice),
            GameMetadataStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("$base:title", "Dup")
                .put("$portable:title", "Portable"),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        // base and suffixed are distinct device ids; every other reference reuses base.
        assertEquals(2, summary.skippedDeviceGames)
        assertEquals(6, summary.restoredStores)
        assertEquals(8, summary.restoredEntries)

        // Portable data restored.
        assertEquals("nes", ConsolePreferences(ctx).loadActiveConsoleId())
        assertEquals(1_000L, library.getLong("last_played:$portable", 0L))
        assertEquals("FINISHED", progress.getString("status:$portable", null))
        assertEquals("RECENTS", shelf.getString("filter:nes", null))
        assertEquals(choice, overrides.getString("system:snes", null))
        assertEquals("Portable", metadata.getString("$portable:title", null))

        // Mixed sets keep their local device members and gain the portable members.
        assertEquals(setOf(portable, localDevice), library.getStringSet("favorites", null))
        assertEquals(setOf(portable, localDevice), progress.getStringSet("collection:MiXed", null))

        // Device references are never imported.
        assertNull(progress.getString("status:$base", null))
        assertNull(overrides.getString("game:$base", null))
        assertNull(metadata.getString("$base:title", null))
        assertFalse(library.contains("last_played:$base"))

        // The skipped scalar did not clear the local choice; the portable local one reconciles away.
        assertEquals(localDevice, shelf.getString("selected_game:nes", null))
        assertNull(shelf.getString("selected_game:gc", null))

        // The omitted device key survives.
        assertEquals(55L, library.getLong("last_played:$localDevice", 0L))
    }

    @Test
    fun `mixed sets preserve local device members while restoring portable members`() {
        val ctx = context()
        val localA = "nes:@/storage/9C33-6BBD/Jeux/nes/A.iso"
        val localD = "nes:@/storage/9C33-6BBD/Jeux/nes/D.iso"
        val remoteB = "nes:@/storage/REMOTE/nes/B.iso"
        val remoteC = "nes:@/storage/REMOTE/nes/C.iso"
        val progress = gameProgressPrefs(ctx)
        progress.edit()
            .putStringSet("collection:MiXed", setOf("gc:Local", localA))
            .putStringSet("collection:AllDevice", setOf("gc:KeepMe", localD))
            .putStringSet("collection:Clean", setOf("gc:Old"))
            .putStringSet("collection:Empty", setOf("gc:Gone"))
            .commit()

        val doc = document(
            GAME_PROGRESS_PREFS to JSONObject()
                .put("collection:MiXed", JSONArray(listOf("gc:Incoming", remoteB)))
                .put("collection:AllDevice", JSONArray(listOf(remoteC)))
                .put("collection:Clean", JSONArray(listOf("gc:Fresh")))
                .put("collection:Empty", JSONArray()),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        assertEquals(2, summary.skippedDeviceGames)
        assertEquals(3, summary.restoredEntries)
        assertEquals(setOf("gc:Incoming", localA), progress.getStringSet("collection:MiXed", null))
        // A collection that is entirely device-specific is skipped, not cleared.
        assertEquals(setOf("gc:KeepMe", localD), progress.getStringSet("collection:AllDevice", null))
        // Portable-only sets reconcile normally, and an explicit empty set still clears.
        assertEquals(setOf("gc:Fresh"), progress.getStringSet("collection:Clean", null))
        assertEquals(emptySet<String>(), progress.getStringSet("collection:Empty", emptySet()))
    }

    @Test
    fun `restoring an exported mixed set preserves local-only members`() {
        val ctx = context()
        val device = "nes:@/sdcard/ROMs/nes/Dup (USA).iso"
        val portable = "gc:Portable Game"
        val meta = LibraryMetadataStore(ctx)
        meta.toggleFavorite(portable)
        meta.toggleFavorite(device)
        gameProgressPrefs(ctx).edit()
            .putStringSet("collection:MiXed", setOf(portable, device))
            .commit()

        // Export strips the device-local members, so the document's sets are portable-only.
        val exported = SettingsBackup(ctx).exportWithSummary()
        assertEquals(1, exported.skippedDeviceGames)
        assertFalse(exported.json.contains("Dup"))

        // A restore target with its own portable and local-only members.
        val localOnly = "nes:@/storage/9C33-6BBD/Jeux/nes/Local.iso"
        meta.toggleFavorite(portable)
        meta.toggleFavorite("gc:Other")
        meta.toggleFavorite(localOnly)
        gameProgressPrefs(ctx).edit()
            .putStringSet("collection:MiXed", setOf("gc:Other", localOnly))
            .commit()

        val summary = SettingsBackup(ctx).importJson(exported.json)

        assertEquals(0, summary.skippedDeviceGames)
        // The exported portable members are restored and every local-only member survives,
        // including the device-local favorite that was on this device before the restore.
        assertEquals(setOf(portable, device, localOnly), meta.favoriteIds())
        assertEquals(
            setOf(portable, localOnly),
            gameProgressPrefs(ctx).getStringSet("collection:MiXed", null),
        )
    }

    @Test
    fun `incoming portable-only sets preserve local-only members`() {
        val ctx = context()
        val localOnly = "nes:@/storage/9C33-6BBD/Jeux/nes/Local.iso"
        val library = ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val progress = gameProgressPrefs(ctx)
        library.edit().putStringSet("favorites", setOf("gc:Local", localOnly)).commit()
        progress.edit()
            .putStringSet("collection:MiXed", setOf("gc:Local", localOnly))
            .commit()

        val doc = document(
            LibraryMetadataStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("favorites", JSONArray(listOf("gc:Incoming"))),
            GAME_PROGRESS_PREFS to JSONObject()
                .put("collection:MiXed", JSONArray(listOf("gc:Incoming"))),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        assertEquals(0, summary.skippedDeviceGames)
        assertEquals(setOf("gc:Incoming", localOnly), library.getStringSet("favorites", null))
        assertEquals(setOf("gc:Incoming", localOnly), progress.getStringSet("collection:MiXed", null))
    }

    @Test
    fun `explicit empty set preserves local-only members and clears portable ones`() {
        val ctx = context()
        val device = "nes:@/storage/9C33-6BBD/Jeux/nes/X.iso"
        val progress = gameProgressPrefs(ctx)
        progress.edit().putStringSet("collection:MiXed", setOf("gc:Portable", device)).commit()

        val doc = document(
            GAME_PROGRESS_PREFS to JSONObject().put("collection:MiXed", JSONArray()),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        assertEquals(0, summary.skippedDeviceGames)
        assertEquals(setOf(device), progress.getStringSet("collection:MiXed", null))
    }

    @Test
    fun `omitted mixed collection clears stale portable members and preserves device members`() {
        val ctx = context()
        val device = "nes:@/storage/9C33-6BBD/Jeux/nes/X.iso"
        val progress = gameProgressPrefs(ctx)
        progress.edit()
            .putStringSet("collection:MiXed", setOf("gc:Stale", device))
            .putStringSet("collection:PortableOnly", setOf("gc:Stale2"))
            .commit()

        val doc = document(
            GAME_PROGRESS_PREFS to JSONObject()
                .put("collection:Other", JSONArray(listOf("gc:Fresh"))),
        )

        SettingsBackup(ctx).importJson(doc)

        assertEquals(setOf(device), progress.getStringSet("collection:MiXed", null))
        assertNull(progress.getStringSet("collection:PortableOnly", null))
        assertEquals(setOf("gc:Fresh"), progress.getStringSet("collection:Other", null))
    }

    @Test
    fun `legacy all-device collection is skipped without touching local data`() {
        val ctx = context()
        val remoteDevice = "nes:@/storage/REMOTE/nes/B.iso"
        val localDevice = "nes:@/storage/9C33-6BBD/Jeux/nes/A.iso"
        val progress = gameProgressPrefs(ctx)
        progress.edit()
            .putStringSet("collection:AllDevice", setOf("gc:KeepMe", localDevice))
            .commit()

        val doc = document(
            GAME_PROGRESS_PREFS to JSONObject()
                .put("collection:AllDevice", JSONArray(listOf(remoteDevice))),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        assertEquals(1, summary.skippedDeviceGames)
        assertEquals(setOf("gc:KeepMe", localDevice), progress.getStringSet("collection:AllDevice", null))
    }

    @Test
    fun `skipped scalars and omitted device keys never clear local choices`() {
        val ctx = context()
        val localDevice = "nes:@/storage/9C33-6BBD/Jeux/nes/X.iso"
        val remoteDevice = "nes:@/storage/REMOTE/nes/Y.iso"
        val shelf = ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val library = ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        shelf.edit()
            .putString("selected_game:nes", localDevice)
            .putString("selected_game:gc", "gc:A")
            .commit()
        library.edit().putLong("last_played:$localDevice", 55L).commit()

        val doc = document(
            ShelfStateStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("selected_game:nes", remoteDevice),
        )

        val summary = SettingsBackup(ctx).importJson(doc)

        assertEquals(1, summary.skippedDeviceGames)
        // The skipped replacement must not clear or overwrite the existing local scalar.
        assertEquals(localDevice, shelf.getString("selected_game:nes", null))
        // The omitted device key survives.
        assertEquals(55L, library.getLong("last_played:$localDevice", 0L))
        // Portable local data still reconciles away when the document omits it.
        assertNull(shelf.getString("selected_game:gc", null))
    }

    @Test
    fun `device editions are still rejected and invalid documents roll back unchanged`() {
        val ctx = context()
        val editions = EditionPreferenceStore(ctx)
        val key = editionKey(SystemId.GC, "Sonic Adventure (USA)", "Sonic Adventure (Europe)")
        editions.setPreferred(key, "gc:Sonic Adventure (USA)")
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        val library = ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        library.edit().putStringSet("favorites", setOf("gc:Original")).commit()

        val deviceEdition = document(
            EditionPreferenceStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("edition:$key", "gc:@/sdcard/ROMs/gc/Sonic Adventure (USA).iso"),
        )
        assertThrowsBackupException { SettingsBackup(ctx).importJson(deviceEdition) }
        assertEquals("gc:Sonic Adventure (USA)", editions.preferred(key))
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())

        val invalidWithDeviceRefs = document(
            ConsolePreferences.DEFAULT_PREFS_NAME to JSONObject().put("active_console_id", "nes"),
            LibraryMetadataStore.DEFAULT_PREFS_NAME to JSONObject()
                .put("favorites", JSONArray(listOf("gc:Portable", "nes:@/sdcard/ROMs/nes/Dup.iso"))),
            GAME_PROGRESS_PREFS to JSONObject().put("status:gc:Whatever", "NOT_A_STATUS"),
        )
        assertThrowsBackupException { SettingsBackup(ctx).importJson(invalidWithDeviceRefs) }
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        assertEquals(setOf("gc:Original"), library.getStringSet("favorites", null))
    }

    @Test
    fun `clean exports restore with zero skipped games`() {
        val ctx = context()
        val meta = LibraryMetadataStore(ctx)
        val shelf = ctx.getSharedPreferences(ShelfStateStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val editions = EditionPreferenceStore(ctx)
        val editionKey = editionKey(SystemId.GC, "Sonic Adventure (USA)", "Sonic Adventure (Europe)")
        meta.toggleFavorite("gc:Portable Game")
        gameProgressPrefs(ctx).edit().putString("status:gc:Portable Game", "PLAYING").commit()
        shelf.edit().putString("selected_game:gc", "gc:backup/Disc 1").commit()
        editions.setPreferred(editionKey, "gc:@Home (USA)")

        val exported = SettingsBackup(ctx).exportWithSummary()
        assertEquals(0, exported.skippedDeviceGames)

        meta.toggleFavorite("gc:Portable Game")
        editions.clear(editionKey)
        shelf.edit().clear().commit()
        gameProgressPrefs(ctx).edit().clear().commit()

        val summary = SettingsBackup(ctx).importJson(exported.json)
        assertEquals(0, summary.skippedDeviceGames)
        assertTrue(meta.isFavorite("gc:Portable Game"))
        assertEquals("PLAYING", gameProgressPrefs(ctx).getString("status:gc:Portable Game", null))
        assertEquals("gc:backup/Disc 1", shelf.getString("selected_game:gc", null))
        assertEquals("gc:@Home (USA)", editions.preferred(editionKey))
    }

    @Test
    fun `import snapshots each store once while reconciling device local data`() {
        val counting = CountingContext(context())
        val base = "nes:@/sdcard/ROMs/nes/Dup.iso"
        val prefs = counting.getSharedPreferences(GAME_PROGRESS_PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .apply {
                repeat(500) { index -> putString("status:nes:@/sdcard/ROMs/nes/Stale$index.iso", "PLAYING") }
                putStringSet("collection:MiXed", setOf("gc:Local", "nes:@/sdcard/ROMs/nes/Local.iso"))
            }
            .commit()

        val doc = document(
            GAME_PROGRESS_PREFS to JSONObject()
                .put("status:gc:Portable", "FINISHED")
                .put("status:$base", "PLAYING")
                .put(
                    "collection:MiXed",
                    JSONArray(listOf("gc:Incoming", "nes:@/sdcard/ROMs/nes/Remote.iso")),
                ),
            ShelfStateStore.DEFAULT_PREFS_NAME to JSONObject().put("filter:gc", "RECENTS"),
        )

        val summary = SettingsBackup(counting).importJson(doc)

        assertEquals(2, summary.skippedDeviceGames)
        // getAll() copies the whole map, so reconcile must snapshot once per store.
        assertEquals(1, counting.getAllCalls[GAME_PROGRESS_PREFS])
        assertEquals(1, counting.getAllCalls[ShelfStateStore.DEFAULT_PREFS_NAME])
        assertEquals("FINISHED", prefs.getString("status:gc:Portable", null))
        assertNull(prefs.getString("status:$base", null))
        assertEquals(
            setOf("gc:Incoming", "nes:@/sdcard/ROMs/nes/Local.iso"),
            prefs.getStringSet("collection:MiXed", null),
        )
        // Omitted device keys are preserved, not reconciled away.
        assertEquals("PLAYING", prefs.getString("status:nes:@/sdcard/ROMs/nes/Stale0.iso", null))
    }

    private fun assertThrowsBackupException(
        message: String = "Expected SettingsBackupException",
        block: () -> Unit,
    ) {
        try {
            block()
            fail(message)
        } catch (_: SettingsBackupException) {
            // Expected
        }
    }

    companion object {
        private const val GAME_PROGRESS_PREFS = "diptyk_game_progress"
    }

    /** Counts `getAll()` copies per preferences file so a reconcile loop cannot re-read per key. */
    private class CountingContext(base: Context) : ContextWrapper(base) {
        val getAllCalls = mutableMapOf<String, Int>()
        private val prefs = mutableMapOf<String, SharedPreferences>()

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefs.getOrPut(name) {
                CountingPreferences(super.getSharedPreferences(name, mode)) {
                    getAllCalls[name] = (getAllCalls[name] ?: 0) + 1
                }
            }
    }

    private class CountingPreferences(
        private val delegate: SharedPreferences,
        private val onGetAll: () -> Unit,
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> {
            onGetAll()
            return delegate.all
        }

        override fun getString(key: String?, defValue: String?): String? = delegate.getString(key, defValue)

        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            delegate.getStringSet(key, defValues)

        override fun getInt(key: String?, defValue: Int): Int = delegate.getInt(key, defValue)

        override fun getLong(key: String?, defValue: Long): Long = delegate.getLong(key, defValue)

        override fun getFloat(key: String?, defValue: Float): Float = delegate.getFloat(key, defValue)

        override fun getBoolean(key: String?, defValue: Boolean): Boolean = delegate.getBoolean(key, defValue)

        override fun contains(key: String?): Boolean = delegate.contains(key)

        override fun edit(): SharedPreferences.Editor = delegate.edit()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = delegate.registerOnSharedPreferenceChangeListener(listener)

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = delegate.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
