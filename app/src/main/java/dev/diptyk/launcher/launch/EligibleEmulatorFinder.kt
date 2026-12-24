package dev.diptyk.launcher.launch

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

/**
 * Lists the apps installed on the device that declare `ACTION_VIEW` for a system's ROM content
 * URIs. Only package names and labels are surfaced: a launch intent is later resolved by the
 * system, so no activity class name is ever taken from a picker result.
 *
 * Package visibility note: on Android 11+ the query returns apps the launcher declares in its
 * `<queries>` block. Adding an `<intent>` query for ACTION_VIEW with a `content` scheme and a
 * wildcard MIME type there widens discovery without changing this code.
 */
class EligibleEmulatorFinder(private val context: Context) {

    data class Eligible(val packageName: String, val label: String)

    fun find(systemId: SystemId): List<Eligible> {
        val spec = SystemRegistry.specFor(systemId)
        val uri = Uri.parse("content://${context.packageName}.fileprovider/roms/${spec.id.folderName}/${RomMimeTypes.sampleFileName(systemId)}")
        val types = listOf(RomMimeTypes.forSystem(systemId))

        val packages = linkedSetOf<String>()
        for (type in types) {
            val probe = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
            val matches = runCatching {
                context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrDefault(emptyList())
            matches.forEach { packages += it.activityInfo.packageName }
        }

        return packages
            .filter { it != context.packageName && LaunchOverrideStore.isValidPackageName(it) }
            .map { Eligible(it, labelOf(it)) }
            .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
    }

    /** True when [packageName] currently handles this system's ROM content URIs. */
    fun handlesRomView(systemId: SystemId, packageName: String): Boolean =
        find(systemId).any { it.packageName == packageName }

    private fun labelOf(packageName: String): String {
        val label = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString().trim()
        }.getOrNull()
        return label?.takeIf { it.isNotEmpty() } ?: packageName
    }
}
