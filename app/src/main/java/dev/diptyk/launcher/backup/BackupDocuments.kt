package dev.diptyk.launcher.backup

import dev.diptyk.launcher.R
import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.ui.ShelfFilterMode
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream

/** Register before onStart so Android can redeliver the picker result after recreation. */
class BackupDocuments(private val activity: AppCompatActivity) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val export = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) perform(restore = false) {
            exportBackupDocument(activity.applicationContext) {
                checkNotNull(activity.contentResolver.openOutputStream(uri, "wt"))
            }
        }
    }

    private val open = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) AlertDialog.Builder(activity)
            .setMessage(activity.getString(R.string.replace_confirm))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(activity.getString(R.string.backup_restore)) { _, _ ->
                perform(restore = true) {
                    checkNotNull(activity.contentResolver.openInputStream(uri)).use { input ->
                        restoreBackupDocument(activity.applicationContext, input)
                    }
                }
            }.show()
    }

    fun show(filter: ShelfFilterMode) {
        AlertDialog.Builder(activity).setTitle(activity.getString(R.string.backup_local))
            .setItems(arrayOf(activity.getString(R.string.backup_save), activity.getString(R.string.backup_restore))) { _, index ->
                if (index == 0) {
                    activity.getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
                        .edit().putString("shelf_filter", filter.name).apply()
                    export.launch("diptyk.json")
                } else open.launch(arrayOf("application/json", "text/plain"))
            }.show()
    }

    private fun perform(restore: Boolean, action: () -> Int) {
        scope.launch {
            val skippedDeviceGames = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            Toast.makeText(
                activity,
                notificationMessage(activity, restore, skippedDeviceGames),
                Toast.LENGTH_LONG,
            ).show()
            if (restore && skippedDeviceGames != null) activity.recreate()
        }
    }

    fun close() = scope.cancel()

    internal companion object {
        /**
         * Resolves the toast message for a backup or restore outcome. A null [skippedDeviceGames]
         * means the operation failed; zero shows the plain success message; a positive count
         * appends a localized plural noting how many device-specific games were skipped.
         */
        fun notificationMessage(
            context: Context,
            restore: Boolean,
            skippedDeviceGames: Int?,
        ): String = when {
            skippedDeviceGames == null -> context.getString(R.string.backup_error)
            skippedDeviceGames == 0 -> context.getString(
                if (restore) R.string.backup_done else R.string.backup_created,
            )
            restore -> context.resources.getQuantityString(
                R.plurals.backup_done_skipped, skippedDeviceGames, skippedDeviceGames,
            )
            else -> context.resources.getQuantityString(
                R.plurals.backup_created_skipped, skippedDeviceGames, skippedDeviceGames,
            )
        }
    }
}

/**
 * Writes a freshly exported settings document to the destination opened by [openOutput] and
 * returns the number of distinct device-local game ids excluded from it. The document is
 * serialized and validated before the destination is opened: the document picker opens
 * `"wt"` streams, which truncate on open, so a failed export must never reach it. Open, write
 * and close failures propagate unmasked to the failure notification path.
 */
internal fun exportBackupDocument(context: Context, openOutput: () -> OutputStream): Int {
    val summary = SettingsBackup(context).exportWithSummary()
    openOutput().use { output -> output.write(summary.json.toByteArray()) }
    return summary.skippedDeviceGames
}

/**
 * Restores the settings document read from [input] and returns the number of distinct device-local
 * game ids the document referenced but the restore skipped.
 */
internal fun restoreBackupDocument(context: Context, input: InputStream): Int =
    SettingsBackup(context).importJson(readBackupDocument(input)).skippedDeviceGames

/** Size-capped document read, moved from the restore callback so tests share the real path. */
private fun readBackupDocument(input: InputStream): String {
    val buffer = ByteArray(SettingsBackup.MAX_BACKUP_BYTES + 1)
    var used = 0
    while (used < buffer.size) {
        val count = input.read(buffer, used, buffer.size - used)
        if (count < 0) break
        check(count > 0)
        used += count
    }
    check(used < buffer.size)
    return buffer.decodeToString(0, used, throwOnInvalidSequence = true)
}
