package dev.diptyk.launcher.backup

import dev.diptyk.launcher.R
import android.app.AlertDialog
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import dev.diptyk.launcher.state.LauncherSettings
import dev.diptyk.launcher.ui.ShelfFilterMode
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.CharacterCodingException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Thrown when the document returned by `ACTION_CREATE_DOCUMENT` cannot be proven empty.
 *
 * Opening its `"wt"` stream would truncate whatever the provider already holds there, so the export
 * refuses the destination instead and asks the user for a new file.
 */
class BackupDestinationException(message: String) : IllegalStateException(message)

/** Register before onStart so Android can redeliver the picker result after recreation. */
class BackupDocuments(private val activity: AppCompatActivity) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val export = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) perform(restore = false) {
            exportToDocument(
                activity.applicationContext,
                activity.contentResolver,
                uri,
            )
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
                if (index == 0) confirmExport(filter) else open.launch(arrayOf("application/json", "text/plain"))
            }.show()
    }

    /**
     * Shows what the document leaves behind before the picker creates it, then launches the picker
     * with a timestamped filename suggestion.
     */
    private fun confirmExport(filter: ShelfFilterMode) {
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.backup_save))
            .setMessage(reminderMessage(activity))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                activity.getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString("shelf_filter", filter.name).apply()
                export.launch(suggestedExportName(LocalDateTime.now()))
            }.show()
    }

    private fun perform(restore: Boolean, action: () -> Int) {
        scope.launch {
            var destinationRefused = false
            val skippedDeviceGames = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: BackupDestinationException) {
                destinationRefused = true
                null
            } catch (_: Exception) {
                null
            }
            val message = if (destinationRefused) {
                destinationRefusedMessage(activity)
            } else {
                notificationMessage(activity, restore, skippedDeviceGames)
            }
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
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

        /**
         * The export path of the `ACTION_CREATE_DOCUMENT` result, bound to the real provider through
         * the activity's [ContentResolver] so the picker callback runs the same tested guard.
         */
        fun exportToDocument(context: Context, resolver: ContentResolver, uri: Uri): Int =
            exportBackupDocument(
                context,
                openInput = { resolver.openInputStream(uri) },
                openOutput = { checkNotNull(resolver.openOutputStream(uri, "wt")) },
            )

        /** Actionable feedback when the selected destination could not be proven empty. */
        fun destinationRefusedMessage(context: Context): String =
            context.getString(R.string.backup_destination_refused)

        /** Migration reminder shown before the picker creates the settings document. */
        fun reminderMessage(context: Context): String =
            context.getString(R.string.backup_migration_reminder)

        /** Suggests a timestamped filename for the document picker. */
        fun suggestedExportName(now: LocalDateTime): String =
            "diptyk-${now.format(EXPORT_NAME_FORMAT)}.json"

        /**
         * Timestamp format for the suggested name. It only makes the suggestion distinct from an
         * earlier export: two exports in the same second still share a name, so the emptiness check
         * and the picker's own conflict handling, not this format, protect an existing file.
         */
        private val EXPORT_NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}

/**
 * Writes a freshly exported settings document to the destination opened by [openOutput] and
 * returns the number of distinct device-local game ids excluded from it.
 *
 * The document is serialized and validated before the destination is touched, then proven empty
 * through a bounded read of [openInput] before the destination is opened: the picker answers with
 * `ACTION_CREATE_DOCUMENT`, which may return an existing document, and the `"wt"` stream truncates
 * on open. A filled, unreadable or unverifiable destination is refused without ever opening the
 * write stream. The document is then encoded through a small stream buffer instead of a second
 * full-size byte copy. Open, write, flush and close failures propagate unmasked to the failure
 * notification path, so no failure can be reported as success.
 */
internal fun exportBackupDocument(
    context: Context,
    openInput: () -> InputStream?,
    openOutput: () -> OutputStream,
): Int {
    val summary = SettingsBackup(context).exportWithSummary()
    if (!destinationIsEmpty(openInput)) {
        throw BackupDestinationException("Selected destination is not a new empty document")
    }
    openOutput().use { output ->
        OutputStreamWriter(output, Charsets.UTF_8).apply { write(summary.json) }.flush()
    }
    return summary.skippedDeviceGames
}

/**
 * Proves the destination still holds no bytes, reading at most one byte.
 *
 * Empty means end of stream: a single-byte read costs nothing on a large document and already
 * tells a filled file apart from a new one. [use] closes the stream even when the read fails, and
 * anything that leaves emptiness unproven — a null stream, an unreadable or revoked provider, a
 * provider exception, a failed close — returns `false` so the caller refuses the destination
 * instead of overwriting a backup it could not check. Cancellation is never masked: it is rethrown
 * before any provider failure, so a cancelled export does not look like a refused destination.
 */
internal fun destinationIsEmpty(openInput: () -> InputStream?): Boolean = try {
    openInput()?.use { it.read() == -1 } ?: false
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    false
}

/**
 * Restores the settings document read from [input] and returns the number of distinct device-local
 * game ids the document referenced but the restore skipped.
 */
internal fun restoreBackupDocument(context: Context, input: InputStream): Int =
    SettingsBackup(context).importJson(readBackupDocument(input)).skippedDeviceGames

/**
 * Read of the size-capped document, moved from the restore callback so tests share the real path.
 *
 * The buffer grows with the payload instead of allocating the whole cap up front, and the read
 * stops one byte past [SettingsBackup.MAX_BACKUP_BYTES] so an oversized document is reported
 * without pulling the rest of it into memory. Decoding is strict: invalid UTF-8 fails the restore
 * instead of being replaced.
 */
private fun readBackupDocument(input: InputStream): String {
    val limit = SettingsBackup.MAX_BACKUP_BYTES + 1
    var buffer = ByteArray(minOf(READ_CHUNK_BYTES, limit))
    var used = 0
    while (true) {
        if (used == buffer.size) {
            if (buffer.size == limit) break
            buffer = buffer.copyOf(minOf(limit, buffer.size * 2))
        }
        val count = input.read(buffer, used, buffer.size - used)
        if (count < 0) break
        check(count > 0)
        used += count
    }
    if (used > SettingsBackup.MAX_BACKUP_BYTES) {
        throw SettingsBackupException(
            "Backup exceeds maximum allowed size of ${SettingsBackup.MAX_BACKUP_BYTES} bytes",
        )
    }
    return try {
        buffer.decodeToString(0, used, throwOnInvalidSequence = true)
    } catch (error: CharacterCodingException) {
        throw SettingsBackupException("Backup is not valid UTF-8", error)
    }
}

/** Smallest read buffer; it doubles with the document and never starts at the size cap. */
private const val READ_CHUNK_BYTES = 8 * 1024
