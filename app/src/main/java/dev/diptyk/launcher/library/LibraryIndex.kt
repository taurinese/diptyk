package dev.diptyk.launcher.library

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext

/**
 * Rebuildable file index. Favorites, sessions and user edits live outside this database.
 * The scanner still walks removable storage to detect deletions and offline changes.
 * Warm reads never touch external files. Only changed records are written.
 */
class LibraryIndex internal constructor(
    private val database: LibraryIndexDatabase,
    private val scan: (List<File>) -> ScanReport = { RomScanner(it).scan() },
) {
    private val refreshLock = Mutex()
    private val dao = database.entries()

    /** Return nothing when the configured roots have changed, even before the next scan. */
    suspend fun cached(roots: List<File>): List<GameEntry> = withContext(Dispatchers.IO) {
        val scope = signature(roots)
        val rows = try {
            database.runInTransaction<List<LibraryEntryRow>> {
                if (dao.folders() == scope) dao.all() else emptyList()
            }
        } catch (_: SQLiteException) {
            Log.w(TAG, "Cannot read library cache. Waiting for the filesystem scan.")
            emptyList()
        }
        sorted(rows.mapNotNull { it.toGame() })
    }

    suspend fun refresh(roots: List<File>): ScanReport = refreshLock.withLock {
        withContext(Dispatchers.IO) {
            val report = scan(roots)
            ensureActive()
            try {
                reconcile(report, signature(roots))
            } catch (_: SQLiteException) {
                // Storage pressure must not prevent a game from being selected.
                Log.w(TAG, "Cannot update library cache. Using the scan results.")
                report
            }
        }
    }

    private suspend fun reconcile(report: ScanReport, scope: String): ScanReport {
        val old = dao.all().associateBy { it.path }
        val previousScope = dao.folders()
        val ids = HashSet<String>()
        val retained = HashMap<String, String>()
        // Keep a known file's ID when adding/removing a second copy would change scanner IDs.
        for (game in report.games) {
            val path = game.romFile.absolutePath
            val previous = old[path] ?: continue
            if (previous.system == game.systemId.folderName && ids.add(previous.gameId)) {
                retained[path] = previous.gameId
            }
        }

        val changed = mutableListOf<LibraryEntryRow>()
        val removed = old.keys.toMutableSet()
        var needsSort = false
        val games = report.games.map { game ->
            coroutineContext.ensureActive()
            val file = game.romFile
            val path = file.absolutePath
            val id = retained[path] ?: reserveId(game, ids)
            val stat = try {
                Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            } catch (_: IOException) {
                null // The file disappeared between directory enumeration and stat.
            }
            val next = LibraryEntryRow(
                path, id, game.systemId.folderName, game.title, game.rawFileName,
                game.relativePath, stat?.size() ?: -1, stat?.lastModifiedTime()?.toMillis() ?: -1,
            )
            removed.remove(path)
            if (next != old[path]) changed += next
            if (game.id == id) game else {
                needsSort = true
                game.copy(id = id)
            }
        }

        if (removed.isNotEmpty() || changed.isNotEmpty() || previousScope != scope) {
            val task = coroutineContext
            database.runInTransaction {
                // Stay below the bind limit on Android builds that allow only 999 parameters.
                for (batch in removed.chunked(400)) {
                    task.ensureActive()
                    dao.remove(batch)
                }
                for (batch in changed.chunked(400)) {
                    task.ensureActive()
                    dao.save(batch)
                }
                if (previousScope != scope) dao.setScope(LibraryScope(scope))
                task.ensureActive()
            }
        }
        return if (needsSort) report.copy(games = sorted(games)) else report
    }

    private fun reserveId(game: GameEntry, ids: MutableSet<String>): String {
        if (ids.add(game.id)) return game.id
        val base = "${game.systemId.folderName}:@${game.romFile.absolutePath}"
        var candidate = base
        var suffix = 2
        while (!ids.add(candidate)) candidate = "$base#${suffix++}"
        return candidate
    }

    private fun signature(roots: List<File>) = roots.joinToString("\n") { it.absolutePath }

    private val order = SystemRegistry.all.mapIndexed { index, spec -> spec.id to index }.toMap()
    private fun sorted(games: List<GameEntry>) = games.sortedWith(
        compareBy({ order[it.systemId] }, { it.title.lowercase() }, { it.id }),
    )

    companion object {
        private const val TAG = "LibraryIndex"
        @Volatile private var instance: LibraryIndex? = null

        fun forApp(context: Context): LibraryIndex = instance ?: synchronized(this) {
            instance ?: LibraryIndex(LibraryIndexDatabase.open(context)).also { instance = it }
        }
    }
}
