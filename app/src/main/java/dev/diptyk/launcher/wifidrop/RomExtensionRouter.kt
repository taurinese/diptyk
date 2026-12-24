package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File

sealed class RouteDecision {
    data class Direct(val relativeDir: String, val systemId: SystemId?) : RouteDecision()
    data class Ambiguous(val candidates: List<SystemId>) : RouteDecision()
    data class Unsupported(val extension: String) : RouteDecision()

    /** The caller forced a target that cannot host this extension. */
    data class InvalidTarget(
        val extension: String,
        val target: String,
        val candidates: List<SystemId>,
    ) : RouteDecision()
}

object RomExtensionRouter {

    const val BIOS_FOLDER = "bios"

    private val directMap: Map<String, RouteDecision.Direct> = mapOf(
        "rvz" to RouteDecision.Direct("ROMs/gc", SystemId.GC),
        "gcm" to RouteDecision.Direct("ROMs/gc", SystemId.GC),
        "gcz" to RouteDecision.Direct("ROMs/gc", SystemId.GC),
        "wbfs" to RouteDecision.Direct("ROMs/wii", SystemId.WII),
        "nsp" to RouteDecision.Direct("ROMs/switch", SystemId.SWITCH),
        "xci" to RouteDecision.Direct("ROMs/switch", SystemId.SWITCH),
        "nca" to RouteDecision.Direct("ROMs/switch", SystemId.SWITCH),
        "cci" to RouteDecision.Direct("ROMs/n3ds", SystemId.N3DS),
        "3ds" to RouteDecision.Direct("ROMs/n3ds", SystemId.N3DS),
        "cxi" to RouteDecision.Direct("ROMs/n3ds", SystemId.N3DS),
        "nds" to RouteDecision.Direct("ROMs/nds", SystemId.NDS),
        "dsi" to RouteDecision.Direct("ROMs/nds", SystemId.NDS),
        "vpk" to RouteDecision.Direct("ROMs/psvita", SystemId.PSVITA),
        "cdi" to RouteDecision.Direct("ROMs/dreamcast", SystemId.DREAMCAST),
        "gdi" to RouteDecision.Direct("ROMs/dreamcast", SystemId.DREAMCAST),
        "sfc" to RouteDecision.Direct("ROMs/snes", SystemId.SNES),
        "smc" to RouteDecision.Direct("ROMs/snes", SystemId.SNES),
        "nes" to RouteDecision.Direct("ROMs/nes", SystemId.NES),
        "gba" to RouteDecision.Direct("ROMs/gba", SystemId.GBA),
        "gbc" to RouteDecision.Direct("ROMs/gbc", SystemId.GBC),
        "gb" to RouteDecision.Direct("ROMs/gb", SystemId.GB),
        "z64" to RouteDecision.Direct("ROMs/n64", SystemId.N64),
        "n64" to RouteDecision.Direct("ROMs/n64", SystemId.N64),
        "v64" to RouteDecision.Direct("ROMs/n64", SystemId.N64),
        "md" to RouteDecision.Direct("ROMs/megadrive", SystemId.MEGADRIVE),
        "gen" to RouteDecision.Direct("ROMs/megadrive", SystemId.MEGADRIVE),
    )

    private val ambiguousMap: Map<String, List<SystemId>> = mapOf(
        "chd" to listOf(SystemId.PS2, SystemId.PSX, SystemId.PSP, SystemId.DREAMCAST, SystemId.SATURN),
        "iso" to listOf(SystemId.GC, SystemId.WII, SystemId.PS2, SystemId.PSX, SystemId.PSP, SystemId.SATURN),
        "cso" to listOf(SystemId.PS2, SystemId.PSP),
        "cue" to listOf(SystemId.PSX, SystemId.SATURN),
        "pbp" to listOf(SystemId.PSX, SystemId.PSP),
        // A bare track/dump stays ambiguous: it is never assumed to be a BIOS file.
        "bin" to listOf(SystemId.PSX, SystemId.SATURN, SystemId.MEGADRIVE, SystemId.DREAMCAST),
        "zip" to listOf(
            SystemId.SNES,
            SystemId.NES,
            SystemId.GBA,
            SystemId.GBC,
            SystemId.GB,
            SystemId.N64,
            SystemId.MEGADRIVE,
            SystemId.NDS,
            SystemId.PSVITA,
            SystemId.MASTERSYSTEM,
            SystemId.PCENGINE,
            SystemId.NEOGEO,
            SystemId.ARCADE,
        ),
    )

    /** Track/dump extensions a console accepts on top of the ones SystemRegistry declares. */
    private val consoleExtras: Map<SystemId, Set<String>> = mapOf(
        SystemId.PSX to setOf("bin"),
        SystemId.SATURN to setOf("bin"),
        SystemId.DREAMCAST to setOf("bin"),
    )

