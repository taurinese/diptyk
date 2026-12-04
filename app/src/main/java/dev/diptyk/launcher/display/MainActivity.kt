package dev.diptyk.launcher.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.ui.TopStudioView
import dev.diptyk.launcher.ui.ZoneInputHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    val launcherState = LauncherState()
    private val zoneInputHandler = ZoneInputHandler(launcherState)

    private lateinit var displayManager: DisplayManager
    private lateinit var topStudioView: TopStudioView
    private var uiScope: CoroutineScope? = null
    private var bottomPresentation: BottomPresentation? = null
    private var attachedDisplayId: Int? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            attachSecondaryDisplayIfAvailable()
        }

        override fun onDisplayRemoved(displayId: Int) {
            handleDisplayRemoved(displayId)
        }

        override fun onDisplayChanged(displayId: Int) {
            // No-op for v0.1
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        topStudioView = TopStudioView(this) { zone ->
            launcherState.selectZone(zone)
        }
        setContentView(topStudioView)
    }

    override fun onStart() {
        super.onStart()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = scope
        scope.launch {
            launcherState.uiState.collect { ui ->
                topStudioView.render(ui.activeConsoleId, ui.activeZone)
            }
        }
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        attachSecondaryDisplayIfAvailable()
    }

    override fun onStop() {
        uiScope?.cancel()
        uiScope = null
        displayManager.unregisterDisplayListener(displayListener)
        detachSecondaryDisplay()
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (zoneInputHandler.onKeyDown(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }

    internal fun attachSecondaryDisplayIfAvailable() {
        val secondary = SecondaryDisplaySelector.findSecondaryDisplay(displayManager)
        if (secondary == null) {
            detachSecondaryDisplay()
            return
        }
        if (attachedDisplayId == secondary.displayId && bottomPresentation?.isShowing == true) {
            return
        }
        detachSecondaryDisplay()
        runCatching {
            val presentation = BottomPresentation(this, secondary, launcherState)
            presentation.show()
            bottomPresentation = presentation
            attachedDisplayId = secondary.displayId
            launcherState.setSecondaryDisplayConnected(true)
        }.onFailure {
            detachSecondaryDisplay()
        }
    }

    internal fun handleDisplayRemoved(displayId: Int) {
        if (attachedDisplayId == displayId || bottomPresentation == null) {
            detachSecondaryDisplay()
        }
    }

    private fun detachSecondaryDisplay() {
        runCatching { bottomPresentation?.dismiss() }
        bottomPresentation = null
        attachedDisplayId = null
        launcherState.setSecondaryDisplayConnected(false)
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
