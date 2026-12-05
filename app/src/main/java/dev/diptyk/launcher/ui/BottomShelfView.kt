package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import kotlin.math.hypot

/**
 * Full-bleed Display 4 (1240x1080) view hosting the Google Filament 3D walnut shelf.
 * Zero top labels; whisper-quiet bottom title + hardware prompts only.
 */
@SuppressLint("ViewConstructor")
class BottomShelfView(
    context: Context,
    coverCache: CoverCache,
    private val onLaunchGame: (GameEntry) -> Unit,
) : FrameLayout(context) {

    val controller = ShelfController()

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
        text = "Y Inspecter   ·   A Jouer"
    }

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false

    init {
        setBackgroundColor(Color.parseColor("#06070A"))
        addView(surfaceView)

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
        controller.setGames(games)
        filamentRenderer.rebuildCases(games)
        refreshFooter()
    }

    fun refreshCover(game: GameEntry) {
        filamentRenderer.refreshCover(game)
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

    private fun refreshFooter() {
        val game = controller.selectedGame
        if (game == null) {
            titleView.text = "Aucun jeu détecté"
            subtitleView.text = "Dépose tes ROMs dans /sdcard/ROMs/ via Drop Wi-Fi"
            inspectPrompt.text = ""
            return
        }
        val spec = SystemRegistry.specFor(game.systemId)
        titleView.text = game.title
        subtitleView.text = "${spec.displayName} · ${spec.emulatorLabel}"
        inspectPrompt.text = if (controller.isInspecting) "B Ranger   ·   A Jouer" else "Y Inspecter   ·   A Jouer"
    }
}
