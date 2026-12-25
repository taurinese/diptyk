package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.GameMetadataStore
import dev.diptyk.launcher.state.LauncherLanguage

/** A child of the interaction surface so even the Presentation owns its own detail view. */
@SuppressLint("ViewConstructor")
internal class InspectionDetails(context: Context, game: GameEntry, private val close: () -> Unit) :
    LinearLayout(context) {
    private val scroll = ScrollView(context)
    private val strings = LauncherLanguage.wrap(context).resources

    init {
        orientation = VERTICAL
        isClickable = true
        setBackgroundColor(0xF006070A.toInt())
        val inset = (24 * resources.displayMetrics.density).toInt()
        setPadding(inset, inset, inset, inset)
        val info = GameMetadataStore(context).load(game.id)
        val summary = listOfNotNull(info?.year?.toString(), info?.genre, info?.region)
            .filter { it.isNotBlank() }.joinToString("  ·  ")
        val body = buildList {
            if (summary.isNotEmpty()) add(summary)
            info?.developer?.takeIf(String::isNotBlank)?.let { add(strings.getString(R.string.details_studio, it)) }
            info?.publisher?.takeIf(String::isNotBlank)?.let { add(strings.getString(R.string.details_publisher, it)) }
            info?.players?.takeIf(String::isNotBlank)?.let { add(strings.getString(R.string.details_players, it)) }
            info?.description?.takeIf(String::isNotBlank)?.let { add("\n$it") }
        }.joinToString("\n").ifBlank { strings.getString(R.string.details_empty) }
        val content = LinearLayout(context).apply { orientation = VERTICAL }
        content.addView(TextView(context).apply {
            text = game.title
            textSize = 21f
            setTextColor(Color.WHITE)
            isAccessibilityHeading = true
            setPadding(0, 0, 0, inset / 2)
        })
        content.addView(TextView(context).apply {
            text = body
            textSize = 16f
            setLineSpacing(0f, 1.25f)
            setTextColor(0xFFE6E6E6.toInt())
        })
        scroll.addView(content)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(Button(context).apply {
            text = strings.getString(R.string.details_close)
            contentDescription = text
            setOnClickListener { close() }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
    }

    fun handle(key: Int, repeat: Int): Boolean {
        when (key) {
            KeyEvent.KEYCODE_DPAD_UP -> scroll.pageScroll(FOCUS_UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> scroll.pageScroll(FOCUS_DOWN)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_CENTER -> if (repeat == 0) close()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> Unit
            else -> return KeyEvent.isGamepadButton(key)
        }
        return true
    }
}
