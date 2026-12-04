package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Minimalist dark Laptop Zone panel on Display 4 (1240x1080).
 * Displays live Wi-Fi Drop server status & LAN URL; extended in E4-02 with Moonlight & Obtainium actions.
 */
@SuppressLint("ViewConstructor")
class LaptopZoneView(
    context: Context,
) : FrameLayout(context) {

    private val statusLabel = TextView(context).apply {
        text = "WI-FI DROP · INACTIF"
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
        text = "Ouvre cette adresse depuis ton PC pour déposer des ROMs ou BIOS."
        setTextColor(Color.parseColor("#8AFFFFFF"))
        textSize = 13f
    }

    private val lastTransferView = TextView(context).apply {
        text = "En attente de transfert…"
        setTextColor(Color.parseColor("#9CC7FF"))
        textSize = 12f
        setPadding(0, 18, 0, 0)
    }

    val actionsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 28, 0, 0)
    }

    init {
        setBackgroundColor(Color.parseColor("#06070A"))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(72, 56, 72, 88)
        }

        val dropCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 28)
            background = GradientDrawable().apply {
                cornerRadius = 18f
                setColor(Color.parseColor("#0DFFFFFF"))
                setStroke(1, Color.parseColor("#24FFFFFF"))
            }
            addView(statusLabel)
            addView(urlView)
            addView(detailView)
            addView(lastTransferView)
        }

        content.addView(dropCard)
        content.addView(actionsContainer)
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val footer = TextView(context).apply {
            text = "L1 Étagère   ·   Serveur actif uniquement sur cette zone"
            setTextColor(Color.parseColor("#66FFFFFF"))
            textSize = 11f
            gravity = Gravity.END
            setPadding(36, 24, 48, 24)
        }
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    fun setServerState(running: Boolean, ipv4: String?, port: Int) {
        if (running) {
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
}
