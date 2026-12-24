package dev.diptyk.launcher.launch

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EligibleEmulatorFinderTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val finder = EligibleEmulatorFinder(app)

    private fun install(pkg: String, label: String, mime: String? = "*/*", scheme: String? = "content") {
        val pm = shadowOf(app.packageManager)
        pm.addPackage(pkg)
        val info = pm.getInternalMutablePackageInfo(pkg)
        info.applicationInfo.nonLocalizedLabel = label
        val component = ComponentName(pkg, "$pkg.RomActivity")
        pm.addActivityIfNotPresent(component)
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            scheme?.let { addDataScheme(it) }
            mime?.let { addDataType(it) }
        }
        pm.addIntentFilterForActivity(component, filter)
    }

    @Test
    fun `finds an installed app that views ROM content URIs with a wildcard type`() {
        install("org.lemuroid", "Lemuroid")
        val found = finder.find(SystemId.SNES)
        assertEquals(listOf("org.lemuroid"), found.map { it.packageName })
        assertEquals("Lemuroid", found.single().label)
    }

    @Test
    fun `finds an app declared for the system specific ROM mime type`() {
        install("org.swanstation", "SwanStation", mime = RomMimeTypes.forSystem(SystemId.PSX))
        val found = finder.find(SystemId.PSX)
        assertEquals(listOf("org.swanstation"), found.map { it.packageName })
    }

    @Test
    fun `excludes the launcher itself and apps without a ROM handler`() {
        install("org.lemuroid", "Lemuroid")
        val launcher = shadowOf(app.packageManager)
        launcher.addActivityIfNotPresent(ComponentName(app.packageName, "${app.packageName}.display.MainActivity"))
        launcher.addIntentFilterForActivity(
            ComponentName(app.packageName, "${app.packageName}.display.MainActivity"),
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataType("*/*")
            },
        )
        val tools = shadowOf(app.packageManager)
        tools.addPackage("com.example.tool")
        tools.addActivityIfNotPresent(ComponentName("com.example.tool", "com.example.tool.MainActivity"))
        tools.addIntentFilterForActivity(
            ComponentName("com.example.tool", "com.example.tool.MainActivity"),
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )

        assertEquals(listOf("org.lemuroid"), finder.find(SystemId.SNES).map { it.packageName })
    }

    @Test
    fun `returns one entry per package sorted by label`() {
        install("org.zzz.beta", "Beta", mime = "*/*")
        install("org.aaa.alpha", "Alpha", mime = RomMimeTypes.forSystem(SystemId.SNES))
        val found = finder.find(SystemId.SNES)
        assertEquals(listOf("Alpha", "Beta"), found.map { it.label })
        assertEquals(2, found.size)
    }

    @Test
    fun `falls back to the package name when an app exposes no label`() {
        install("org.nolabel.app", "")
        val found = finder.find(SystemId.GBA)
        assertEquals("org.nolabel.app", found.single().label)
    }

    @Test
    fun `no installed handler yields an empty list`() {
        assertTrue(finder.find(SystemId.N3DS).isEmpty())
    }

    @Test
    fun `never reports a package that only handles file scheme URIs`() {
        install("org.legacy.fileonly", "Legacy", scheme = "file")
        assertFalse(finder.find(SystemId.SNES).any { it.packageName == "org.legacy.fileonly" })
    }
}
