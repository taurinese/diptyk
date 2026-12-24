package dev.diptyk.launcher.ui

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.sign

/** Rate-limit by time rather than by the controller's motion sample rate. */
internal class ShelfInput(private val current: () -> BottomShelfView?) {
    private val handler = Handler(Looper.getMainLooper())
    private var target: BottomShelfView? = null
    private var inspecting = false
    private var x = 0f
    private var y = 0f
    private var repeats = 0
    private val tick = Runnable { advance() }

    fun stop() {
        handler.removeCallbacks(tick)
        target = null
        repeats = 0
    }

    fun motion(event: MotionEvent): Boolean {
        val shelf = current() ?: return false
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            stop()
            return true
        }
        if (event.actionMasked != MotionEvent.ACTION_MOVE) return false
        val inspect = shelf.controller.isInspecting
        val horizontal = event.getAxisValue(MotionEvent.AXIS_X).deadZone()
        val vertical = if (inspect) event.getAxisValue(MotionEvent.AXIS_Y).deadZone() else 0f
        val restart = target !== shelf || inspect != inspecting || (!inspect && x.sign != horizontal.sign)
        x = horizontal
        y = vertical
        if (x == 0f && y == 0f) {
            stop()
        } else if (restart) {
            stop()
            target = shelf
            inspecting = inspect
            advance()
        }
        return true
    }

    private fun advance() {
        val shelf = target ?: return
        if (current() !== shelf || shelf.controller.isInspecting != inspecting) return stop()
        if (inspecting) {
            shelf.controller.rotateInspection(x * 6f, y * 6f)
            handler.postDelayed(tick, 16L)
        } else {
            shelf.step(x.sign.toInt() * stride(shelf, repeats))
            handler.postDelayed(tick, if (repeats++ == 0) 300L else 80L)
        }
    }

    fun key(shelf: BottomShelfView, code: Int, repeat: Int): Boolean {
        val dx = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            else -> 0
        }
        val dy = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            else -> 0
        }
        if (dx == 0 && (dy == 0 || !shelf.controller.isInspecting)) return false
        stop()
        if (shelf.controller.isInspecting) shelf.controller.rotateInspection(dx * 14f, dy * 12f)
        else shelf.step(dx * stride(shelf, repeat))
        return true
    }

    private fun stride(shelf: BottomShelfView, repeat: Int) = when {
        shelf.controller.games.size < 100 -> 1
        repeat >= 15 -> 15
        repeat >= 5 -> 5
        else -> 1
    }

    private fun Float.deadZone() = if (abs(this) >= 0.4f) coerceIn(-1f, 1f) else 0f
}
