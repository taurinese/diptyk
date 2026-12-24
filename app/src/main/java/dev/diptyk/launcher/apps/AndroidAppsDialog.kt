package dev.diptyk.launcher.apps

import dev.diptyk.launcher.R
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Standalone Android app drawer dialog.
 * Shows all installed launcher apps (MAIN + LAUNCHER), omitting the host app.
 * Supports DPAD A/B navigation, touch, search, game filter, and a settings shortcut.
 *
 * Usage:
 *   AndroidAppsDialog(context).show()
 */
class AndroidAppsDialog(private val context: Context) {

    private var dialog: Dialog? = null
    private var searchQuery = ""
    private var gamesOnly = false
    private var allApps: List<AndroidAppInfo> = emptyList()
    private var focusedIndex = 0

    private lateinit var appsContainer: LinearLayout
    private lateinit var searchEditText: EditText
    private lateinit var gamesFilterButton: Button
    private lateinit var statusText: TextView

    fun show() {
        allApps = AndroidAppsQuery.queryLauncherApps(context)

        dialog = Dialog(context).apply {
            setContentView(buildContentView())
            setCancelable(true)
            setOnKeyListener { _, code, event ->
                event.action == KeyEvent.ACTION_DOWN && this@AndroidAppsDialog.onKeyDown(code)
            }
            window?.apply {
                setBackgroundDrawable(GradientDrawable().apply {
                    cornerRadius = 24f
                    setColor(Color.parseColor("#1A1A2E"))
                })
                setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (context.resources.displayMetrics.heightPixels * 0.88).toInt()
                )
            }
        }
        dialog?.show()
        refreshAppList()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun isShowing(): Boolean = dialog?.isShowing == true


    fun setSearchQuery(query: String) {
        searchQuery = query
        if (::searchEditText.isInitialized) {
            searchEditText.setText(query)
        }
        refreshAppList()
    }

    fun getSearchQuery(): String = searchQuery

    fun setGamesOnly(value: Boolean) {
        gamesOnly = value
        if (::gamesFilterButton.isInitialized) {
            gamesFilterButton.text = if (value) context.getString(R.string.games_only) else context.getString(R.string.all_apps)
        }
        refreshAppList()
    }

    fun isGamesOnly(): Boolean = gamesOnly

    fun getVisibleAppsCount(): Int = currentVisibleApps().size

