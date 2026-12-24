package dev.diptyk.launcher.display

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.state.LibraryMetadataStore
import dev.diptyk.launcher.state.StudioZone
import dev.diptyk.launcher.ui.BottomShelfView
import dev.diptyk.launcher.ui.ConsoleSwitcherView
import dev.diptyk.launcher.ui.LaptopAction
import dev.diptyk.launcher.ui.LaptopZoneView
import dev.diptyk.launcher.ui.TopStudioView

class BottomPresentation(
    outerContext: Context,
    display: Display,
    private val launcherState: LauncherState,
    private val onLaunchGame: (GameEntry) -> Unit = {},
    private val onSelectConsole: (String) -> Unit = {},
    private val onLaptopAction: (LaptopAction) -> Unit = {},
    private val metadataStore: LibraryMetadataStore? = null,
    private val onRescanLibrary: () -> Unit = {},
    val role: DisplaySurfaceRole = DisplaySurfaceRole.INTERACTION,
    private val onSelectZone: (StudioZone) -> Unit = { launcherState.selectZone(it) },
) : Presentation(outerContext, display) {

    var interactionHost: InteractionSurfaceHost? = null
        private set

    var studioView: TopStudioView? = null
        private set

    val shelfView: BottomShelfView?
        get() = interactionHost?.shelfView

    val consoleSwitcherView: ConsoleSwitcherView?
        get() = interactionHost?.consoleSwitcherView

    val laptopZoneView: LaptopZoneView?
        get() = interactionHost?.laptopZoneView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ui = launcherState.uiState.value
        when (role) {
            DisplaySurfaceRole.INTERACTION -> {
                val host = InteractionSurfaceHost(
                    context = context,
                    initialConsoleId = ui.activeConsoleId,
                    initialZone = ui.activeZone,
                    callbacks = InteractionCallbacks(
                        onLaunchGame = onLaunchGame,
                        onSelectConsole = onSelectConsole,
                        onLaptopAction = onLaptopAction,
                        metadataStore = metadataStore,
                        onRescanLibrary = onRescanLibrary,
                    ),
                )
                interactionHost = host
                studioView = null
                setContentView(host.rootView)
            }
            DisplaySurfaceRole.STUDIO -> {
                val studio = TopStudioView(context, onSelectZone)
                studioView = studio
                interactionHost = null
                setContentView(studio)
                studio.render(ui.activeConsoleId, ui.activeZone)
            }
        }
    }

    fun showZone(zone: StudioZone) {
        interactionHost?.showZone(zone)
        studioView?.render(launcherState.uiState.value.activeConsoleId, zone)
    }

    fun renderStudio(consoleId: String, zone: StudioZone) {
        studioView?.render(consoleId, zone)
    }

    override fun onStart() {
        super.onStart()
        interactionHost?.onStart()
        val ui = launcherState.uiState.value
        studioView?.render(ui.activeConsoleId, ui.activeZone)
    }

    override fun onStop() {
        interactionHost?.onStop()
        super.onStop()
    }

    override fun dismiss() {
        interactionHost?.onDestroy()
        interactionHost = null
        studioView = null
        super.dismiss()
    }
}
