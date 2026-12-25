package dev.diptyk.launcher.backup

import android.content.Context
import dev.diptyk.launcher.launch.LaunchOverrideStore
import dev.diptyk.launcher.launch.LaunchTarget
import dev.diptyk.launcher.launch.EmulatorLauncher
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.library.foldEditionText
import dev.diptyk.launcher.ui.ShelfFilterMode
import dev.diptyk.launcher.state.ConsolePreferences
import dev.diptyk.launcher.state.ShelfStateStore
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.EditionPreferenceStore
import org.json.JSONArray
import org.json.JSONObject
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
 *
 * [skippedDeviceGames] counts the distinct device-local game ids the document referenced but the
 * restore did not import; it never names paths.
 */
data class ImportSummary(
    val schemaVersion: Int,
    val restoredStores: Int,
    val restoredEntries: Int,
    val skippedDeviceGames: Int = 0,
)

/**
 * An exported settings document together with [skippedDeviceGames], the number of distinct
 * device-local game ids that were excluded from it; it never names paths.
 */
data class ExportSummary(
    val json: String,
    val skippedDeviceGames: Int,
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
 * - `diptyk_edition_prefs`: `edition:<systemFolder>|<folded base title>|<length-prefixed tags>`
 *
 * Edition preferences are validated against the exact key shape [dev.diptyk.launcher.library.RegionalEditionIndex]
 * produces rather than a bare `edition:` prefix: a canonical system folder, an accent-folded lowercase title,
 * and a trailing section decoding as `<length>:<folded tag>` pairs. The value must be
 * `<canonical folder>:<id>` with a non-blank relative id; the scanner's `system:@/absolute/path` collision ids are
 * device-local. Portable choices are reconciled on restore (an explicit empty section clears them), while a
 * device-local choice is never exported, never accepted on import and never removed by a restore that omits it.
 *
 * The same collision id shape is device-local in every participating store, wherever it appears: embedded
 * in a key (`last_played:`, `playtime_ms:`, `status:`, `game:` overrides, `<gameId>:<field>` metadata),
 * as a scalar value (per-console shelf selection, edition choices) or as a set member (favorites,
 * collections). Export excludes such entries and reports how many distinct ids were skipped in
 * [ExportSummary]; import validates the document fully first, restores every portable reference,
 * skips the device-local ones and reports the count in [ImportSummary.skippedDeviceGames]. Local-only
 * data is never erased by a restore: skipped scalars keep the existing local value, omitted keys
 * that reference a collision id survive reconciliation, and device-local set members survive every
 * restore — exported documents, portable-only documents and explicit empty sets included — while
 * stale portable members reconcile away and an entirely device-specific legacy set is skipped
 * untouched. A choice is never matched by title.
 * Tradeoffs: a restored choice is not resolved against the library, so it may name a ROM that is currently
 * absent, and export filters local entries whose key or value no longer matches the shape rather than emitting a
 * document the importer would reject.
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

    fun exportJson(): String = exportWithSummary().json

    /**
     * Exports the portable document and reports how many distinct device-local game ids
     * (`<system>:@/absolute/path[#n]`) were excluded, counted once per operation across every
     * participating store, keys, scalar values, sets and edition choices included.
     */
    fun exportWithSummary(): ExportSummary {
        val skippedIds = linkedSetOf<String>()
        val preferencesJson = JSONObject()
        for ((storeName, spec) in ALLOWLIST) {
            val prefs = context.getSharedPreferences(storeName, Context.MODE_PRIVATE)
            val storeJson = JSONObject()
            for ((key, rawValue) in prefs.all.entries.sortedBy { it.key }) {
                val kind = spec.kindForKey(key) ?: continue

                // A collision id embedded in the key makes the whole entry device-local.
                val idInKey = deviceIdInKey(storeName, key)
                if (idInKey != null) {
                    skippedIds += idInKey
                    continue
                }
                val serialized = when (kind) {
                    ValueKind.GAME_ID_SET -> {
                        val members = rawValue as? Set<*>
                        if (members == null) {
                            null
                        } else {
                            val (portableMembers, deviceMembers) = partitionMembers(members)
                            skippedIds += deviceMembers
                            // A collection left without portable members asserts nothing portable;
                            // omit it rather than exporting an emptiness that would erase
                            // local-only members on restore.
                            if (portableMembers.isEmpty() && deviceMembers.isNotEmpty()) {
                                null
                            } else {
                                JSONArray().apply { portableMembers.sorted().forEach(::put) }
                            }
                        }
                    }

                    else -> {
                        val deviceId = deviceIdInScalar(kind, rawValue as? String)
                        if (deviceId != null) {
                            skippedIds += deviceId
                            null
                        } else {
                            serializeLocalValue(kind, key, rawValue)
                        }
                    }
                } ?: continue
                storeJson.put(key, serialized)
            }
            if (storeName !in OPTIONAL_STORES || storeJson.length() != 0) {
                preferencesJson.put(storeName, storeJson)
            }
        }

        val json = JSONObject()
            .put(KEY_FORMAT, FORMAT_ID)
            .put(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .put(KEY_EXPORTED_AT, Instant.ofEpochMilli(clock()).toString())
            .put(KEY_PREFERENCES, preferencesJson)
            .toString()
            .also { parseAndValidate(it) }
        return ExportSummary(json, skippedIds.size)
    }

    fun importJson(json: String): ImportSummary {
        val plan = parseAndValidate(json)
        val skippedIds = linkedSetOf<String>()
        var restoredEntries = 0
        for ((storeName, entries) in plan.stores) {
            val spec = ALLOWLIST.getValue(storeName)
            val prefs = context.getSharedPreferences(storeName, Context.MODE_PRIVATE)

            // One snapshot for the whole store: getAll() copies the map, so re-reading per key is quadratic.
            val local = prefs.all
            val editor = prefs.edit()

            // Remove stale allowlisted keys while preserving non-allowlisted and device-local data:
            // omitted sets keep their device-local members while stale portable members reconcile
            // away, and anything a collision id makes unexportable survives untouched.
            for ((existingKey, existingValue) in local) {
                val kind = spec.kindForKey(existingKey)
                if (kind == null ||
                    existingKey in entries ||
                    spec.preservesLocalValue(existingKey, existingValue) ||
                    deviceIdInKey(storeName, existingKey) != null
                ) {
                    continue
                }
                if (kind == ValueKind.GAME_ID &&
                    existingValue is String &&
                    isDeviceLocalGameId(existingValue)
                ) {
                    continue
                }
                if (kind == ValueKind.GAME_ID_SET && existingValue is Set<*>) {
                    val deviceMembers = partitionMembers(existingValue).second
                    if (deviceMembers.isNotEmpty()) {
                        editor.putStringSet(existingKey, LinkedHashSet(deviceMembers))
                        continue
                    }
                }
                editor.remove(existingKey)
            }

            for ((key, value) in entries) {
                // An entry whose key embeds a collision id is device-local and never imported; the
                // local entry of the same key (if any) survives because the key counts as present.
                val idInKey = deviceIdInKey(storeName, key)
                if (idInKey != null) {
                    skippedIds += idInKey
                    continue
                }
                when (value) {
                    is PrefValue.Year -> {
                        editor.putInt(key, value.value)
                        restoredEntries++
                    }

                    is PrefValue.Bool -> {
                        editor.putBoolean(key, value.value)
                        restoredEntries++
                    }

                    is PrefValue.Str -> {
                        val deviceId = deviceIdInScalar(spec.kindForKey(key), value.value)
                        if (deviceId != null) {
                            skippedIds += deviceId
                        } else {
                            editor.putString(key, value.value)
                            restoredEntries++
                        }
                    }

                    is PrefValue.NumLong -> {
                        editor.putLong(key, value.value)
                        restoredEntries++
                    }

                    is PrefValue.StrSet -> {
                        val (portableMembers, deviceMembers) = partitionMembers(value.value)
                        skippedIds += deviceMembers
                        if (value.value.isNotEmpty() && deviceMembers.size == value.value.size) {
                            // A legacy collection that is entirely device-specific carries nothing
                            // portable; skip it and leave the local set untouched.
                        } else {
                            // Device-local members are invisible to the document and survive every
                            // restore, portable members included in the document reconcile normally.
                            val localDeviceMembers = (local[key] as? Set<*>)
                                ?.filterIsInstance<String>()
                                ?.filter(::isDeviceLocalGameId)
                                .orEmpty()
                            editor.putStringSet(
                                key,
                                LinkedHashSet(portableMembers + localDeviceMembers),
                            )
                            restoredEntries++
                        }
                    }
                }
            }
            if (!editor.commit()) {
                throw SettingsBackupException("Failed to write preferences for store '$storeName'")
            }
        }

        return ImportSummary(
            schemaVersion = plan.schemaVersion,
            restoredStores = plan.stores.size,
            restoredEntries = restoredEntries,
            skippedDeviceGames = skippedIds.size,
        )
    }

    private fun parseAndValidate(json: String): ValidatedBackup {
        // A string never encodes to fewer bytes than it has characters, so an over-long one is
        // rejected without scanning, and the rest is measured in place instead of being copied
        // into a second array. Both checks run before any parsing.
        if (json.length > MAX_BACKUP_BYTES) throw SettingsBackupException(sizeLimitMessage())
        val utf8Bytes = utf8BytesUpTo(json, MAX_BACKUP_BYTES)
        if (utf8Bytes > MAX_BACKUP_BYTES) throw SettingsBackupException(sizeLimitMessage())
        if (json.isBlank()) {
            throw SettingsBackupException("Backup payload is empty")
        }
        if ('\u0000' in json) {
            throw SettingsBackupException("Backup payload contains binary NUL byte")
        }

        // The measured size also sets the aggregate set-member budget for legacy documents.
        val root = readBackupObject(json, utf8Bytes)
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

        ValueKind.YEAR -> PrefValue.Year(serializeLocalValue(kind, key, raw) as? Int
            ?: throw SettingsBackupException("Invalid year for $storeName.$key"))

        ValueKind.LANGUAGE, ValueKind.TEXT, ValueKind.DESCRIPTION,
        ValueKind.GAME_ID, ValueKind.OVERRIDE, ValueKind.FILTER -> {
            val value = serializeLocalValue(kind, key, raw) as? String
                ?: throw SettingsBackupException("Invalid preference for $storeName.$key")
            PrefValue.Str(value)
        }

        ValueKind.EDITION_GAME_ID -> {
            val value = serializeLocalValue(kind, key, raw) as? String
                ?: throw SettingsBackupException("Invalid preferred edition for $storeName.$key")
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

    private fun serializeLocalValue(kind: ValueKind, key: String, raw: Any?): Any? = when (kind) {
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

        ValueKind.EDITION_GAME_ID -> {
            val system = key.takeIf { it.startsWith(EDITION_KEY_PREFIX) }
                ?.removePrefix(EDITION_KEY_PREFIX)
                ?.substringBefore('|')
                ?.let(SystemRegistry::byFolderName)
            (raw as? String)?.takeIf(::isValidGameId)?.takeIf { id ->
                system != null && isPortableEditionId(system.id.folderName, id)
            }
        }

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
        EDITION_GAME_ID,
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

        /**
         * True when the stored value is device-local and must survive a restore that omits its key.
         * Only device-local data opts in; every other allowlisted key is reconciled normally.
         */
        fun preservesLocalValue(key: String, existingValue: Any?): Boolean = false
    }

    companion object {
        const val FORMAT_ID = "diptyk-settings-backup"
        const val SCHEMA_VERSION = 1

        /**
         * Largest document accepted, in UTF-8 bytes. Measured dense exports: 1,618,385 bytes for
         * 10,000 favorites with their launch times and playtime totals, 5,900,246 bytes for 10,000
         * metadata records carrying a 340-character description each. 8 MiB holds both profiles
         * with headroom, where the previous 1 MiB cap rejected both.
         */
        const val MAX_BACKUP_BYTES = 8 * 1024 * 1024

        /**
         * The cap every earlier version enforced. A document at or under it keeps the limits it
         * had, so anything that restored before still restores: its aggregate set-member budget
         * follows its own UTF-8 size instead of [MAX_ARRAY_ITEMS].
         */
        const val LEGACY_BACKUP_BYTES = 1024 * 1024
        const val MAX_TOTAL_ENTRIES = 50_000
        const val MAX_SET_SIZE = 20_000

        /**
         * Set members a document past [LEGACY_BACKUP_BYTES] may carry in total, counted while the
         * arrays are read rather than after a whole JSON tree exists. Documents at or under that
         * cap are budgeted from their own bytes instead — every member costs at least three bytes
         * (`"a"`) — so the densest legacy document is never rejected by the aggregate bound.
         */
        const val MAX_ARRAY_ITEMS = 100_000
        const val MAX_STRING_LENGTH = 512
        const val MAX_KEY_LENGTH = MAX_STRING_LENGTH + 32
        const val MAX_COLLECTION_NAME_LENGTH = 128
        const val MAX_EDITION_TAG_DIGITS = 4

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
        private const val PREFIX_OVERRIDE_GAME = "game:"
        private const val EDITION_KEY_PREFIX = EditionPreferenceStore.KEY_PREFIX

        /** Scanner collision ids are `system:@/absolute/path`: device-local, never portable. */
        private const val DEVICE_PATH_ID_MARKER = "@/"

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

        private fun sizeLimitMessage(): String =
            "Backup exceeds maximum allowed size of $MAX_BACKUP_BYTES bytes"

        /**
         * Counts the UTF-8 bytes of [value] without allocating a second copy, stopping as soon as
         * [limit] is passed. An unpaired surrogate is counted as three bytes, so the count never
         * under-reports the payload the encoder would produce.
         */
        private fun utf8BytesUpTo(value: String, limit: Int): Int {
            var bytes = 0
            var index = 0
            while (index < value.length) {
                val char = value[index]
                bytes += when {
                    char.code < 0x80 -> 1
                    char.code < 0x800 -> 2
                    Character.isHighSurrogate(char) &&
                        index + 1 < value.length &&
                        Character.isLowSurrogate(value[index + 1]) -> {
                        index++
                        4
                    }

                    else -> 3
                }
                if (bytes > limit) return bytes
                index++
            }
            return bytes
        }

        private fun isValidConsoleId(value: String): Boolean =
            CONSOLE_ID_REGEX.matches(value)

        private fun isValidGameId(value: String): Boolean =
            value.isNotBlank() && value.length <= MAX_STRING_LENGTH && !hasControlChar(value)

        private fun isValidCollectionName(value: String): Boolean =
            value.isNotBlank() &&
                value == value.trim() &&
                value.length <= MAX_COLLECTION_NAME_LENGTH &&
                !hasControlChar(value)

        private fun isFoldedEditionText(value: String): Boolean =
            value.isNotEmpty() &&
                value.length <= MAX_STRING_LENGTH &&
                !hasControlChar(value) &&
                value == foldEditionText(value)

        /**
         * Decodes the trailing non-region tag section: every tag is `<digits>:<folded tag>` and the
         * declared length must consume exactly that many characters, with no leading zero padding.
         * Empty means "no extra tags".
         */
        private fun isEditionTagEncoding(value: String): Boolean {
            var index = 0
            while (index < value.length) {
                val colon = value.indexOf(':', index)
                if (colon <= index || colon - index > MAX_EDITION_TAG_DIGITS) return false
                val digits = value.substring(index, colon)
                if (digits.any { it !in '0'..'9' }) return false
                if (digits.length > 1 && digits[0] == '0') return false
                val length = digits.toInt()
                val tagStart = colon + 1
                val tagEnd = tagStart + length
                if (length == 0 || tagEnd > value.length) return false
                if (!isFoldedEditionText(value.substring(tagStart, tagEnd))) return false
                index = tagEnd
            }
            return true
        }

        /**
         * Accepts only `<systemFolder>|<folded base title>|<length-prefixed folded tags>`, the key
         * `RegionalEditionIndex` builds. The folder must be the canonical name, and the key must stay
         * within [MAX_KEY_LENGTH] so export cannot produce a payload restore would reject. The tag
         * section is self-delimiting, so a title that itself contains `|` still decodes through the
         * split whose remainder parses as tag encoding.
         */
        private fun isEditionPreferenceKey(key: String): Boolean {
            if (key.length > MAX_KEY_LENGTH) return false
            if (!key.startsWith(EDITION_KEY_PREFIX)) return false
            val groupKey = key.removePrefix(EDITION_KEY_PREFIX)
            val folderEnd = groupKey.indexOf('|')
            if (folderEnd <= 0) return false
            val folder = groupKey.substring(0, folderEnd)
            // SystemRegistry looks folders up case-insensitively; ids and keys use the canonical name.
            val system = SystemRegistry.byFolderName(folder) ?: return false
            if (system.id.folderName != folder) return false
            val body = groupKey.substring(folderEnd + 1)
            var split = body.indexOf('|')
            while (split >= 0) {
                val tail = split + 1
                if (tail == body.length || body[tail] in '0'..'9') {
                    if (isFoldedEditionText(body.substring(0, split)) &&
                        isEditionTagEncoding(body.substring(tail))
                    ) {
                        return true
                    }
                }
                split = body.indexOf('|', tail)
            }
            return false
        }

        /**
         * A portable choice is `<canonical folder>:<non-blank id>`. `system:@/absolute/path` ids exist
         * only on this device, so they stay local: excluded from export, rejected on import, and never
         * reconciled away by a restore that omits them.
         */
        private fun isPortableEditionId(folder: String, value: String): Boolean {
            val prefix = "$folder:"
            if (!value.startsWith(prefix)) return false
            val id = value.removePrefix(prefix)
            return id.isNotBlank() && !id.startsWith(DEVICE_PATH_ID_MARKER)
        }

        private fun isDeviceLocalEditionPreference(key: String, value: Any?): Boolean {
            if (!key.startsWith(EDITION_KEY_PREFIX)) return false
            val folder = key.removePrefix(EDITION_KEY_PREFIX).substringBefore('|')
            val id = (value as? String) ?: return false
            val prefix = "$folder:"
            return id.startsWith(prefix) && id.removePrefix(prefix).startsWith(DEVICE_PATH_ID_MARKER)
        }

        private fun isDeviceLocalGameId(id: String): Boolean = PortableGameIds.isDeviceLocalId(id)

        /**
         * Single-pass split of set members into portable ids (valid, non-device, in set order) and
         * device-local collision ids, shared by export and import so neither pass re-scans or
         * rebuilds intermediate sets per member. Non-string members are dropped, as before.
         */
        private fun partitionMembers(members: Collection<*>): Pair<List<String>, List<String>> {
            val portable = ArrayList<String>()
            val device = ArrayList<String>()
            for (member in members) {
                val id = member as? String ?: continue
                if (isDeviceLocalGameId(id)) {
                    device.add(id)
                } else if (isValidGameId(id)) {
                    portable.add(id)
                }
            }
            return portable to device
        }

        /**
         * Reports the game id carried by an allowlisted scalar value when that id is a scanner
         * collision id (`<system>:@/absolute/path[#n]`); such a value is excluded from export and
         * skipped on import instead of overwriting or clearing the local choice.
         */
        private fun deviceIdInScalar(kind: ValueKind?, value: String?): String? = when (kind) {
            ValueKind.GAME_ID, ValueKind.EDITION_GAME_ID -> value?.takeIf(::isDeviceLocalGameId)
            else -> null
        }

        /**
         * Extracts the game id embedded in an allowlisted key and reports it when that id is a
         * scanner collision id, so the whole entry can be excluded from export and preserved on
         * import. Only stores whose keys embed a game id participate; the metadata store keeps its
         * `<gameId>:<field>` shape, so it is resolved before the plain prefix stores.
         */
        private fun deviceIdInKey(storeName: String, key: String): String? {
            val candidate = when (storeName) {
                GameMetadataStore.DEFAULT_PREFS_NAME -> key.substringBeforeLast(':', "")
                else -> when {
                    key.startsWith(PREFIX_LAST_PLAYED) -> key.removePrefix(PREFIX_LAST_PLAYED)
                    key.startsWith(PREFIX_PLAYTIME_MS) -> key.removePrefix(PREFIX_PLAYTIME_MS)
                    key.startsWith(PREFIX_STATUS) -> key.removePrefix(PREFIX_STATUS)
                    key.startsWith(PREFIX_OVERRIDE_GAME) -> key.removePrefix(PREFIX_OVERRIDE_GAME)
                    else -> null
                }
            } ?: return null
            return candidate.takeIf(::isDeviceLocalGameId)
        }

        private val OPTIONAL_STORES = setOf(
            LaunchOverrideStore.DEFAULT_PREFS_NAME, ShelfStateStore.DEFAULT_PREFS_NAME,
            GameMetadataStore.DEFAULT_PREFS_NAME, "launcher_language",
            EditionPreferenceStore.DEFAULT_PREFS_NAME,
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
            EditionPreferenceStore.DEFAULT_PREFS_NAME to object : StoreSpec {
                override fun kindForKey(key: String): ValueKind? =
                    if (isEditionPreferenceKey(key)) ValueKind.EDITION_GAME_ID else null

                override fun preservesLocalValue(key: String, existingValue: Any?): Boolean =
                    isDeviceLocalEditionPreference(key, existingValue)
            },
        )
    }
}

/**
 * Recognizes the only device-local game id shape: the scanner's collision ids
 * `<system>:@/absolute/path`, optionally suffixed with `#<n>` when several ROM files collide (see
 * `LibraryIndex.reserveId`). The folder must be the canonical name of a registered system. Ids such
 * as `gc:@Home (USA)` or nested relative ids like `gc:backup/Disc 1` are portable.
 */
internal object PortableGameIds {
    private const val DEVICE_PATH_MARKER = "@/"

    fun isDeviceLocalId(id: String): Boolean {
        val separator = id.indexOf(':')
        if (separator <= 0) return false
        val folder = id.substring(0, separator)
        val system = SystemRegistry.byFolderName(folder) ?: return false
        if (system.id.folderName != folder) return false
        return id.substring(separator + 1).startsWith(DEVICE_PATH_MARKER)
    }
}
