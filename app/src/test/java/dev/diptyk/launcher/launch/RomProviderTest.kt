package dev.diptyk.launcher.launch

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.StorageRoots
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RomProviderTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val storage = StorageRoots(app)
    private val root = File(app.cacheDir, "Removable card/Games")
    private val file = root.resolve("NDS/imports/Été #1 ? 50%.nds")
    private val resolver = app.contentResolver

    @Before
    fun configureRoots() {
        assertTrue(storage.save(listOf("/sdcard/ROMs", root.path)))
        file.parentFile!!.mkdirs()
        file.writeText("test bytes")
    }

    private fun game(rom: File = file, system: SystemId = SystemId.NDS) =
        GameEntry("sample", system, "Sample", rom.name, rom)

    private fun uri() = requireNotNull(EmulatorLauncher.buildIntent(app, game()).data)

    private fun read(uri: Uri): String {
        val descriptor = requireNotNull(resolver.openFileDescriptor(uri, "r"))
        return FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
    }

    @Test
    fun `default VIEW grants only read access to a nested game in a second root`() {
        val intent = EmulatorLauncher.buildIntent(app, game())
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(file.absolutePath, intent.getStringExtra("PATH"))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        val uri = requireNotNull(intent.data)
        assertEquals("content", uri.scheme)
        assertEquals(file.name, uri.lastPathSegment)
        val info = requireNotNull(app.packageManager.resolveContentProvider(uri.authority!!, 0))
        assertFalse(info.exported)
        assertTrue(info.grantUriPermissions)
        assertEquals("test bytes", read(uri))
    }

    @Test
    fun `path-only launches keep custom paths without URI grants`() {
        for ((system, extra) in listOf(SystemId.GC to "AutoStartFile", SystemId.SNES to "ROM")) {
            val rom = root.resolve("${system.folderName}/subfolder/sample.zip")
            val intent = EmulatorLauncher.buildIntent(app, game(rom, system))
            assertEquals(rom.absolutePath, intent.getStringExtra(extra))
            assertNull(intent.data)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @Test
    fun `standalone override reads a directly configured system folder`() {
        assertTrue(storage.save(listOf(root.resolve("NDS").path)))
        val choice = LaunchTargetResolver.Resolution(
            LaunchTarget.Standalone("example.viewer"), LaunchTargetResolver.Source.SYSTEM_OVERRIDE,
        )
        val intent = EmulatorLauncher.buildIntent(app, game(), choice)
        assertEquals("example.viewer", intent.`package`)
        assertEquals("content", intent.data?.scheme)
        assertEquals("test bytes", read(intent.data!!))
    }

    @Test
    fun `metadata supports default and requested openable columns and a ROM MIME type`() {
        val uri = uri()
        assertEquals(RomMimeTypes.forSystem(SystemId.NDS), resolver.getType(uri))
        resolver.query(uri, null, null, null, null)!!.use {
            assertEquals(1, it.count)
            assertTrue(it.moveToFirst())
            assertEquals(file.name, it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
            assertEquals(file.length(), it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE)))
        }
        resolver.query(uri, arrayOf(OpenableColumns.SIZE, "unsupported"), null, null, null)!!.use {
            assertEquals(listOf(OpenableColumns.SIZE), it.columnNames.toList())
        }
    }

    @Test
    fun `write modes and mutations are refused`() {
        val uri = uri()
        for (mode in listOf("w", "wt", "wa", "rw", "rwt")) {
            assertThrows(FileNotFoundException::class.java) { resolver.openFileDescriptor(uri, mode) }
        }
        assertThrows(UnsupportedOperationException::class.java) { resolver.delete(uri, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { resolver.insert(uri, ContentValues()) }
        assertThrows(UnsupportedOperationException::class.java) { resolver.update(uri, ContentValues(), null, null) }
        assertEquals("test bytes", file.readText())
    }

    @Test
    fun `a grant cannot follow a replacement root or access metadata after removal`() {
        val uri = uri()
        val replacement = File(app.cacheDir, "Other")
        val other = replacement.resolve(file.relativeTo(root))
        other.parentFile!!.mkdirs()
        other.writeText("different")
        assertTrue(storage.save(listOf("/sdcard/ROMs", replacement.path)))
        assertThrows(SecurityException::class.java) { read(uri) }
        assertThrows(SecurityException::class.java) { resolver.query(uri, null, null, null, null) }
        assertThrows(SecurityException::class.java) { resolver.getType(uri) }
    }

    @Test
    fun `only the configured root and the game's own system folder may be shared`() {
        for (path in listOf("Games-old/NDS/a.nds", "Games/NDS-old/a.nds", "Games/psp/a.nds", "Games/a.nds")) {
            val outside = root.parentFile!!.resolve(path)
            outside.parentFile!!.mkdirs()
            outside.writeText("private")
            assertThrows(SecurityException::class.java) { EmulatorLauncher.buildIntent(app, game(outside)) }
            assertTrue(EmulatorLauncher.launch(app, game(outside)).exceptionOrNull() is SecurityException)
        }
    }

    @Test
    fun `provider rejects traversal and a file replaced by a symlink after launch`() {
        val uri = uri()
        val outside = root.resolve("private.nds").apply { writeText("private") }
        val forged = uri.buildUpon().encodedPath(uri.encodedPath!!.substringBeforeLast('/') + "/%2E%2E/../private.nds").build()
        assertThrows(SecurityException::class.java) { read(forged) }
        file.delete()
        Files.createSymbolicLink(file.toPath(), outside.toPath())
        assertThrows(SecurityException::class.java) { read(uri) }
        assertThrows(SecurityException::class.java) { EmulatorLauncher.buildIntent(app, game()) }
    }

    @Test
    fun `directories and removed files cannot be opened`() {
        val uri = uri()
        file.delete()
        assertThrows(FileNotFoundException::class.java) { read(uri) }
        file.mkdir()
        assertThrows(FileNotFoundException::class.java) { read(uri) }
    }
}
