package dev.diptyk.launcher.display

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.ConsoleSwitcherView
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.LaptopZoneView
import dev.diptyk.launcher.ui.ShelfFilterMode
import java.io.File

data class InteractionCallbacks(
    val onLaunchGame: (GameEntry) -> Unit = {},
    val onSelectConsole: (String) -> Unit = {},
    val onLaptopAction: (LaptopAction) -> Unit = {},
    val metadataStore: LibraryMetadataStore? = null,
    val onRescanLibrary: () -> Unit = {},
)

data class InteractionUiSnapshot(
    val shelfFilterMode: ShelfFilterMode = ShelfFilterMode.ALL,
    val shelfSelectedIndex: Int = 0,
    val laptopFocusedIndex: Int = 0,
)

/**
 * Single-owner host for the interactive launcher surface (3D shelf, 3D console carousel,
 * and laptop/settings panel). Mountable on either Display 4 ([BottomPresentation]) or
 * Display 0 ([MainActivity]) when screens are swapped, with deterministic Filament
 * start/stop/destroy lifecycle management.
 */
class InteractionSurfaceHost(
    context: Context,
    initialConsoleId: String,
    initialZone: StudioZone,
    callbacks: InteractionCallbacks,
) {
    val shelfView: BottomShelfView = BottomShelfView(
        context,
        CoverCache(File(context.cacheDir, "covers"), details = dev.diptyk.launcher.library.GameMetadataStore(context)::load),
        callbacks.onLaunchGame,
        callbacks.metadataStore,
        callbacks.onRescanLibrary,
    )

    val consoleSwitcherView: ConsoleSwitcherView = ConsoleSwitcherView(
        context,
        callbacks.onSelectConsole,
    ).apply {
        setActiveConsoleId(initialConsoleId)
        visibility = View.GONE
    }

    val laptopZoneView: LaptopZoneView = LaptopZoneView(
        context,
        callbacks.onLaptopAction,
    ).apply {
        visibility = View.GONE
    }

    val rootView: FrameLayout = FrameLayout(context).apply {
        val match = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        addView(shelfView, match)
        addView(consoleSwitcherView, FrameLayout.LayoutParams(match))
        addView(laptopZoneView, FrameLayout.LayoutParams(match))
    }

    var currentZone: StudioZone = initialZone
        private set

    var isStarted: Boolean = false
        private set

    var isDestroyed: Boolean = false
        private set

    init {
        showZone(initialZone)
    }

    fun showZone(zone: StudioZone) {
        if (isDestroyed) return
        currentZone = zone
        val showShelf = zone == StudioZone.SHELF
        val showSwitcher = zone == StudioZone.TV
        val showLaptop = zone == StudioZone.PC

        shelfView.visibility = if (showShelf) View.VISIBLE else View.GONE
        consoleSwitcherView.visibility = if (showSwitcher) View.VISIBLE else View.GONE
        laptopZoneView.visibility = if (showLaptop) View.VISIBLE else View.GONE

        if (isStarted) {
            syncActiveRenderer()
        }
    }

    fun onStart() {
        if (isDestroyed || isStarted) return
        isStarted = true
        syncActiveRenderer()
    }

    fun onStop() {
        if (isDestroyed) return
        isStarted = false
        shelfView.onStopRendering()
        consoleSwitcherView.onStopRendering()
    }

    fun onDestroy() {
        if (isDestroyed) return
        isStarted = false
        isDestroyed = true
        shelfView.onDestroyRendering()
        consoleSwitcherView.onDestroyRendering()
    }

    fun captureSnapshot(): InteractionUiSnapshot = InteractionUiSnapshot(
        shelfFilterMode = shelfView.filterMode,
        shelfSelectedIndex = shelfView.controller.selectedIndex,
        laptopFocusedIndex = laptopZoneView.focusedIndex,
    )

    fun restoreSnapshot(snapshot: InteractionUiSnapshot) {
        if (isDestroyed) return
        shelfView.setFilterMode(snapshot.shelfFilterMode)
        restoreShelfSelection(snapshot.shelfSelectedIndex)
        val delta = snapshot.laptopFocusedIndex - laptopZoneView.focusedIndex
        if (delta != 0) {
            laptopZoneView.moveFocus(delta)
        }
    }

    fun restoreShelfSelection(selectedIndex: Int) {
        if (isDestroyed) return
        val games = shelfView.controller.games
        if (games.isEmpty()) return
        val clamped = selectedIndex.coerceIn(0, games.lastIndex)
        val delta = clamped - shelfView.controller.selectedIndex
        if (delta != 0) {
            shelfView.step(delta)
        }
    }

    private fun syncActiveRenderer() {
        when (currentZone) {
            StudioZone.SHELF -> {
                consoleSwitcherView.onStopRendering()
                shelfView.onStartRendering()
            }
            StudioZone.TV -> {
                shelfView.onStopRendering()
                consoleSwitcherView.onStartRendering()
            }
            StudioZone.PC -> {
                shelfView.onStopRendering()
                consoleSwitcherView.onStopRendering()
            }
        }
    }
}
