package dev.diptyk.launcher.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.diptyk.launcher.companion.CompanionOptIn
import dev.diptyk.launcher.companion.CompanionPolicy
import dev.diptyk.launcher.state.LibraryMetadataStore
import java.text.DateFormat
import java.util.Date

/**
 * Private per-game journal dialog: last launch, estimated playtime, a bounded multiline note and the
 * explicit per-game opt-in to show that note on the second screen during the game.
 *
 * Save persists the note and the opt-in, Cancel and Back discard both, and saving an empty note
 * removes it (and the opt-in, since there is nothing to show). The opt-in is hidden for dual-screen
 * systems, which already use both panels. [stats] defaults to the values the library records.
 */
class GameJournalDialog(
    private val context: Context,
    val gameId: String,
    val gameTitle: String,
    private val journal: GameJournal = GameJournal(context),
    val stats: GameJournalStats = GameJournalStats.from(LibraryMetadataStore(context), gameId),
    private val companionOptIn: CompanionOptIn = CompanionOptIn(context),
    val companionSupported: Boolean = CompanionPolicy.supportsGame(gameId),
) {
    private val french = context.resources.configuration.locales[0].language == "fr"

    private fun tr(fr: String, en: String) = if (french) fr else en
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private val statsView = TextView(context).apply {
        id = android.R.id.text1
        text = statsSummary()
        setTextColor(0xFF9FB0C4.toInt())
        textSize = 13f
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(0, 0, 0, dp(10))
    }

    private val noteInput = EditText(context).apply {
        id = android.R.id.edit
        hint = tr("Vos notes privées sur cette partie", "Your private notes on this run")
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        filters = arrayOf(InputFilter.LengthFilter(GameJournal.MAX_LENGTH))
        setText(journal.note(gameId))
        minLines = 4
        maxLines = 8
        gravity = Gravity.TOP or Gravity.START
        textSize = 15f
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF6F7F92.toInt())
        setBackgroundColor(0x1FFFFFFF)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    /** Off by default: the user asks explicitly, per game, for the note on the second panel. */
    private val companionToggle = CheckBox(context).apply {
        id = android.R.id.checkbox
        text = tr("Afficher cette note sur le second écran", "Show this note on the second screen")
        setTextColor(0xFFE4EAF2.toInt())
        textSize = 14f
        setPadding(dp(2), dp(8), dp(2), dp(2))
        isChecked = companionOptIn.isEnabled(gameId)
    }

    private var dialog: AlertDialog? = null

    val isShowing: Boolean get() = dialog?.isShowing == true

    fun noteText(): String = noteInput.text.toString()

    fun setNoteText(value: String) {
        noteInput.setText(value)
    }

    /** One bilingual line per recorded statistic, or a clear empty state. */
    fun statsSummary(): String {
        fun line(label: String, value: String) = if (french) "$label : $value" else "$label: $value"
        val lines = mutableListOf<String>()
        if (stats.lastLaunchMs > 0L) {
            val locale = context.resources.configuration.locales[0]
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
                .format(Date(stats.lastLaunchMs))
            lines += line(tr("Dernière partie", "Last played"), date)
        }
        if (stats.playtimeMs > 0L) {
            val playtime = LibraryMetadataStore.formatPlaytime(stats.playtimeMs)
                .ifEmpty { tr("moins d’une minute", "under a minute") }
            lines += line(tr("Temps de jeu estimé", "Estimated playtime"), playtime)
        }
        return if (lines.isEmpty()) {
            tr("Aucune partie enregistrée", "No play history yet")
        } else {
            lines.joinToString("\n")
        }
    }

    /** Persists the current note and opt-in, then closes the dialog. */
    private fun save() {
        journal.save(gameId, noteInput.text.toString())
        if (companionSupported) {
            companionOptIn.setEnabled(gameId, companionToggle.isChecked && journal.hasNote(gameId))
        }
        dismiss()
    }

    /** Closes without touching the stored note. */
    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun show() {
        dismiss()
        // Reused views keep the previous session: show the stored note and stats, never a draft.
        noteInput.setText(journal.note(gameId))
        statsView.text = statsSummary()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(6))
        }
        // The field and the stats line are reused across reopens: release them from the
        // previous dialog's hierarchy first, otherwise the last one keeps them parented.
        (statsView.parent as? ViewGroup)?.removeView(statsView)
        (noteInput.parent as? ViewGroup)?.removeView(noteInput)
        (companionToggle.parent as? ViewGroup)?.removeView(companionToggle)
        // A draft toggle never survives a cancel: show the stored choice again.
        companionToggle.isChecked = companionOptIn.isEnabled(gameId)
        content.addView(statsView)
        content.addView(
            noteInput,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        if (companionSupported) {
            content.addView(
                companionToggle,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        val scroll = ScrollView(context).apply {
            addView(
                content,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            isVerticalScrollBarEnabled = true
        }
        val screen = context.resources.displayMetrics
        val created = AlertDialog.Builder(context)
            .setTitle(gameTitle)
            .setView(scroll)
            .setPositiveButton(tr("Enregistrer", "Save")) { _, _ -> save() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> dismiss() }
            .setOnKeyListener { _, code, event ->
                if (event.action != KeyEvent.ACTION_DOWN) false
                else when (code) {
                    KeyEvent.KEYCODE_BUTTON_B -> {
                        dismiss()
                        true
                    }
                    KeyEvent.KEYCODE_BUTTON_A -> {
                        if (noteInput.hasFocus()) {
                            context.getSystemService(InputMethodManager::class.java)
                                .showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
                        } else {
                            dialog?.currentFocus?.performClick()
                        }
                        true
                    }
                    else -> false
                }
            }
            .create()
        // Identity check: a dismiss callback queued by a previous dialog must not clear
        // the reference of the dialog opened since.
        created.setOnDismissListener { if (dialog === created) dialog = null }
        dialog = created
        created.setOnShowListener {
            created.window?.apply {
                setBackgroundDrawable(ColorDrawable(0xF2101218.toInt()))
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
                setLayout((screen.widthPixels * 0.74).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
            }
        }
        created.show()
    }
}
