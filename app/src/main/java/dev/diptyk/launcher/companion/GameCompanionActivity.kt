package dev.diptyk.launcher.companion

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.diptyk.launcher.state.LauncherLanguage

/**
 * Private journal surface shown on the built-in second panel while a game runs on display 0.
 *
 * Own task, not exported, never in recents, non-focusable so controller input stays on the game,
 * touch only, dark and readable, and `FLAG_SECURE` so the note cannot be captured. The note itself
 * is never passed in the Intent: the Intent carries only this launch's opaque [EXTRA_LAUNCH_NONCE]
 * and the text comes from [CompanionSession], which is why a surface delivered late for a
 * cancelled, replaced or restarted launch shows nothing at all.
 *
 * Later companion kinds (guides, mirrored Android apps) add their own surface next to [surfaceFor].
 */
class GameCompanionActivity : Activity(), CompanionCloser {

    private var launch: CompanionLaunch? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = handleCompanionDisplayEvent(displayId)
        override fun onDisplayRemoved(displayId: Int) = handleCompanionDisplayEvent(displayId)
        override fun onDisplayChanged(displayId: Int) = handleCompanionDisplayEvent(displayId)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LauncherLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        makeWindowPrivate()
        val nonce = intent?.getStringExtra(EXTRA_LAUNCH_NONCE)
        if (nonce == null || hostingDisplayId() != CompanionPolicy.COMPANION_DISPLAY_ID) {
            finish()
            return
        }
        val claimed = CompanionSession.shared().claim(nonce, this) ?: run {
            // Stale delivery: the launch it belonged to is gone. Never touch the current one.
            finish()
            return
        }
        launch = claimed
        setContentView(surfaceFor(claimed.note))
    }

    override fun onResume() {
        super.onResume()
        if (launch != null) {
            getSystemService(DisplayManager::class.java)
                ?.registerDisplayListener(displayListener, null)
            verifyCompanionDisplay()
        }
    }

    override fun onPause() {
        getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
        super.onPause()
    }

    override fun onDestroy() {
        CompanionSession.shared().release(launch)
        launch = null
        super.onDestroy()
    }

    /** Closes this surface without ever clearing a launch that replaced it. */
    override fun closeCompanion() {
        val current = launch
        launch = null
        CompanionSession.shared().release(current)
        if (!isFinishing && !isDestroyed) finish()
    }

    internal fun currentLaunch(): CompanionLaunch? = launch

    /**
     * Any display event re-checks where this window actually lives: the companion is closed when
     * its panel vanished, and also when it was moved away while display 4 still exists.
     */
    @Suppress("UNUSED_PARAMETER")
    internal fun handleCompanionDisplayEvent(displayId: Int) {
        verifyCompanionDisplay()
    }

    private fun verifyCompanionDisplay() {
        if (launch == null) return
        if (hostingDisplayId() != CompanionPolicy.COMPANION_DISPLAY_ID) closeCompanion()
    }

    private fun hostingDisplayId(): Int? = displayProbe(this)

    private fun makeWindowPrivate() {
        window.setBackgroundDrawable(ColorDrawable(SURFACE_COLOR))
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SECURE,
        )
    }

    private fun surfaceFor(note: CompanionNote): View {
        val french = resources.configuration.locales[0].language == "fr"
        val surface = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(SURFACE_COLOR)
            setPadding(dp(28), dp(20), dp(28), dp(16))
            isFocusable = false
            isFocusableInTouchMode = false
        }
        surface.addView(
            TextView(this).apply {
                id = android.R.id.title
                text = note.title
                setTextColor(TITLE_COLOR)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                maxLines = 2
                isFocusable = false
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        val body = TextView(this).apply {
            id = android.R.id.text1
            text = note.body
            setTextColor(BODY_COLOR)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(12), 0, dp(12))
            isFocusable = false
        }
        surface.addView(
            ScrollView(this).apply {
                isVerticalScrollBarEnabled = true
                isFocusable = false
                isFocusableInTouchMode = false
                addView(
                    body,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )
        val closeLabel = if (french) "Fermer" else "Close"
        surface.addView(
            Button(this).apply {
                id = android.R.id.button1
                text = closeLabel
                setTextColor(TITLE_COLOR)
                setBackgroundColor(BUTTON_COLOR)
                isAllCaps = false
                setOnClickListener { closeCompanion() }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.END },
        )
        return surface
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        /** The only data this private activity accepts: this launch's opaque random nonce. */
        internal const val EXTRA_LAUNCH_NONCE = "dev.diptyk.launcher.companion.LAUNCH_NONCE"

        private const val SURFACE_COLOR = 0xFF101218.toInt()
        private const val TITLE_COLOR = 0xFFF2F5F9.toInt()
        private const val BODY_COLOR = 0xFFE4EAF2.toInt()
        private const val BUTTON_COLOR = 0xFF1F2A38.toInt()

        /**
         * Display actually hosting this window, or null when it is gone. Production reads the real
         * window display; tests replace it to simulate the second panel and its removal.
         */
        internal var displayProbe: (Activity) -> Int? = { activity ->
            val id = activity.windowDisplayId()
            val display = id?.let { activity.getSystemService(DisplayManager::class.java)?.getDisplay(it) }
            if (display?.isValid == true) id else null
        }

        internal fun launchIntent(context: Context, nonce: String): Intent =
            Intent(context, GameCompanionActivity::class.java)
                .addFlags(
                    // MULTIPLE_TASK: a finishing or delayed task is never brought forward in place
                    // of this launch; the nonce still decides whether a surface may render.
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
                .putExtra(EXTRA_LAUNCH_NONCE, nonce)

        internal fun launchOptions(displayId: Int): Bundle =
            android.app.ActivityOptions.makeBasic().setLaunchDisplayId(displayId).toBundle()
    }
}
