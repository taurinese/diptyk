package dev.diptyk.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.ListView
import dev.diptyk.launcher.backup.SettingsBackup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class ShelfFeedbackTest {
    @Test fun independentlyOptionalAndRateLimitedAcrossRapidChanges() {
        val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()
        var ticks = 0
        var vibrations = 0
        val feedback = ShelfFeedback(ctx)
        fun tick(time: Long) = feedback.notifyChange(time, { ticks++ }, { vibrations++ })
        tick(10)
        assertEquals(0, ticks + vibrations)
        feedback.sound = true
        tick(12)
        tick(22)
        assertEquals(1, ticks)
        assertEquals(0, vibrations)
        feedback.haptics = true
        feedback.sound = false
        tick(230)
        assertEquals(1, ticks)
        assertEquals(1, vibrations)
        val saved = SettingsBackup(ctx).exportJson()
        feedback.haptics = false
        SettingsBackup(ctx).importJson(saved)
        assertTrue(ShelfFeedback(ctx).haptics)
        assertFalse(ShelfFeedback(ctx).sound)
        feedback.close()
    }

    @Test fun laptopPickerReflectsPersistedSettingsAndCanDisableBoth() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val feedback = ShelfFeedback(activity)
        feedback.haptics = true
        feedback.show(activity)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val choices = dialog.listView
        choices.measure(android.view.View.MeasureSpec.makeMeasureSpec(850, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(600, 1073741824))
        choices.layout(0, 0, 850, 600)
        assertEquals(ListView.CHOICE_MODE_MULTIPLE, choices.choiceMode)
        assertFalse(choices.isItemChecked(0))
        assertTrue(choices.isItemChecked(1))
        choices.performItemClick(null, 1, 1L)
        assertFalse(feedback.haptics)
        choices.performItemClick(null, 0, 0L)
        assertTrue(feedback.sound)
        dialog.dismiss()
        feedback.close()
    }
}
