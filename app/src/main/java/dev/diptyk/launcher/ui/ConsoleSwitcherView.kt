package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.SystemSpec
import dev.diptyk.launcher.library.TvStyle

object ConsoleGameFilter {
    fun filterByConsole(games: List<GameEntry>, consoleId: String): List<GameEntry> {
        val normalized = consoleId.trim().lowercase()
        return games.filter { it.systemId.folderName == normalized }
    }
}

/**
 * Pure minimalist dark typographic console switcher for Display 4 (1240x1080)
 * when the user focuses the TV / Console zone on Display 0.
 * Supports full Odin Controller D-Pad up/down + A navigation as well as touch.
 */
@SuppressLint("ViewConstructor")
class ConsoleSwitcherView(
    context: Context,
    private val onSelectConsole: (String) -> Unit,
) : FrameLayout(context) {

    val systems: List<SystemSpec> = SystemRegistry.all

    var focusedIndex: Int = 0
        private set

    var activeConsoleId: String = "gc"
        private set

    val focusedSystem: SystemSpec
        get() = systems[focusedIndex]

    private val gameCounts = mutableMapOf<SystemId, Int>()
    private val rowHolders = mutableListOf<RowHolder>()

    private val scrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val listContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(64, 48, 64, 96)
    }

    init {
        setBackgroundColor(Color.parseColor("#06070A"))

        val header = TextView(context).apply {
            text = "SYSTÈMES"
            setTextColor(Color.parseColor("#66FFFFFF"))
            textSize = 11f
            letterSpacing = 0.22f
            setPadding(16, 0, 16, 20)
        }
        listContainer.addView(header)

        systems.forEachIndexed { index, spec ->
            val holder = buildRow(index, spec)
            rowHolders.add(holder)
            listContainer.addView(holder.root)
        }

        scrollView.addView(listContainer)
        addView(scrollView)

        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#EE06070A")),
        )
        val footer = TextView(context).apply {
            text = "▲▼ Naviguer   ·   A Sélectionner   ·   R1 Étagère"
            setTextColor(Color.parseColor("#8AFFFFFF"))
            textSize = 11f
            gravity = Gravity.END
            background = footerBg
            setPadding(36, 42, 48, 24)
        }
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        refreshRows()
    }

    fun moveFocus(delta: Int) {
        if (systems.isEmpty()) return
        focusedIndex = Math.floorMod(focusedIndex + delta, systems.size)
        refreshRows()
        scrollFocusedIntoView()
    }

    fun confirmSelection() {
        val chosen = focusedSystem.id.folderName
        activeConsoleId = chosen
        refreshRows()
        onSelectConsole(chosen)
    }

    fun setActiveConsoleId(consoleId: String) {
        val normalized = consoleId.trim().lowercase()
        activeConsoleId = normalized
        val idx = systems.indexOfFirst { it.id.folderName == normalized }
        if (idx >= 0) {
            focusedIndex = idx
        }
        refreshRows()
        scrollFocusedIntoView()
    }

    fun setGameCounts(counts: Map<SystemId, Int>) {
        gameCounts.clear()
        gameCounts.putAll(counts)
        refreshRows()
    }

    fun gameCountFor(systemId: SystemId): Int = gameCounts[systemId] ?: 0

    private fun buildRow(index: Int, spec: SystemSpec): RowHolder {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = 8 }
            setOnClickListener {
                focusedIndex = index
                confirmSelection()
            }
        }

        val leftCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleView = TextView(context).apply {
            text = spec.displayName
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val subView = TextView(context).apply {
            text = spec.emulatorLabel
            textSize = 11f
        }

        leftCol.addView(titleView)
        leftCol.addView(subView)

        val countView = TextView(context).apply {
            textSize = 12f
            setPadding(0, 0, 20, 0)
        }

        val tagView = TextView(context).apply {
            text = if (spec.tvStyle == TvStyle.CRT) "CRT" else "OLED"
            textSize = 10f
            letterSpacing = 0.14f
            setPadding(16, 6, 16, 6)
        }

        root.addView(leftCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(countView, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        root.addView(tagView, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        return RowHolder(spec, root, titleView, subView, countView, tagView)
    }

    private fun refreshRows() {
        rowHolders.forEachIndexed { index, holder ->
            val isFocused = index == focusedIndex
            val isActive = holder.spec.id.folderName == activeConsoleId
            val count = gameCountFor(holder.spec.id)

            val bg = GradientDrawable().apply {
                cornerRadius = 14f
                setColor(
                    when {
                        isFocused -> Color.parseColor("#1AFFFFFF")
                        isActive -> Color.parseColor("#0DFFFFFF")
                        else -> Color.TRANSPARENT
                    },
                )
                if (isFocused) {
                    setStroke(2, Color.parseColor("#55FFFFFF"))
                } else if (isActive) {
                    setStroke(1, Color.parseColor("#26FFFFFF"))
                }
            }
            holder.root.background = bg

            holder.titleView.setTextColor(
                when {
                    isFocused || isActive -> Color.parseColor("#FAFAFA")
                    else -> Color.parseColor("#99FFFFFF")
                },
            )
            holder.subView.setTextColor(
                if (isFocused) Color.parseColor("#99FFFFFF") else Color.parseColor("#55FFFFFF"),
            )

            holder.countView.text = if (count > 0) "$count" else "—"
            holder.countView.setTextColor(
                if (count > 0) Color.parseColor("#CCFFFFFF") else Color.parseColor("#33FFFFFF"),
            )

            val isOled = holder.spec.tvStyle == TvStyle.OLED
            holder.tagView.setTextColor(
                if (isOled) Color.parseColor("#A5D6FF") else Color.parseColor("#F5C28B"),
            )
            holder.tagView.background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(
                    if (isOled) Color.parseColor("#1AA5D6FF") else Color.parseColor("#1AF5C28B"),
                )
            }
        }
    }

    private fun scrollFocusedIntoView() {
        val row = rowHolders.getOrNull(focusedIndex)?.root ?: return
        scrollView.post {
            val targetY = (row.top - (scrollView.height / 3)).coerceAtLeast(0)
            scrollView.smoothScrollTo(0, targetY)
        }
    }

    private data class RowHolder(
        val spec: SystemSpec,
        val root: LinearLayout,
        val titleView: TextView,
        val subView: TextView,
        val countView: TextView,
        val tagView: TextView,
    )
}
