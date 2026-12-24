package dev.diptyk.launcher.backup

import android.content.Context
import dev.diptyk.launcher.launch.LaunchOverrideStore
import dev.diptyk.launcher.launch.LaunchTarget
import dev.diptyk.launcher.launch.EmulatorLauncher
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.ui.ShelfFilterMode
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.ShelfStateStore
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Thrown when a settings backup payload fails size, format, schema, type, or allowlist validation.
 */
class SettingsBackupException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/**
 * Result returned after a validated settings backup has been restored.
 */
data class ImportSummary(
    val schemaVersion: Int,
    val restoredStores: Int,
    val restoredEntries: Int,
)

/**
 * Exports and imports portable, versioned dip/tyk user preferences using a strict allowlist.
 *
 * Participating SharedPreferences stores:
 * - `diptyk_launcher_prefs`: `active_console_id`
 * - `diptyk_launcher_settings`: `swap_screens`, `shelf_filter`
 * - `diptyk_emulator_overrides`: per-system and per-game targets
 * - `diptyk_game_metadata`: portable descriptions only, no local artwork paths
 * - `launcher_language`: system, English or French
 * - `diptyk_shelf_state`: filter and selected ID per console
 * - `diptyk_library_metadata`: `favorites`, `last_played:<gameId>`, `playtime_ms:<gameId>`
 * - `diptyk_game_progress`: `status:<gameId>`, `collection:<name>`
 *
 * Explicitly excluded (non-portable / device-local / sensitive):
 * - `library_roots` (`paths` are device/SD-card specific filesystem paths; `guided` is per-device
 *   storage-permission onboarding state)
 * - ROMs, BIOS files, credentials, and any non-participating preference store or unknown key.
 *
 * Validation runs across the entire payload before any SharedPreferences write occurs, and
 * non-participating stores as well as non-allowlisted keys inside participating stores are preserved.
 */
