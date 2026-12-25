package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import dev.diptyk.launcher.wifidrop.TransferProgress
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import dev.diptyk.launcher.R
import dev.diptyk.launcher.state.LauncherLanguage

enum class LaptopAction(@StringRes val title: Int, @StringRes val subtitle: Int, @StringRes val badge: Int) {
    MOONLIGHT(R.string.moonlight_title, R.string.moonlight_description, R.string.moonlight_badge),
    OBTAINIUM(R.string.obtainium_title, R.string.obtainium_description, R.string.obtainium_badge),
    RESCAN_LIBRARY(R.string.rescan_title, R.string.rescan_description, R.string.rescan_badge),
    ANDROID_APPS(R.string.apps_title, R.string.apps_description, R.string.apps_badge),
    EMULATORS(R.string.emulators_title, R.string.emulators_description, R.string.emulators_badge),
    BACKUP(R.string.backup_title, R.string.backup_description, R.string.backup_badge),
    FEEDBACK(R.string.feedback_title, R.string.feedback_description, R.string.feedback_badge),
    LANGUAGE(R.string.language, R.string.language_description, R.string.language_badge),
    STORAGE(R.string.storage_title, R.string.storage_description, R.string.storage_badge),
    WIFI_DROP(R.string.wifi_title, R.string.wifi_description, R.string.toggle_off),
    HOME_LAUNCHER(R.string.launcher_title, R.string.launcher_description, R.string.launcher_badge),
    SWAP_SCREENS(R.string.swap_title, R.string.swap_description, R.string.toggle_off),
    RESUME(R.string.resume_title, R.string.resume_description, R.string.resume_badge),
    TRANSFER_HISTORY(R.string.history_title, R.string.history_description, R.string.history_badge),
    AUTO_UPDATE(R.string.update_title, R.string.update_description, R.string.update_badge),
}

/**
 * Minimalist dark Laptop Zone panel on Display 4 (1240x1080).
 * Displays live Wi-Fi Drop server status & LAN URL + monochrome 1-tap actions
 * for PC tools and launcher settings (touch + Odin Controller D-Pad).
 */
