package dev.diptyk.launcher.backup

import android.content.Context
import dev.diptyk.launcher.library.GameMetadata
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.state.LauncherLanguage
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.StorageRoots
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LibraryMetadataStore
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
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsBackupTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun gameProgressPrefs(context: Context) =
        context.getSharedPreferences(GAME_PROGRESS_PREFS, Context.MODE_PRIVATE)

    @Test
    fun `round-trips all allowlisted stores and reconciles stale allowlisted keys`() {
        val ctx = context()
        val consolePrefs = ConsolePreferences(ctx)
        val launcherSettings = LauncherSettings(ctx)
        val metadata = LibraryMetadataStore(ctx)
        val progress = gameProgressPrefs(ctx)

        consolePrefs.saveActiveConsoleId("ps2")
        launcherSettings.swapScreens = true
        metadata.toggleFavorite("gc:Metroid Prime")
        metadata.toggleFavorite("ps2:Shadow of the Colossus")
        metadata.recordLaunch("gc:Metroid Prime", 1_700_000_000_000L)
        metadata.addPlaytime("gc:Metroid Prime", 6 * 3_600_000L)
        metadata.addPlaytime("gc:Metroid Prime", 8 * 3_600_000L) // cumulative > 12h
        metadata.recordLaunch("ps2:Shadow of the Colossus", 1_700_000_500_000L)
        metadata.addPlaytime("ps2:Shadow of the Colossus", 45 * 60_000L)

        progress.edit()
            .putString("status:gc:Metroid Prime", "PLAYING")
            .putString("status:ps2:Shadow of the Colossus", "COMPLETED")
            .putStringSet("collection:Weekend", setOf("gc:Metroid Prime", "ps2:Shadow of the Colossus"))
            .putStringSet("collection:Classics", setOf("gc:Metroid Prime"))
            .commit()

        val backup = SettingsBackup(ctx)
        val exported = backup.exportJson()

        // Verify portable versioned JSON envelope
        val root = JSONObject(exported)
        assertEquals(SettingsBackup.FORMAT_ID, root.getString("format"))
        assertEquals(SettingsBackup.SCHEMA_VERSION, root.getInt("schemaVersion"))
        Instant.parse(root.getString("exportedAt")) // must be valid ISO-8601 instant
        val prefsJson = root.getJSONObject("preferences")
        assertTrue(prefsJson.has(ConsolePreferences.DEFAULT_PREFS_NAME))
        assertTrue(prefsJson.has(LauncherSettings.DEFAULT_PREFS_NAME))
        assertTrue(prefsJson.has(LibraryMetadataStore.DEFAULT_PREFS_NAME))
        assertTrue(prefsJson.has(GAME_PROGRESS_PREFS))

        // Mutate everything and add stale keys that did not exist at export time
        consolePrefs.saveActiveConsoleId("nes")
        launcherSettings.swapScreens = false
        metadata.toggleFavorite("gc:Metroid Prime") // remove
        metadata.toggleFavorite("nes:Stale Game") // add stale
        metadata.recordLaunch("nes:Stale Game", 1_700_999_000_000L)
        metadata.addPlaytime("nes:Stale Game", 120_000L)
        progress.edit()
            .clear()
            .putString("status:nes:Stale Game", "ABANDONED")
            .putStringSet("collection:StaleCollection", setOf("nes:Stale Game"))
            .commit()

        val summary = backup.importJson(exported)
        assertEquals(SettingsBackup.SCHEMA_VERSION, summary.schemaVersion)
        assertEquals(4, summary.restoredStores)
        assertEquals(11, summary.restoredEntries)

        // All allowlisted data restored accurately
        assertEquals("ps2", ConsolePreferences(ctx).loadActiveConsoleId())
        assertTrue(LauncherSettings(ctx).swapScreens)

        val restoredMeta = LibraryMetadataStore(ctx)
        assertEquals(
            setOf("gc:Metroid Prime", "ps2:Shadow of the Colossus"),
            restoredMeta.favoriteIds(),
        )
        assertEquals(1_700_000_000_000L, restoredMeta.lastPlayedAt("gc:Metroid Prime"))
        assertEquals(14 * 3_600_000L, restoredMeta.playtimeMs("gc:Metroid Prime"))
        assertEquals(1_700_000_500_000L, restoredMeta.lastPlayedAt("ps2:Shadow of the Colossus"))
        assertEquals(45 * 60_000L, restoredMeta.playtimeMs("ps2:Shadow of the Colossus"))
        // Stale metadata keys removed
        assertFalse(restoredMeta.isFavorite("nes:Stale Game"))
        assertEquals(0L, restoredMeta.lastPlayedAt("nes:Stale Game"))
        assertEquals(0L, restoredMeta.playtimeMs("nes:Stale Game"))

        val restoredProgress = gameProgressPrefs(ctx)
        assertEquals("PLAYING", restoredProgress.getString("status:gc:Metroid Prime", null))
        assertEquals("COMPLETED", restoredProgress.getString("status:ps2:Shadow of the Colossus", null))
        assertNull(restoredProgress.getString("status:nes:Stale Game", null))
        assertEquals(
            setOf("gc:Metroid Prime", "ps2:Shadow of the Colossus"),
            restoredProgress.getStringSet("collection:Weekend", null),
        )
        assertEquals(
            setOf("gc:Metroid Prime"),
            restoredProgress.getStringSet("collection:Classics", null),
        )
        assertNull(restoredProgress.getStringSet("collection:StaleCollection", null))
    }

    @Test
    fun `excludes library_roots paths and guided from export and rejects them on import`() {
        val ctx = context()
        val storage = StorageRoots(ctx)
        val deviceRoots = listOf("/sdcard/ROMs", "/storage/9C33-6BBD/Jeux")
        assertTrue(storage.save(deviceRoots))
        val rootPrefs = ctx.getSharedPreferences("library_roots", Context.MODE_PRIVATE)
        rootPrefs.edit().putBoolean("guided", true).commit()

        ConsolePreferences(ctx).saveActiveConsoleId("snes")

        val backup = SettingsBackup(ctx)
        val exported = backup.exportJson()

        // Device-local storage paths & permission onboarding state must never be exported
        assertFalse(exported.contains("library_roots"))
        assertFalse(exported.contains("/storage/9C33-6BBD/Jeux"))
        assertFalse(exported.contains("\"paths\""))
        assertFalse(exported.contains("\"guided\""))

        // Re-importing valid backup preserves local library_roots untouched
        backup.importJson(exported)
        assertEquals(deviceRoots.map(::File), StorageRoots(ctx).roots())
        assertTrue(rootPrefs.getBoolean("guided", false))

        // Crafted backup trying to inject library_roots is rejected and leaves local state untouched
        val injected = """
            {
              "format": "${SettingsBackup.FORMAT_ID}",
              "schemaVersion": 1,
              "preferences": {
                "diptyk_launcher_prefs": { "active_console_id": "gc" },
                "library_roots": { "paths": "/data/data/dev.diptyk.launcher", "guided": false }
              }
            }
        """.trimIndent()
        assertThrowsBackupException { backup.importJson(injected) }
        assertEquals(deviceRoots.map(::File), StorageRoots(ctx).roots())
        assertTrue(rootPrefs.getBoolean("guided", false))
        assertEquals("snes", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `preserves non-participating preference files and unknown keys inside participating stores`() {
        val ctx = context()
        val credsPrefs = ctx.getSharedPreferences("diptyk_credentials", Context.MODE_PRIVATE)
        credsPrefs.edit()
            .putString("api_token", "super-secret-token")
            .putString("bios_key", "do-not-export")
            .commit()

        val settingsPrefs = ctx.getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        settingsPrefs.edit()
            .putBoolean("swap_screens", true)
            .putString("local_only_flag", "keep-me")
            .commit()

        val progressPrefs = gameProgressPrefs(ctx)
        progressPrefs.edit()
            .putString("status:gc:F-Zero GX", "FINISHED")
            .putInt("internal_schema_hint", 42)
            .commit()

        val backup = SettingsBackup(ctx)
        val exported = backup.exportJson()

        // Non-participating files and non-allowlisted keys must never leak into backup
        assertFalse(exported.contains("diptyk_credentials"))
        assertFalse(exported.contains("super-secret-token"))
        assertFalse(exported.contains("do-not-export"))
        assertFalse(exported.contains("local_only_flag"))
        assertFalse(exported.contains("keep-me"))
        assertFalse(exported.contains("internal_schema_hint"))

        // Import an empty backup of participating stores -> non-participating data must survive
        val emptyBackup = """
            {
              "format": "${SettingsBackup.FORMAT_ID}",
              "schemaVersion": 1,
              "preferences": {
                "diptyk_launcher_prefs": {},
                "diptyk_launcher_settings": {},
                "diptyk_library_metadata": {},
                "diptyk_game_progress": {}
              }
            }
        """.trimIndent()
        backup.importJson(emptyBackup)

        // Allowlisted keys cleared
        assertFalse(LauncherSettings(ctx).swapScreens)
        assertNull(progressPrefs.getString("status:gc:F-Zero GX", null))

        // Non-participating prefs file AND non-allowlisted keys preserved
        assertEquals("super-secret-token", credsPrefs.getString("api_token", null))
        assertEquals("do-not-export", credsPrefs.getString("bios_key", null))
        assertEquals("keep-me", settingsPrefs.getString("local_only_flag", null))
        assertEquals(42, progressPrefs.getInt("internal_schema_hint", -1))
    }

    @Test
    fun `validates entire payload before writing anything when later store is invalid`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        LauncherSettings(ctx).swapScreens = false
        LibraryMetadataStore(ctx).toggleFavorite("gc:Original")
        gameProgressPrefs(ctx).edit().putString("status:gc:Original", "BACKLOG").commit()

        val partiallyInvalid = """
            {
              "format": "${SettingsBackup.FORMAT_ID}",
              "schemaVersion": 1,
              "preferences": {
                "diptyk_launcher_prefs": { "active_console_id": "switch" },
                "diptyk_launcher_settings": { "swap_screens": true },
                "diptyk_library_metadata": { "favorites": ["switch:Zelda"] },
                "diptyk_game_progress": { "status:switch:Zelda": "NOT_A_VALID_STATUS" }
              }
            }
        """.trimIndent()

        assertThrowsBackupException { SettingsBackup(ctx).importJson(partiallyInvalid) }

        // Nothing was written to ANY store
        assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        assertFalse(LauncherSettings(ctx).swapScreens)
        assertEquals(setOf("gc:Original"), LibraryMetadataStore(ctx).favoriteIds())
        assertEquals("BACKLOG", gameProgressPrefs(ctx).getString("status:gc:Original", null))
        assertNull(gameProgressPrefs(ctx).getString("status:switch:Zelda", null))
    }

    @Test
    fun `rejects corrupted, truncated, binary, and trailing-garbage payloads`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("gba")
        val backup = SettingsBackup(ctx)
        val valid = backup.exportJson()

        val badPayloads = listOf(
            "",
            "   \n\t  ",
            "{",
            "{\"format\":\"diptyk-settings-backup\"",
            "[]",
            "\"just a string\"",
            "42",
            "null",
            "$valid trailing",
            "NES\u001A\u0000\u0001\u0002binary-rom-header",
            "$valid\u0000",
        )

        for (payload in badPayloads) {
            assertThrowsBackupException("Expected rejection for payload: ${payload.take(40)}") {
                backup.importJson(payload)
            }
        }
        assertEquals("gba", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `rejects invalid format, unsupported schemaVersion, and unknown top-level keys`() {
        val ctx = context()
        val backup = SettingsBackup(ctx)

        val invalidEnvelopes = listOf(
            // Missing format
            """{"schemaVersion":1,"preferences":{}}""",
            // Wrong format
            """{"format":"other-backup","schemaVersion":1,"preferences":{}}""",
            // Missing schemaVersion
            """{"format":"${SettingsBackup.FORMAT_ID}","preferences":{}}""",
            // Unsupported future schemaVersion
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":2,"preferences":{}}""",
            // Zero schemaVersion
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":0,"preferences":{}}""",
            // String schemaVersion (no coercion)
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":"1","preferences":{}}""",
            // Double schemaVersion
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1.0,"preferences":{}}""",
            // Missing preferences
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1}""",
            // Null preferences
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":null}""",
            // Array preferences
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":[]}""",
            // Unknown top-level key
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{},"roms":["x.iso"]}""",
            // Invalid exportedAt type
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"exportedAt":12345,"preferences":{}}""",
            // Invalid exportedAt timestamp
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"exportedAt":"not-a-date","preferences":{}}""",
        )

        for (payload in invalidEnvelopes) {
            assertThrowsBackupException("Expected rejection for envelope: $payload") {
                backup.importJson(payload)
            }
        }
    }

    @Test
    fun `rejects type mismatches, unknown keys, negative numbers, and malformed ids`() {
        val ctx = context()
        val backup = SettingsBackup(ctx)

        fun wrap(store: String, body: String) =
            """{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{"$store":$body}}"""

        val invalidEntries = listOf(
            // Unknown store
            wrap("unknown_store", "{}"),
            // Store value is not an object
            wrap("diptyk_launcher_settings", "[]"),
            wrap("diptyk_launcher_settings", "null"),
            // Unknown key in allowlisted store
            wrap("diptyk_launcher_prefs", """{"unknown":"x"}"""),
            wrap("diptyk_launcher_settings", """{"unknown":true}"""),
            wrap("diptyk_library_metadata", """{"unknown":"x"}"""),
            wrap("diptyk_game_progress", """{"unknown":"x"}"""),
            // swap_screens wrong types (no string/int coercion)
            wrap("diptyk_launcher_settings", """{"swap_screens":"true"}"""),
            wrap("diptyk_launcher_settings", """{"swap_screens":1}"""),
            wrap("diptyk_launcher_settings", """{"swap_screens":null}"""),
            // active_console_id invalid values/types
            wrap("diptyk_launcher_prefs", """{"active_console_id":123}"""),
            wrap("diptyk_launcher_prefs", """{"active_console_id":""}"""),
            wrap("diptyk_launcher_prefs", """{"active_console_id":"   "}"""),
            wrap("diptyk_launcher_prefs", """{"active_console_id":"../etc/passwd"}"""),
            wrap("diptyk_launcher_prefs", """{"active_console_id":"gc\nnext"}"""),
            // favorites invalid types/members
            wrap("diptyk_library_metadata", """{"favorites":"gc:Metroid Prime"}"""),
            wrap("diptyk_library_metadata", """{"favorites":[123]}"""),
            wrap("diptyk_library_metadata", """{"favorites":[""]}"""),
            wrap("diptyk_library_metadata", """{"favorites":[null]}"""),
            wrap("diptyk_library_metadata", """{"favorites":["gc:Bad\nId"]}"""),
            // last_played & playtime_ms invalid types, negatives, empty gameId
            wrap("diptyk_library_metadata", """{"last_played:gc:Game":"1700000000000"}"""),
            wrap("diptyk_library_metadata", """{"last_played:gc:Game":12.5}"""),
            wrap("diptyk_library_metadata", """{"last_played:gc:Game":true}"""),
            wrap("diptyk_library_metadata", """{"last_played:gc:Game":-1}"""),
            wrap("diptyk_library_metadata", """{"last_played:":1000}"""),
            wrap("diptyk_library_metadata", """{"playtime_ms:gc:Game":"5000"}"""),
            wrap("diptyk_library_metadata", """{"playtime_ms:gc:Game":1.5}"""),
            wrap("diptyk_library_metadata", """{"playtime_ms:gc:Game":-5}"""),
            wrap("diptyk_library_metadata", """{"playtime_ms:   ":5000}"""),
            // diptyk_game_progress status & collection invalid entries
            wrap("diptyk_game_progress", """{"status:gc:Game":"INVALID"}"""),
            wrap("diptyk_game_progress", """{"status:gc:Game":1}"""),
            wrap("diptyk_game_progress", """{"status:":"PLAYING"}"""),
            wrap("diptyk_game_progress", """{"collection:Weekend":"gc:Game"}"""),
            wrap("diptyk_game_progress", """{"collection:Weekend":[42]}"""),
            wrap("diptyk_game_progress", """{"collection:Weekend":[""]}"""),
            wrap("diptyk_game_progress", """{"collection:":["gc:Game"]}"""),
            wrap("diptyk_game_progress", """{"collection:   ":["gc:Game"]}"""),
            wrap("diptyk_game_progress", """{"collection: padded ":["gc:Game"]}"""),
        )

        for (payload in invalidEntries) {
            assertThrowsBackupException("Expected rejection for entry: $payload") {
                backup.importJson(payload)
            }
        }
    }

    @Test
    fun `rejects oversized payload and overly long game ids before writing`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("dreamcast")
        val backup = SettingsBackup(ctx)

        val oversized = " ".repeat(SettingsBackup.MAX_BACKUP_BYTES + 1)
        assertThrowsBackupException { backup.importJson(oversized) }

        val tooLongId = "gc:" + "a".repeat(SettingsBackup.MAX_STRING_LENGTH + 1)
        val longIdPayload = """
            {
              "format": "${SettingsBackup.FORMAT_ID}",
              "schemaVersion": 1,
              "preferences": {
                "diptyk_launcher_prefs": { "active_console_id": "gc" },
                "diptyk_library_metadata": { "favorites": ["$tooLongId"] }
              }
            }
        """.trimIndent()
        assertThrowsBackupException { backup.importJson(longIdPayload) }

        // Exceeds MAX_SET_SIZE while staying well under MAX_BACKUP_BYTES
        val tooManyItems = buildString {
            append("""{"format":"${SettingsBackup.FORMAT_ID}","schemaVersion":1,"preferences":{"diptyk_library_metadata":{"favorites":[""")
            repeat(SettingsBackup.MAX_SET_SIZE + 1) { i ->
                if (i > 0) append(',')
                append("\"a\"")
            }
            append("]}}}")
        }
        assertTrue(tooManyItems.toByteArray(Charsets.UTF_8).size < SettingsBackup.MAX_BACKUP_BYTES)
        assertThrowsBackupException { backup.importJson(tooManyItems) }

        // Exceeds MAX_BACKUP_BYTES in UTF-8 bytes even when char count is below MAX_BACKUP_BYTES
        val multibyteOversized = "é".repeat(SettingsBackup.MAX_BACKUP_BYTES / 2 + 1)
        assertTrue(multibyteOversized.length < SettingsBackup.MAX_BACKUP_BYTES)
        assertThrowsBackupException { backup.importJson(multibyteOversized) }

        assertEquals("dreamcast", ConsolePreferences(ctx).loadActiveConsoleId())
    }

    @Test
    fun `supports partial store backups, unicode ids, and filters invalid local data on export`() {
        val ctx = context()
        ConsolePreferences(ctx).saveActiveConsoleId("pcengine")
        LauncherSettings(ctx).swapScreens = false

        // Unicode & special characters in game ids and collections
        val unicodeId = "gc:Pokémon Colosseum (Europe)/Disc 1"
        val collectionName = "À faire · Été 2026"
        val meta = LibraryMetadataStore(ctx)
        meta.toggleFavorite(unicodeId)
        meta.recordLaunch(unicodeId, 1_750_000_000_000L)
        meta.addPlaytime(unicodeId, 3_600_000L)

        // Inject invalid local values directly into SharedPreferences to verify export stays clean
        ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong("playtime_ms:gc:CorruptNegative", -500L)
            .commit()
        gameProgressPrefs(ctx).edit()
            .putString("status:$unicodeId", "BACKLOG")
            .putString("status:gc:CorruptStatus", "BOGUS")
            .putStringSet("collection:$collectionName", setOf(unicodeId))
            .commit()

        val backup = SettingsBackup(ctx)
        val exported = backup.exportJson()
        assertFalse(exported.contains("CorruptNegative"))
        assertFalse(exported.contains("CorruptStatus"))

        // Exported JSON always re-imports cleanly
        backup.importJson(exported)
        assertEquals("pcengine", ConsolePreferences(ctx).loadActiveConsoleId())
        assertTrue(LibraryMetadataStore(ctx).isFavorite(unicodeId))
        assertEquals("BACKLOG", gameProgressPrefs(ctx).getString("status:$unicodeId", null))
        assertEquals(setOf(unicodeId), gameProgressPrefs(ctx).getStringSet("collection:$collectionName", null))

        // Partial backup updates only the included store and preserves omitted participating stores
        val partial = """
            {
              "format": "${SettingsBackup.FORMAT_ID}",
              "schemaVersion": 1,
              "preferences": {
                "diptyk_launcher_settings": { "swap_screens": true }
              }
            }
        """.trimIndent()
        val summary = backup.importJson(partial)
        assertEquals(1, summary.restoredStores)
        assertEquals(1, summary.restoredEntries)
        assertTrue(LauncherSettings(ctx).swapScreens)
        assertEquals("pcengine", ConsolePreferences(ctx).loadActiveConsoleId())
        assertTrue(LibraryMetadataStore(ctx).isFavorite(unicodeId))
    }

    @Test
    fun emulatorChoicesSurviveAndInvalidCoreRejectsTheWholeImport() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences("diptyk_emulator_overrides", Context.MODE_PRIVATE)
        val choice = "retroarch|com.retroarch.aarch64|bsnes_libretro_android.so"
        prefs.edit().putString("game:nes:1", "standalone|dev.example.emu")
            .putString("system:snes", choice).commit()
        val backup = SettingsBackup(ctx)
        val json = backup.exportJson()
        prefs.edit().clear().commit()
        assertThrowsBackupException { backup.importJson(json.replace("bsnes_libretro_android.so", "../fake.so")) }
        assertTrue(prefs.all.isEmpty())
        backup.importJson(json)
        assertEquals(choice, prefs.getString("system:snes", null))
        assertEquals("standalone|dev.example.emu", prefs.getString("game:nes:1", null))
    }

    @Test
    fun exportNeverTruncatesFavorites() {
        val ctx = context()
        ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putStringSet("favorites", (0..SettingsBackup.MAX_SET_SIZE).map { "test:$it" }.toSet()).commit()
        assertThrowsBackupException { SettingsBackup(ctx).exportJson() }
    }

    @Test
    fun restoresTheShelfFilterAndRejectsUnknownModes() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val backup = SettingsBackup(ctx)
        prefs.edit().putString("shelf_filter", "FAVORITES").commit()
        val json = backup.exportJson()
        prefs.edit().clear().commit()
        assertThrowsBackupException { backup.importJson(json.replace("FAVORITES", "UNKNOWN")) }
        backup.importJson(json)
        assertEquals("FAVORITES", prefs.getString("shelf_filter", null))
    }

    @Test
    fun perSystemSelectionAndFilterArePortable() {
        val ctx = context()
        val prefs = ctx.getSharedPreferences("diptyk_shelf_state", Context.MODE_PRIVATE)
        val backup = SettingsBackup(ctx)
        prefs.edit().putString("filter:gc", "RECENTS").putString("selected_game:gc", "gc:Star").commit()
        val json = backup.exportJson()
        prefs.edit().clear().commit()
        assertThrowsBackupException { backup.importJson(json.replace("RECENTS", "NOT_A_FILTER")) }
        backup.importJson(json)
        assertEquals("RECENTS", prefs.getString("filter:gc", null))
        assertEquals("gc:Star", prefs.getString("selected_game:gc", null))
    }

    @Test
    fun metadataAndLanguageRestoreWithoutCopyingLocalImagePaths() {
        val ctx = context()
        val store = GameMetadataStore(ctx)
        val id = "gc:Title:1"
        val backup = SettingsBackup(ctx)
        val original = GameMetadata("One", "Description", 2004, "RPG", "Dev", "Pub", "2", "PAL",
            localScreenshotPath = "/personal/a.png", coverOverridePath = "/personal/b.jpg")
        LauncherLanguage.FRENCH.save(ctx)
        store.save(id, original)
        val json = backup.exportJson()
        assertFalse(json.contains("/personal"))
        LauncherLanguage.ENGLISH.save(ctx)
        store.save(id, GameMetadata("Changed", localScreenshotPath = "/device/local.png"))
        assertThrowsBackupException { backup.importJson(json.replace("2004", "-5")) }
        assertThrowsBackupException { backup.importJson(json.replace(JSONObject.quote("fr"), JSONObject.quote("xx"))) }
        assertEquals("Changed", store.load(id)?.title)
        assertEquals(LauncherLanguage.ENGLISH, LauncherLanguage.current(ctx))
        backup.importJson(json)
        assertEquals(LauncherLanguage.FRENCH, LauncherLanguage.current(ctx))
        assertEquals(original.copy(localScreenshotPath = "/device/local.png", coverOverridePath = null), store.load(id))
    }

    @Test
    fun rejectsDuplicateMembersBeforeWritingEvenWhenEscaped() {
        val ctx = context()
        val backup = SettingsBackup(ctx)
        ConsolePreferences(ctx).saveActiveConsoleId("gc")
        val store = """{"active_console_id":"gba"}"""
        val documents = listOf(
            """{"diptyk_launcher_prefs":$store,"diptyk_launcher_prefs":$store}""",
            """{"diptyk_launcher_prefs":{"active_console_id":"gc","active_console_\u0069d":"gba"}}""",
        )
        for (prefs in documents) {
            assertThrowsBackupException {
                backup.importJson("""{"format":"diptyk-settings-backup","schemaVersion":1,"preferences":$prefs}""")
            }
            assertEquals("gc", ConsolePreferences(ctx).loadActiveConsoleId())
        }
    }

    @Test
    fun rejectsUnexpectedNestingAsAValidationError() {
        val backup = SettingsBackup(context())
        val nested = "[".repeat(12_000) + "]".repeat(12_000)
        assertThrowsBackupException {
            backup.importJson("""{"format":"diptyk-settings-backup","schemaVersion":1,"preferences":$nested}""")
        }
    }

    @Test
    fun preservesQuotedBracesAndLargeIntegersExactly() {
        val ctx = context()
        val backup = SettingsBackup(ctx)
        val prefs = ctx.getSharedPreferences(LibraryMetadataStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        val key = "last_played:gc:é [a] {b} \"quote\" \\"
        prefs.edit().putLong(key, Long.MAX_VALUE).commit()
        val json = backup.exportJson()
        prefs.edit().remove(key).commit()
        backup.importJson(json)
        assertEquals(Long.MAX_VALUE, prefs.getLong(key, 0L))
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
}
