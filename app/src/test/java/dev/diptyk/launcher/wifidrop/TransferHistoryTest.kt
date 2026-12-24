package dev.diptyk.launcher.wifidrop

import android.app.AlertDialog
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.backup.SettingsBackup
import dev.diptyk.launcher.display.MainActivity
import dev.diptyk.launcher.ui.LaptopAction
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class TransferHistoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun keepsOnlyThirtyNewestAcrossBatchesWithoutAbsolutePathsOrBackupLeakage() {
        val history = TransferHistory(context)
        history.record(List(10_000) { File("/unrelated/ROMs/nds/Game$it.nds") }, 2000)
        history.record(listOf(File("/unrelated/BIOS/Model.bin"), File("/unrelated/ROMs/gc/Été.png")), 3000)
        val rows = TransferHistory(context).recent()
        assertEquals(30, rows.size)
        assertEquals("Été.png", rows.first().name)
        assertEquals("gc", rows.first().target)
        assertEquals(3000L, rows.first().time)
        assertEquals("BIOS", rows[1].target)
        assertEquals("Game9999.nds", rows[2].name)
        assertEquals("Game9972.nds", rows.last().name)
        assertFalse(rows.toString().contains("unrelated"))
        assertFalse(SettingsBackup(context).exportJson().contains("Model.bin"))
    }

    @Test fun confirmClearsHistoryOnTheLaptopAndDoesNotDeleteTheGame() {
        val game = temp.newFolder("gc").resolve("New game.rvz").apply { writeText("intact") }
        val store = TransferHistory(context)
        store.record(listOf(game))
        ShadowDisplayManager.addDisplay("w1240dp-h1080dp")
        val owner = Robolectric.buildActivity(MainActivity::class.java).setup()
        val laptop = owner.get().activeLaptopZoneView!!
        fun current() = ShadowDialog.getLatestDialog() as AlertDialog
        fun open() {
            laptop.moveFocus(LaptopAction.TRANSFER_HISTORY.ordinal - laptop.focusedIndex)
            laptop.confirmAction()
            assertTrue(current().listView.adapter.getItem(0).toString().contains("New game.rvz"))
            assertTrue(current().listView.adapter.getItem(0).toString().contains("GameCube"))
            current().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        open()
        current().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, store.recent().size)
        open()
        current().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(store.recent().isEmpty())
        assertEquals("intact", game.readText())
        owner.pause().stop().destroy()
    }
}
