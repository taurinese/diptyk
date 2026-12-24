package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroSystemsTest {

    private val retroSystemIds = listOf(
        SystemId.MASTERSYSTEM,
        SystemId.NEOGEO,
        SystemId.PCENGINE,
        SystemId.ARCADE,
    )

    @Test
    fun `registry exposes all 22 systems with the ROM folders documented in AGENTS md`() {
        val documentedFolders = listOf(
            "nes", "snes", "gb", "gbc", "gba", "n64", "nds", "n3ds", "gc", "wii", "switch",
            "psx", "ps2", "psp", "psvita", "dreamcast", "megadrive", "mastersystem", "saturn",
            "arcade", "neogeo", "pcengine",
        )

        assertEquals(22, SystemRegistry.all.size)
        assertEquals(documentedFolders.toSet(), SystemRegistry.all.map { it.id.folderName }.toSet())
        assertEquals(SystemId.entries.size, SystemRegistry.all.size)
        documentedFolders.forEach { folder ->
            assertNotNull("Missing folder mapping for $folder", SystemRegistry.byFolderName(folder))
        }
    }

    @Test
    fun `four retro systems declare honest platform metadata`() {
        val sms = SystemRegistry.specFor(SystemId.MASTERSYSTEM)
        assertEquals("mastersystem", sms.id.folderName)
        assertEquals("Master System", sms.displayName)
        assertEquals(Brand.SEGA, sms.brand)
        assertEquals(TvStyle.CRT, sms.tvStyle)
        assertEquals(setOf("sms", "zip"), sms.extensions)

        val neogeo = SystemRegistry.specFor(SystemId.NEOGEO)
        assertEquals("neogeo", neogeo.id.folderName)
        assertEquals("Neo Geo", neogeo.displayName)
        assertEquals(Brand.SNK, neogeo.brand)
        assertEquals(TvStyle.CRT, neogeo.tvStyle)
        assertEquals(setOf("zip"), neogeo.extensions)

        val pcengine = SystemRegistry.specFor(SystemId.PCENGINE)
        assertEquals("pcengine", pcengine.id.folderName)
        assertEquals("PC Engine", pcengine.displayName)
        assertEquals(Brand.NEC, pcengine.brand)
        assertEquals(TvStyle.CRT, pcengine.tvStyle)
        assertEquals(setOf("pce", "sgx", "zip"), pcengine.extensions)

        val arcade = SystemRegistry.specFor(SystemId.ARCADE)
        assertEquals("arcade", arcade.id.folderName)
        assertEquals("Arcade", arcade.displayName)
        assertEquals(Brand.ARCADE, arcade.brand)
        assertEquals(TvStyle.CRT, arcade.tvStyle)
        assertEquals(setOf("zip"), arcade.extensions)
    }

    @Test
    fun `carousel groups 22 systems into six exclusive groups that sum to the registry`() {
        assertEquals(
            listOf(Brand.NINTENDO, Brand.SONY, Brand.SEGA, Brand.SNK, Brand.NEC, Brand.ARCADE),
            SystemRegistry.brands,
        )

        assertEquals(11, SystemRegistry.byBrand(Brand.NINTENDO).size)
        assertEquals(4, SystemRegistry.byBrand(Brand.SONY).size)
        assertEquals(4, SystemRegistry.byBrand(Brand.SEGA).size)
        assertEquals(1, SystemRegistry.byBrand(Brand.SNK).size)
        assertEquals(1, SystemRegistry.byBrand(Brand.NEC).size)
        assertEquals(1, SystemRegistry.byBrand(Brand.ARCADE).size)

        assertEquals(SystemRegistry.all.size, SystemRegistry.brands.sumOf { SystemRegistry.byBrand(it).size })
        SystemRegistry.all.forEach { spec ->
            assertTrue(
                "System ${spec.id} must belong to exactly one carousel group",
                SystemRegistry.byBrand(spec.brand).count { it.id == spec.id } == 1,
            )
        }

        // Master System joins Sega without reordering the existing Sega line-up
        assertEquals(
            listOf(SystemId.DREAMCAST, SystemId.MEGADRIVE, SystemId.SATURN, SystemId.MASTERSYSTEM),
            SystemRegistry.byBrand(Brand.SEGA).map { it.id },
        )
    }

    @Test
    fun `only real manufacturers are flagged as vendors in the carousel grouping`() {
        assertTrue(Brand.NINTENDO.isVendor)
        assertTrue(Brand.SONY.isVendor)
        assertTrue(Brand.SEGA.isVendor)
        assertTrue(Brand.SNK.isVendor)
        assertTrue(Brand.NEC.isVendor)
        assertFalse("Arcade is a multi-vendor platform group, not a manufacturer", Brand.ARCADE.isVendor)
        assertEquals("Arcade", Brand.ARCADE.displayName)
    }

    @Test
    fun `retro systems launch on RetroArch with their dedicated core and stock defaults`() {
        val expectedCores = mapOf(
            SystemId.MASTERSYSTEM to "genesis_plus_gx_libretro_android.so",
            SystemId.NEOGEO to "fbneo_libretro_android.so",
            SystemId.PCENGINE to "mednafen_pce_libretro_android.so",
            SystemId.ARCADE to "fbneo_libretro_android.so",
        )

        expectedCores.forEach { (systemId, coreFile) ->
            val spec = SystemRegistry.specFor(systemId)
            assertEquals("com.retroarch.aarch64", spec.emulatorPackage)
            val profile = spec.retroArch
            assertNotNull("$systemId must declare a RetroArch launch profile", profile)
            profile!!
            assertEquals(coreFile, profile.coreFile)
            assertEquals("/data/user/0/com.retroarch.aarch64/cores/$coreFile", profile.corePath)
            assertEquals(
                "/sdcard/Android/data/com.retroarch.aarch64/files/retroarch.cfg",
                profile.configFile,
            )
            assertEquals("com.android.inputmethod.latin/.LatinIME", profile.ime)
        }
    }

    @Test
    fun `every RetroArch hosted system declares a launch profile so LIBRETRO is never empty`() {
        val retroArchSystems = SystemRegistry.all.filter { it.emulatorPackage == RetroArchProfile.PACKAGE }
        assertEquals(12, retroArchSystems.size)
        retroArchSystems.forEach { spec ->
            assertNotNull("${spec.id} would launch RetroArch without a core", spec.retroArch)
            assertTrue("${spec.id} core file must be a .so", spec.retroArch!!.coreFile.endsWith(".so"))
        }
        SystemRegistry.all
            .filter { it.emulatorPackage != RetroArchProfile.PACKAGE }
            .forEach { spec ->
                assertEquals("${spec.id} is a standalone emulator, not RetroArch", null, spec.retroArch)
            }
    }

    @Test
    fun `retro systems reuse authentic or explicitly neutral case formats`() {
        assertEquals(CaseFormat.CLAMSHELL_SMS, SystemRegistry.specFor(SystemId.MASTERSYSTEM).caseFormat)
        assertEquals(CaseFormat.SHOCKBOX_AES, SystemRegistry.specFor(SystemId.NEOGEO).caseFormat)
        assertEquals(CaseFormat.HUCARD_PCE, SystemRegistry.specFor(SystemId.PCENGINE).caseFormat)
        assertEquals(CaseFormat.NEUTRAL_SLAB, SystemRegistry.specFor(SystemId.ARCADE).caseFormat)
    }

    @Test
    fun `systems without an original 3D model declare a shared neutral asset instead of a look-alike`() {
        retroSystemIds.forEach { systemId ->
            val model = SystemRegistry.specFor(systemId).consoleModel
            assertTrue("$systemId must not claim a dedicated console model", model is ConsoleModel.Generic)
            assertTrue((model as ConsoleModel.Generic).reason.isNotBlank())
        }

        assertEquals(NeutralAssets.RETRO_CONSOLE, SystemRegistry.specFor(SystemId.MASTERSYSTEM).consoleModelAsset)
        assertEquals(NeutralAssets.RETRO_CONSOLE, SystemRegistry.specFor(SystemId.NEOGEO).consoleModelAsset)
        assertEquals(NeutralAssets.RETRO_CONSOLE, SystemRegistry.specFor(SystemId.PCENGINE).consoleModelAsset)
        assertEquals(NeutralAssets.ARCADE_CABINET, SystemRegistry.specFor(SystemId.ARCADE).consoleModelAsset)

        val dedicated = SystemRegistry.all.filter { it.consoleModel is ConsoleModel.Dedicated }
        assertEquals(18, dedicated.size)
        dedicated.forEach { spec ->
            assertEquals("models/consoles/${spec.id.folderName}.glb", spec.consoleModelAsset)
        }
    }

    @Test
    fun `systems without an original studio render declare an explicit generic fallback`() {
        retroSystemIds.forEach { systemId ->
            val render = SystemRegistry.specFor(systemId).studioRender
            assertTrue("$systemId must not claim a dedicated Cycles render", render is StudioRender.GenericFallback)
            assertTrue((render as StudioRender.GenericFallback).reason.isNotBlank())
        }

        val dedicated = SystemRegistry.all.filter { it.studioRender is StudioRender.Dedicated }
        assertEquals(18, dedicated.size)
        assertTrue(dedicated.none { it.id in retroSystemIds })
    }

    @Test
    fun `Neo Geo and Arcade share the FBNeo core while staying separate library systems`() {
        val neogeo = SystemRegistry.specFor(SystemId.NEOGEO)
        val arcade = SystemRegistry.specFor(SystemId.ARCADE)

        assertEquals(neogeo.retroArch?.coreFile, arcade.retroArch?.coreFile)
        assertEquals("neogeo", neogeo.id.folderName)
        assertEquals("arcade", arcade.id.folderName)
        assertFalse(neogeo.caseFormat == arcade.caseFormat)
        assertFalse(neogeo.consoleModelAsset == arcade.consoleModelAsset)
        assertFalse(neogeo.displayName == arcade.displayName)
    }
}
