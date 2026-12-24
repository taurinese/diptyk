package dev.diptyk.launcher.state

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import dev.diptyk.launcher.R
import java.util.Locale

/** Local override shared by the activity and the separate presentation context. */
enum class LauncherLanguage(private val tag: String) {
    SYSTEM(""), FRENCH("fr"), ENGLISH("en");

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
    }

    companion object {
        private const val PREFS = "launcher_language"
        private const val KEY = "locale"

        fun current(context: Context): LauncherLanguage {
            val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "")
            return entries.firstOrNull { it.tag == tag } ?: SYSTEM
        }

        fun wrap(base: Context): Context {
            val language = current(base)
            if (language == SYSTEM) return base
            val configuration = Configuration().apply { setLocale(Locale.forLanguageTag(language.tag)) }
            return base.createConfigurationContext(configuration)
        }

        fun showPicker(activity: Activity) {
            val selected = current(activity)
            val labels = arrayOf(activity.getString(R.string.language_system), "Français", "English")
            fun select(dialog: AlertDialog, position: Int) {
                val language = entries.getOrNull(position) ?: return
                dialog.dismiss()
                if (language == selected) return
                language.save(activity)
                activity.recreate()
            }
            AlertDialog.Builder(activity)
                .setTitle(R.string.language)
                .setSingleChoiceItems(labels, selected.ordinal) { dialog, index -> select(dialog as AlertDialog, index) }
                .setNegativeButton(android.R.string.cancel, null)
                .setOnKeyListener { dialog, key, event ->
                    if (event.action != KeyEvent.ACTION_DOWN) false else when (key) {
                        KeyEvent.KEYCODE_BUTTON_B -> { dialog.dismiss(); true }
                        KeyEvent.KEYCODE_BUTTON_A -> {
                            val picker = dialog as AlertDialog
                            if (picker.listView.hasFocus()) select(picker, picker.listView.selectedItemPosition)
                            else picker.currentFocus?.performClick()
                            true
                        }
                        else -> false
                    }
                }.show()
        }
    }
}
