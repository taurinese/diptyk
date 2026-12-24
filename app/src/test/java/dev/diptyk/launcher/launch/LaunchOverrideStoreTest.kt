package dev.diptyk.launcher.launch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LaunchOverrideStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = LaunchOverrideStore(context, "test_emulator_overrides")

    private fun newStore() = LaunchOverrideStore(context, "test_emulator_overrides")

    @Test
    fun `no override is stored by default`() {
        assertNull(store.systemOverride(SystemId.SNES))
        assertNull(store.gameOverride("snes:Chrono Trigger.sfc"))
    }

    @Test
    fun `round trips a standalone package per system`() {
        store.selectSystem(SystemId.PS2, LaunchTarget.Standalone("org.nesx2.ps2"))
        assertEquals(
            LaunchTarget.Standalone("org.nesx2.ps2"),
            newStore().systemOverride(SystemId.PS2),
        )
        assertNull(newStore().systemOverride(SystemId.PSX))
    }

    @Test
    fun `round trips a retroarch core per game`() {
        store.selectGame("snes:Chrono Trigger.sfc", LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "bsnes_libretro_android.so"))
        assertEquals(
            LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "bsnes_libretro_android.so"),
            newStore().gameOverride("snes:Chrono Trigger.sfc"),
        )
        assertNull(newStore().systemOverride(SystemId.SNES))
    }

    @Test
    fun `game and system scopes are independent`() {
        store.selectSystem(SystemId.GBA, LaunchTarget.Standalone("com.example.gba"))
        store.selectGame("gba:Minish.gba", LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "vba_next_libretro_android.so"))

        val reloaded = newStore()
        assertEquals(LaunchTarget.Standalone("com.example.gba"), reloaded.systemOverride(SystemId.GBA))
        assertEquals(
            LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "vba_next_libretro_android.so"),
            reloaded.gameOverride("gba:Minish.gba"),
        )
    }

    @Test
    fun `clearing removes only the requested scope`() {
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("com.example.snes"))
        store.selectGame("snes:Chrono Trigger.sfc", LaunchTarget.Standalone("com.example.other"))

        store.clearGame("snes:Chrono Trigger.sfc")
        assertNull(store.gameOverride("snes:Chrono Trigger.sfc"))
        assertEquals(LaunchTarget.Standalone("com.example.snes"), store.systemOverride(SystemId.SNES))

        store.clearSystem(SystemId.SNES)
        assertNull(store.systemOverride(SystemId.SNES))
    }

    @Test
    fun `rejects tampered package names instead of launching arbitrary components`() {
        val prefs = context.getSharedPreferences("test_emulator_overrides", Context.MODE_PRIVATE)
        val hostile = listOf(
            "standalone|com.example.evil/com.example.evil.Payload",
            "standalone|../../data/local/tmp/payload",
            "standalone|com.example.evil;rm -rf",
            "standalone|",
            "standalone| com.example.evil",
            "standalone|com.example.evil|com.example.evil.Payload",
            "retroarch|com.retroarch.aarch64|../../evil_libretro_android.so",
            "retroarch|com.retroarch.aarch64|not-a-core",
            "retroarch|com.retroarch.aarch64|",
            "garbage",
            "",
        )
        for (value in hostile) {
            prefs.edit().putString("system:snes", value).apply()
            assertNull("Expected rejection of '$value'", store.systemOverride(SystemId.SNES))
        }
    }

    @Test
    fun `accepts only retroarch cores from the known catalog`() {
        val prefs = context.getSharedPreferences("test_emulator_overrides", Context.MODE_PRIVATE)
        prefs.edit().putString("system:gba", "retroarch|com.retroarch.aarch64|vba_next_libretro_android.so").apply()
        assertEquals(
            LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "vba_next_libretro_android.so"),
            store.systemOverride(SystemId.GBA),
        )
    }
}
