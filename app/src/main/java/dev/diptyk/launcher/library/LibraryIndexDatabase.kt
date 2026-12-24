package dev.diptyk.launcher.library

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Entity(tableName = "library_entries")
internal data class LibraryEntryRow(
    @PrimaryKey val path: String,
    val gameId: String,
    val system: String,
    val title: String,
    val rawName: String,
    val relativePath: String,
    @ColumnInfo(defaultValue = "-1") val sizeBytes: Long,
    @ColumnInfo(defaultValue = "-1") val modifiedMs: Long,
) {
    fun toGame(): GameEntry? {
        val spec = SystemRegistry.byFolderName(system) ?: return null
        return GameEntry(gameId, spec.id, title, rawName, File(path), relativePath)
    }
}

@Entity(tableName = "library_scope")
internal data class LibraryScope(val folders: String, @PrimaryKey val id: Int = 1)

@Dao
internal interface LibraryEntryDao {
    @Query("SELECT * FROM library_entries")
    fun all(): List<LibraryEntryRow>

    @Query("SELECT folders FROM library_scope WHERE id = 1")
    fun folders(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun setScope(scope: LibraryScope)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(entries: List<LibraryEntryRow>)

    @Query("DELETE FROM library_entries WHERE path IN (:paths)")
    fun remove(paths: List<String>)
}

@Database(entities = [LibraryEntryRow::class, LibraryScope::class], version = 2)
internal abstract class LibraryIndexDatabase : RoomDatabase() {
    abstract fun entries(): LibraryEntryDao

    companion object {
        fun open(context: Context, name: String = "library.db"): LibraryIndexDatabase =
            Room.databaseBuilder(context.applicationContext, LibraryIndexDatabase::class.java, name)
                .addMigrations(addFileStats)
                .build()
    }
}

// Old rows remain usable at startup. Unknown sizes force one refresh on the next scan.
private val addFileStats = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE library_entries ADD COLUMN sizeBytes INTEGER NOT NULL DEFAULT -1")
        db.execSQL("ALTER TABLE library_entries ADD COLUMN modifiedMs INTEGER NOT NULL DEFAULT -1")
    }
}
