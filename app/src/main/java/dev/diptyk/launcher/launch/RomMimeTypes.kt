package dev.diptyk.launcher.launch

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

/**
 * MIME types used to ask the system which installed apps can open a system's ROMs.
 * Emulators register either a family-specific type or a wildcard, so the finder queries both.
 */
object RomMimeTypes {

    const val ANY = "*/*"

    private val bySystem: Map<SystemId, String> = mapOf(
        SystemId.NES to "application/x-nes-rom",
        SystemId.SNES to "application/x-snes-rom",
        SystemId.GB to "application/x-gameboy-rom",
        SystemId.GBC to "application/x-gameboy-color-rom",
        SystemId.GBA to "application/x-gba-rom",
        SystemId.N64 to "application/x-n64-rom",
        SystemId.NDS to "application/x-nintendo-ds-rom",
        SystemId.N3DS to "application/x-nintendo-3ds-rom",
        SystemId.PSX to "application/x-psx-rom",
        SystemId.PS2 to "application/x-ps2-rom",
        SystemId.PSP to "application/x-psp-rom",
        SystemId.DREAMCAST to "application/x-dreamcast-rom",
        SystemId.MEGADRIVE to "application/x-genesis-rom",
        SystemId.SATURN to "application/x-saturn-rom",
    )

    fun forSystem(systemId: SystemId): String = bySystem[systemId] ?: ANY

    /** Representative ROM file name used when probing handlers for [systemId]. */
    fun sampleFileName(systemId: SystemId): String {
        val extension = SystemRegistry.specFor(systemId).extensions.firstOrNull() ?: "bin"
        return "sample.$extension"
    }
}
