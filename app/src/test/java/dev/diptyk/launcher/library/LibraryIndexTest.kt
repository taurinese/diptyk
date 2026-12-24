package dev.diptyk.launcher.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LibraryIndexTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "index-test.db"
    private val databases = mutableListOf<LibraryIndexDatabase>()
    private fun open() = LibraryIndexDatabase.open(context, dbName).also { databases += it }

    private fun rom(root: File, path: String) = root.resolve(path).apply {
        parentFile!!.mkdirs()
        writeText("fixture")
    }

    @After
    fun cleanup() {
        databases.forEach { if (it.isOpen) it.close() }
        context.deleteDatabase(dbName)
    }

    @Test
    fun playlistRefreshRestoresDiscIdsWhenAReferenceBreaksAndRegroupsAfterRepair() = runBlocking {
        val root = tmp.newFolder("roms")
        val roots = listOf(root)
        val one = rom(root, "psx/One.chd")
        val two = rom(root, "psx/Two.chd")
        rom(root, "psx/Unrelated.chd")
        val index = LibraryIndex(open())
        val original = index.refresh(roots).games
        val list = rom(root, "psx/Set.m3u").apply { writeText("One.chd\nTwo.chd") }
        val grouped = index.refresh(roots).games
        assertEquals(listOf("psx:Set", "psx:Unrelated"), grouped.map { it.id })
        assertEquals(list, grouped.first().romFile)
        assertEquals(grouped, index.cached(roots))
        list.writeText("One.chd\nBad.chd")
        assertEquals(original, index.refresh(roots).games)
        assertEquals(original, index.cached(roots))
        list.writeText("One.chd\nTwo.chd")
        assertEquals(grouped, index.refresh(roots).games)
        assertEquals("fixture", one.readText())
        assertEquals("fixture", two.readText())
    }

    @Test
    fun cachedSnapshotSurvivesProcessRestartWithNoExternalIoAndMatchesOnlyConfiguredRoots() = runBlocking {
        val internal = tmp.newFolder("internal")
        val card = tmp.newFolder("card")
        val roots = listOf(internal, card)
        rom(internal, "gc/Games/Étoile (FR).rvz")
        rom(card, "gc/Alpha.rvz")
        rom(card, "nds/Another.nds")
        val db = open()
        val index = LibraryIndex(db)
        assertTrue(index.cached(roots).isEmpty())
        val report = index.refresh(roots)
        assertEquals(RomScanner(roots).scan(), report)
        db.close()
        card.deleteRecursively()
        val reopened = LibraryIndex(open())
        assertEquals(report.games, reopened.cached(roots))
        assertTrue(reopened.cached(listOf(internal)).isEmpty())
        assertEquals(listOf("Étoile"), reopened.refresh(roots).games.map { it.title })
        assertEquals(listOf("Étoile"), reopened.cached(roots).map { it.title })
    }

    @Test
    fun unchangedFilesAreNeverRewrittenAndOnlyChangedMetadataIsReplaced() = runBlocking {
        val root = tmp.newFolder("roms")
        val roots = listOf(root)
        val changed = rom(root, "gc/Game.rvz")
        rom(root, "gc/Unchanged.rvz")
        val db = open()
        val index = LibraryIndex(db)
        index.refresh(roots)
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE writes (path TEXT)")
        for (op in listOf("INSERT", "UPDATE", "DELETE")) {
            val row = if (op == "DELETE") "OLD" else "NEW"
            sql.execSQL("CREATE TRIGGER log_$op AFTER $op ON library_entries BEGIN INSERT INTO writes VALUES ($row.path); END")
        }
        index.refresh(roots)
        sql.query("SELECT COUNT(*) FROM writes").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
        changed.appendText("-modified")
        index.refresh(roots)
        sql.query("SELECT DISTINCT path FROM writes").use {
            assertEquals(1, it.count)
            assertTrue(it.moveToFirst())
            assertEquals(changed.absolutePath, it.getString(0))
        }
    }

    @Test
    fun previousFavoriteStaysOnItsFileWhenAnotherRootIntroducesACollision() = runBlocking {
        val a = tmp.newFolder("first")
        val b = tmp.newFolder("second")
        val roots = listOf(a, b)
        val original = rom(a, "gc/Shared.rvz")
        val metadata = LibraryMetadataStore(context)
        metadata.toggleFavorite("gc:Shared")
        val index = LibraryIndex(open())
        index.refresh(roots)
        rom(b, "gc/Shared.rvz")
        val report = index.refresh(roots)
        assertEquals(2, report.games.map { it.id }.distinct().size)
        assertEquals(original, report.games.single { metadata.isFavorite(it.id) }.romFile)
        a.deleteRecursively()
        val remaining = index.refresh(roots).games.single()
        assertFalse(metadata.isFavorite(remaining.id))
        assertTrue(metadata.isFavorite("gc:Shared"))
    }

    @Test
    fun sqlErrorAndCancelledScanLeaveLastCommittedSnapshotIntact() = runBlocking {
        val root = tmp.newFolder("roms")
        val roots = listOf(root)
        val first = rom(root, "gc/Before.rvz")
        val db = open()
        val index = LibraryIndex(db)
        val before = index.refresh(roots).games
        first.delete()
        rom(root, "gc/After.rvz")
        val sql = db.openHelper.writableDatabase
        sql.execSQL("CREATE TRIGGER fail BEFORE INSERT ON library_entries BEGIN SELECT RAISE(ABORT, 'fixture'); END")
        assertEquals("After", index.refresh(roots).games.single().title)
        sql.execSQL("DROP TRIGGER fail")
        assertEquals(before, index.cached(roots))
        val cancelled = launch {
            val cancelledIndex = LibraryIndex(db) { folders ->
                val report = RomScanner(folders).scan()
                cancel()
                report
            }
            cancelledIndex.refresh(roots)
        }
        cancelled.join()
        assertTrue(cancelled.isCancelled)
        assertEquals(before, index.cached(roots))
    }

    @Test
    fun largeBatchRemovalIsBelowSqliteBindLimitAndDoesNotTouchUserMetadata() = runBlocking {
        val root = tmp.newFolder("roms")
        val roots = listOf(root)
        val metadata = LibraryMetadataStore(context)
        metadata.recordLaunch("gc:Fixture 1", 42L)
        val fixtures = List(10_000) { number ->
            val file = root.resolve("gc/Fixture $number.rvz")
            GameEntry("gc:Fixture $number", SystemId.GC, "Fixture $number", file.nameWithoutExtension, file)
        }
        var entries = fixtures
        val index = LibraryIndex(open()) { ScanReport(entries, emptyList()) }
        index.refresh(roots)
        assertEquals(10_000, index.cached(roots).size)
        entries = emptyList()
        index.refresh(roots)
        assertTrue(index.cached(roots).isEmpty())
        assertEquals(42L, metadata.lastPlayedAt("gc:Fixture 1"))
    }

    @Test
    fun migrationFromPathOnlyCacheKeepsGamesAndBackfillsFileStats() = runBlocking {
        val root = tmp.newFolder("roms")
        val roots = listOf(root)
        val file = rom(root, "gc/Keep.rvz")
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { sql ->
            sql.execSQL("CREATE TABLE library_entries (path TEXT NOT NULL PRIMARY KEY, gameId TEXT NOT NULL, system TEXT NOT NULL, title TEXT NOT NULL, rawName TEXT NOT NULL, relativePath TEXT NOT NULL)")
            sql.execSQL("CREATE TABLE library_scope (id INTEGER NOT NULL PRIMARY KEY, folders TEXT NOT NULL)")
            sql.execSQL("INSERT INTO library_scope VALUES (1, ?)", arrayOf(root.absolutePath))
            sql.execSQL("INSERT INTO library_entries VALUES (?, 'gc:Keep', 'gc', 'Keep', 'Keep', 'Keep.rvz')", arrayOf(file.absolutePath))
            sql.version = 1
        }
        val db = open()
        val index = LibraryIndex(db)
        assertEquals(listOf("gc:Keep"), index.cached(roots).map { it.id })
        index.refresh(roots)
        withContext(Dispatchers.IO) {
            val entry = db.entries().all().single()
            assertEquals(file.length(), entry.sizeBytes)
            assertEquals(file.lastModified(), entry.modifiedMs)
        }
    }
}
