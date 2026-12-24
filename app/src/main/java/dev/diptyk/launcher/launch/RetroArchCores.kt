package dev.diptyk.launcher.launch

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

/**
 * RetroArch libretro cores offered in the picker as an alternative to the system default.
 * The list is a closed allowlist: `LIBRETRO` extras are only ever built from an id in it.
 */
object RetroArchCores {

    data class Core(val id: String, val label: String)

    private val alternatives: Map<SystemId, List<Core>> = mapOf(
        SystemId.SNES to listOf(
            Core("bsnes_libretro_android.so", "RetroArch · bsnes"),
            Core("snes9x2010_libretro_android.so", "RetroArch · Snes9x 2010"),
            Core("mesen-s_libretro_android.so", "RetroArch · Mesen-S"),
        ),
        SystemId.NES to listOf(
            Core("fceumm_libretro_android.so", "RetroArch · FCEUmm"),
            Core("quicknes_libretro_android.so", "RetroArch · QuickNES"),
        ),
        SystemId.GBA to listOf(
            Core("vba_next_libretro_android.so", "RetroArch · VBA Next"),
            Core("gpsp_libretro_android.so", "RetroArch · gpSP"),
        ),
        SystemId.GB to listOf(Core("sameboy_libretro_android.so", "RetroArch · SameBoy")),
        SystemId.GBC to listOf(Core("sameboy_libretro_android.so", "RetroArch · SameBoy")),
        SystemId.N64 to listOf(
            Core("mupen64plus_next_gles2_libretro_android.so", "RetroArch · Mupen64Plus GLES2"),
            Core("parallel_n64_libretro_android.so", "RetroArch · ParaLLEl N64"),
        ),
        SystemId.MEGADRIVE to listOf(Core("picodrive_libretro_android.so", "RetroArch · PicoDrive")),
        SystemId.SATURN to listOf(Core("kronos_libretro_android.so", "RetroArch · Kronos")),
        SystemId.PSX to listOf(
            Core("swanstation_libretro_android.so", "RetroArch · SwanStation"),
            Core("pcsx_rearmed_libretro_android.so", "RetroArch · PCSX-ReARMed"),
        ),
    )

    /** Registry defaults, kept known so a stored pick survives a catalog change. */
    private val registryCores: Set<String> = SystemRegistry.all.mapNotNull { it.retroArch?.coreFile }.toSet()

    private val known: Set<String> = registryCores + alternatives.values.flatten().map { it.id }

    /** Alternate cores for [systemId], excluding the registry default offered as its own entry. */
    fun coresFor(systemId: SystemId): List<Core> {
        val default = SystemRegistry.specFor(systemId).retroArch?.coreFile
        return alternatives[systemId].orEmpty().filter { it.id != default }
    }

    fun isKnown(coreId: String): Boolean = coreId in known
}
