package dev.diptyk.launcher.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.RegionalEditionIndex
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.EditionPreferenceStore
import dev.diptyk.launcher.state.GameProgressStore
import dev.diptyk.launcher.state.GameStatus
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Compact global search, independent of the current shelf and system filter. */
class LibraryBrowser internal constructor(
    context: Context,
    private val games: List<GameEntry>,
    private val metadata: LibraryMetadataStore,
    private val onChoose: (GameEntry) -> Unit,
    private val worker: CoroutineDispatcher,
) : Dialog(context, android.R.style.Theme_Material_Dialog_NoActionBar) {
    constructor(context: Context, games: List<GameEntry>, metadata: LibraryMetadataStore, onChoose: (GameEntry) -> Unit) :
        this(context, games, metadata, onChoose, Dispatchers.Default)

    var onMetadataChanged: (String) -> Unit = {}
    private val overrides = dev.diptyk.launcher.library.GameMetadataStore(context)
    private var editor: GameMetadataEditorDialog? = null
    private var journalDialog: GameJournalDialog? = null
    private val progress = GameProgressStore(context)
    private val editionPrefs = EditionPreferenceStore(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var editions = RegionalEditionIndex(emptyList())
    private val catalog by lazy {
        scope.async(worker) {
            Catalog(
                LibraryBrowserIndex(games, metadata, progress, overrides.searchDetails()),
                RegionalEditionIndex(games),
            )
        }
    }
    private var query: Job? = null
    private var menu: AlertDialog? = null
    private var filter: LibraryFilter = LibraryFilter.All
    private var details = emptyMap<String, dev.diptyk.launcher.library.GameMetadata>()
    private var matches = emptyList<GameEntry>()
    private val french = context.resources.configuration.locales[0].language == "fr"
    private val rows = ListView(this.context)
    private val search = EditText(this.context)
    private val summary = TextView(this.context)
    private val filterButton = Button(this.context)
    private val adapter = Results()

    private fun tr(fr: String, en: String) = if (french) fr else en
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    /** Both indexes are built off the UI thread; the browser awaits them before showing rows. */
    private data class Catalog(
        val index: LibraryBrowserIndex,
        val editions: RegionalEditionIndex,
    )

    private fun label(status: GameStatus) = when (status) {
        GameStatus.BACKLOG -> tr("À jouer", "To play")
        GameStatus.PLAYING -> tr("En cours", "Playing")
        GameStatus.FINISHED -> tr("Terminé", "Finished")
        GameStatus.ABANDONED -> tr("Abandonné", "Dropped")
        GameStatus.COMPLETED -> "100 %"
    }

    private fun label(filter: LibraryFilter) = when (filter) {
        LibraryFilter.All -> tr("Tous", "All")
        LibraryFilter.Favorites -> tr("Favoris", "Favorites")
        LibraryFilter.Recent -> tr("Récents", "Recent")
        LibraryFilter.Year -> tr("Année", "Year")
        LibraryFilter.Genre -> "Genre"
        LibraryFilter.Playtime -> tr("Temps de jeu", "Playtime")
        is LibraryFilter.Status -> label(filter.status)
        is LibraryFilter.Collection -> "▤  ${filter.name}"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawable(ColorDrawable(0xFF101218.toInt()))
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
        }
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        search.apply {
            id = android.R.id.input
            hint = tr("Titre ou console", "Title or system")
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            doAfterTextChanged { refresh() }
            setOnEditorActionListener { _, _, _ ->
                context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
                rows.requestFocusFromTouch()
                true
            }
        }
        header.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        filterButton.apply {
            maxWidth = dp(150)
            isSingleLine = true
            setOnClickListener { chooseFilter() }
        }
        header.addView(filterButton)
        header.addView(Button(context).apply {
            text = "A–Z"
            setOnClickListener { jump() }
        })
        header.addView(Button(context).apply {
            text = "×"
            contentDescription = tr("Fermer", "Close")
            setOnClickListener { dismiss() }
        })
        root.addView(header)
        rows.apply {
            id = android.R.id.list
            adapter = this@LibraryBrowser.adapter
            divider = ColorDrawable(0x15FFFFFF)
            dividerHeight = 1
            setSelector(ColorDrawable(0xFF284769.toInt()))
            setOnItemClickListener { _, _, position, _ -> choose(position) }
            setOnItemLongClickListener { _, _, position, _ -> edit(matches[position]); true }
        }
        root.addView(rows, LinearLayout.LayoutParams(-1, 0, 1f))
        summary.apply {
            text = tr("Chargement…", "Loading…")
            setTextColor(0xFFAFBED1.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(summary)
        setContentView(root)
        val screen = context.resources.displayMetrics
        window?.setLayout((screen.widthPixels * 0.94).toInt(), (screen.heightPixels * 0.88).toInt())
        setOnKeyListener { _, code, event ->
            if (event.action != KeyEvent.ACTION_DOWN) false
            else when (code) {
                KeyEvent.KEYCODE_BUTTON_B -> { dismiss(); true }
                KeyEvent.KEYCODE_BUTTON_A -> {
                    when {
                        rows.hasFocus() -> choose(rows.selectedItemPosition)
                        search.hasFocus() -> context.getSystemService(InputMethodManager::class.java)
                            .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
                        else -> currentFocus?.performClick()
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    matches.getOrNull(rows.selectedItemPosition)?.let(::edit)
                    true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> { chooseFilter(); true }
                KeyEvent.KEYCODE_BUTTON_R1 -> { jump(); true }
                else -> false
            }
        }
        rows.requestFocus()
        refresh()
    }

    override fun dismiss() {
        closeDialogs()
        super.dismiss()
    }

    override fun onStop() {
        closeDialogs()
        scope.cancel()
        super.onStop()
    }

    /** Dismisses every nested dialog so none outlives the browser. */
    private fun closeDialogs() {
        editor?.dismiss()
        editor = null
        journalDialog?.dismiss()
        journalDialog = null
        menu?.dismiss()
        menu = null
    }

    private fun refresh(keep: GameEntry? = null) {
        query?.cancel()
        filterButton.text = label(filter)
        val text = search.text.toString()
        val selection = filter
        query = scope.launch {
            val cat = catalog.await()
            editions = cat.editions
            details = cat.index.details
            matches = withContext(worker) { cat.index.find(text, selection) }
            adapter.notifyDataSetChanged()
            summary.text = if (matches.isEmpty()) tr("Aucun résultat", "No matches") else
                "${matches.size}   ·   " + tr("A Choisir   X ou appui long Modifier   Y Filtrer", "A Choose   X or hold Edit   Y Filter")
            if (!search.hasFocus() && matches.isNotEmpty()) rows.requestFocus()
            rows.setSelection(keep?.let { matches.indexOf(it) }?.coerceAtLeast(0) ?: 0)
        }
    }

    private fun choose(position: Int) {
        val game = matches.getOrNull(position) ?: return
        dismiss()
        onChoose(game)
    }

    private fun chooseFilter() {
        val filters = listOf(LibraryFilter.All, LibraryFilter.Favorites, LibraryFilter.Recent, LibraryFilter.Playtime, LibraryFilter.Year, LibraryFilter.Genre) +
            GameStatus.entries.map { LibraryFilter.Status(it) } + progress.collections().map { LibraryFilter.Collection(it) }
        options(tr("Bibliothèque", "Library"), filters.map { label(it) }) {
            filter = filters[it]
            refresh()
        }
    }

    private fun jump() {
        if (matches.isEmpty()) return
        val snapshot = matches
        scope.launch {
            val letters = withContext(worker) { catalog.await().index.letters(snapshot) }
            if (matches !== snapshot || menu?.isShowing == true) return@launch
            options("A–Z", letters.keys.toList()) {
                rows.requestFocusFromTouch()
                rows.setSelection(letters.values.elementAt(it))
            }
        }
    }

    private fun edit(game: GameEntry) {
        val favorite = metadata.isFavorite(game.id)
        val hasEditions = editions.hasEditions(game.id)
        val actions = mutableListOf(
            if (favorite) tr("Retirer des favoris", "Remove favorite") else tr("Ajouter aux favoris", "Add favorite"),
            tr("Progression", "Progress"),
            "Collections",
            tr("Modifier la fiche", "Edit game details"),
        )
        if (hasEditions) actions += tr("Éditions régionales", "Regional editions")
        // Appended last so every existing action keeps its index, with or without editions.
        val journalIndex = actions.size
        actions += tr("Journal", "Journal")
        options(game.title, actions) { selected ->
            when (selected) {
                0 -> { metadata.toggleFavorite(game.id); refresh(game) }
                1 -> {
                    val statuses = GameStatus.entries.map { label(it) } + tr("Effacer", "Clear")
                    options(game.title, statuses) {
                        progress.setStatus(game.id, GameStatus.entries.getOrNull(it))
                        refresh(game)
                    }
                }
                2 -> collections(game)
                3 -> {
                    editor = GameMetadataEditorDialog(context, game.id, game.title, overrides.load(game.id))
                    editor?.show(onSave = { details ->
                        overrides.save(game.id, details)
                        onMetadataChanged(game.id)
                        dismiss()
                    })
                }
                journalIndex -> journal(game)
                4 -> if (hasEditions) editions(game)
            }
        }
    }

    /** Private device-local journal: last launch, estimated playtime, bounded note. */
    private fun journal(game: GameEntry) {
        journalDialog = GameJournalDialog(
            context,
            game.id,
            game.title,
            GameJournal(context),
            GameJournalStats.from(metadata, game.id),
        )
        journalDialog?.show()
    }

    /** Show related regional editions; tap one to set it as the persistent preferred edition. */
    private fun editions(game: GameEntry) {
        val group = editions.groupOf(game.id) ?: return
        val preferredId = editionPrefs.preferred(group.key)
        // Only offer "Open preferred" when the stored ID is an actual member of this group.
        val preferredMember = group.members.firstOrNull { it.game.id == preferredId }
        val items = group.members.map { member ->
            val marker = if (member.game.id == preferredId) "▶  " else "     "
            "$marker${member.regionLabel}"
        }.toMutableList()
        val openIndex = if (preferredMember != null) {
            items += tr("▶ Ouvrir l'édition préférée", "▶ Open preferred")
            items.size - 1
        } else -1
        val clearIndex = if (preferredId != null) {
            items += tr("Effacer la préférence", "Clear preference")
            items.size - 1
        } else -1
        options("${game.title} — ${tr("Éditions", "Editions")}", items) { selected ->
            when {
                selected < group.members.size -> {
                    editionPrefs.setPreferred(group.key, group.members[selected].game.id)
                    refresh(game)
                }
                selected == openIndex && preferredMember != null -> {
                    dismiss()
                    onChoose(preferredMember.game)
                }
                selected == clearIndex -> {
                    editionPrefs.clear(group.key)
                    refresh(game)
                }
            }
        }
    }

    private fun collections(game: GameEntry) {
        val names = progress.collections()
        fun toggle(name: String) {
            progress.toggle(name, game.id)
            if (filter == LibraryFilter.Collection(name) && progress.members(name).isEmpty()) filter = LibraryFilter.All
            refresh(game)
        }
        val items = names.map { if (game.id in progress.members(it)) "✓  $it" else it }
        options(game.title, items + tr("+ Nouvelle collection", "+ New collection")) {
            if (it < names.size) toggle(names[it]) else {
                val field = EditText(context).apply {
                    hint = tr("Nom", "Name")
                    isSingleLine = true
                    filters = arrayOf(InputFilter.LengthFilter(48))
                }
                menu = AlertDialog.Builder(context)
                    .setTitle(tr("Nouvelle collection", "New collection"))
                    .setView(field)
                    .setOnKeyListener { dialog, code, event ->
                        if (event.action != KeyEvent.ACTION_DOWN) false else when (code) {
                            KeyEvent.KEYCODE_BUTTON_B -> { dialog.dismiss(); true }
                            KeyEvent.KEYCODE_BUTTON_A -> {
                                if (field.hasFocus()) context.getSystemService(InputMethodManager::class.java)
                                    .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
                                else (dialog as AlertDialog).currentFocus?.performClick()
                                true
                            }
                            else -> false
                        }
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val title = field.text.toString().trim()
                        if (title.isNotBlank() && game.id !in progress.members(title)) toggle(title)
                    }.show()
            }
        }
    }

    private fun options(title: String, items: List<String>, choose: (Int) -> Unit) {
        menu = AlertDialog.Builder(context)
            .setTitle(title)
            .setItems(items.toTypedArray()) { _, position -> choose(position) }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnKeyListener { dialog, code, event ->
                if (event.action != KeyEvent.ACTION_DOWN) false
                else when (code) {
                    KeyEvent.KEYCODE_BUTTON_B -> { dialog.dismiss(); true }
                    KeyEvent.KEYCODE_BUTTON_A -> {
                        val list = (dialog as AlertDialog).listView
                        if (list.hasFocus()) {
                            val position = list.selectedItemPosition
                            if (position in items.indices) {
                                dialog.dismiss()
                                choose(position)
                            }
                        } else dialog.currentFocus?.performClick()
                        true
                    }
                    else -> false
                }
            }.show()
    }

    private inner class Results : BaseAdapter() {
        override fun getCount() = matches.size
        override fun getItem(position: Int) = matches[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? TextView ?: TextView(context).apply {
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(9), dp(14), dp(9))
                textSize = 16f
                minHeight = dp(54)
                gravity = Gravity.CENTER_VERTICAL
            }
            val game = getItem(position)
            row.text = buildString {
                if (metadata.isFavorite(game.id)) append("★  ")
                val group = editions.groupOf(game.id)
                val preferredId = group?.let { editionPrefs.preferred(it.key) }
                if (game.id == preferredId) append("▶  ")
                append(game.title)
                group?.members?.firstOrNull { it.game.id == game.id }?.let { member ->
                    append("  [").append(member.regionLabel).append("]")
                }
                append("\n").append(SystemRegistry.specFor(game.systemId).displayName)
                details[game.id]?.let { info ->
                    info.year?.let { append("   ·   ").append(it) }
                    info.genre?.let { append("   ·   ").append(it) }
                }
                progress.status(game.id)?.let { append("   ·   ").append(label(it)) }
                val time = LibraryMetadataStore.formatPlaytime(metadata.playtimeMs(game.id))
                if (time.isNotEmpty()) append("   ·   ").append(time)
            }
            return row
        }
    }
}
