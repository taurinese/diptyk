package dev.diptyk.launcher.backup

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.StringReader

/** v1 has three object levels: envelope, stores, settings. Only sets contain arrays. */
internal fun readBackupObject(json: String): JSONObject = try {
    JsonReader(StringReader(json)).use { reader ->
        val root = reader.readObject(1)
        if (reader.peek() != JsonToken.END_DOCUMENT) throw SettingsBackupException("Trailing JSON")
        root
    }
} catch (error: IOException) {
    throw SettingsBackupException("Malformed backup", error)
}

private fun JsonReader.readObject(level: Int): JSONObject {
    if (level > 3 || peek() != JsonToken.BEGIN_OBJECT) throw SettingsBackupException("Unexpected object")
    val result = JSONObject()
    beginObject()
    while (hasNext()) {
        val key = nextName()
        if (result.has(key)) throw SettingsBackupException("Duplicate key in backup")
        if (result.length() >= SettingsBackup.MAX_TOTAL_ENTRIES) throw SettingsBackupException("Too many entries")
        val value: Any = when (peek()) {
            JsonToken.BEGIN_OBJECT -> readObject(level + 1)
            JsonToken.BEGIN_ARRAY -> {
                if (level != 3) throw SettingsBackupException("Unexpected array")
                readStringSet()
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

private fun JsonReader.readStringSet(): JSONArray {
    val result = JSONArray()
    beginArray()
    while (hasNext()) {
        if (result.length() >= SettingsBackup.MAX_SET_SIZE || peek() != JsonToken.STRING) {
            throw SettingsBackupException("Invalid game ID list")
        }
        result.put(nextString())
    }
    endArray()
    return result
}