    fun onKeyDown(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                launchFocusedApp()
                true
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                dismiss()
                true
            }
            KeyEvent.KEYCODE_BUTTON_X -> { setGamesOnly(!gamesOnly); true }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                searchEditText.requestFocus()
                context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .showSoftInput(searchEditText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                true
            }
            KeyEvent.KEYCODE_BUTTON_START -> { openSettings(); true }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                moveFocus(1)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                moveFocus(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveFocus(1)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveFocus(-1)
                true
            }
            else -> false
        }
    }

    // --- Static helpers ---

    companion object {
        fun buildSettingsIntent(): Intent {
            return Intent(Settings.ACTION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        fun buildLaunchIntent(packageName: String): Intent {
            return Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    // --- Internal ---

    private fun buildContentView(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
            background = GradientDrawable().apply {
                cornerRadius = 24f
                setColor(Color.parseColor("#101218"))
            }
        }

        // Title
        val title = TextView(context).apply {
            text = context.getString(R.string.apps_help)
            textSize = 20f
            setTextColor(Color.parseColor("#FAFAFA"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }
        root.addView(title)

        // Search bar
        searchEditText = EditText(context).apply {
            hint = context.getString(R.string.apps_search)
            setTextColor(Color.parseColor("#FAFAFA"))
            setHintTextColor(Color.parseColor("#66FFFFFF"))
            textSize = 14f
            background = GradientDrawable().apply {
                cornerRadius = 12f
                setColor(Color.parseColor("#1B1E26"))
            }
            setPadding(16, 12, 16, 12)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    refreshAppList()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(searchEditText)

        // Game filter toggle
        gamesFilterButton = Button(context).apply {
            text = context.getString(R.string.all_apps)
            textSize = 12f
            setTextColor(Color.parseColor("#FAFAFA"))
            background = GradientDrawable().apply {
                cornerRadius = 12f
                setColor(Color.parseColor("#1B1E26"))
            }
            setOnClickListener {
                setGamesOnly(!gamesOnly)
            }
        }
        val filterLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = 12
        }
        root.addView(gamesFilterButton, filterLp)

        // Apps list (scrollable)
        appsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scrollView = ScrollView(context).apply {
            addView(appsContainer)
        }
        val scrollLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply {
            topMargin = 12
        }
        root.addView(scrollView, scrollLp)

        // Status text
        statusText = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#99FFFFFF"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }
        root.addView(statusText)

        // Settings shortcut
        val settingsButton = Button(context).apply {
            text = context.getString(R.string.android_settings)
            textSize = 12f
            setTextColor(Color.parseColor("#7FB8FF"))
            background = GradientDrawable().apply {
                cornerRadius = 12f
                setColor(Color.parseColor("#1A2A4A"))
            }
            setOnClickListener { openSettings() }
        }
        val settingsLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = 12
        }
        root.addView(settingsButton, settingsLp)

        return root
    }

    private fun currentVisibleApps(): List<AndroidAppInfo> {
        var apps = allApps
        apps = AndroidAppsFilter.filterBySearch(apps, searchQuery)
        apps = AndroidAppsFilter.filterByGameMode(apps, gamesOnly)
        return apps
    }

    private fun refreshAppList() {
        if (!::appsContainer.isInitialized) return
        appsContainer.removeAllViews()

        val visible = currentVisibleApps()
        focusedIndex = 0

        if (visible.isEmpty()) {
            val empty = TextView(context).apply {
                text = if (gamesOnly) context.getString(R.string.no_games) else context.getString(R.string.no_apps)
                textSize = 14f
                setTextColor(Color.parseColor("#66FFFFFF"))
                gravity = Gravity.CENTER
                setPadding(0, 32, 0, 32)
            }
            appsContainer.addView(empty)
            statusText.text = context.getString(R.string.apps_count, 0)
            return
        }

        visible.forEach { app ->
            val itemView = TextView(context).apply {
                text = buildString {
                    append(app.label)
                    if (app.isGame) append(context.getString(R.string.game_badge))
                }
                textSize = 14f
                setTextColor(Color.parseColor("#FAFAFA"))
                setPadding(16, 12, 16, 12)
                background = GradientDrawable().apply {
                    cornerRadius = 8f
                    setColor(Color.parseColor("#1B1E26"))
                }
                tag = app
                setOnClickListener {
                    launchApp(app)
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 4
            }
            appsContainer.addView(itemView, lp)
        }

        statusText.text = context.getString(R.string.apps_count, visible.size)
        updateFocusHighlight()
    }

    private fun moveFocus(delta: Int) {
        val visible = currentVisibleApps()
        if (visible.isEmpty()) return
        focusedIndex = (focusedIndex + delta + visible.size) % visible.size
        updateFocusHighlight()
        appsContainer.getChildAt(focusedIndex)?.let { row ->
            row.requestRectangleOnScreen(android.graphics.Rect(0, 0, row.width, row.height))
        }
    }

    private fun updateFocusHighlight() {
        if (!::appsContainer.isInitialized) return
        val visible = currentVisibleApps()
        for (i in 0 until appsContainer.childCount) {
            val child = appsContainer.getChildAt(i) as? TextView ?: continue
            val isFocused = i == focusedIndex && visible.isNotEmpty()
            child.setTextColor(
                if (isFocused) Color.parseColor("#7FB8FF") else Color.parseColor("#FAFAFA")
            )
            child.background = GradientDrawable().apply {
                cornerRadius = 8f
                setColor(
                    if (isFocused) Color.parseColor("#303844") else Color.parseColor("#1B1E26")
                )
            }
        }
    }

    private fun launchFocusedApp() {
        val visible = currentVisibleApps()
        if (visible.isEmpty()) return
        val app = visible.getOrNull(focusedIndex) ?: return
        launchApp(app)
    }

    private fun openSettings() {
        runCatching { context.startActivity(buildSettingsIntent()) }.onFailure {
            Toast.makeText(context, context.getString(R.string.settings_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchApp(app: AndroidAppInfo) {
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                ?: buildLaunchIntent(app.packageName)
            context.startActivity(intent)
            dismiss()
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.app_not_installed, app.label), Toast.LENGTH_SHORT).show()
        }
    }
}