class SettingsBackup internal constructor(
    private val context: Context,
    private val clock: () -> Long,
) {
    constructor(context: Context) : this(context, System::currentTimeMillis)

    fun exportJson(): String {
        val preferencesJson = JSONObject()
        for ((storeName, spec) in ALLOWLIST) {
            val prefs = context.getSharedPreferences(storeName, Context.MODE_PRIVATE)
            val storeJson = JSONObject()
            for ((key, rawValue) in prefs.all.entries.sortedBy { it.key }) {
                val kind = spec.kindForKey(key) ?: continue
                val serialized = serializeLocalValue(kind, rawValue) ?: continue
                storeJson.put(key, serialized)
            }
            if (storeName !in OPTIONAL_STORES || storeJson.length() != 0) {
                preferencesJson.put(storeName, storeJson)
            }
        }

        return JSONObject()
            .put(KEY_FORMAT, FORMAT_ID)
            .put(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .put(KEY_EXPORTED_AT, Instant.ofEpochMilli(clock()).toString())
            .put(KEY_PREFERENCES, preferencesJson)
            .toString()
            .also { parseAndValidate(it) }
    }

    fun importJson(json: String): ImportSummary {
        val plan = parseAndValidate(json)

        var restoredEntries = 0
        for ((storeName, entries) in plan.stores) {
            val spec = ALLOWLIST.getValue(storeName)
            val prefs = context.getSharedPreferences(storeName, Context.MODE_PRIVATE)
            val editor = prefs.edit()

            // Remove stale allowlisted keys while preserving non-allowlisted keys in the same store.
            for (existingKey in prefs.all.keys) {
                if (spec.kindForKey(existingKey) != null && existingKey !in entries) {
                    editor.remove(existingKey)
                }
            }

            for ((key, value) in entries) {
                when (value) {
                    is PrefValue.Year -> editor.putInt(key, value.value)
                    is PrefValue.Bool -> editor.putBoolean(key, value.value)
                    is PrefValue.Str -> editor.putString(key, value.value)
                    is PrefValue.NumLong -> editor.putLong(key, value.value)
                    is PrefValue.StrSet -> editor.putStringSet(key, LinkedHashSet(value.value))
                }
                restoredEntries++
            }
            if (!editor.commit()) {
                throw SettingsBackupException("Failed to write preferences for store '$storeName'")
            }
        }

        return ImportSummary(
            schemaVersion = plan.schemaVersion,
            restoredStores = plan.stores.size,
            restoredEntries = restoredEntries,
        )
    }

    private fun parseAndValidate(json: String): ValidatedBackup {
        if (json.length > MAX_BACKUP_BYTES || json.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
            throw SettingsBackupException("Backup exceeds maximum allowed size of $MAX_BACKUP_BYTES bytes")
        }
        if (json.isBlank()) {
            throw SettingsBackupException("Backup payload is empty")
        }
        if ('\u0000' in json) {
            throw SettingsBackupException("Backup payload contains binary NUL byte")
        }

        val tokener = JSONTokener(json)
        val parsed = try {
            tokener.nextValue()
        } catch (e: JSONException) {
            throw SettingsBackupException("Malformed JSON backup", e)
        }
        val root = parsed as? JSONObject
            ?: throw SettingsBackupException("Backup root must be a JSON object")

        while (tokener.more()) {
            val ch = tokener.next()
            if (ch != '\u0000' && !ch.isWhitespace()) {
                throw SettingsBackupException("Unexpected trailing content after JSON backup")
            }
        }

        val rootKeys = root.keys()
        while (rootKeys.hasNext()) {
            val key = rootKeys.next()
            if (key !in ALLOWED_TOP_LEVEL_KEYS) {
                throw SettingsBackupException("Unknown top-level key: $key")
            }
        }

        if (!root.has(KEY_FORMAT)) {
            throw SettingsBackupException("Missing required key: $KEY_FORMAT")
        }
        val format = root.get(KEY_FORMAT) as? String
            ?: throw SettingsBackupException("$KEY_FORMAT must be a string")
        if (format != FORMAT_ID) {
            throw SettingsBackupException("Unsupported backup format: $format")
        }

        if (!root.has(KEY_SCHEMA_VERSION)) {
            throw SettingsBackupException("Missing required key: $KEY_SCHEMA_VERSION")
        }
        val rawVersion = root.get(KEY_SCHEMA_VERSION)
        if (rawVersion !is Int) {
            throw SettingsBackupException("$KEY_SCHEMA_VERSION must be an integer")
        }
        if (rawVersion != SCHEMA_VERSION) {
            throw SettingsBackupException("Unsupported schemaVersion: $rawVersion (supported: $SCHEMA_VERSION)")
        }

        if (root.has(KEY_EXPORTED_AT)) {
            val exportedAt = root.get(KEY_EXPORTED_AT) as? String
                ?: throw SettingsBackupException("$KEY_EXPORTED_AT must be a string")
            if (exportedAt.length > MAX_TIMESTAMP_LENGTH) {
                throw SettingsBackupException("$KEY_EXPORTED_AT is too long")
            }
            try {
                Instant.parse(exportedAt)
            } catch (e: DateTimeParseException) {
                throw SettingsBackupException("Invalid ISO-8601 timestamp in $KEY_EXPORTED_AT", e)
            }
        }

        if (!root.has(KEY_PREFERENCES)) {
            throw SettingsBackupException("Missing required key: $KEY_PREFERENCES")
        }
        val prefsObj = root.get(KEY_PREFERENCES) as? JSONObject
            ?: throw SettingsBackupException("$KEY_PREFERENCES must be a JSON object")

        val validatedStores = LinkedHashMap<String, LinkedHashMap<String, PrefValue>>()
        var totalEntries = 0

        val storeKeys = prefsObj.keys()
        while (storeKeys.hasNext()) {
            val storeName = storeKeys.next()
            val spec = ALLOWLIST[storeName]
                ?: throw SettingsBackupException("Disallowed preference store: $storeName")
            val storeObj = prefsObj.get(storeName) as? JSONObject
                ?: throw SettingsBackupException("Store '$storeName' must be a JSON object")

            val validatedEntries = LinkedHashMap<String, PrefValue>()
            val entryKeys = storeObj.keys()
            while (entryKeys.hasNext()) {
                val entryKey = entryKeys.next()
                if (entryKey.length > MAX_KEY_LENGTH) {
                    throw SettingsBackupException("Key too long in '$storeName'")
                }
                val kind = spec.kindForKey(entryKey)
                    ?: throw SettingsBackupException("Disallowed key '$entryKey' in store '$storeName'")

                totalEntries++
                if (totalEntries > MAX_TOTAL_ENTRIES) {
                    throw SettingsBackupException("Backup exceeds maximum entry count ($MAX_TOTAL_ENTRIES)")
                }

                validatedEntries[entryKey] = validateJsonValue(storeName, entryKey, kind, storeObj.get(entryKey))
            }
            validatedStores[storeName] = validatedEntries
        }

        return ValidatedBackup(schemaVersion = rawVersion, stores = validatedStores)
    }

    private fun validateJsonValue(
        storeName: String,
        key: String,
        kind: ValueKind,
        raw: Any,
    ): PrefValue = when (kind) {
        ValueKind.BOOL -> {
            if (raw !is Boolean) {
                throw SettingsBackupException("Expected boolean for $storeName.$key")
            }
            PrefValue.Bool(raw)
        }

        ValueKind.YEAR -> PrefValue.Year(serializeLocalValue(kind, raw) as? Int
            ?: throw SettingsBackupException("Invalid year for $storeName.$key"))

        ValueKind.LANGUAGE, ValueKind.TEXT, ValueKind.DESCRIPTION,
        ValueKind.GAME_ID, ValueKind.OVERRIDE, ValueKind.FILTER -> {
            val value = serializeLocalValue(kind, raw) as? String
                ?: throw SettingsBackupException("Invalid preference for $storeName.$key")
            PrefValue.Str(value)
        }

        ValueKind.CONSOLE_ID -> {
            if (raw !is String || !isValidConsoleId(raw)) {
                throw SettingsBackupException("Invalid console id for $storeName.$key")
            }
            PrefValue.Str(raw)
        }

        ValueKind.NON_NEGATIVE_LONG -> {
            val number = when (raw) {
                is Int -> raw.toLong()
                is Long -> raw
                else -> throw SettingsBackupException("Expected integer for $storeName.$key")
            }
            if (number < 0L) {
                throw SettingsBackupException("Expected non-negative integer for $storeName.$key")
            }
            PrefValue.NumLong(number)
        }

        ValueKind.GAME_STATUS -> {
            if (raw !is String || raw !in ALLOWED_GAME_STATUSES) {
                throw SettingsBackupException("Invalid game status for $storeName.$key")
            }
            PrefValue.Str(raw)
        }

        ValueKind.GAME_ID_SET -> {
            val array = raw as? JSONArray
                ?: throw SettingsBackupException("Expected array of game ids for $storeName.$key")
            if (array.length() > MAX_SET_SIZE) {
                throw SettingsBackupException("Set exceeds max size ($MAX_SET_SIZE) for $storeName.$key")
            }
            val items = LinkedHashSet<String>(array.length())
            for (i in 0 until array.length()) {
                val elem = array.get(i) as? String
                    ?: throw SettingsBackupException("Expected string element at $storeName.$key[$i]")
                if (!isValidGameId(elem)) {
                    throw SettingsBackupException("Invalid game id at $storeName.$key[$i]")
                }
                items.add(elem)
            }
            PrefValue.StrSet(items)
        }
    }

    private fun serializeLocalValue(kind: ValueKind, raw: Any?): Any? = when (kind) {
        ValueKind.YEAR -> (raw as? Int)?.takeIf { it in 1..9999 }
        ValueKind.LANGUAGE -> (raw as? String)?.takeIf { it == "" || it == "fr" || it == "en" }
        ValueKind.TEXT, ValueKind.DESCRIPTION -> (raw as? String)?.takeIf { value ->
            val limit = if (kind == ValueKind.DESCRIPTION) 8192 else 256
            value.length <= limit && value.none { it.isISOControl() && it !in "\t\r\n" }
        }
        ValueKind.BOOL -> raw as? Boolean
        ValueKind.GAME_ID -> (raw as? String)?.takeIf(::isValidGameId)
        ValueKind.FILTER -> (raw as? String)?.takeIf { value -> ShelfFilterMode.entries.any { it.name == value } }
        ValueKind.OVERRIDE -> (raw as? String)?.takeIf {
            when (val target = LaunchOverrideStore.decode(it)) {
                is LaunchTarget.Standalone -> true
                is LaunchTarget.RetroArchCore -> target.packageName == EmulatorLauncher.RETROARCH_PKG
                null -> false
            }
        }

        ValueKind.CONSOLE_ID -> (raw as? String)?.trim()?.takeIf(::isValidConsoleId)

        ValueKind.NON_NEGATIVE_LONG -> (raw as? Long)?.takeIf { it >= 0L }

        ValueKind.GAME_STATUS -> (raw as? String)?.takeIf { it in ALLOWED_GAME_STATUSES }

        ValueKind.GAME_ID_SET -> {
            (raw as? Set<*>)?.let { set ->
                val validItems = set.mapNotNull { (it as? String)?.takeIf(::isValidGameId) }
                    .sorted()
                JSONArray().apply { validItems.forEach(::put) }
            }
        }
    }

    private enum class ValueKind {
        LANGUAGE, TEXT, DESCRIPTION, YEAR,
        BOOL,
        OVERRIDE,
        FILTER,
        CONSOLE_ID,
        NON_NEGATIVE_LONG,
        GAME_STATUS,
        GAME_ID,
        GAME_ID_SET,
    }

    private sealed interface PrefValue {
        data class Year(val value: Int) : PrefValue
        data class Bool(val value: Boolean) : PrefValue
        data class Str(val value: String) : PrefValue
        data class NumLong(val value: Long) : PrefValue
        data class StrSet(val value: Set<String>) : PrefValue
    }

    private data class ValidatedBackup(
        val schemaVersion: Int,
        val stores: LinkedHashMap<String, LinkedHashMap<String, PrefValue>>,
    )

    private fun interface StoreSpec {
        fun kindForKey(key: String): ValueKind?
    }

    companion object {
        const val FORMAT_ID = "diptyk-settings-backup"
        const val SCHEMA_VERSION = 1

        const val MAX_BACKUP_BYTES = 1024 * 1024 // 1 MiB
        const val MAX_TOTAL_ENTRIES = 50_000
        const val MAX_SET_SIZE = 20_000
        const val MAX_STRING_LENGTH = 512
        const val MAX_KEY_LENGTH = MAX_STRING_LENGTH + 32
        const val MAX_COLLECTION_NAME_LENGTH = 128

        private const val MAX_TIMESTAMP_LENGTH = 64

        private const val KEY_FORMAT = "format"
        private const val KEY_SCHEMA_VERSION = "schemaVersion"
        private const val KEY_EXPORTED_AT = "exportedAt"
        private const val KEY_PREFERENCES = "preferences"

        private val ALLOWED_TOP_LEVEL_KEYS = setOf(
            KEY_FORMAT,
            KEY_SCHEMA_VERSION,
            KEY_EXPORTED_AT,
            KEY_PREFERENCES,
        )

        private const val PREFS_GAME_PROGRESS = "diptyk_game_progress"
        private const val KEY_SWAP_SCREENS = "swap_screens"
        private const val KEY_FAVORITES = "favorites"
        private const val PREFIX_LAST_PLAYED = "last_played:"
        private const val PREFIX_PLAYTIME_MS = "playtime_ms:"
        private const val PREFIX_STATUS = "status:"
        private const val PREFIX_COLLECTION = "collection:"

        private val CONSOLE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

        private val ALLOWED_GAME_STATUSES = setOf(
            "BACKLOG",
            "PLAYING",
            "FINISHED",
            "ABANDONED",
            "COMPLETED",
        )

        private fun hasControlChar(value: String): Boolean =
            value.any { it.code < 0x20 || it.code == 0x7F }

        private fun isValidConsoleId(value: String): Boolean =
            CONSOLE_ID_REGEX.matches(value)

        private fun isValidGameId(value: String): Boolean =
            value.isNotBlank() && value.length <= MAX_STRING_LENGTH && !hasControlChar(value)

        private fun isValidCollectionName(value: String): Boolean =
            value.isNotBlank() &&
                value == value.trim() &&
                value.length <= MAX_COLLECTION_NAME_LENGTH &&
                !hasControlChar(value)

        private val OPTIONAL_STORES = setOf(
            LaunchOverrideStore.DEFAULT_PREFS_NAME, ShelfStateStore.DEFAULT_PREFS_NAME,
            GameMetadataStore.DEFAULT_PREFS_NAME, "launcher_language",
        )

        private val ALLOWLIST: Map<String, StoreSpec> = linkedMapOf(
            ConsolePreferences.DEFAULT_PREFS_NAME to StoreSpec { key ->
                when (key) {
                    ConsolePreferences.KEY_ACTIVE_CONSOLE_ID -> ValueKind.CONSOLE_ID
                    "hide_empty_consoles" -> ValueKind.BOOL
                    else -> null
                }
            },
            LauncherSettings.DEFAULT_PREFS_NAME to StoreSpec { key ->
                when (key) {
                    KEY_SWAP_SCREENS, "shelf_sound", "shelf_haptics" -> ValueKind.BOOL
                    "shelf_filter" -> ValueKind.FILTER
                    else -> null
                }
            },
            "launcher_language" to StoreSpec { key -> if (key == "locale") ValueKind.LANGUAGE else null },
            GameMetadataStore.DEFAULT_PREFS_NAME to StoreSpec { key ->
                if (!isValidGameId(key.substringBeforeLast(':', ""))) null
                else when (key.substringAfterLast(':')) {
                    "title", "genre", "developer", "publisher", "players", "region" -> ValueKind.TEXT
                    "description" -> ValueKind.DESCRIPTION
                    "year" -> ValueKind.YEAR
                    else -> null
                }
            },
            ShelfStateStore.DEFAULT_PREFS_NAME to StoreSpec { key ->
                if (SystemRegistry.byFolderName(key.substringAfter(':', "")) == null) null
                else when (key.substringBefore(':')) {
                    "filter" -> ValueKind.FILTER
                    "selected_game" -> ValueKind.GAME_ID
                    else -> null
                }
            },
            LaunchOverrideStore.DEFAULT_PREFS_NAME to StoreSpec { key ->
                when {
                    key.startsWith("game:") && isValidGameId(key.removePrefix("game:")) -> ValueKind.OVERRIDE
                    key.startsWith("system:") && SystemRegistry.byFolderName(key.removePrefix("system:")) != null -> ValueKind.OVERRIDE
                    else -> null
                }
            },
            LibraryMetadataStore.DEFAULT_PREFS_NAME to StoreSpec { key ->
                when {
                    key == KEY_FAVORITES -> ValueKind.GAME_ID_SET
                    key.startsWith(PREFIX_LAST_PLAYED) &&
                        isValidGameId(key.removePrefix(PREFIX_LAST_PLAYED)) -> ValueKind.NON_NEGATIVE_LONG
                    key.startsWith(PREFIX_PLAYTIME_MS) &&
                        isValidGameId(key.removePrefix(PREFIX_PLAYTIME_MS)) -> ValueKind.NON_NEGATIVE_LONG
                    else -> null
                }
            },
            PREFS_GAME_PROGRESS to StoreSpec { key ->
                when {
                    key.startsWith(PREFIX_STATUS) &&
                        isValidGameId(key.removePrefix(PREFIX_STATUS)) -> ValueKind.GAME_STATUS
                    key.startsWith(PREFIX_COLLECTION) &&
                        isValidCollectionName(key.removePrefix(PREFIX_COLLECTION)) -> ValueKind.GAME_ID_SET
                    else -> null
                }
            },
        )
    }
}
