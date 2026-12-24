package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File
import java.util.zip.ZipFile

data class ExtractedRom(
    val file: File,
    val systemId: SystemId?,
    val relativeDir: String,
    val bytes: Long,
)

/** Why an archive entry never reached the library. */
enum class ZipSkipReason {
    DUPLICATE,
    UNSUPPORTED_EXTENSION,
    AMBIGUOUS_TARGET,
    INVALID_TARGET,
    UNSAFE_NAME,
    NESTED_ARCHIVE,
}

data class SkippedZipEntry(
    val name: String,
    val reason: ZipSkipReason,
    val candidates: List<SystemId> = emptyList(),
)

data class ZipExtraction(
    val roms: List<ExtractedRom>,
    val skipped: List<SkippedZipEntry>,
) {
    val skippedNames: List<String> get() = skipped.map { it.name }
}

/**
 * Safely extracts ROM/BIOS files from uploaded .zip archives in streaming chunks
 * with strict Zip-Slip sanitization and automatic extension-based routing.
 */
object ZipRomExtractor {

    /** Consoles whose emulator consumes the .zip dump as-is instead of a raw ROM file. */
    private val zipNativeSystems = setOf(SystemId.PSVITA, SystemId.ARCADE, SystemId.NEOGEO)

    private val trackExtensions = setOf("bin")

    fun acceptsIntactZip(explicitTarget: String?): Boolean {
        val target = explicitTarget?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val spec = SystemRegistry.byFolderName(target) ?: return false
        return spec.id in zipNativeSystems
    }

    fun shouldAutoUnzip(filename: String, explicitTarget: String?): Boolean {
        val ext = filename.substringAfterLast('.', "").lowercase()
        if (ext != "zip") return false
        return !acceptsIntactZip(explicitTarget)
    }

    fun extract(
        zipFile: File,
        storageRoot: File,
        explicitTarget: String? = null,
        onSkip: (String) -> Unit = {},
    ): List<ExtractedRom> {
        val extraction = extractDetailed(zipFile, storageRoot, explicitTarget)
        extraction.skipped.forEach { onSkip(it.name) }
        return extraction.roms
    }

    fun extractDetailed(
        zipFile: File,
        storageRoot: File,
        explicitTarget: String? = null,
    ): ZipExtraction {
        val roms = mutableListOf<ExtractedRom>()
        val skipped = mutableListOf<SkippedZipEntry>()
        ZipFile(zipFile).use { zip ->
            if (zip.size() > 10_000) throw java.io.IOException("Too many archive entries")
            val entries = zip.entries().toList()
            if (entries.sumOf { it.name.length.toLong() } > 1_000_000L) {
                throw java.io.IOException("Archive filenames too large")
            }
            val entryNames = entries.map { RomExtensionRouter.sanitizeFilename(it.name).lowercase() }.toSet()
            for (entry in entries) {
                if (entry.isDirectory || entry.name.contains("__MACOSX/")) continue
                val name = RomExtensionRouter.sanitizeFilename(entry.name)
                if (name.isEmpty()) {
                    skipped.add(SkippedZipEntry(entry.name, ZipSkipReason.UNSAFE_NAME))
                    continue
                }
                if (name.startsWith(".")) continue
                // Skip reports keep the archive path so duplicate sibling folders stay tellable apart.
                val label = entry.name.replace('\\', '/')
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension == "zip") {
                    skipped.add(SkippedZipEntry(label, ZipSkipReason.NESTED_ARCHIVE))
                    continue
                }
                val routingName = companionOf(name, extension, entryNames, explicitTarget) ?: name
                when (val decision = RomExtensionRouter.route(routingName, explicitTarget)) {
                    is RouteDecision.Direct -> {
                        val destination =
                            RomExtensionRouter.destinationFile(storageRoot, decision.relativeDir, name)
                        when {
                            destination == null -> skipped.add(SkippedZipEntry(label, ZipSkipReason.UNSAFE_NAME))
                            destination.exists() -> skipped.add(SkippedZipEntry(label, ZipSkipReason.DUPLICATE))
                            else -> {
                                val file = zip.getInputStream(entry).use { input ->
                                    ImportFile.receive(destination, input, entry.size, crc = entry.crc) {
                                        if (input.read() != -1) throw java.io.IOException("Unexpected entry size")
                                    }
                                }
                                if (file == null) {
                                    skipped.add(SkippedZipEntry(label, ZipSkipReason.DUPLICATE))
                                } else {
                                    roms.add(ExtractedRom(file, decision.systemId, decision.relativeDir, entry.size))
                                }
                            }
                        }
                    }
                    is RouteDecision.Ambiguous -> skipped.add(
                        SkippedZipEntry(label, ZipSkipReason.AMBIGUOUS_TARGET, decision.candidates),
                    )
                    is RouteDecision.InvalidTarget -> skipped.add(
                        SkippedZipEntry(label, ZipSkipReason.INVALID_TARGET, decision.candidates),
                    )
                    is RouteDecision.Unsupported -> skipped.add(
                        SkippedZipEntry(label, ZipSkipReason.UNSUPPORTED_EXTENSION),
                    )
                }
            }
        }
        return ZipExtraction(roms, skipped)
    }

    /**
     * A `.bin` track follows the console of its sibling `.cue`/`.gdi`/`.m3u` so disc tracks stay
     * in the same folder. Nothing is inferred when the caller pinned a target.
     */
    private fun companionOf(
        name: String,
        extension: String,
        entryNames: Set<String>,
        explicitTarget: String?,
    ): String? {
        if (extension !in trackExtensions || !explicitTarget.isNullOrBlank()) return null
        val base = name.substringBeforeLast('.', "").lowercase()
        if (base.isEmpty()) return null
        val sibling = listOf("cue", "gdi", "m3u").firstOrNull { "$base.$it" in entryNames } ?: return null
        return "$base.$sibling"
    }
}
