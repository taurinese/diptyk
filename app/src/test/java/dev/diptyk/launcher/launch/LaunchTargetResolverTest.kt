package dev.diptyk.launcher.launch

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LaunchTargetResolverTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val store = LaunchOverrideStore(app, "test_resolver_overrides")
    private val resolver = LaunchTargetResolver(app, store)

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
    fun `resolution defaults to the registry emulator with no diagnostic`() {
        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertNull(resolution.target)
        assertEquals(LaunchTargetResolver.Source.DEFAULT, resolution.source)
        assertTrue(resolution.diagnostics.isEmpty())
    }

    @Test
    fun `system override wins when the package is installed and handles the ROM type`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))

        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertEquals(LaunchTarget.Standalone("org.lemuroid"), resolution.target)
        assertEquals(LaunchTargetResolver.Source.SYSTEM_OVERRIDE, resolution.source)
        assertTrue(resolution.diagnostics.isEmpty())
    }

    @Test
    fun `game override wins over the system override`() {
        install("org.lemuroid", "Lemuroid")
        install("org.other", "Other")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))
        store.selectGame("snes:Chrono Trigger.sfc", LaunchTarget.Standalone("org.other"))

        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertEquals(LaunchTarget.Standalone("org.other"), resolution.target)
        assertEquals(LaunchTargetResolver.Source.GAME_OVERRIDE, resolution.source)

        val sibling = resolver.resolve(SystemId.SNES, "snes:Super Metroid.sfc")
        assertEquals(LaunchTarget.Standalone("org.lemuroid"), sibling.target)
    }

    @Test
    fun `a stale game override keeps the valid system override`() {
        install("org.lemuroid", "Lemuroid")
        store.selectSystem(SystemId.SNES, LaunchTarget.Standalone("org.lemuroid"))
        store.selectGame("snes:Chrono Trigger.sfc", LaunchTarget.Standalone("com.example.ghost"))

        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertEquals(LaunchTarget.Standalone("org.lemuroid"), resolution.target)
        assertEquals(LaunchTargetResolver.Source.SYSTEM_OVERRIDE, resolution.source)
        assertEquals(
            listOf(LaunchTargetResolver.Diagnostic(LaunchTargetResolver.Problem.NOT_INSTALLED, "com.example.ghost")),
            resolution.diagnostics,
        )
    }

    @Test
    fun `uninstalled override falls back to the default with a diagnostic`() {
        store.selectSystem(SystemId.GBA, LaunchTarget.Standalone("com.example.ghost"))
        val resolution = resolver.resolve(SystemId.GBA, "gba:Minish.gba")
        assertNull(resolution.target)
        assertEquals(LaunchTargetResolver.Source.DEFAULT, resolution.source)
        assertEquals(
            listOf(LaunchTargetResolver.Diagnostic(LaunchTargetResolver.Problem.NOT_INSTALLED, "com.example.ghost")),
            resolution.diagnostics,
        )
    }

    @Test
    fun `installed app without a ROM handler is rejected with a diagnostic`() {
        val pm = shadowOf(app.packageManager)
        pm.addPackage("com.example.picker")
        store.selectSystem(SystemId.NDS, LaunchTarget.Standalone("com.example.picker"))

        val resolution = resolver.resolve(SystemId.NDS, "nds:Mario.nds")
        assertNull(resolution.target)
        assertEquals(
            listOf(LaunchTargetResolver.Diagnostic(LaunchTargetResolver.Problem.NO_VIEW_HANDLER, "com.example.picker")),
            resolution.diagnostics,
        )
    }

    @Test
    fun `retroarch core override requires retroarch to be installed`() {
        store.selectSystem(SystemId.SNES, LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "bsnes_libretro_android.so"))
        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertNull(resolution.target)
        assertEquals(
            LaunchTargetResolver.Problem.NOT_INSTALLED,
            resolution.diagnostics.single().problem,
        )

        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")
        val installed = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertEquals(
            LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "bsnes_libretro_android.so"),
            installed.target,
        )
    }

    @Test
    fun `a directly supplied unknown core id is rejected and the store drops it on read`() {
        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")
        val hostile = LaunchTarget.RetroArchCore(EmulatorLauncher.RETROARCH_PKG, "../../evil_libretro_android.so")
        assertEquals(
            LaunchTargetResolver.Diagnostic(
                LaunchTargetResolver.Problem.UNKNOWN_CORE,
                EmulatorLauncher.RETROARCH_PKG,
                "../../evil_libretro_android.so",
            ),
            resolver.diagnose(hostile, SystemId.SNES),
        )

        store.selectSystem(SystemId.SNES, hostile)
        val resolution = resolver.resolve(SystemId.SNES, "snes:Chrono Trigger.sfc")
        assertNull(resolution.target)
        assertEquals(LaunchTargetResolver.Source.DEFAULT, resolution.source)
    }

    @Test
    fun `options start with the default, then installed eligible apps, then retroarch cores`() {
        install("org.lemuroid", "Lemuroid")
        install(EmulatorLauncher.RETROARCH_PKG, "RetroArch")

        val options = resolver.options(SystemId.SNES)
        assertNull(options.first().target)
        assertTrue(options.first().available)

        val standalone = options.filterIsInstance<LaunchTargetResolver.Option>()
            .filter { it.target is LaunchTarget.Standalone }
        assertEquals(listOf("Lemuroid"), standalone.map { it.label })
        assertTrue(standalone.single().available)

        val cores = options.filter { it.target is LaunchTarget.RetroArchCore }
        assertTrue(cores.isNotEmpty())
        assertTrue(cores.all { it.available })
        assertTrue(cores.all { it.label.contains("RetroArch") })
    }

    @Test
    fun `options mark the default and retroarch as unavailable when not installed`() {
        val options = resolver.options(SystemId.GC)
        assertEquals(1, options.size)
        assertNull(options.single().target)
        assertEquals(false, options.single().available)
    }

    @Test
    fun `options never contain a component or path string`() {
        install("org.lemuroid", "Lemuroid")
        for (systemId in SystemId.values()) {
            for (option in resolver.options(systemId)) {
                assertTrue(option.label, '/' !in option.label)
                val packageName = option.target?.packageName
                if (packageName != null) assertTrue(packageName, LaunchOverrideStore.isValidPackageName(packageName))
                val coreId = (option.target as? LaunchTarget.RetroArchCore)?.coreId
                if (coreId != null) assertTrue(coreId, RetroArchCores.isKnown(coreId))
            }
        }
    }
}
