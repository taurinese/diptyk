package dev.diptyk.launcher.display

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LauncherState
import dev.diptyk.launcher.ui.BottomShelfView
import java.io.File

class BottomPresentation(
    outerContext: Context,
    display: Display,
    private val launcherState: LauncherState,
    private val onLaunchGame: (GameEntry) -> Unit = {},
) : Presentation(outerContext, display) {

    var shelfView: BottomShelfView? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cacheDir = File(context.cacheDir, "covers")
        val view = BottomShelfView(context, CoverCache(cacheDir), onLaunchGame)
        shelfView = view
        setContentView(view)
    }

    override fun onStart() {
        super.onStart()
        shelfView?.onStartRendering()
    }

    override fun onStop() {
        shelfView?.onStopRendering()
        super.onStop()
    }

    override fun dismiss() {
        shelfView?.onDestroyRendering()
        super.dismiss()
    }
}