    /** Irregular BIOS dump names accepted when the BIOS target is explicit. */
    private val biosExtensions = setOf("bin", "rom", "img", "bios", "hex")

    private val acceptedBySystem: Map<SystemId, Set<String>> = SystemRegistry.all.associate { spec ->
        spec.id to (spec.extensions + consoleExtras[spec.id].orEmpty())
    }

    private val systemsByExtension: Map<String, List<SystemId>> = buildMap {
        for (spec in SystemRegistry.all) {
            for (extension in acceptedBySystem.getValue(spec.id)) {
                put(extension, get(extension).orEmpty() + spec.id)
            }
        }
    }

    private val knownExtensions: Set<String> = directMap.keys + ambiguousMap.keys + systemsByExtension.keys

    private val trackExtensions = setOf("bin")
    private val trackCompanions = listOf("cue", "gdi", "m3u")
    private val trackSystems = listOf(SystemId.PSX, SystemId.SATURN, SystemId.DREAMCAST)

    /**
     * Strips any directory traversal components, null bytes, or control characters.
     */
    fun sanitizeFilename(rawName: String): String {
        val noNulls = rawName.replace("\u0000", "").trim()
        val lastSegment = noNulls
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("..", "")
            .trimStart('.', ' ')
            .trim()
        return lastSegment.filter { it.code >= 32 && it != '/' && it != '\\' }
    }

    fun acceptedExtensions(systemId: SystemId): Set<String> = acceptedBySystem[systemId].orEmpty()

    /** Consoles that accept [extension], in registry order, for disambiguation payloads. */
    fun candidatesFor(extension: String): List<SystemId> = systemsByExtension[extension.lowercase()].orEmpty()

    fun route(filename: String, explicitTarget: String? = null): RouteDecision {
        val safeName = sanitizeFilename(filename)
        if (safeName.isEmpty()) return RouteDecision.Unsupported("")

        val ext = safeName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return RouteDecision.Unsupported("")

        val target = normalizeTarget(explicitTarget)
        if (target != null) {
            if (target == BIOS_FOLDER) {
                return when {
                    ext in biosExtensions -> RouteDecision.Direct("BIOS", null)
                    // A console ROM is never accepted as a BIOS dump.
                    ext in knownExtensions -> RouteDecision.InvalidTarget(ext, target, candidatesFor(ext))
                    else -> RouteDecision.Direct("BIOS", null)
                }
            }
            val spec = SystemRegistry.byFolderName(target)
            if (spec != null) {
                return if (ext in acceptedExtensions(spec.id)) {
                    RouteDecision.Direct("ROMs/${spec.id.folderName}", spec.id)
                } else {
                    RouteDecision.InvalidTarget(ext, target, candidatesFor(ext))
                }
            }
            // An unknown target carries no constraint: fall back to extension routing.
        }

        directMap[ext]?.let { return it }
        ambiguousMap[ext]?.let { return RouteDecision.Ambiguous(it) }
        val candidates = candidatesFor(ext)
        return when (candidates.size) {
            0 -> RouteDecision.Unsupported(ext)
            1 -> RouteDecision.Direct("ROMs/${candidates.single().folderName}", candidates.single())
            else -> RouteDecision.Ambiguous(candidates)
        }
    }

    /**
     * Returns the folder name of the console already holding a `.cue`/`.gdi`/`.m3u` companion
     * for [filename], so a loose `.bin` track lands next to the disc it belongs to.
     */
    fun existingTrackTarget(storageRoot: File, filename: String): String? {
        val safeName = sanitizeFilename(filename)
        val extension = safeName.substringAfterLast('.', "").lowercase()
        if (extension !in trackExtensions) return null
        val base = safeName.substringBeforeLast('.', "")
        if (base.isEmpty()) return null
        return trackSystems.firstOrNull { system ->
            val dir = File(storageRoot, "ROMs/${system.folderName}")
            trackCompanions.any { companion -> File(dir, "$base.$companion").isFile }
        }?.folderName
    }

    fun resolveDestinationFile(
        storageRoot: File,
        filename: String,
        explicitTarget: String? = null,
    ): File? {
        val decision = route(filename, explicitTarget) as? RouteDecision.Direct ?: return null
        return destinationFile(storageRoot, decision.relativeDir, filename)
    }

    /** Builds the on-disk destination of a resolved decision, refusing anything outside [storageRoot]. */
    fun destinationFile(storageRoot: File, relativeDir: String, filename: String): File? {
        val safeName = sanitizeFilename(filename)
        if (safeName.isEmpty()) return null
        val candidate = File(File(storageRoot, relativeDir), safeName)
        val canonicalRoot = storageRoot.canonicalPath
        val canonicalCandidate = candidate.canonicalPath
        if (!canonicalCandidate.startsWith(canonicalRoot + File.separator)) return null
        return candidate
    }

    private fun normalizeTarget(explicitTarget: String?): String? =
        explicitTarget?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
}
