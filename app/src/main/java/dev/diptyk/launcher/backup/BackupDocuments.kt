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

/** Register before onStart so Android can redeliver the picker result after recreation. */
class BackupDocuments(private val activity: AppCompatActivity) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val export = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) perform(restore = false) {
            val bytes = exportJson().toByteArray()
            checkNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        }
    }

    private val open = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) AlertDialog.Builder(activity)
            .setMessage(activity.getString(R.string.replace_confirm))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(activity.getString(R.string.backup_restore)) { _, _ ->
                perform(restore = true) {
                    val bytes = checkNotNull(activity.contentResolver.openInputStream(uri)).use { input ->
                        val buffer = ByteArray(SettingsBackup.MAX_BACKUP_BYTES + 1)
                        var used = 0
                        while (used < buffer.size) {
                            val count = input.read(buffer, used, buffer.size - used)
                            if (count < 0) break
                            check(count > 0)
                            used += count
                        }
                        check(used < buffer.size)
                        buffer.decodeToString(0, used, throwOnInvalidSequence = true)
                    }
                    importJson(bytes)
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

    private fun perform(restore: Boolean, action: SettingsBackup.() -> Unit) {
        scope.launch {
            val success = try {
                withContext(Dispatchers.IO) { SettingsBackup(activity.applicationContext).action() }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            Toast.makeText(activity, when {
                !success -> activity.getString(R.string.backup_error)
                restore -> activity.getString(R.string.backup_done)
                else -> activity.getString(R.string.backup_created)
            }, Toast.LENGTH_LONG).show()
            if (restore && success) activity.recreate()
        }
    }

    fun close() = scope.cancel()
}
