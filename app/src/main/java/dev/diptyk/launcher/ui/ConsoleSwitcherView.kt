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
import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.SystemSpec
import dev.diptyk.launcher.library.TvStyle
import kotlin.math.hypot

object ConsoleGameFilter {
    fun filterByConsole(games: List<GameEntry>, consoleId: String): List<GameEntry> {
        val normalized = consoleId.trim().lowercase()
        return games.filter { it.systemId.folderName == normalized }
    }
}

/**
 * Full-bleed Display 4 (1240x1080) brand-grouped 3D console carousel rendered in Google Filament.
 * Supports horizontal left/right scrolling (D-Pad / swipe), brand switching (L2/R2 / tap),
 * and instant synchronized Display 0 studio morphing on selection.
 */
@SuppressLint("ViewConstructor")
class ConsoleSwitcherView(
    context: Context,
    private val onSelectConsole: (String) -> Unit,
) : FrameLayout(context) {

    val controller = ConsoleCarouselController()

    val systems: List<SystemSpec>
        get() = controller.systems

    val focusedIndex: Int
        get() = controller.selectedIndex

    val focusedSystem: SystemSpec
        get() = controller.selectedSystem

    val activeBrand: Brand
        get() = controller.activeBrand

    var activeConsoleId: String = "gc"
        private set

    private val gameCounts = mutableMapOf<SystemId, Int>()
    private val brandTabs = mutableMapOf<Brand, TextView>()

    private val surfaceView = SurfaceView(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val filamentRenderer = FilamentConsoleRenderer(context, surfaceView, controller)

    private val titleView = TextView(context).apply {
        setTextColor(Color.parseColor("#FAFAFA"))
        textSize = 20f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val badgeView = TextView(context).apply {
        textSize = 10f
        letterSpacing = 0.14f
        setPadding(16, 6, 16, 6)
    }

    private val subtitleView = TextView(context).apply {
        setTextColor(Color.parseColor("#8AFFFFFF"))
        textSize = 12f
    }

    private val promptView = TextView(context).apply {
        text = "◀▶ Console   ·   L2/R2 Marque   ·   A Sélectionner"
        setTextColor(Color.parseColor("#99FFFFFF"))
        textSize = 11f
    }

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var moved = false

    init {
        setBackgroundColor(Color.parseColor("#06070A"))
        addView(surfaceView)

        // Minimalist top brand switcher bar (Nintendo · Sony · Sega · SNK · NEC · Arcade)
        val topBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#DD06070A"), Color.TRANSPARENT),
        )
        val brandBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = topBg
            setPadding(32, 26, 32, 36)
        }
        SystemRegistry.brands.forEach { brand ->
            val tab = TextView(context).apply {
                text = brand.displayName.uppercase()
                textSize = 11f
                letterSpacing = 0.20f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(28, 12, 28, 12)
                setOnClickListener { selectBrand(brand) }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = 8
                marginEnd = 8
            }
            brandTabs[brand] = tab
            brandBar.addView(tab, lp)
        }
        addView(brandBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Whisper-quiet bottom metadata overlay
        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#EE06070A")),
        )
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_VERTICAL
            background = footerBg
            setPadding(44, 52, 44, 28)
        }

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleView)
            addView(
                badgeView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = 16 },
            )
        }

        val metaCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleRow)
            addView(subtitleView)
        }

        footer.addView(metaCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(promptView, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setOnTouchListener { _, e -> handleTouch(e) }
        refreshChrome()
    }

    private fun handleTouch(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - lastX
                if (hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > 12.0) moved = true
                controller.dragScroll(dx)
                refreshChrome()
                lastX = e.x
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    confirmSelection()
                    performClick()
                } else {
                    controller.snapToSelected()
                    refreshChrome()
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

    fun moveFocus(delta: Int) {
        controller.step(delta)
        refreshChrome()
    }

    fun cycleBrand(delta: Int) {
        controller.cycleBrand(delta)
        filamentRenderer.rebuildConsoles(controller.systems)
        refreshChrome()
    }

    fun selectBrand(brand: Brand) {
        if (brand == controller.activeBrand) return
        controller.selectBrand(brand)
        filamentRenderer.rebuildConsoles(controller.systems)
        refreshChrome()
    }

    fun confirmSelection() {
        val chosen = focusedSystem.id.folderName
        activeConsoleId = chosen
        refreshChrome()
        onSelectConsole(chosen)
    }

    fun setActiveConsoleId(consoleId: String) {
        val normalized = consoleId.trim().lowercase()
        activeConsoleId = normalized
        val brandChanged = controller.setActiveConsoleId(normalized)
        if (brandChanged) {
            filamentRenderer.rebuildConsoles(controller.systems)
        }
        refreshChrome()
    }

    fun setGameCounts(counts: Map<SystemId, Int>) {
        gameCounts.clear()
        gameCounts.putAll(counts)
        refreshChrome()
    }

    fun gameCountFor(systemId: SystemId): Int = gameCounts[systemId] ?: 0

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

    private fun refreshChrome() {
        brandTabs.forEach { (brand, tab) ->
            val selected = brand == controller.activeBrand
            tab.setTextColor(
                if (selected) Color.parseColor("#FAFAFA") else Color.parseColor("#66FFFFFF"),
            )
            tab.background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(if (selected) Color.parseColor("#24FFFFFF") else Color.TRANSPARENT)
                if (selected) setStroke(1, Color.parseColor("#44FFFFFF"))
            }
        }

        val spec = focusedSystem
        val count = gameCountFor(spec.id)
        val countSuffix = when (count) {
            0 -> "Aucun jeu"
            1 -> "1 jeu"
            else -> "$count jeux"
        }
        titleView.text = spec.displayName
        subtitleView.text = "${spec.emulatorLabel} · $countSuffix"

        val isOled = spec.tvStyle == TvStyle.OLED
        badgeView.text = if (isOled) "OLED" else "CRT"
        badgeView.setTextColor(
            if (isOled) Color.parseColor("#A5D6FF") else Color.parseColor("#F5C28B"),
        )
        badgeView.background = GradientDrawable().apply {
            cornerRadius = 999f
            setColor(if (isOled) Color.parseColor("#1AA5D6FF") else Color.parseColor("#1AF5C28B"))
        }
    }
}
