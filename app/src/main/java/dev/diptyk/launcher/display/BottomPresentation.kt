package dev.diptyk.launcher.display

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import dev.diptyk.launcher.state.LauncherState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BottomPresentation(
    outerContext: Context,
    display: Display,
    private val launcherState: LauncherState,
) : Presentation(outerContext, display) {

    private var scope: CoroutineScope? = null
    private lateinit var statusLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#06070A"))
        }

        statusLabel = TextView(context).apply {
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 14f
            gravity = Gravity.CENTER
            text = "dip/tyk · display ${display.displayId}"
        }
        root.addView(
            statusLabel,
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
        val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = uiScope
        uiScope.launch {
            launcherState.uiState.collect { ui ->
                statusLabel.text = "dip/tyk · ${ui.activeZone.name.lowercase()} · ${ui.activeConsoleId}"
            }
        }
    }

    override fun onStop() {
        scope?.cancel()
        scope = null
        super.onStop()
    }
}
