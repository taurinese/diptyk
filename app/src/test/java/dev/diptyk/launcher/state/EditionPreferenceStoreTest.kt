package dev.diptyk.launcher.state

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EditionPreferenceStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun preferencePersistsAcrossStoreInstances() {
        val store = EditionPreferenceStore(context)
        assertNull(store.preferred("gc|sonic adventure|"))
        store.setPreferred("gc|sonic adventure|", "gc:Sonic Adventure (USA).iso")
        assertEquals("gc:Sonic Adventure (USA).iso", store.preferred("gc|sonic adventure|"))

        val reopened = EditionPreferenceStore(context)
        assertEquals("gc:Sonic Adventure (USA).iso", reopened.preferred("gc|sonic adventure|"))
    }

    @Test
    fun clearRemovesPreference() {
        val store = EditionPreferenceStore(context)
        store.setPreferred("gc|sonic adventure|", "gc:Sonic Adventure (USA).iso")
        store.clear("gc|sonic adventure|")
        assertNull(store.preferred("gc|sonic adventure|"))
        assertNull(EditionPreferenceStore(context).preferred("gc|sonic adventure|"))
    }

    @Test
    fun differentGroupsAreIndependent() {
        val store = EditionPreferenceStore(context)
        store.setPreferred("gc|sonic adventure|", "gc:Sonic USA")
        store.setPreferred("dc|sonic adventure|", "dc:Sonic JP")
        assertEquals("gc:Sonic USA", store.preferred("gc|sonic adventure|"))
        assertEquals("dc:Sonic JP", store.preferred("dc|sonic adventure|"))
        store.clear("gc|sonic adventure|")
        assertNull(store.preferred("gc|sonic adventure|"))
        assertEquals("dc:Sonic JP", store.preferred("dc|sonic adventure|"))
    }

    @Test
    fun changingPreferenceOverwritesPreviousValue() {
        val store = EditionPreferenceStore(context)
        store.setPreferred("gc|sonic adventure|", "gc:Sonic USA")
        store.setPreferred("gc|sonic adventure|", "gc:Sonic JP")
        assertEquals("gc:Sonic JP", store.preferred("gc|sonic adventure|"))
    }

    @Test
    fun clearingAbsentGroupIsNoOp() {
        val store = EditionPreferenceStore(context)
        store.clear("gc|never set|")
        assertNull(store.preferred("gc|never set|"))
    }
}
