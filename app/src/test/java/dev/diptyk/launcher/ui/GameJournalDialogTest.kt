package dev.diptyk.launcher.ui

import android.app.AlertDialog
import android.app.Activity
import android.content.Context
import android.view.KeyEvent
import android.widget.CheckBox
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.companion.CompanionOptIn
import dev.diptyk.launcher.state.LibraryMetadataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GameJournalDialogTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val id = "gc:Sonic Adventure.iso"
    private val journal by lazy { GameJournal(context) }
    private val metadata by lazy { LibraryMetadataStore(context) }

    private fun dialog(title: String = "Sonic Adventure") =
        GameJournalDialog(context, id, title, journal)

    private fun latest() = ShadowDialog.getLatestDialog() as AlertDialog
    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    @Test
    fun showsAClearEmptyStateWhenTheGameWasNeverPlayed() {
        val dialog = dialog()
        assertEquals("No play history yet", dialog.statsSummary())
        dialog.show()
        val note = latest().findViewById<EditText>(android.R.id.edit)
        assertEquals("", note.text.toString())
        assertEquals(
            "Your private notes on this run",
            note.hint.toString(),
        )
        dialog.dismiss()
    }

    @Test
    fun showsLastLaunchAndEstimatedPlaytimeFromTheLibraryStore() {
        metadata.recordLaunch(id, 1_700_000_000_000L)
        metadata.addPlaytime(id, 7_200_000L)
        val summary = dialog().statsSummary()
        assertTrue(summary, summary.contains("Last played"))
        assertTrue(summary, summary.contains("2023"))
        assertTrue(summary, summary.contains("Estimated playtime"))
        assertTrue(summary, summary.contains("2h 00m"))

        metadata.recordLaunch("gc:Brief.iso", 1_700_000_000_000L)
        metadata.addPlaytime("gc:Brief.iso", 30_000L)
        val brief = GameJournalDialog(context, "gc:Brief.iso", "Brief", journal)
        assertTrue(brief.statsSummary(), brief.statsSummary().contains("under a minute"))
        assertFalse(brief.statsSummary().contains("Last played: 0"))
    }

    @Test
    fun explicitSaveStoresTheNoteAndReopeningShowsIt() {
        val dialog = dialog()
        dialog.show()
        dialog.setNoteText("  Chapitre 4 : la cascade  ")
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals("Chapitre 4 : la cascade", journal.note(id))
        assertFalse(dialog.isShowing)
        assertEquals("Chapitre 4 : la cascade", dialog().noteText())
    }

    @Test
    fun reopenAfterIdleKeepsTheNewDialogAndDropsTheCancelledDraft() {
        journal.save(id, "note d'origine")
        val dialog = dialog()
        dialog.show()
        dialog.setNoteText("brouillon abandonné")
        dialog.dismiss()
        // Reopening before the first dismiss callback runs: it is still queued.
        dialog.show()
        idle()
        assertTrue("reopened dialog must survive the queued dismiss", dialog.isShowing)
        assertEquals("note d'origine", dialog.noteText())

        // Same story through the Cancel button: the abandoned draft must not survive.
        dialog.setNoteText("deuxième brouillon")
        latest().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        dialog.show()
        idle()
        assertTrue(dialog.isShowing)
        assertEquals("note d'origine", dialog.noteText())

        latest().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B))
        idle()
        assertFalse(dialog.isShowing)
        assertEquals("note d'origine", journal.note(id))
    }

    @Test
    fun cancelKeepsTheStoredNoteUntouched() {
        journal.save(id, "note d'origine")
        val dialog = dialog()
        dialog.show()
        assertEquals("note d'origine", dialog.noteText())
        dialog.setNoteText("brouillon abandonné")
        latest().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals("note d'origine", journal.note(id))
        assertFalse(dialog.isShowing)
    }

    @Test
    fun clearingTheFieldRemovesTheNoteFromThisDevice() {
        journal.save(id, "à supprimer")
        journal.save("gc:Autre.iso", "à garder")
        val dialog = dialog()
        dialog.show()
        dialog.setNoteText("   ")
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals("", journal.note(id))
        assertFalse(journal.hasNote(id))
        assertEquals("à garder", journal.note("gc:Autre.iso"))
    }

    @Test
    fun noteFieldIsBoundedTo4096UnitsAndEmojiStayWhole() {
        val dialog = dialog()
        dialog.show()
        val note = latest().findViewById<EditText>(android.R.id.edit)
        note.setText("🎮".repeat(3_000))
        assertEquals(GameJournal.MAX_LENGTH, note.text.length)
        note.setText("x".repeat(4_100))
        assertEquals(GameJournal.MAX_LENGTH, note.text.length)
        note.setText("a" + "🎮".repeat(3_000))
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(4095, journal.note(id).length)
        assertFalse(Character.isHighSurrogate(journal.note(id).last()))
        dialog.dismiss()
    }

    @Test
    @Config(sdk = [33], qualifiers = "fr-rFR")
    fun frenchAppLanguageGivesFrenchLabels() {
        metadata.recordLaunch(id, 1_700_000_000_000L)
        metadata.addPlaytime(id, 7_200_000L)
        val dialog = dialog()
        assertTrue(dialog.statsSummary(), dialog.statsSummary().contains("Dernière partie"))
        assertTrue(dialog.statsSummary(), dialog.statsSummary().contains("Temps de jeu estimé"))
        dialog.show()
        assertEquals("Enregistrer", latest().getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        assertEquals(
            "Vos notes privées sur cette partie",
            latest().findViewById<EditText>(android.R.id.edit).hint.toString(),
        )
        dialog.dismiss()
        val empty = GameJournalDialog(context, "gc:Inconnu.iso", "Inconnu", journal)
        assertEquals("Aucune partie enregistrée", empty.statsSummary())
    }

    @Test
    fun companionOptInIsOfferedOffByDefault() {
        val dialog = dialog()
        dialog.show()
        val toggle = latest().findViewById<CheckBox>(android.R.id.checkbox)
        assertNotNull(toggle)
        assertFalse(toggle.isChecked)
        assertEquals("Show this note on the second screen", toggle.text.toString())
        dialog.dismiss()
    }

    @Test
    fun companionOptInIsOnlyPersistedOnSave() {
        val optIn = CompanionOptIn(context)
        val dialog = dialog()
        dialog.show()
        latest().findViewById<CheckBox>(android.R.id.checkbox).isChecked = true
        latest().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertFalse("cancel must not persist the opt-in", optIn.isEnabled(id))

        dialog.show()
        dialog.setNoteText("note visible sur le second écran")
        latest().findViewById<CheckBox>(android.R.id.checkbox).isChecked = true
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(optIn.isEnabled(id))
        assertFalse("the opt-in is per game", optIn.isEnabled("gc:Autre.iso"))

        // Reopening shows the stored choice; Back discards a later change.
        dialog.show()
        assertTrue(latest().findViewById<CheckBox>(android.R.id.checkbox).isChecked)
        latest().findViewById<CheckBox>(android.R.id.checkbox).isChecked = false
        latest().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B))
        idle()
        assertTrue(optIn.isEnabled(id))
    }

    @Test
    fun dualScreenGamesGetNoCompanionOptIn() {
        journal.save("nds:Metroid Prime Hunters", "note")
        val dialog = GameJournalDialog(context, "nds:Metroid Prime Hunters", "Metroid Prime Hunters", journal)
        dialog.show()
        assertNull(latest().findViewById<CheckBox>(android.R.id.checkbox))
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertFalse(CompanionOptIn(context).isEnabled("nds:Metroid Prime Hunters"))
    }

    @Test
    fun anEmptyNoteClearsTheCompanionOptIn() {
        CompanionOptIn(context).setEnabled(id, true)
        journal.save(id, "à effacer")
        val dialog = dialog()
        dialog.show()
        dialog.setNoteText("   ")
        latest().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertFalse("a blank note has nothing to show", CompanionOptIn(context).isEnabled(id))
    }

    @Test
    @Config(sdk = [33], qualifiers = "fr-rFR")
    fun companionOptInIsBilingual() {
        val dialog = dialog()
        dialog.show()
        assertEquals(
            "Afficher cette note sur le second écran",
            latest().findViewById<CheckBox>(android.R.id.checkbox).text.toString(),
        )
        dialog.dismiss()
    }

    @Test
    fun dismissalDropsTheDialogSoItCanBeReopenedAndBackCancels() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val shown = GameJournalDialog(activity, id, "Sonic Adventure", journal)
        shown.show()
        assertTrue(shown.isShowing)
        shown.dismiss()
        assertFalse(shown.isShowing)
        shown.show()
        assertTrue(shown.isShowing)
        latest().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B))
        assertFalse(shown.isShowing)
        assertEquals("", journal.note(id))
    }
}
