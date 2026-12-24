package dev.diptyk.launcher.library

/**
 * Carousel grouping shown on Display 4.
 * [isVendor] is false for groups that collect hardware from several manufacturers:
 * the [ARCADE] group is a platform bucket, not a company.
 */
enum class Brand(val displayName: String, val isVendor: Boolean = true) {
    NINTENDO("Nintendo"),
    SONY("Sony"),
    SEGA("Sega"),
    SNK("SNK"),
    NEC("NEC"),
    ARCADE("Arcade", isVendor = false),
}

enum class TvStyle {
    CRT,
    OLED,
}

enum class CaseFormat(
    val widthMeters: Float,
    val heightMeters: Float,
    val depthMeters: Float,
    val modelAsset: String,
    val shellColorHex: Int,
) {
    DVD_GC(0.136f, 0.190f, 0.017f, "models/case_dvd.glb", 0x121318),
    DVD_PS2(0.136f, 0.190f, 0.017f, "models/case_dvd.glb", 0x0C2461),
    SWITCH_SLIM(0.105f, 0.170f, 0.011f, "models/case_switch.glb", 0xC8191E),
    SQUARE_3DS(0.136f, 0.125f, 0.015f, "models/case_3ds.glb", 0xE4E6EC),
    JEWEL_PS1(0.142f, 0.125f, 0.011f, "models/case_ps1.glb", 0x111216),
    LANDSCAPE_SNES(0.178f, 0.126f, 0.026f, "models/case_snes.glb", 0x1C1D22),
    CLAMSHELL_SMS(0.135f, 0.185f, 0.026f, "models/case_clamshell.glb", 0x1B1C22),
    SHOCKBOX_AES(0.192f, 0.138f, 0.032f, "models/case_shockbox.glb", 0x101319),
    HUCARD_PCE(0.088f, 0.094f, 0.012f, "models/case_hucard.glb", 0xE7E1D3),

    /**
     * Explicit neutral slab for hardware that never shipped in a retail case
     * (arcade boards). It does not imitate any specific console packaging.
     */
    NEUTRAL_SLAB(0.120f, 0.160f, 0.014f, "models/case_neutral.glb", 0x2C2F36),
}

enum class SystemId(val folderName: String) {
    GC("gc"),
    WII("wii"),
    PS2("ps2"),
    PSX("psx"),
    SWITCH("switch"),
    N3DS("n3ds"),
    NDS("nds"),
    PSP("psp"),
    PSVITA("psvita"),
    DREAMCAST("dreamcast"),
    SNES("snes"),
    NES("nes"),
    GBA("gba"),
    GBC("gbc"),
    GB("gb"),
    N64("n64"),
    MEGADRIVE("megadrive"),
    SATURN("saturn"),
    MASTERSYSTEM("mastersystem"),
    NEOGEO("neogeo"),
    PCENGINE("pcengine"),
    ARCADE("arcade"),
}

/**
 * Provenance of the bundled 3D console mesh.
 * [Generic] states that no original model of this hardware exists in the APK and
 * the carousel shows a shared, unbranded mesh instead of a look-alike.
 */
sealed class ConsoleModel {
    abstract val asset: String

    data class Dedicated(override val asset: String) : ConsoleModel()

    data class Generic(override val asset: String, val reason: String) : ConsoleModel()
}

/**
 * Provenance of the Display 0 studio render for a system.
 */
sealed class StudioRender {
    /** Dedicated original render bundled as `studio/<folder>_<state>.webp`. */
    data object Dedicated : StudioRender()

    /** No original render exists: the studio resolves the neutral CRT/OLED plate. */
    data class GenericFallback(val reason: String) : StudioRender()
}

/**
 * RetroArch launch defaults. `ROM`, `LIBRETRO`, `CONFIGFILE` and `IME` are the
 * documented extras of `RetroActivityFuture`; every launch profile carries the
 * core file it needs so [buildIntent][dev.diptyk.launcher.launch.EmulatorLauncher.buildIntent]
 * can never start RetroArch with an empty core path.
 */
