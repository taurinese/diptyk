package dev.diptyk.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Environment
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.descendants
import dev.diptyk.launcher.state.LauncherLanguage
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowStatFs
import java.util.Date

@RunWith(RobolectricTestRunner::class)
// Native mode lets Android dispatch real window visibility and text layout changes.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "en-rUS-xhdpi")
class LaptopStatusTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val host = FrameLayout(activity).also { activity.setContentView(it) }
    private val app = shadowOf(activity.application)
    private val connectivity = shadowOf(activity.getSystemService(ConnectivityManager::class.java))

    @After
    fun detachPanel() {
        host.removeAllViews()
    }

    private fun receivers(action: String = Intent.ACTION_BATTERY_CHANGED) =
        app.registeredReceivers.filter { it.intentFilter.hasAction(action) }.map { it.broadcastReceiver }

    private fun LaptopZoneView.strip() = descendants.filterIsInstance<TextView>().single {
        it.text.contains("Battery") || it.text.contains("Batterie")
    }

    @Test
    fun frenchOverrideKeepsSystemClockAndShowsChargingSeparatelyFromWifiDrop() {
        LauncherLanguage.FRENCH.save(activity)
        Settings.System.putString(activity.contentResolver, Settings.System.TIME_12_24, "12")
        val laptop = LaptopZoneView(activity)
        host.addView(laptop)
        val strip = laptop.strip()
        assertFalse(strip.isFocusable)
        assertFalse(strip.isClickable)
        val battery = Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 3)
            .putExtra(BatteryManager.EXTRA_SCALE, 4)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
        receivers().single().onReceive(activity, battery)
        assertTrue(strip.text.startsWith(DateFormat.getTimeFormat(activity).format(Date())))
        assertTrue(strip.text.contains("Batterie 75"))
        assertTrue(strip.text.contains("en charge"))
        assertTrue(strip.text.contains("libres"))
        assertTrue(strip.text.contains("Wi-Fi déconnecté"))
        laptop.measure(
            View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        laptop.layout(0, 0, 1240, 1080)
        assertEquals(1, strip.lineCount)
        laptop.setServerState(true, null, 8080)
        assertTrue(strip.text.contains("Wi-Fi déconnecté"))
        Settings.System.putString(activity.contentResolver, Settings.System.TIME_12_24, "24")
        receivers(Intent.ACTION_TIME_CHANGED).single()
            .onReceive(activity, Intent(Intent.ACTION_TIME_CHANGED))
        assertTrue(strip.text.startsWith(DateFormat.getTimeFormat(activity).format(Date())))
    }

    @Test
    fun absentBatteryClearsPreviouslyReportedLevelAndChargingState() {
        val laptop = LaptopZoneView(activity)
        host.addView(laptop)
        val battery = Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 50)
            .putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
        val receiver = receivers().single()
        receiver.onReceive(activity, battery)
        assertTrue(laptop.strip().text.contains("Battery 50% (charging)"))
        receiver.onReceive(activity, battery.putExtra(BatteryManager.EXTRA_PRESENT, false))
        assertTrue(laptop.strip().text.contains("Battery —"))
        assertFalse(laptop.strip().text.contains("charging"))
    }

    @Test
    fun missingServicesAndInvalidBatteryReadingsLeaveOtherFieldsUsable() {
        val noNetwork = object : ContextWrapper(activity) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.CONNECTIVITY_SERVICE) null else super.getSystemService(name)
        }
        val laptop = LaptopZoneView(noNetwork)
        host.addView(laptop)
        receivers().single().onReceive(activity, Intent(Intent.ACTION_BATTERY_CHANGED))
        assertTrue(laptop.strip().text.contains("Battery —"))
        assertTrue(laptop.strip().text.contains("Wi-Fi —"))
        assertTrue(laptop.strip().text.contains("free"))
    }

    @Test
    fun storageIsDeferredCancelledWhenHiddenAndRefreshedOnReturn() {
        val io = StandardTestDispatcher()
        val strip = ThorStatusStrip(activity, activity, io)
        ShadowStatFs.registerStats(Environment.getDataDirectory(), 1000, 500, 300)
        host.addView(strip)
        assertTrue(strip.text.contains("— free"))
        host.visibility = View.GONE
        io.scheduler.runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(strip.text.contains("— free"))
        host.visibility = View.VISIBLE
        io.scheduler.runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
        val available = Formatter.formatShortFileSize(activity, 300L * ShadowStatFs.BLOCK_SIZE)
        assertTrue(strip.text.toString(), strip.text.contains("$available free"))
        ShadowStatFs.registerStats(Environment.getDataDirectory(), 1000, 200, 125)
        strip.refreshStorage()
        io.scheduler.runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
        val afterTransfer = Formatter.formatShortFileSize(activity, 125L * ShadowStatFs.BLOCK_SIZE)
        assertTrue(strip.text.toString(), strip.text.contains("$afterTransfer free"))
    }

    @Test
    fun onlyObservesWhileShownAndIgnoresCallbacksFromEarlierAttachment() {
        val laptop = LaptopZoneView(activity).apply { visibility = View.GONE }
        host.addView(laptop)
        assertTrue(receivers().isEmpty())
        assertTrue(connectivity.networkCallbacks.isEmpty())
        laptop.visibility = View.VISIBLE
        assertEquals(1, receivers().size)
        val callback = connectivity.networkCallbacks.single()
        val first = ShadowNetwork.newInstance(1)
        val second = ShadowNetwork.newInstance(2)
        callback.onAvailable(first)
        callback.onAvailable(second)
        callback.onLost(first)
        assertTrue(laptop.strip().text.contains("Wi-Fi connected"))
        callback.onLost(second)
        assertTrue(laptop.strip().text.contains("Wi-Fi disconnected"))
        host.visibility = View.INVISIBLE
        assertTrue(receivers().isEmpty())
        assertTrue(connectivity.networkCallbacks.isEmpty())
        host.visibility = View.VISIBLE
        assertEquals(1, receivers().size)
        assertEquals(1, connectivity.networkCallbacks.size)
        host.removeView(laptop)
        assertTrue(receivers().isEmpty())
        assertTrue(connectivity.networkCallbacks.isEmpty())
        host.addView(laptop)
        assertEquals(1, receivers().size)
        assertEquals(1, connectivity.networkCallbacks.size)
        callback.onAvailable(first)
        assertTrue(laptop.strip().text.contains("Wi-Fi disconnected"))
    }
}
