package dev.diptyk.launcher.launch

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EmulatorLauncherTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun game(sys: SystemId, filename: String) = GameEntry(
        id = "${sys.folderName}:$filename",
        systemId = sys,
        title = filename,
        rawFileName = filename,
        romFile = File("/sdcard/ROMs/${sys.folderName}/$filename"),
    )

    @Test
    fun `builds explicit Dolphin intent for GameCube and Wii`() {
        val intent = EmulatorLauncher.buildIntent(context, game(SystemId.GC, "Metroid.rvz"))
        assertEquals("org.dolphinemu.dolphinemu", intent.component?.packageName)
        assertEquals("/sdcard/ROMs/gc/Metroid.rvz", intent.getStringExtra("AutoStartFile"))
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun `builds explicit intents for PS2, PS1, PSP, Dreamcast, 3DS, DS, Switch, and Vita`() {
        val cases = listOf(
            SystemId.PS2 to "com.armsx2",
            SystemId.PSX to "com.github.stenzek.duckstation",
            SystemId.PSP to "org.ppsspp.ppsspp",
            SystemId.DREAMCAST to "com.flycast.emulator",
            SystemId.N3DS to "org.azahar_emu.azahar",
            SystemId.NDS to "me.magnum.melonds",
            SystemId.SWITCH to "dev.eden.eden_emulator",
            SystemId.PSVITA to "org.vita3k.emulator",
        )
        for ((sys, expectedPkg) in cases) {
            val intent = EmulatorLauncher.buildIntent(context, game(sys, "TestGame.bin"))
            val pkg = intent.component?.packageName ?: intent.`package`
            assertEquals("Wrong package for $sys", expectedPkg, pkg)
            assertNotNull("Missing ROM URI or extra for $sys", intent.data ?: intent.getStringExtra("bootPath") ?: intent.getStringExtra("PATH"))
        }
    }

    @Test
    fun `builds RetroArch intent with exact core and config extras for SNES and GBA`() {
        val snes = EmulatorLauncher.buildIntent(context, game(SystemId.SNES, "Chrono.zip"))
        assertEquals("com.retroarch.aarch64", snes.component?.packageName)
        assertEquals("/sdcard/ROMs/snes/Chrono.zip", snes.getStringExtra("ROM"))
        assertTrue(snes.getStringExtra("LIBRETRO")!!.endsWith("snes9x_libretro_android.so"))
        assertEquals("/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg", snes.getStringExtra("CONFIGFILE"))

        val gba = EmulatorLauncher.buildIntent(context, game(SystemId.GBA, "Minish.gba"))
        assertTrue(gba.getStringExtra("LIBRETRO")!!.endsWith("mgba_libretro_android.so"))
    }

    @Test
    fun `builds RetroArch intents with dedicated cores for Master System Neo Geo PC Engine and Arcade`() {
        val expectedCores = mapOf(
            SystemId.MASTERSYSTEM to "genesis_plus_gx_libretro_android.so",
            SystemId.NEOGEO to "fbneo_libretro_android.so",
            SystemId.PCENGINE to "mednafen_pce_libretro_android.so",
            SystemId.ARCADE to "fbneo_libretro_android.so",
        )
        val romNames = mapOf(
            SystemId.MASTERSYSTEM to "Alex Kidd.sms",
            SystemId.NEOGEO to "Metal Slug.zip",
            SystemId.PCENGINE to "Bonk.pce",
            SystemId.ARCADE to "dino.zip",
        )

        for ((sys, core) in expectedCores) {
            val rom = romNames.getValue(sys)
            val intent = EmulatorLauncher.buildIntent(context, game(sys, rom))

            assertEquals("com.retroarch.aarch64", intent.component?.packageName)
            assertEquals(
                "com.retroarch.browser.retroactivity.RetroActivityFuture",
                intent.component?.className,
            )
            assertEquals("/sdcard/ROMs/${sys.folderName}/$rom", intent.getStringExtra("ROM"))
            assertEquals("/data/user/0/com.retroarch.aarch64/cores/$core", intent.getStringExtra("LIBRETRO"))
            assertEquals(
                "/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg",
                intent.getStringExtra("CONFIGFILE"),
            )
            assertEquals("com.android.inputmethod.latin/.LatinIME", intent.getStringExtra("IME"))
        }
    }

    @Test
    fun `launch returns failure gracefully when emulator is not installed`() {
        val result = EmulatorLauncher.launch(context, game(SystemId.GC, "Missing.rvz"))
        assertTrue(result.isFailure)
    }
}
