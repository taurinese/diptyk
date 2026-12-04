package dev.diptyk.launcher.display

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import android.view.View
import android.widget.FrameLayout
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.ConsoleSwitcherView
import java.io.File

class BottomPresentation(
    outerContext: Context,
    display: Display,
    private val launcherState: LauncherState,
    private val onLaunchGame: (GameEntry) -> Unit = {},
    private val onSelectConsole: (String) -> Unit = {},
) : Presentation(outerContext, display) {

    var shelfView: BottomShelfView? = null
        private set

    var consoleSwitcherView: ConsoleSwitcherView? = null
        private set

    private var currentZone: StudioZone = StudioZone.SHELF
    private var isStarted: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cacheDir = File(context.cacheDir, "covers")
        val shelf = BottomShelfView(context, CoverCache(cacheDir), onLaunchGame)
        val switcher = ConsoleSwitcherView(context, onSelectConsole).apply {
            setActiveConsoleId(launcherState.uiState.value.activeConsoleId)
            visibility = View.GONE
        }

        val root = FrameLayout(context).apply {
            addView(
                shelf,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(
                switcher,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        shelfView = shelf
        consoleSwitcherView = switcher
        setContentView(root)
        showZone(launcherState.uiState.value.activeZone)
    }

    fun showZone(zone: StudioZone) {
        currentZone = zone
        val showSwitcher = zone == StudioZone.TV
        consoleSwitcherView?.visibility = if (showSwitcher) View.VISIBLE else View.GONE
        shelfView?.visibility = if (showSwitcher) View.GONE else View.VISIBLE
        if (isStarted) {
            if (showSwitcher) {
                shelfView?.onStopRendering()
            } else {
                shelfView?.onStartRendering()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isStarted = true
        if (currentZone != StudioZone.TV) {
            shelfView?.onStartRendering()
        }
    }

    override fun onStop() {
        isStarted = false
        shelfView?.onStopRendering()
        super.onStop()
    }

    override fun dismiss() {
        isStarted = false
        shelfView?.onDestroyRendering()
        super.dismiss()
    }
}