data class RetroArchProfile(
    val coreFile: String,
    val configFile: String = DEFAULT_CONFIG_FILE,
    val ime: String = DEFAULT_IME,
) {
    val corePath: String
        get() = "$CORES_DIR/$coreFile"

    companion object {
        const val PACKAGE = "com.retroarch.aarch64"
        const val ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"
        const val CORES_DIR = "/data/user/0/com.retroarch.aarch64/cores"
        const val DEFAULT_CONFIG_FILE = "/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg"
        const val DEFAULT_IME = "com.android.inputmethod.latin/.LatinIME"
    }
}

/** Shared original neutral meshes for hardware without a dedicated model. */
object NeutralAssets {
    const val RETRO_CONSOLE = "models/consoles/generic_retro_console.glb"
    const val ARCADE_CABINET = "models/consoles/generic_arcade_cabinet.glb"
}

private const val GENERIC_CONSOLE_MODEL_REASON =
    "No original model of this hardware is bundled: the carousel shows the shared neutral console mesh."
private const val GENERIC_ARCADE_MODEL_REASON =
    "No original arcade hardware is bundled: the carousel shows the shared neutral bartop cabinet mesh."
private const val GENERIC_STUDIO_RENDER_REASON =
    "No original Cycles render of this hardware is bundled: the studio resolves the neutral CRT plate."

data class SystemSpec(
    val id: SystemId,
    val brand: Brand,
    val displayName: String,
    val tvStyle: TvStyle,
    val caseFormat: CaseFormat,
    val extensions: Set<String>,
    val emulatorPackage: String,
    val emulatorLabel: String,
    val retroArch: RetroArchProfile? = null,
    val libretroThumbRepo: String? = null,
    val consoleModel: ConsoleModel = ConsoleModel.Dedicated("models/consoles/${id.folderName}.glb"),
    val studioRender: StudioRender = StudioRender.Dedicated,
) {
    /** Asset path loaded by the Filament console carousel. */
    val consoleModelAsset: String
        get() = consoleModel.asset
}

object SystemRegistry {

    val brands: List<Brand> = listOf(
        Brand.NINTENDO,
        Brand.SONY,
        Brand.SEGA,
        Brand.SNK,
        Brand.NEC,
        Brand.ARCADE,
    )

