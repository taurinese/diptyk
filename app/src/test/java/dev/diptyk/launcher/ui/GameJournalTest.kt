package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.backup.SettingsBackup
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GameJournalTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val journal by lazy { GameJournal(context) }

    @Test
    fun noteStartsEmptyAndSurvivesReopeningTheStore() {
        val id = "gc:Sonic Adventure.iso"
        assertEquals("", journal.note(id))
        assertFalse(journal.hasNote(id))
        journal.save(id, "  Boss du stage 3 : utiliser la glissade  ")
        assertEquals("Boss du stage 3 : utiliser la glissade", journal.note(id))
        assertEquals("Boss du stage 3 : utiliser la glissade", GameJournal(context).note(id))
        assertTrue(journal.hasNote(id))
    }

    @Test
    fun notesArePrivatePerGameIdSoIdenticalTitlesStayApart() {
        val usa = "gc:Sonic Adventure (USA).iso"
        val backup = "gc:backup/Sonic Adventure (USA).iso"
        val other = "dreamcast:Sonic Adventure.iso"
        journal.save(usa, "version US")
        assertEquals("version US", journal.note(usa))
        assertEquals("", journal.note(backup))
        assertEquals("", journal.note(other))
        journal.save(backup, "copie de sauvegarde")
        assertEquals("version US", journal.note(usa))
        assertEquals("copie de sauvegarde", journal.note(backup))
        journal.clear(usa)
        assertEquals("", journal.note(usa))
        assertEquals("copie de sauvegarde", journal.note(backup))
        // Clearing a game that has no note is harmless.
        journal.clear("gc:Inconnu.iso")
        assertEquals("copie de sauvegarde", GameJournal(context).note(backup))
    }

    @Test
    fun blankInputRemovesTheNoteInsteadOfStoringWhitespace() {
        val id = "snes:Zelda.iso"
        journal.save(id, "à finir")
        journal.save(id, "   ")
        assertEquals("", journal.note(id))
        assertFalse(journal.hasNote(id))
        journal.save(id, "\n\n")
        assertEquals("", GameJournal(context).note(id))
    }

    @Test
    fun notesAreBoundedTo4096Utf16UnitsWithoutSplittingEmoji() {
        val id = "gba:Pokemon.iso"
        assertEquals(4096, GameJournal.MAX_LENGTH)
        // 3000 emoji = 6000 UTF-16 units, far past the bound.
        val emoji = "🎮".repeat(3_000)
        journal.save(id, emoji)
        val bounded = journal.note(id)
        assertEquals(4096, bounded.length)
        assertFalse(Character.isHighSurrogate(bounded.last()))
        assertEquals("🎮".repeat(2048), bounded)
        // A pair straddling the bound is dropped whole, never half-stored.
        journal.save(id, "a" + "🎮".repeat(3_000))
        val straddled = journal.note(id)
        assertEquals(4095, straddled.length)
        assertFalse(Character.isHighSurrogate(straddled.last()))
        assertEquals("a" + "🎮".repeat(2047), straddled)
        // Exactly at the bound nothing is lost.
        journal.save(id, "z".repeat(4096))
        assertEquals(4096, journal.note(id).length)
        assertEquals("z".repeat(4096), journal.note(id))
        assertEquals("z".repeat(4096), GameJournal.limit("z".repeat(4097)))
    }

    @Test
    fun notesNeverReachThePortableSettingsBackup() {
        val sentinel = "sentinel-journal-prive-a-ne-pas-exporter"
        journal.save("gc:Metroid.iso", sentinel)
        val exported = SettingsBackup(context).exportJson()
        assertFalse(exported, exported.contains(sentinel))
        assertFalse(exported, exported.contains(GameJournal.DEFAULT_PREFS_NAME))
    }

    @Test
    fun notesLiveInTheirOwnDevicePrivateStore() {
        assertTrue(GameJournal.DEFAULT_PREFS_NAME != LibraryMetadataStore.DEFAULT_PREFS_NAME)
        val metadata = LibraryMetadataStore(context)
        journal.save("gc:Metroid.iso", "secret")
        // Journal text never leaks into the shared library metadata store.
        assertFalse(metadata.favoriteIds().any { it.contains("secret") })
        assertEquals(
            "secret",
            context.getSharedPreferences(GameJournal.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
                .getString("note:gc:Metroid.iso", null),
        )
    }
}
