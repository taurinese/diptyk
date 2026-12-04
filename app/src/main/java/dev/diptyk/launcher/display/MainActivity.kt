package dev.diptyk.launcher.display

import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.diptyk.launcher.state.LauncherState

class MainActivity : AppCompatActivity() {

    val launcherState = LauncherState()

    private lateinit var displayManager: DisplayManager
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
            // No-op for v0.1 walking skeleton
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#06070A"))
        }
        val title = TextView(this).apply {
            text = "dip/tyk"
            textSize = 24f
            setTextColor(Color.parseColor("#FAFAFA"))
            gravity = Gravity.CENTER
        }
        root.addView(
            title,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        attachSecondaryDisplayIfAvailable()
    }

    override fun onStop() {
        displayManager.unregisterDisplayListener(displayListener)
        detachSecondaryDisplay()
        super.onStop()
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
