package dev.diptyk.launcher.wifidrop

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.SystemRegistry
import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Record only completed imports, without absolute paths, codes or client identifiers. */
internal class TransferHistory(context: Context) {
    private val prefs = context.getSharedPreferences("transfer_history", Context.MODE_PRIVATE)

    data class Entry(val name: String, val target: String, val time: Long)

    fun recent(): List<Entry> {
        val records = try {
            JSONArray(prefs.getString(KEY, "[]"))
        } catch (_: JSONException) {
            return emptyList()
        }
        return buildList {
            for (i in 0 until minOf(records.length(), LIMIT)) {
                val row = records.optJSONArray(i) ?: continue
                add(Entry(row.optString(0), row.optString(1), row.optLong(2)))
            }
        }
    }

    fun record(files: List<File>, now: Long = System.currentTimeMillis()) {
        val added = files.takeLast(LIMIT).asReversed().mapNotNull { file ->
            val folder = file.parentFile?.name ?: return@mapNotNull null
            val target = if (folder == "BIOS") folder else SystemRegistry.byFolderName(folder)?.id?.folderName
            target?.let { Entry(file.name, it, now) }
        }
        if (added.isEmpty()) return
        synchronized(lock) {
            val rows = JSONArray()
            (added + recent()).take(LIMIT).forEach {
                rows.put(JSONArray().put(it.name).put(it.target).put(it.time))
            }
            prefs.edit().putString(KEY, rows.toString()).apply()
        }
    }

    fun show(activity: Activity) {
        val locale = activity.resources.configuration.locales[0]
        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
        val rows = recent().map { entry ->
            val label = SystemRegistry.byFolderName(entry.target)?.displayName ?: entry.target
            "${entry.name}\n$label · ${date.format(Date(entry.time))}"
        }
        val builder = AlertDialog.Builder(activity)
            .setTitle(R.string.history_title)
            .setPositiveButton(android.R.string.ok, null)
        if (rows.isEmpty()) builder.setMessage(R.string.history_empty)
        else builder.setItems(rows.toTypedArray(), null)
            .setNeutralButton(R.string.history_clear) { _, _ ->
                AlertDialog.Builder(activity)
                    .setMessage(R.string.history_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.history_clear) { _, _ ->
                        synchronized(lock) { prefs.edit().remove(KEY).apply() }
                    }.show()
            }
        builder.show()
    }

    private companion object {
        const val LIMIT = 30
        const val KEY = "recent"
        val lock = Any()
    }
}
