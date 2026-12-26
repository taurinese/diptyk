package dev.diptyk.launcher.backup

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.StringReader

/** v1 has three object levels: envelope, stores, settings. Only sets contain arrays. */
internal fun readBackupObject(json: String, utf8Bytes: Int): JSONObject = try {
    JsonReader(StringReader(json)).use { reader ->
        val budget = ParseBudget(arrayItemBudget(utf8Bytes))
        val root = reader.readObject(1, budget)
        if (reader.peek() != JsonToken.END_DOCUMENT) throw SettingsBackupException("Trailing JSON")
        root
    }
} catch (error: IOException) {
    throw SettingsBackupException("Malformed backup", error)
}

/**
 * Aggregate set-member budget for a document of [utf8Bytes] bytes.
 *
 * A member costs at least [MIN_SET_MEMBER_BYTES] bytes (`"a"`), separators included, so a document
 * at or under the cap earlier versions enforced can never exceed a budget derived from its own
 * size: every document that restored before still restores. Larger documents, which no earlier
 * version accepted, are bounded by [SettingsBackup.MAX_ARRAY_ITEMS] however short their ids are.
 */
private fun arrayItemBudget(utf8Bytes: Int): Int =
    if (utf8Bytes <= SettingsBackup.LEGACY_BACKUP_BYTES) {
        utf8Bytes / MIN_SET_MEMBER_BYTES
    } else {
        SettingsBackup.MAX_ARRAY_ITEMS
    }

private const val MIN_SET_MEMBER_BYTES = 3

/**
 * Counts keys and set members while tokens are read, so an oversized document is rejected before
 * the whole tree exists: one 8 MiB payload must not first become a full object graph. The key
 * budget keeps headroom for the envelope keys and the store sections on top of the
 * [SettingsBackup.MAX_TOTAL_ENTRIES] setting keys the model itself accepts, so the documented
 * limit is unchanged.
 */
private class ParseBudget(private val maxSetItems: Int) {
    private var keys = 0
    private var setItems = 0

    fun spendKey() {
        if (++keys > MAX_PARSED_KEYS) throw SettingsBackupException("Too many entries")
    }

    fun spendSetItem() {
        if (++setItems > maxSetItems) throw SettingsBackupException("Too many game IDs")
    }

    private companion object {
        const val MAX_PARSED_KEYS = SettingsBackup.MAX_TOTAL_ENTRIES + 64
    }
}

private fun JsonReader.readObject(level: Int, budget: ParseBudget): JSONObject {
    if (level > 3 || peek() != JsonToken.BEGIN_OBJECT) throw SettingsBackupException("Unexpected object")
    val result = JSONObject()
    beginObject()
    while (hasNext()) {
        val key = nextName()
        budget.spendKey()
        if (result.has(key)) throw SettingsBackupException("Duplicate key in backup")
        val value: Any = when (peek()) {
            JsonToken.BEGIN_OBJECT -> readObject(level + 1, budget)
            JsonToken.BEGIN_ARRAY -> {
                if (level != 3) throw SettingsBackupException("Unexpected array")
                readStringSet(budget)
            }
            JsonToken.STRING -> nextString()
            JsonToken.BOOLEAN -> nextBoolean()
            JsonToken.NUMBER -> {
                val literal = nextString()
                literal.toIntOrNull() ?: literal.toLongOrNull() ?: throw SettingsBackupException("Invalid integer")
            }
            else -> throw SettingsBackupException("Unexpected backup value")
        }
        result.put(key, value)
    }
    endObject()
    return result
}

private fun JsonReader.readStringSet(budget: ParseBudget): JSONArray {
    val result = JSONArray()
    beginArray()
    while (hasNext()) {
        if (result.length() >= SettingsBackup.MAX_SET_SIZE || peek() != JsonToken.STRING) {
            throw SettingsBackupException("Invalid game ID list")
        }
        budget.spendSetItem()
        result.put(nextString())
    }
    endArray()
    return result
}
