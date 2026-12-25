package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.LauncherLanguage
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlin.math.hypot

/**
 * Full-bleed Display 4 (1240x1080) view hosting the Google Filament 3D walnut shelf.
 * Whisper-quiet top filter pills (All / Favorites / Recents), icon-only rescan button,
 * centered game title directly below the 3D boxart, and bottom console/emulator + button prompt bar.
 */
@SuppressLint("ViewConstructor")
class BottomShelfView(
    context: Context,
    coverCache: CoverCache,
    private val onLaunchGame: (GameEntry) -> Unit,
    private val metadataStore: LibraryMetadataStore? = null,
    private val onRescanLibrary: () -> Unit = {},
) : FrameLayout(context) {

    private val strings = LauncherLanguage.wrap(context).resources
    val controller = ShelfController()

    var filterMode: ShelfFilterMode = ShelfFilterMode.ALL
        private set

    private var allConsoleGames: List<GameEntry> = emptyList()
    private var pendingSelectedGameId: String? = null
    private var touchStartSelectedId: String? = null
    private val filterTabs = mutableMapOf<ShelfFilterMode, TextView>()

    private val surfaceView = SurfaceView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val filamentRenderer = FilamentShelfRenderer(context, surfaceView, controller, coverCache)

    private val titleView = TextView(context).apply {
        setTextColor(Color.parseColor("#FAFAFA"))
        textSize = 18f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setShadowLayer(10f, 0f, 2f, Color.parseColor("#CC000000"))
    }

    private val subtitleView = TextView(context).apply {
        setTextColor(Color.parseColor("#99FFFFFF"))
        textSize = 12f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private val promptRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val refreshButton = TextView(context).apply {
        text = "↻"
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#E6FAFAFA"))
        contentDescription = strings.getString(R.string.shelf_refresh)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#1AFFFFFF"))
            setStroke(1, Color.parseColor("#33FFFFFF"))
        }
        setOnClickListener {
            animate().rotationBy(360f).setDuration(420L).start()
            onRescanLibrary()
        }
    }

    var onBrowse: () -> Unit = {}
    var onFilterModeChanged: (ShelfFilterMode) -> Unit = {}
    var onSelectionChanged: (GameEntry?) -> Unit = {}
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false

    init {
        setBackgroundColor(Color.parseColor("#06070A"))
        addView(surfaceView)

        // Whisper-quiet top filter pill bar (TOUS · FAVORIS · RÉCENTS)
        val topBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#CC06070A"), Color.TRANSPARENT),
        )
        val filterBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = topBg
            setPadding(24, 20, 24, 28)
        }
        ShelfFilterMode.entries.forEach { mode ->
            val tab = TextView(context).apply {
                text = strings.getString(mode.label)
                textSize = 10f
                letterSpacing = 0.18f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(22, 8, 22, 8)
                setOnClickListener { setFilterMode(mode) }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = 6
                marginEnd = 6
            }
            filterTabs[mode] = tab
            filterBar.addView(tab, lp)
        }
        addView(filterBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Discrete icon-only library refresh button in the top-right corner
        val refreshLp = LayoutParams(44, 44, Gravity.TOP or Gravity.END).apply {
            topMargin = 16
            marginEnd = 22
        }
        addView(refreshButton, refreshLp)
        addView(TextView(context).apply {
            text = "⌕  START"
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.WHITE)
            contentDescription = strings.getString(R.string.shelf_library)
            setOnClickListener { onBrowse() }
        }, LayoutParams(130, 64, Gravity.TOP or Gravity.START).apply { marginStart = 12 })
        titleView.setOnClickListener { launchSelected() }

        // Bottom black bar: console · emulator (+ playtime) on left, console-styled prompts on right
        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#E606070A")),
        )
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_VERTICAL
            background = footerBg
            setPadding(36, 40, 36, 24)
        }
        footer.addView(subtitleView, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(promptRow, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // Centered game title positioned directly underneath the lifted 3D boxart
        val titleLp = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply {
            bottomMargin = (48 * resources.displayMetrics.density).toInt() + 24
            marginStart = 48
            marginEnd = 48
        }
        addView(titleView, titleLp)

        isClickable = true
        refreshFilterTabs()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; moved = false
                touchStartSelectedId = controller.selectedGame?.id
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - lastX
                val dy = e.y - lastY
                if (hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > 10.0) moved = true
                if (controller.isInspecting) {
                    controller.rotateInspection(dx, dy)
                } else {
                    controller.dragScroll(dx)
                    refreshFooter()
                }
                lastX = e.x; lastY = e.y
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                controller.snapToSelected()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    performClick()
                } else if (!controller.isInspecting) {
                    controller.snapToSelected()
                    pendingSelectedGameId = null
                    refreshFooter()
                    val current = controller.selectedGame
                    if (current != null && current.id != touchStartSelectedId) {
                        onSelectionChanged(current)
                    }
                }
                return true
            }
        }
        return false
    }

    override fun performClick(): Boolean {
        super.performClick()
        toggleInspect()
        return true
    }

    fun setGames(games: List<GameEntry>) {
        val preferredId = controller.selectedGame?.id ?: pendingSelectedGameId
        allConsoleGames = games
        applyFilterAndRebuild(preferredGameId = preferredId, resetToFirstIfMissing = false)
    }

    fun restoreState(
        mode: ShelfFilterMode,
        selectedGameId: String?,
        games: List<GameEntry>,
    ) {
        filterMode = mode
        refreshFilterTabs()
        allConsoleGames = games
        applyFilterAndRebuild(preferredGameId = selectedGameId, resetToFirstIfMissing = true)
    }

    fun setFilterMode(mode: ShelfFilterMode) {
        if (filterMode == mode) return
        val preferredId = controller.selectedGame?.id ?: pendingSelectedGameId
        filterMode = mode
        refreshFilterTabs()
        applyFilterAndRebuild(preferredGameId = preferredId, resetToFirstIfMissing = true)
        onFilterModeChanged(mode)
        onSelectionChanged(controller.selectedGame)
    }

    fun selectGameById(gameId: String, notify: Boolean = true): Boolean {
        val idx = controller.games.indexOfFirst { it.id == gameId }
        if (idx < 0) return false
        val previousId = controller.selectedGame?.id
        controller.selectIndex(idx)
        pendingSelectedGameId = null
        refreshFooter()
        val current = controller.selectedGame
        if (notify && current != null && current.id != previousId) {
            onSelectionChanged(current)
        }
        return true
    }

    fun cycleFilter(delta: Int) {
        val modes = ShelfFilterMode.entries
        val next = modes[Math.floorMod(filterMode.ordinal + delta, modes.size)]
        setFilterMode(next)
    }

    fun toggleSelectedFavorite() {
        val store = metadataStore ?: return
        val game = controller.selectedGame ?: return
        store.toggleFavorite(game.id)
        if (filterMode == ShelfFilterMode.FAVORITES) {
            applyFilterAndRebuild(preferredGameId = null, resetToFirstIfMissing = false)
            onSelectionChanged(controller.selectedGame)
        } else {
            refreshFooter()
        }
    }

    fun refreshCover(game: GameEntry) {
        filamentRenderer.refreshCover(game)
    }

    fun refreshMetadata() {
        if (filterMode != ShelfFilterMode.ALL) {
            val preferredId = controller.selectedGame?.id ?: pendingSelectedGameId
            applyFilterAndRebuild(preferredGameId = preferredId, resetToFirstIfMissing = false)
        } else {
            refreshFooter()
        }
    }

    fun step(delta: Int) {
        val previousId = controller.selectedGame?.id
        controller.step(delta)
        pendingSelectedGameId = null
        refreshFooter()
        val current = controller.selectedGame
        if (current != null && current.id != previousId) {
            onSelectionChanged(current)
        }
    }

    private var details: InspectionDetails? = null
    internal val showingDetails get() = details != null

    internal fun handleDetailsKey(key: Int, repeat: Int): Boolean = details?.handle(key, repeat) == true

    internal fun showDetails() {
        val game = controller.selectedGame ?: return
        if (!controller.isInspecting || showingDetails) return
        val panel = InspectionDetails(context, game, ::closeDetails)
        // Keep the Filament surface alive while hiding background controls from focus and TalkBack.
        setShelfControlsVisibility(INVISIBLE)
        details = panel
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun closeDetails() {
        removeView(details ?: return)
        details = null
        setShelfControlsVisibility(VISIBLE)
    }

    private fun setShelfControlsVisibility(state: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child !== surfaceView) child.visibility = state
        }
    }

    fun toggleInspect() {
        controller.toggleInspect()
        refreshFooter()
    }

    fun exitInspect() {
        controller.exitInspect()
        refreshFooter()
    }

    fun launchSelected() {
        controller.selectedGame?.let(onLaunchGame)
    }

    fun onStartRendering() {
        runCatching {
            filamentRenderer.initialize()
            filamentRenderer.resume()
        }
    }

    fun onStopRendering() {
        filamentRenderer.pause()
    }

    fun onDestroyRendering() {
        filamentRenderer.destroy()
    }

    private fun applyFilterAndRebuild(
        preferredGameId: String? = null,
        resetToFirstIfMissing: Boolean = false,
    ) {
        val visible = ShelfFilter.apply(allConsoleGames, filterMode, metadataStore)
        controller.setGames(visible)
        val preservedIndex = preferredGameId?.let { id -> visible.indexOfFirst { it.id == id } } ?: -1
        if (preservedIndex >= 0) {
            controller.selectIndex(preservedIndex)
            pendingSelectedGameId = null
        } else if (visible.isEmpty()) {
            pendingSelectedGameId = preferredGameId
        } else {
            if (resetToFirstIfMissing) {
                controller.selectIndex(0)
            }
            pendingSelectedGameId = preferredGameId?.takeIf { id -> allConsoleGames.any { it.id == id } }
        }
        filamentRenderer.rebuildCases(visible)
        refreshFooter()
    }

    private fun refreshFilterTabs() {
        filterTabs.forEach { (mode, tab) ->
            val selected = mode == filterMode
            tab.setTextColor(
                if (selected) Color.parseColor("#FAFAFA") else Color.parseColor("#55FFFFFF"),
            )
            tab.background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(if (selected) Color.parseColor("#20FFFFFF") else Color.TRANSPARENT)
                if (selected) setStroke(1, Color.parseColor("#38FFFFFF"))
            }
        }
    }

    private fun refreshFooter() {
        closeDetails()
        val game = controller.selectedGame
        if (game == null) {
            titleView.text = when (filterMode) {
                ShelfFilterMode.FAVORITES -> strings.getString(R.string.shelf_empty_favorites)
                ShelfFilterMode.RECENTS -> strings.getString(R.string.shelf_empty_recent)
                ShelfFilterMode.ALL -> strings.getString(R.string.shelf_empty)
            }
            subtitleView.text = when (filterMode) {
                ShelfFilterMode.FAVORITES -> strings.getString(R.string.shelf_hint_favorites)
                ShelfFilterMode.RECENTS -> strings.getString(R.string.shelf_hint_recent)
                ShelfFilterMode.ALL -> strings.getString(R.string.shelf_hint)
            }
            renderPromptItems(listOf(ButtonGlyph("L2/R2", 0xFFFAFAFA.toInt()) to R.string.shelf_filter))
            return
        }
        val spec = SystemRegistry.specFor(game.systemId)
        val isFav = metadataStore?.isFavorite(game.id) == true
        val playtime = metadataStore?.playtimeMs(game.id)?.let(LibraryMetadataStore::formatPlaytime).orEmpty()

        titleView.text = if (isFav) "★ ${game.title}" else game.title
        subtitleView.text = buildString {
            append(spec.displayName).append(" · ").append(spec.emulatorLabel)
            if (playtime.isNotEmpty()) append(" · ").append(playtime)
        }

        val glyphs = ButtonGlyphs.forSystem(game.systemId)
        val prompts = if (controller.isInspecting) {
            listOf(
                glyphs.back to R.string.shelf_put_back,
                glyphs.favorite to R.string.shelf_details,
                glyphs.play to R.string.shelf_play,
            )
        } else {
            listOf(
                glyphs.favorite to R.string.shelf_favorite,
                glyphs.inspect to R.string.shelf_inspect,
                glyphs.play to R.string.shelf_play,
            )
        }
        renderPromptItems(prompts)
    }

    private var displayedPrompts = emptyList<Pair<ButtonGlyph, Int>>()

    private fun renderPromptItems(items: List<Pair<ButtonGlyph, Int>>) {
        if (items == displayedPrompts) return
        displayedPrompts = items
        promptRow.removeAllViews()
        items.forEach { (glyph, action) ->
            val label = strings.getString(action)
            val isPill = glyph.symbol.length > 1
            val badge = TextView(context).apply {
                text = glyph.symbol
                textSize = if (isPill) 9f else 10.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(glyph.accentHex)
                gravity = Gravity.CENTER
                if (isPill) setPadding(10, 3, 10, 3)
                background = GradientDrawable().apply {
                    if (isPill) {
                        cornerRadius = 999f
                    } else {
                        shape = GradientDrawable.OVAL
                    }
                    setColor(Color.parseColor("#18FFFFFF"))
                    setStroke(1, (glyph.accentHex and 0x00FFFFFF) or 0x66000000)
                }
            }
            val badgeLp = LinearLayout.LayoutParams(
                if (isPill) LinearLayout.LayoutParams.WRAP_CONTENT else 24,
                24,
            ).apply {
                marginEnd = 7
            }
            val textView = TextView(context).apply {
                text = label
                textSize = 11f
                setTextColor(Color.parseColor("#CCFFFFFF"))
            }
            val control = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                contentDescription = label
                minimumHeight = (48 * resources.displayMetrics.density).toInt()
                minimumWidth = minimumHeight
                setPadding(12, 0, 12, 0)
                addView(badge, badgeLp)
                addView(textView)
                setOnClickListener {
                    when (action) {
                        R.string.shelf_filter -> cycleFilter(1)
                        R.string.shelf_favorite -> toggleSelectedFavorite()
                        R.string.shelf_play -> launchSelected()
                        R.string.shelf_details -> showDetails()
                        R.string.shelf_put_back -> exitInspect()
                        R.string.shelf_inspect -> toggleInspect()
                    }
                }
            }
            promptRow.addView(control)
        }
    }
}
