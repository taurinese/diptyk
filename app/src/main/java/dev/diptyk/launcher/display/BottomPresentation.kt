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
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.ConsoleSwitcherView
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.LaptopZoneView
import java.io.File

class BottomPresentation(
    outerContext: Context,
    display: Display,
    private val launcherState: LauncherState,
    private val onLaunchGame: (GameEntry) -> Unit = {},
    private val onSelectConsole: (String) -> Unit = {},
    private val onLaptopAction: (LaptopAction) -> Unit = {},
    private val metadataStore: LibraryMetadataStore? = null,
    private val onRescanLibrary: () -> Unit = {},
) : Presentation(outerContext, display) {

    var shelfView: BottomShelfView? = null
        private set

    var consoleSwitcherView: ConsoleSwitcherView? = null
        private set

    var laptopZoneView: LaptopZoneView? = null
        private set

    private var currentZone: StudioZone = StudioZone.SHELF
    private var isStarted: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cacheDir = File(context.cacheDir, "covers")
        val shelf = BottomShelfView(
            context,
            CoverCache(cacheDir),
            onLaunchGame,
            metadataStore,
            onRescanLibrary,
        )
        val switcher = ConsoleSwitcherView(context, onSelectConsole).apply {
            setActiveConsoleId(launcherState.uiState.value.activeConsoleId)
            visibility = View.GONE
        }
        val laptop = LaptopZoneView(context, onLaptopAction).apply {
            visibility = View.GONE
        }

        val root = FrameLayout(context).apply {
            val match = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
            addView(shelf, match)
            addView(switcher, FrameLayout.LayoutParams(match))
            addView(laptop, FrameLayout.LayoutParams(match))
        }

        shelfView = shelf
        consoleSwitcherView = switcher
        laptopZoneView = laptop
        setContentView(root)
        showZone(launcherState.uiState.value.activeZone)
    }

    fun showZone(zone: StudioZone) {
        currentZone = zone
        val showShelf = zone == StudioZone.SHELF
        val showSwitcher = zone == StudioZone.TV
        val showLaptop = zone == StudioZone.PC

        shelfView?.visibility = if (showShelf) View.VISIBLE else View.GONE
        consoleSwitcherView?.visibility = if (showSwitcher) View.VISIBLE else View.GONE
        laptopZoneView?.visibility = if (showLaptop) View.VISIBLE else View.GONE

        if (isStarted) {
            if (showShelf) {
                consoleSwitcherView?.onStopRendering()
                shelfView?.onStartRendering()
            } else if (showSwitcher) {
                shelfView?.onStopRendering()
                consoleSwitcherView?.onStartRendering()
            } else {
                shelfView?.onStopRendering()
                consoleSwitcherView?.onStopRendering()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isStarted = true
        when (currentZone) {
            StudioZone.SHELF -> shelfView?.onStartRendering()
            StudioZone.TV -> consoleSwitcherView?.onStartRendering()
            StudioZone.PC -> Unit
        }
    }

    override fun onStop() {
        isStarted = false
        shelfView?.onStopRendering()
        consoleSwitcherView?.onStopRendering()
        super.onStop()
    }

    override fun dismiss() {
        isStarted = false
        shelfView?.onDestroyRendering()
        consoleSwitcherView?.onDestroyRendering()
        super.dismiss()
    }
}
