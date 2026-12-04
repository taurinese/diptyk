package dev.diptyk.launcher.ui

import android.view.KeyEvent
import dev.diptyk.launcher.state.LauncherState

class ZoneInputHandler(private val launcherState: LauncherState) {

    fun onKeyDown(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                launcherState.cycleZone(-1)
                true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                launcherState.cycleZone(1)
                true
            }
            else -> false
        }
    }
}
