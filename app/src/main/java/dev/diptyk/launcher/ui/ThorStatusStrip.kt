package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.Gravity
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.diptyk.launcher.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Date

internal fun batteryFraction(level: Int, scale: Int): Double? =
    if (scale > 0 && level in 0..scale) level.toDouble() / scale else null

/** Observe the device only while the laptop panel and its window are visible. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class ThorStatusStrip(
    context: Context,
    private val localized: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TextView(context) {
    private var observation: Observation? = null

    init {
        textSize = 12f
        gravity = Gravity.END
        setTextColor(Color.parseColor("#B3FFFFFF"))
        setPadding(8, 0, 8, 16)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible) {
            stop()
        } else if (isAttachedToWindow && observation == null) {
            val current = Observation()
            observation = current
            current.start()
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun stop() {
        val previous = observation
        observation = null
        previous?.close()
    }

    fun refreshStorage() = observation?.refreshStorage()

    private inner class Observation : BroadcastReceiver() {
        private var registered = false
        private var connectivity: ConnectivityManager? = null
        private val networks = mutableSetOf<Network>()
        private var battery = localized.getString(R.string.thor_battery, "—")
        private var storage = "—"
        private var storageJob: Job? = null

        private val wifi = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networks.add(network)
                render()
            }

            override fun onLost(network: Network) {
                networks.remove(network)
                render()
            }
        }

        fun start() {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            try {
                val sticky = ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                registered = true
                if (sticky?.action == Intent.ACTION_BATTERY_CHANGED) updateBattery(sticky)
            } catch (_: SecurityException) {
                // Keep the remaining indicators usable on restricted devices.
            }
            // Include local-only Wi-Fi, even when it isn't Android's default route.
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            try {
                connectivity = context.getSystemService(ConnectivityManager::class.java)?.also {
                    it.registerNetworkCallback(request, wifi, handler)
                }
            } catch (_: RuntimeException) {
                // Service unavailable, permission denied or callback limit reached.
            }
            render()
            refreshStorage()
        }

        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) updateBattery(intent)
            render()
        }

        private fun updateBattery(intent: Intent) {
            if (!intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
                battery = localized.getString(R.string.thor_battery, "—")
                return
            }
            val fraction = batteryFraction(
                intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
                intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            )
            val charging = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
            val percent = fraction?.let {
                NumberFormat.getPercentInstance(localized.resources.configuration.locales[0]).format(it)
            }
            battery = localized.getString(if (charging) R.string.thor_charging else R.string.thor_battery, percent ?: "—")
        }

        fun refreshStorage() {
            storageJob?.cancel()
            storageJob = CoroutineScope(Dispatchers.Main.immediate).launch {
                val bytes = withContext(io) {
                    try {
                        StatFs(Environment.getDataDirectory().path).availableBytes
                    } catch (_: RuntimeException) {
                        null
                    }
                }
                storage = bytes?.let { Formatter.formatShortFileSize(localized, it) } ?: "—"
                render()
            }
        }

        private fun render() {
            if (observation !== this) return
            val wifiLabel = when {
                connectivity == null -> R.string.thor_wifi_unknown
                networks.isEmpty() -> R.string.thor_wifi_disconnected
                else -> R.string.thor_wifi_connected
            }
            text = localized.getString(
                R.string.thor_status,
                DateFormat.getTimeFormat(context).format(Date()),
                battery,
                localized.getString(wifiLabel),
                storage,
            )
        }

        fun close() {
            storageJob?.cancel()
            if (registered) context.unregisterReceiver(this)
            connectivity?.unregisterNetworkCallback(wifi)
        }
    }
}
