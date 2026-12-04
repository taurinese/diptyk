package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import java.io.File

sealed class RouteDecision {
    data class Direct(val relativeDir: String, val systemId: SystemId?) : RouteDecision()
    data class Ambiguous(val candidates: List<SystemId>) : RouteDecision()
    data class Unsupported(val extension: String) : RouteDecision()
}

object RomExtensionRouter {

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
        "bin" to RouteDecision.Direct("BIOS", null),
    )

    private val ambiguousMap: Map<String, List<SystemId>> = mapOf(
        "chd" to listOf(SystemId.PS2, SystemId.PSX, SystemId.PSP, SystemId.DREAMCAST, SystemId.SATURN),
        "iso" to listOf(SystemId.GC, SystemId.WII, SystemId.PS2, SystemId.PSX, SystemId.PSP, SystemId.SATURN),
        "cso" to listOf(SystemId.PS2, SystemId.PSP),
        "cue" to listOf(SystemId.PSX, SystemId.SATURN),
        "pbp" to listOf(SystemId.PSX, SystemId.PSP),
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
        ),
    )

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

    fun route(filename: String, explicitTarget: String? = null): RouteDecision {
        val safeName = sanitizeFilename(filename)
        if (safeName.isEmpty()) return RouteDecision.Unsupported("")

        val normalizedTarget = explicitTarget?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (normalizedTarget != null) {
            if (normalizedTarget == "bios") {
                return RouteDecision.Direct("BIOS", null)
            }
            val spec = SystemRegistry.byFolderName(normalizedTarget)
            if (spec != null) {
                return RouteDecision.Direct("ROMs/${spec.id.folderName}", spec.id)
            }
        }

        val ext = safeName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return RouteDecision.Unsupported("")

        directMap[ext]?.let { return it }
        ambiguousMap[ext]?.let { return RouteDecision.Ambiguous(it) }
        return RouteDecision.Unsupported(ext)
    }

    fun resolveDestinationFile(
        storageRoot: File,
        filename: String,
        explicitTarget: String? = null,
    ): File? {
        val safeName = sanitizeFilename(filename)
        if (safeName.isEmpty()) return null
        val decision = route(safeName, explicitTarget) as? RouteDecision.Direct ?: return null
        val targetDir = File(storageRoot, decision.relativeDir)
        val candidate = File(targetDir, safeName)

        val canonicalRoot = storageRoot.canonicalPath
        val canonicalCandidate = candidate.canonicalPath
        if (!canonicalCandidate.startsWith(canonicalRoot + File.separator)) {
            return null
        }
        return candidate
    }
}
