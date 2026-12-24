package dev.diptyk.launcher.library

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.Shadows.shadowOf
import java.io.File
import dev.diptyk.launcher.display.MainActivity

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StorageRootsTest {
    @Test fun savesOrderedRootsAndRejectsRelativePaths() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val storage = StorageRoots(app)
        assertEquals(listOf(File("/sdcard/ROMs")), storage.roots())
        val folders = listOf("/sdcard/ROMs", "/storage/card/Jeux")
        assertTrue(storage.save(folders + folders))
        assertEquals(folders, StorageRoots(app).roots().map { it.path })
        assertFalse(storage.save(listOf("relative")))
        assertFalse(storage.save(emptyList()))
        assertEquals(folders, storage.roots().map { it.path })
    }

    @Test fun missingPermissionHasSettingsRecovery() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, intent.action)
        assertEquals("package:${activity.packageName}", intent.dataString)
        controller.pause().stop().destroy()
    }
}
