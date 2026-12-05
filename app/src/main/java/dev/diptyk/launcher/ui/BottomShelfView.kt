package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.LibraryMetadataStore
import kotlin.math.hypot

/**
 * Full-bleed Display 4 (1240x1080) view hosting the Google Filament 3D walnut shelf.
 * Whisper-quiet top filter pills (All / Favorites / Recents) and bottom metadata + playtime HUD.
 */
@SuppressLint("ViewConstructor")
class BottomShelfView(
    context: Context,
    coverCache: CoverCache,
    private val onLaunchGame: (GameEntry) -> Unit,
    private val metadataStore: LibraryMetadataStore? = null,
) : FrameLayout(context) {

    val controller = ShelfController()

    var filterMode: ShelfFilterMode = ShelfFilterMode.ALL
        private set

    private var allConsoleGames: List<GameEntry> = emptyList()
    private val filterTabs = mutableMapOf<ShelfFilterMode, TextView>()

    private val surfaceView = SurfaceView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val filamentRenderer = FilamentShelfRenderer(context, surfaceView, controller, coverCache)

    private val titleView = TextView(context).apply {
        setTextColor(Color.parseColor("#FAFAFA"))
        textSize = 15f
    }

    private val subtitleView = TextView(context).apply {
        setTextColor(Color.parseColor("#8AFFFFFF"))
        textSize = 11f
    }

    private val inspectPrompt = TextView(context).apply {
        setTextColor(Color.parseColor("#CCFFFFFF"))
        textSize = 11f
        text = "X Favori   ·   Y Inspecter   ·   A Jouer"
    }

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
                text = mode.label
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

        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#DD06070A")),
        )
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_VERTICAL
            background = footerBg
            setPadding(36, 48, 36, 26)
        }
        val metaCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView)
            addView(subtitleView)
        }
        footer.addView(metaCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(inspectPrompt, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setOnTouchListener { _, e -> handleTouch(e) }
        refreshFilterTabs()
    }

    private fun handleTouch(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; moved = false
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
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    controller.toggleInspect()
                    refreshFooter()
                    performClick()
                } else if (!controller.isInspecting) {
                    controller.snapToSelected()
                    refreshFooter()
                }
                return true
            }
        }
        return false
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    fun setGames(games: List<GameEntry>) {
        allConsoleGames = games
        applyFilterAndRebuild()
    }

    fun setFilterMode(mode: ShelfFilterMode) {
        if (filterMode == mode) return
        filterMode = mode
        refreshFilterTabs()
        applyFilterAndRebuild()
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
            applyFilterAndRebuild()
        } else {
            refreshFooter()
        }
    }

    fun refreshCover(game: GameEntry) {
        filamentRenderer.refreshCover(game)
    }

    fun refreshMetadata() {
        if (filterMode == ShelfFilterMode.RECENTS) {
            applyFilterAndRebuild()
        } else {
            refreshFooter()
        }
    }

    fun step(delta: Int) {
        controller.step(delta)
        refreshFooter()
    }

    fun toggleInspect() {
        controller.toggleInspect()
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

    private fun applyFilterAndRebuild() {
        val visible = ShelfFilter.apply(allConsoleGames, filterMode, metadataStore)
        controller.setGames(visible)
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
        val game = controller.selectedGame
        if (game == null) {
            titleView.text = when (filterMode) {
                ShelfFilterMode.FAVORITES -> "Aucun favori sur ce système"
                ShelfFilterMode.RECENTS -> "Aucun jeu récent sur ce système"
                ShelfFilterMode.ALL -> "Aucun jeu détecté"
            }
            subtitleView.text = when (filterMode) {
                ShelfFilterMode.FAVORITES -> "Appuie sur X dans TOUS pour ajouter un favori"
                ShelfFilterMode.RECENTS -> "Lance un jeu avec A pour le voir ici"
                ShelfFilterMode.ALL -> "Dépose tes ROMs dans /sdcard/ROMs/ via Drop Wi-Fi"
            }
            inspectPrompt.text = "L2/R2 Filtre"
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
        inspectPrompt.text = if (controller.isInspecting) {
            "B Ranger   ·   A Jouer"
        } else {
            "X Favori   ·   Y Inspecter   ·   A Jouer"
        }
    }
}
