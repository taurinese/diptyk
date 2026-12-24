package dev.diptyk.launcher.launch

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EmulatorLauncherOverrideTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val store = LaunchOverrideStore(app)

    /**
     * Robolectric gives every test method its own external storage temp dir while FileProvider
     * caches its path strategy per authority, so the cache has to be dropped to get the real
     * content:// URI of the file created by this test.
     */
    @Before
    fun resetFileProviderCache() {
        runCatching {
            val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            (cache.get(null) as MutableMap<String, Any?>).clear()
        }
    }

    private fun game(sys: SystemId, filename: String): GameEntry {
        val dir = File(Environment.getExternalStorageDirectory(), "ROMs/${sys.folderName}").apply { mkdirs() }
        val rom = File(dir, filename).apply { writeText("rom") }
        return GameEntry(
            id = "${sys.folderName}:$filename",
            systemId = sys,
            title = filename.substringBeforeLast('.'),
            rawFileName = filename,
            romFile = rom,
        )
    }

    private fun install(pkg: String, label: String = pkg) {
        val pm = shadowOf(app.packageManager)
        pm.addPackage(pkg)
        pm.getInternalMutablePackageInfo(pkg).applicationInfo.nonLocalizedLabel = label
        val component = ComponentName(pkg, "$pkg.RomActivity")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType("*/*")
            },
        )
    }

    @Test
    fun `default intents are untouched when no override exists`() {
        val snesGame = game(SystemId.SNES, "Chrono.sfc")
        val snes = EmulatorLauncher.buildIntent(app, snesGame)
        assertEquals(EmulatorLauncher.RETROARCH_PKG, snes.component?.packageName)
        assertNull("Default path must keep an explicit component", snes.`package`)
        assertEquals(snesGame.romFile.absolutePath, snes.getStringExtra("ROM"))
        assertTrue(snes.getStringExtra("LIBRETRO")!!.endsWith("snes9x_libretro_android.so"))

        val gcGame = game(SystemId.GC, "Metroid.rvz")
        val gc = EmulatorLauncher.buildIntent(app, gcGame)
        assertEquals("org.dolphinemu.dolphinemu", gc.component?.packageName)
        assertEquals(gcGame.romFile.absolutePath, gc.getStringExtra("AutoStartFile"))
    }

    @Test
    fun `system override launches the chosen app through ACTION_VIEW with a ROM content URI`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))

        val intent = EmulatorLauncher.buildIntent(app, game(SystemId.SNES, "Chrono.sfc"))
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("org.lemuroid", intent.`package`)
        assertNull("No component string is taken from the picker", intent.component)
        assertEquals("content", intent.data?.scheme)
        assertTrue(intent.data.toString().endsWith("/Chrono.sfc"))
        assertEquals("application/x-snes-rom", intent.type)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun `game override wins for that game only`() {
        install("org.lemuroid", "Lemuroid")
        install("org.other", "Other")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))
        store.selectGame("snes:Chrono.sfc", LaunchTarget.Standalone("org.other"))

        assertEquals("org.other", EmulatorLauncher.buildIntent(app, game(SystemId.SNES, "Chrono.sfc")).`package`)
        assertEquals("org.lemuroid", EmulatorLauncher.buildIntent(app, game(SystemId.SNES, "Metroid.sfc")).`package`)
    }

    @Test
    fun `retroarch core override keeps the retroarch extras with the chosen core`() {
        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")
        store.selectSystem(SystemId.GBA, LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "vba_next_libretro_android.so"))

        val gbaGame = game(SystemId.GBA, "Minish.gba")
        val intent = EmulatorLauncher.buildIntent(app, gbaGame)
        assertEquals(EmulatorLauncher.RETROARCH_PKG, intent.component?.packageName)
        assertTrue(intent.getStringExtra("LIBRETRO")!!.endsWith("vba_next_libretro_android.so"))
        assertEquals(gbaGame.romFile.absolutePath, intent.getStringExtra("ROM"))
        assertEquals("/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg", intent.getStringExtra("CONFIGFILE"))
    }

    @Test
    fun `retroarch can replace a standalone default for systems that have cores`() {
        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")
        store.selectSystem(SystemId.PSX, LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "swanstation_libretro_android.so"))

        val intent = EmulatorLauncher.buildIntent(app, game(SystemId.PSX, "Crash.cue"))
        assertEquals(EmulatorLauncher.RETROARCH_PKG, intent.component?.packageName)
        assertTrue(intent.getStringExtra("LIBRETRO")!!.endsWith("swanstation_libretro_android.so"))
    }

    @Test
    fun `clearing the override restores the default intent`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))
        store.clearSystem(SystemId.SNES)

        val intent = EmulatorLauncher.buildIntent(app, game(SystemId.SNES, "Chrono.sfc"))
        assertEquals(EmulatorLauncher.RETROARCH_PKG, intent.component?.packageName)
        assertTrue(intent.getStringExtra("LIBRETRO")!!.endsWith("snes9x_libretro_android.so"))
    }

    @Test
    fun `launch starts the chosen app and reports the package`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))

        val result = EmulatorLauncher.launch(app, game(SystemId.SNES, "Chrono.sfc"))
        assertTrue("Expected success: $result", result.isSuccess)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals("org.lemuroid", started.component?.packageName ?: started.`package`)
    }

    @Test
    fun `a stale override is ignored and the failure names it`() {
        store.selectSystem(SystemId.GC, LaunchTarget.Standalone("com.example.ghost"))

        val intent = EmulatorLauncher.buildIntent(app, game(SystemId.GC, "Metroid.rvz"))
        assertEquals("org.dolphinemu.dolphinemu", intent.component?.packageName)

        val result = EmulatorLauncher.launch(app, game(SystemId.GC, "Metroid.rvz"))
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue("Message should name Dolphin: $message", message.contains("org.dolphinemu.dolphinemu"))
        assertTrue("Message should explain the ignored override: $message", message.contains("com.example.ghost"))
    }

    @Test
    fun `an override whose app stopped handling ROMs is ignored with a diagnostic`() {
        val pm = shadowOf(app.packageManager)
        pm.addPackage("com.example.dropped")
        store.selectSystem(SystemId.NDS, LaunchTarget.Standalone("com.example.dropped"))

        val intent = EmulatorLauncher.buildIntent(app, game(SystemId.NDS, "Mario.nds"))
        assertEquals("me.magnum.melonds", intent.component?.packageName)

        val result = EmulatorLauncher.launch(app, game(SystemId.NDS, "Mario.nds"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message.orEmpty().contains("com.example.dropped"))
    }
}
