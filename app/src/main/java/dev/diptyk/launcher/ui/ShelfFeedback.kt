package dev.diptyk.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import dev.diptyk.launcher.R
import dev.diptyk.launcher.state.LauncherSettings

/** One short local click, loaded only when enabled. Android controls system haptic policy. */
internal class ShelfFeedback(private val context: Context) {
    private val prefs = context.getSharedPreferences(LauncherSettings.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
    private var pool: SoundPool? = null
    private var sample = 0
    private var last = -75L

    var sound: Boolean
        get() = prefs.getBoolean("shelf_sound", false)
        set(value) {
            prefs.edit().putBoolean("shelf_sound", value).apply()
            if (value) prepare() else close()
        }

    var haptics: Boolean
        get() = prefs.getBoolean("shelf_haptics", false)
        set(value) { prefs.edit().putBoolean("shelf_haptics", value).apply() }

    fun prepare() {
        if (!sound || pool != null) return
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val player = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build()
            pool = player
            player.setOnLoadCompleteListener { source, id, result ->
                if (source === pool && result == 0) sample = id
            }
            player.load(context, R.raw.shelf_click, 1)
        } catch (_: RuntimeException) {
            close()
        }
    }

    fun selected(view: View) = notifyChange(SystemClock.uptimeMillis(), {
        if (sample != 0) pool?.play(sample, 0.3f, 0.3f, 1, 0, 1f)
    }, {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    })

    internal fun notifyChange(now: Long, click: () -> Unit, vibrate: () -> Unit) {
        if (now - last < 75 || (!sound && !haptics)) return
        last = now
        if (sound) click()
        if (haptics) vibrate()
    }

    fun show(activity: Activity) {
        val options = arrayOf(context.getString(R.string.feedback_sound), context.getString(R.string.feedback_haptic))
        AlertDialog.Builder(activity).setTitle(R.string.feedback_title)
            .setMultiChoiceItems(options, booleanArrayOf(sound, haptics)) { _, which, checked ->
                if (which == 0) sound = checked else haptics = checked
            }
            .setPositiveButton(android.R.string.ok, null)
            .setOnKeyListener { dialog, code, event ->
                if (event.action != KeyEvent.ACTION_DOWN) false else when (code) {
                    KeyEvent.KEYCODE_BUTTON_B -> { dialog.dismiss(); true }
                    KeyEvent.KEYCODE_BUTTON_A -> {
                        val list = (dialog as AlertDialog).listView
                        if (list.hasFocus() && list.selectedItemPosition in options.indices) {
                            list.performItemClick(list.selectedView, list.selectedItemPosition, list.selectedItemId)
                        } else dialog.currentFocus?.performClick()
                        true
                    }
                    else -> false
                }
            }.show()
    }

    fun close() {
        val current = pool
        pool = null
        sample = 0
        current?.release()
    }
}