    val all: List<SystemSpec> = listOf(
        SystemSpec(
            id = SystemId.GC,
            brand = Brand.NINTENDO,
            displayName = "GameCube",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_GC,
            extensions = setOf("rvz", "iso", "gcm", "ciso", "gcz"),
            emulatorPackage = "org.dolphinemu.dolphinemu",
            emulatorLabel = "Dolphin · 1080p Vulkan",
            libretroThumbRepo = "Nintendo_-_GameCube",
        ),
        SystemSpec(
            id = SystemId.WII,
            brand = Brand.NINTENDO,
            displayName = "Wii",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_GC,
            extensions = setOf("rvz", "wbfs", "iso", "ciso"),
            emulatorPackage = "org.dolphinemu.dolphinemu",
            emulatorLabel = "Dolphin · 1080p Vulkan",
            libretroThumbRepo = "Nintendo_-_Wii",
        ),
        SystemSpec(
            id = SystemId.PS2,
            brand = Brand.SONY,
            displayName = "PlayStation 2",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_PS2,
            extensions = setOf("chd", "iso", "cso", "gz"),
            emulatorPackage = "com.armsx2",
            emulatorLabel = "ARMSX2 · 1080p",
            libretroThumbRepo = "Sony_-_PlayStation_2",
        ),
        SystemSpec(
            id = SystemId.PSX,
            brand = Brand.SONY,
            displayName = "PlayStation",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.JEWEL_PS1,
            extensions = setOf("chd", "cue", "pbp", "m3u", "iso"),
            emulatorPackage = "com.github.stenzek.duckstation",
            emulatorLabel = "DuckStation · 5× PGXP",
            libretroThumbRepo = "Sony_-_PlayStation",
        ),
        SystemSpec(
            id = SystemId.SWITCH,
            brand = Brand.NINTENDO,
            displayName = "Nintendo Switch",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SWITCH_SLIM,
            extensions = setOf("nsp", "xci", "nca"),
            emulatorPackage = "dev.eden.eden_emulator",
            emulatorLabel = "Eden · Turnip",
            libretroThumbRepo = null,
        ),
        SystemSpec(
            id = SystemId.N3DS,
            brand = Brand.NINTENDO,
            displayName = "Nintendo 3DS",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SQUARE_3DS,
            extensions = setOf("cci", "3ds", "cxi", "app"),
            emulatorPackage = "org.azahar_emu.azahar",
            emulatorLabel = "Azahar · Dual Screen",
            libretroThumbRepo = "Nintendo_-_Nintendo_3DS",
        ),
        SystemSpec(
            id = SystemId.NDS,
            brand = Brand.NINTENDO,
            displayName = "Nintendo DS",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SQUARE_3DS,
            extensions = setOf("nds", "dsi", "zip"),
            emulatorPackage = "me.magnum.melonds",
            emulatorLabel = "MelonDS · Dual Screen",
            libretroThumbRepo = "Nintendo_-_Nintendo_DS",
        ),
        SystemSpec(
            id = SystemId.PSP,
            brand = Brand.SONY,
            displayName = "PSP",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SWITCH_SLIM,
            extensions = setOf("chd", "iso", "cso", "pbp"),
            emulatorPackage = "org.ppsspp.ppsspp",
            emulatorLabel = "PPSSPP · 4× Vulkan",
            libretroThumbRepo = "Sony_-_PlayStation_Portable",
        ),
        SystemSpec(
            id = SystemId.PSVITA,
            brand = Brand.SONY,
            displayName = "PS Vita",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SWITCH_SLIM,
            extensions = setOf("zip", "vpk"),
            emulatorPackage = "org.vita3k.emulator",
            emulatorLabel = "Vita3K · 2× Vulkan",
            libretroThumbRepo = "Sony_-_PlayStation_Vita",
        ),
        SystemSpec(
            id = SystemId.DREAMCAST,
            brand = Brand.SEGA,
            displayName = "Dreamcast",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.JEWEL_PS1,
            extensions = setOf("chd", "cdi", "gdi", "m3u"),
            emulatorPackage = "com.flycast.emulator",
            emulatorLabel = "Flycast · 1080p",
            libretroThumbRepo = "Sega_-_Dreamcast",
        ),
        SystemSpec(
            id = SystemId.SNES,
            brand = Brand.NINTENDO,
            displayName = "Super Nintendo",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.LANDSCAPE_SNES,
            extensions = setOf("sfc", "smc", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Snes9x",
            retroArch = RetroArchProfile("snes9x_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Super_Nintendo_Entertainment_System",
        ),
        SystemSpec(
            id = SystemId.NES,
            brand = Brand.NINTENDO,
            displayName = "NES",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_GC,
            extensions = setOf("nes", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Nestopia",
            retroArch = RetroArchProfile("nestopia_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Nintendo_Entertainment_System",
        ),
        SystemSpec(
            id = SystemId.GBA,
            brand = Brand.NINTENDO,
            displayName = "Game Boy Advance",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SQUARE_3DS,
            extensions = setOf("gba", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · mGBA",
            retroArch = RetroArchProfile("mgba_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Game_Boy_Advance",
        ),
        SystemSpec(
            id = SystemId.GBC,
            brand = Brand.NINTENDO,
            displayName = "Game Boy Color",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SQUARE_3DS,
            extensions = setOf("gbc", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Gambatte",
            retroArch = RetroArchProfile("gambatte_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Game_Boy_Color",
        ),
        SystemSpec(
            id = SystemId.GB,
            brand = Brand.NINTENDO,
            displayName = "Game Boy",
            tvStyle = TvStyle.OLED,
            caseFormat = CaseFormat.SQUARE_3DS,
            extensions = setOf("gb", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Gambatte",
            retroArch = RetroArchProfile("gambatte_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Game_Boy",
        ),
        SystemSpec(
            id = SystemId.N64,
            brand = Brand.NINTENDO,
            displayName = "Nintendo 64",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.LANDSCAPE_SNES,
            extensions = setOf("z64", "n64", "v64", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Mupen64Plus",
            retroArch = RetroArchProfile("mupen64plus_next_gles3_libretro_android.so"),
            libretroThumbRepo = "Nintendo_-_Nintendo_64",
        ),
        SystemSpec(
            id = SystemId.MEGADRIVE,
            brand = Brand.SEGA,
            displayName = "Mega Drive",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_GC,
            extensions = setOf("md", "gen", "bin", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Genesis Plus GX",
            retroArch = RetroArchProfile("genesis_plus_gx_libretro_android.so"),
            libretroThumbRepo = "Sega_-_Mega_Drive_-_Genesis",
        ),
        SystemSpec(
            id = SystemId.SATURN,
            brand = Brand.SEGA,
            displayName = "Saturn",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.DVD_GC,
            extensions = setOf("chd", "cue", "iso", "m3u"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · YabaSanshiro",
            retroArch = RetroArchProfile("yabasanshiro_libretro_android.so"),
            libretroThumbRepo = "Sega_-_Saturn",
        ),
        SystemSpec(
            id = SystemId.MASTERSYSTEM,
            brand = Brand.SEGA,
            displayName = "Master System",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.CLAMSHELL_SMS,
            extensions = setOf("sms", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Genesis Plus GX",
            retroArch = RetroArchProfile("genesis_plus_gx_libretro_android.so"),
            libretroThumbRepo = "Sega_-_Master_System_-_Mark_III",
            consoleModel = ConsoleModel.Generic(NeutralAssets.RETRO_CONSOLE, GENERIC_CONSOLE_MODEL_REASON),
            studioRender = StudioRender.GenericFallback(GENERIC_STUDIO_RENDER_REASON),
        ),
        SystemSpec(
            id = SystemId.NEOGEO,
            brand = Brand.SNK,
            displayName = "Neo Geo",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.SHOCKBOX_AES,
            extensions = setOf("zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · FBNeo",
            retroArch = RetroArchProfile("fbneo_libretro_android.so"),
            libretroThumbRepo = "SNK_-_Neo_Geo_-_AES",
            consoleModel = ConsoleModel.Generic(NeutralAssets.RETRO_CONSOLE, GENERIC_CONSOLE_MODEL_REASON),
            studioRender = StudioRender.GenericFallback(GENERIC_STUDIO_RENDER_REASON),
        ),
        SystemSpec(
            id = SystemId.PCENGINE,
            brand = Brand.NEC,
            displayName = "PC Engine",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.HUCARD_PCE,
            extensions = setOf("pce", "sgx", "zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · Beetle PCE",
            retroArch = RetroArchProfile("mednafen_pce_libretro_android.so"),
            libretroThumbRepo = "NEC_-_PC_Engine_-_TurboGrafx_16",
            consoleModel = ConsoleModel.Generic(NeutralAssets.RETRO_CONSOLE, GENERIC_CONSOLE_MODEL_REASON),
            studioRender = StudioRender.GenericFallback(GENERIC_STUDIO_RENDER_REASON),
        ),
        SystemSpec(
            id = SystemId.ARCADE,
            brand = Brand.ARCADE,
            displayName = "Arcade",
            tvStyle = TvStyle.CRT,
            caseFormat = CaseFormat.NEUTRAL_SLAB,
            extensions = setOf("zip"),
            emulatorPackage = RetroArchProfile.PACKAGE,
            emulatorLabel = "RetroArch · FBNeo",
            retroArch = RetroArchProfile("fbneo_libretro_android.so"),
            libretroThumbRepo = "FBNeo_-_Arcade_Games",
            consoleModel = ConsoleModel.Generic(NeutralAssets.ARCADE_CABINET, GENERIC_ARCADE_MODEL_REASON),
            studioRender = StudioRender.GenericFallback(GENERIC_STUDIO_RENDER_REASON),
        ),
    )

    private val byId = all.associateBy { it.id }
    private val byFolder = all.associateBy { it.id.folderName }
    private val groupedByBrand = brands.associateWith { brand -> all.filter { it.brand == brand } }

    fun specFor(id: SystemId): SystemSpec = byId.getValue(id)
    fun byFolderName(folder: String): SystemSpec? = byFolder[folder.lowercase()]
    fun byBrand(brand: Brand): List<SystemSpec> = groupedByBrand[brand].orEmpty()
}