@SuppressLint("ViewConstructor")
class LaptopZoneView(
    context: Context,
    private val onAction: (LaptopAction) -> Unit = {},
) : FrameLayout(context) {

    private val localized = LauncherLanguage.wrap(context)
    private val strings = localized.resources
    private val statusStrip = ThorStatusStrip(context, localized)
    val actions: List<LaptopAction> = LaptopAction.entries

    var focusedIndex: Int = 0
        private set

    private val qr = android.widget.ImageView(context).apply {
        visibility = GONE
        contentDescription = strings.getString(R.string.wifi_qr)
    }
    private var swapScreensEnabled: Boolean = false
    private val rowHolders = mutableListOf<ActionRowHolder>()

    private val scrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val statusLabel = TextView(context).apply {
        text = strings.getString(R.string.wifi_inactive)
        setTextColor(Color.parseColor("#66FFFFFF"))
        textSize = 11f
        letterSpacing = 0.20f
    }

    private val urlView = TextView(context).apply {
        text = "http://—:8080"
        setTextColor(Color.parseColor("#FAFAFA"))
        textSize = 26f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, 12, 0, 8)
    }

    private val detailView = TextView(context).apply {
        text = strings.getString(R.string.wifi_hint)
        setTextColor(Color.parseColor("#8AFFFFFF"))
        textSize = 13f
    }

    private val progressView = TextView(context).apply {
        visibility = GONE
        setTextColor(Color.WHITE)
        textSize = 14f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private val lastTransferView = TextView(context).apply {
        text = strings.getString(R.string.wifi_waiting)
        setTextColor(Color.parseColor("#9CC7FF"))
        textSize = 12f
        setPadding(0, 14, 0, 0)
    }

    val actionsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 24, 0, 0)
    }

    init {
        setBackgroundColor(Color.parseColor("#06070A"))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(72, 44, 72, 96)
        }

        val dropCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
            background = GradientDrawable().apply {
                cornerRadius = 18f
                setColor(Color.parseColor("#0DFFFFFF"))
                setStroke(1, Color.parseColor("#24FFFFFF"))
            }
            addView(statusLabel)
            addView(urlView)
            addView(detailView)
            addView(progressView)
            addView(lastTransferView)
            addView(qr, LinearLayout.LayoutParams(196, 196))
        }

        val sectionLabel = TextView(context).apply {
            text = strings.getString(R.string.tools_title)
            setTextColor(Color.parseColor("#66FFFFFF"))
            textSize = 11f
            letterSpacing = 0.22f
            setPadding(8, 0, 8, 12)
        }
        actionsContainer.addView(sectionLabel)

        actions.forEachIndexed { index, action ->
            val holder = buildActionRow(index, action)
            rowHolders.add(holder)
            actionsContainer.addView(holder.root)
        }

        content.addView(statusStrip)
        content.addView(dropCard)
        content.addView(actionsContainer)
        scrollView.addView(content)
        addView(scrollView)

        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#EE06070A")),
        )
        val footer = TextView(context).apply {
            text = strings.getString(R.string.tools_footer)
            setTextColor(Color.parseColor("#66FFFFFF"))
            textSize = 11f
            gravity = Gravity.END
            background = footerBg
            setPadding(36, 36, 48, 22)
        }
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        refreshActionRows()
    }

    fun moveFocus(delta: Int) {
        if (actions.isEmpty()) return
        focusedIndex = Math.floorMod(focusedIndex + delta, actions.size)
        refreshActionRows()
        scrollFocusedIntoView()
    }

    fun confirmAction() {
        actions.getOrNull(focusedIndex)?.let(onAction)
    }

    fun setServerState(running: Boolean, ipv4: String?, port: Int, code: String = "") {
        rowHolders.first { it.action == LaptopAction.WIFI_DROP }.badgeView.text = if (running) strings.getString(R.string.toggle_on) else strings.getString(R.string.toggle_off)
        qr.visibility = GONE
        qr.setImageBitmap(null)
        detailView.text = if (running) strings.getString(R.string.wifi_pair, code) else strings.getString(R.string.wifi_hint)
        if (running) {
            scrollView.scrollTo(0, 0)
            if (ipv4 != null && code.isNotEmpty()) {
                val size = 196
                val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                    "http://$ipv4:$port/#$code", com.google.zxing.BarcodeFormat.QR_CODE, size, size)
                val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) Color.BLACK else Color.WHITE }
                qr.setImageBitmap(android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888))
                qr.visibility = VISIBLE
            }
            statusLabel.text = strings.getString(R.string.wifi_active)
            statusLabel.setTextColor(Color.parseColor("#7CE8A4"))
            urlView.text = if (ipv4 != null) "http://$ipv4:$port" else "http://<ip-thor>:$port"
        } else {
            setProgress(null)
            statusLabel.text = strings.getString(R.string.wifi_inactive)
            statusLabel.setTextColor(Color.parseColor("#66FFFFFF"))
            urlView.text = "http://—:$port"
        }
    }

    internal fun setProgress(progress: TransferProgress?) {
        progressView.text = progress?.let { strings.getString(R.string.wifi_progress, it.percent, it.filename) }
        progressView.visibility = if (progress == null) GONE else VISIBLE
    }

    fun setLastTransfer(message: String) {
        lastTransferView.text = message
        statusStrip.refreshStorage()
    }

    fun setSwapScreensState(enabled: Boolean) {
        swapScreensEnabled = enabled
        refreshActionRows()
    }

    private fun buildActionRow(index: Int, action: LaptopAction): ActionRowHolder {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 16, 24, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = 8 }
            setOnClickListener {
                focusedIndex = index
                refreshActionRows()
                onAction(action)
            }
        }

        val leftCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleView = TextView(context).apply {
            text = strings.getString(action.title)
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val subView = TextView(context).apply {
            text = strings.getString(action.subtitle)
            textSize = 11f
        }

        leftCol.addView(titleView)
        leftCol.addView(subView)

        val badgeView = TextView(context).apply {
            text = strings.getString(action.badge)
            textSize = 10f
            letterSpacing = 0.14f
            setPadding(16, 6, 16, 6)
        }

        root.addView(leftCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(badgeView, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        return ActionRowHolder(action, root, titleView, subView, badgeView)
    }

    private fun refreshActionRows() {
        rowHolders.forEachIndexed { index, holder ->
            val focused = index == focusedIndex
            holder.root.background = GradientDrawable().apply {
                cornerRadius = 14f
                setColor(if (focused) Color.parseColor("#1AFFFFFF") else Color.parseColor("#08FFFFFF"))
                setStroke(
                    if (focused) 2 else 1,
                    if (focused) Color.parseColor("#55FFFFFF") else Color.parseColor("#18FFFFFF"),
                )
            }
            holder.titleView.setTextColor(
                if (focused) Color.parseColor("#FAFAFA") else Color.parseColor("#B3FFFFFF"),
            )
            holder.subView.setTextColor(
                if (focused) Color.parseColor("#99FFFFFF") else Color.parseColor("#55FFFFFF"),
            )
            if (holder.action == LaptopAction.SWAP_SCREENS) {
                holder.badgeView.text = if (swapScreensEnabled) strings.getString(R.string.toggle_on) else strings.getString(R.string.toggle_off)
            }
            holder.badgeView.setTextColor(
                if (focused) Color.parseColor("#FAFAFA") else Color.parseColor("#8AFFFFFF"),
            )
            holder.badgeView.background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(if (focused) Color.parseColor("#26FFFFFF") else Color.parseColor("#12FFFFFF"))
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

    private data class ActionRowHolder(
        val action: LaptopAction,
        val root: LinearLayout,
        val titleView: TextView,
        val subView: TextView,
        val badgeView: TextView,
    )
}
