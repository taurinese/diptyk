package dev.diptyk.launcher.launch

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.StorageRoots
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Private provider for temporary, single-ROM read grants to emulators. */
class RomProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("ROMs are read-only")
        return ParcelFileDescriptor.open(resolve(uri).file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String {
        val system = resolve(uri).system
        return RomMimeTypes.forSystem(system).takeUnless { it == RomMimeTypes.ANY } ?: "application/octet-stream"
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): MatrixCursor {
        val file = resolve(uri).file
        val values = mapOf(OpenableColumns.DISPLAY_NAME to file.name, OpenableColumns.SIZE to file.length())
        val columns = projection?.filter { it in values } ?: values.keys
        return MatrixCursor(columns.toTypedArray(), 1).apply { addRow(columns.map(values::get)) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Nothing = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Nothing =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Nothing =
        throw UnsupportedOperationException()

    private data class Rom(val file: File, val system: SystemId)

    private fun resolve(uri: Uri): Rom {
        val system = uri.pathSegments.firstOrNull()?.let { SystemRegistry.byFolderName(it)?.id }
            ?: throw SecurityException("Invalid ROM URI")
        val file = File(uri.path!!.removePrefix("/${system.folderName}")).canonicalFile
        // Recheck the grant against current roots and reject paths redirected by a new symlink.
        if (uri != checkedUri(requireContext(), system, file)) throw SecurityException("Invalid ROM URI")
        if (!file.isFile) throw FileNotFoundException("ROM unavailable")
        return Rom(file, system)
    }

    companion object {
        fun uriFor(context: Context, game: GameEntry): Uri =
            checkedUri(context, game.systemId, game.romFile.canonicalFile)

        // Bind grants to canonical paths, never to positions in the user's editable list of roots.
        private fun checkedUri(context: Context, system: SystemId, file: File): Uri {
            val path = file.toPath()
            val allowed = StorageRoots(context).roots().any { root ->
                val base = try {
                    root.canonicalFile.toPath()
                } catch (_: IOException) {
                    return@any false
                }
                if (base.parent == null || path == base || !path.startsWith(base)) return@any false
                val relative = base.relativize(path)
                val direct = SystemRegistry.byFolderName(root.name)
                if (direct != null) direct.id == system
                else relative.nameCount >= 2 && SystemRegistry.byFolderName(relative.first().toString())?.id == system
            }
            if (!allowed) throw SecurityException("ROM outside configured system folders")
            return Uri.Builder().scheme("content").authority("${context.packageName}.romprovider")
                .path("/${system.folderName}${file.path}").build()
        }
    }
}
