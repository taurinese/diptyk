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

enum class LaptopAction(val title: String, val subtitle: String, val badge: String) {
    MOONLIGHT("Moonlight", "PC Streaming · Sunshine / Artemis", "STREAM"),
    OBTAINIUM("Obtainium", "Mises à jour des émulateurs", "MAJ"),
    RESCAN_LIBRARY("Rescanner la bibliothèque", "Actualiser les dossiers de jeux", "SYNC"),
    ANDROID_APPS("Applications Android", "Jeux installés et paramètres système", "APPS"),
    EMULATORS("Émulateurs", "Choisir par console ou par jeu", "CORE"),
    BACKUP("Sauvegarde", "Exporter ou restaurer les réglages et la bibliothèque", "JSON"),
    STORAGE("Dossiers de jeux", "Stockage interne, microSD et autorisations", "ROM"),
    WIFI_DROP("Wi-Fi Drop", "Démarrer ou arrêter le transfert sur un réseau de confiance", "OFF"),
    HOME_LAUNCHER("Accueil par défaut", "Définir dip/tyk comme launcher Android", "HOME"),
    SWAP_SCREENS("Inverser Haut ↔ Bas", "Préférence d'inversion des deux écrans", "OFF"),
    AUTO_UPDATE("Auto-Update dip/tyk", "Vérifier GitHub Releases et installer", "UPDATE"),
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

    val actions: List<LaptopAction> = LaptopAction.entries

    var focusedIndex: Int = 0
        private set

    private val qr = android.widget.ImageView(context).apply {
        visibility = GONE
        contentDescription = "Wi-Fi Drop QR"
    }
    private var swapScreensEnabled: Boolean = false
    private val rowHolders = mutableListOf<ActionRowHolder>()

    private val scrollView = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val statusLabel = TextView(context).apply {
        text = "○ WI-FI DROP · INACTIF"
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
        text = "Active Wi-Fi Drop dans les outils pour recevoir des fichiers."
        setTextColor(Color.parseColor("#8AFFFFFF"))
        textSize = 13f
    }

    private val lastTransferView = TextView(context).apply {
        text = "En attente de transfert…"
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
            addView(lastTransferView)
            addView(qr, LinearLayout.LayoutParams(196, 196))
        }

        val sectionLabel = TextView(context).apply {
            text = "OUTILS PC & PARAMÈTRES"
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

        content.addView(dropCard)
        content.addView(actionsContainer)
        scrollView.addView(content)
        addView(scrollView)

        val footerBg = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#EE06070A")),
        )
        val footer = TextView(context).apply {
            text = "▲▼ Choisir   ·   A Ouvrir   ·   L1 Étagère"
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
        rowHolders.first { it.action == LaptopAction.WIFI_DROP }.badgeView.text = if (running) "ON" else "OFF"
        qr.visibility = GONE
        qr.setImageBitmap(null)
        detailView.text = if (running) "Code  $code   ·   HTTP non chiffré" else "Active Wi-Fi Drop dans les outils pour recevoir des fichiers."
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
            statusLabel.text = "● WI-FI DROP · EN LIGNE"
            statusLabel.setTextColor(Color.parseColor("#7CE8A4"))
            urlView.text = if (ipv4 != null) "http://$ipv4:$port" else "http://<ip-thor>:$port"
        } else {
            statusLabel.text = "○ WI-FI DROP · INACTIF"
            statusLabel.setTextColor(Color.parseColor("#66FFFFFF"))
            urlView.text = "http://—:$port"
        }
    }

    fun setLastTransfer(message: String) {
        lastTransferView.text = message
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
            text = action.title
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val subView = TextView(context).apply {
            text = action.subtitle
            textSize = 11f
        }

        leftCol.addView(titleView)
        leftCol.addView(subView)

        val badgeView = TextView(context).apply {
            text = action.badge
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
                holder.badgeView.text = if (swapScreensEnabled) "ON" else "OFF"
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
