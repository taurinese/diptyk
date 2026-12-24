package dev.diptyk.launcher.ui

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.app.AlertDialog
import android.view.KeyEvent
import dev.diptyk.launcher.library.GameMetadata

/**
 * Dialog for editing per-game metadata overrides. Exposes field accessors so a parent
 * can integrate the dialog into any UI flow. All fields are optional.
 */
class GameMetadataEditorDialog(
    private val context: Context,
    val gameId: String,
    val gameTitle: String,
    existing: GameMetadata?,
) {
    private fun tr(fr: String, en: String): String =
        if (context.resources.configuration.locales[0].language == "fr") fr else en

    private val titleInput = EditText(context).apply {
        id = android.R.id.edit
        hint = tr("Titre", "Title")
        setText(existing?.title.orEmpty())
    }
    private val descriptionInput = EditText(context).apply {
        hint = "Description"
        setText(existing?.description.orEmpty())
        minLines = 2
    }
    private val yearInput = EditText(context).apply {
        hint = tr("Année", "Year")
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(existing?.year?.toString().orEmpty())
    }
    private val genreInput = EditText(context).apply {
        hint = "Genre"
        setText(existing?.genre.orEmpty())
    }
    private val developerInput = EditText(context).apply {
        hint = tr("Studio", "Developer")
        setText(existing?.developer.orEmpty())
    }
    private val publisherInput = EditText(context).apply {
        hint = tr("Éditeur", "Publisher")
        setText(existing?.publisher.orEmpty())
    }
    private val playersInput = EditText(context).apply {
        hint = tr("Joueurs", "Players")
        setText(existing?.players.orEmpty())
    }
    private val regionInput = EditText(context).apply {
        hint = tr("Région", "Region")
        setText(existing?.region.orEmpty())
    }
    private val screenshotPathInput = EditText(context).apply {
        hint = tr("Chemin de la capture d’écran", "Screenshot path")
        setText(existing?.localScreenshotPath.orEmpty())
    }
    private val coverOverrideInput = EditText(context).apply {
        hint = tr("Chemin de la jaquette", "Cover override path")
        setText(existing?.coverOverridePath.orEmpty())
    }

    private var dialog: AlertDialog? = null

    // --- Setters for programmatic control (used by tests and parent integration) ---

    fun setTitle(value: String) { titleInput.setText(value) }
    fun setDescription(value: String) { descriptionInput.setText(value) }
    fun setYear(value: Int) { yearInput.setText(value.toString()) }
    fun setYearText(value: String) { yearInput.setText(value) }
    fun setGenre(value: String) { genreInput.setText(value) }
    fun setDeveloper(value: String) { developerInput.setText(value) }
    fun setPublisher(value: String) { publisherInput.setText(value) }
    fun setPlayers(value: String) { playersInput.setText(value) }
    fun setRegion(value: String) { regionInput.setText(value) }
    fun setScreenshotPath(value: String) { screenshotPathInput.setText(value) }
    fun setCoverOverridePath(value: String) { coverOverrideInput.setText(value) }

    // --- Getters for reading current field values ---

    fun getTitleText(): String = titleInput.text.toString()
    fun getDescriptionText(): String = descriptionInput.text.toString()
    fun getYearText(): String = yearInput.text.toString()
    fun getGenreText(): String = genreInput.text.toString()

    /**
     * Collects the current field values into a GameMetadata instance.
     * Empty strings and invalid years become null.
     */
    fun collectMetadata(): GameMetadata {
        val year = yearInput.text.toString().trim().toIntOrNull()?.takeIf { it in 1..9999 }
        return GameMetadata(
            title = titleInput.text.toString().trim().ifEmpty { null },
            description = descriptionInput.text.toString().trim().ifEmpty { null },
            year = year,
            genre = genreInput.text.toString().trim().ifEmpty { null },
            developer = developerInput.text.toString().trim().ifEmpty { null },
            publisher = publisherInput.text.toString().trim().ifEmpty { null },
            players = playersInput.text.toString().trim().ifEmpty { null },
            region = regionInput.text.toString().trim().ifEmpty { null },
            localScreenshotPath = screenshotPathInput.text.toString().trim().ifEmpty { null },
            coverOverridePath = coverOverrideInput.text.toString().trim().ifEmpty { null },
        )
    }

    /**
     * Builds and shows the Android AlertDialog. The parent provides a callback for when
     * the user saves, receiving the collected metadata.
     */
    fun show(onSave: (GameMetadata) -> Unit, onDismiss: (() -> Unit)? = null) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
        }
        val fields = listOf(
            titleInput, descriptionInput, yearInput, genreInput, developerInput,
            publisherInput, playersInput, regionInput, screenshotPathInput, coverOverrideInput,
        )
        for (field in fields) {
            field.filters = arrayOf(android.text.InputFilter.LengthFilter(when (field) {
                yearInput -> 4
                descriptionInput -> 8192
                screenshotPathInput, coverOverrideInput -> 4096
                else -> 256
            }))
            field.contentDescription = field.hint
            container.addView(field, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val scroll = ScrollView(context).apply {
            addView(container)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(gameTitle)
            .setView(scroll)
            .setPositiveButton(tr("Enregistrer", "Save")) { _, _ -> onSave(collectMetadata()) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDismiss?.invoke() }
            .setOnKeyListener { dialog, code, event ->
                if (event.action != KeyEvent.ACTION_DOWN) false else when (code) {
                    KeyEvent.KEYCODE_BUTTON_B -> { dialog.cancel(); true }
                    KeyEvent.KEYCODE_BUTTON_A -> (dialog as AlertDialog).currentFocus?.performClick() == true
                    else -> false
                }
            }

        dialog = builder.create()
        dialog?.show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }
}
