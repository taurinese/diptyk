package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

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

    private const val BUFFER_SIZE = 64 * 1024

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
    ): List<ExtractedRom> {
        val extracted = mutableListOf<ExtractedRom>()
        val buffer = ByteArray(BUFFER_SIZE)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile), BUFFER_SIZE)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                try {
                    if (entry.isDirectory) continue
                    val rawName = entry.name
                    if (rawName.contains("__MACOSX/") || rawName.substringAfterLast('/').startsWith(".")) {
                        continue
                    }

                    val safeName = RomExtensionRouter.sanitizeFilename(rawName)
                    if (safeName.isEmpty()) continue
                    if (safeName.substringAfterLast('.', "").equals("zip", ignoreCase = true)) continue

                    val decision = RomExtensionRouter.route(safeName, explicitTarget)
                    if (decision !is RouteDecision.Direct) continue

                    val destFile = RomExtensionRouter.resolveDestinationFile(storageRoot, safeName, explicitTarget)
                        ?: continue
                    destFile.parentFile?.mkdirs()

                    val partFile = File(destFile.parentFile, "$safeName.part")
                    var written = 0L
                    try {
                        FileOutputStream(partFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read == -1) break
                                fos.write(buffer, 0, read)
                                written += read
                            }
                        }
                        if (destFile.exists()) destFile.delete()
                        if (!partFile.renameTo(destFile)) {
                            partFile.copyTo(destFile, overwrite = true)
                            partFile.delete()
                        }
                        extracted.add(
                            ExtractedRom(
                                file = destFile,
                                systemId = decision.systemId,
                                relativeDir = decision.relativeDir,
                                bytes = written,
                            ),
                        )
                    } catch (e: Exception) {
                        partFile.delete()
                        throw e
                    }
                } finally {
                    zis.closeEntry()
                }
            }
        }
        return extracted
    }
}
