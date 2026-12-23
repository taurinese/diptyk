package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import java.io.File
import java.util.zip.ZipFile

data class ExtractedRom(
    val file: File,
    val systemId: SystemId?,
    val relativeDir: String,
    val bytes: Long,
)

/**
 * Safely extracts ROM/BIOS files from uploaded .zip archives in streaming chunks
 * with strict Zip-Slip sanitization and automatic extension-based routing.
 */
object ZipRomExtractor {


    fun shouldAutoUnzip(filename: String, explicitTarget: String?): Boolean {
        val ext = filename.substringAfterLast('.', "").lowercase()
        if (ext != "zip") return false
        val target = explicitTarget?.trim()?.lowercase()
        // Vita3K consumes .zip game dumps directly when explicitly targeted
        return target != SystemId.PSVITA.folderName
    }

    fun extract(
        zipFile: File,
        storageRoot: File,
        explicitTarget: String? = null,
        onSkip: (String) -> Unit = {},
    ): List<ExtractedRom> {
        val extracted = mutableListOf<ExtractedRom>()
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name.contains("__MACOSX/") ||
                    entry.name.substringAfterLast('/').startsWith(".")) continue
                val name = RomExtensionRouter.sanitizeFilename(entry.name)
                if (name.isEmpty() || name.endsWith(".zip", ignoreCase = true)) continue
                val decision = RomExtensionRouter.route(name, explicitTarget) as? RouteDecision.Direct ?: continue
                val destination = RomExtensionRouter.resolveDestinationFile(storageRoot, name, explicitTarget) ?: continue
                if (destination.exists()) {
                    onSkip(name)
                    continue
                }
                val file = zip.getInputStream(entry).use { input ->
                    ImportFile.receive(destination, input, entry.size, crc = entry.crc) {
                        if (input.read() != -1) throw java.io.IOException("Unexpected entry size")
                    }
                }
                if (file == null) onSkip(name)
                else extracted.add(ExtractedRom(file, decision.systemId, decision.relativeDir, entry.size))
            }
        }
        return extracted
    }
}
