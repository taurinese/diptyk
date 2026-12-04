package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RomScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `scans supported ROM extensions across systems and skips dotfiles and saves`() {
        val romsRoot = tmp.newFolder("ROMs")
        File(romsRoot, "gc").apply {
            mkdirs()
            File(this, "Metroid Prime (USA).rvz").writeText("rom")
            File(this, "._Metroid Prime (USA).rvz").writeText("mac-junk")
            File(this, "Metroid Prime.sav").writeText("save")
        }
        File(romsRoot, "ps2").apply {
            mkdirs()
            File(this, "Shadow of the Colossus (USA).chd").writeText("rom")
            File(this, "readme.txt").writeText("ignore")
        }
        File(romsRoot, "switch").apply {
            mkdirs()
            File(this, "Hollow Knight.nsp").writeText("rom")
            File(this, "Celeste.xci").writeText("rom")
        }
        File(romsRoot, "n3ds").apply {
            mkdirs()
            File(this, "Pokemon X (USA).cci").writeText("rom")
        }
        File(romsRoot, "nds").apply {
            mkdirs()
            File(this, "Chrono Trigger.nds").writeText("rom")
        }
        File(romsRoot, "snes").apply {
            mkdirs()
            File(this, "Super Metroid.zip").writeText("rom")
        }
        File(romsRoot, "psp").apply {
            mkdirs()
            File(this, "Persona 3 Portable.iso").writeText("rom")
        }

        val games = RomScanner(romsRoot).scanAll()
        val bySystem = games.groupBy { it.systemId }

        assertEquals(8, games.size)
        assertEquals(listOf("Metroid Prime"), bySystem[SystemId.GC]?.map { it.title })
        assertEquals(listOf("Shadow of the Colossus"), bySystem[SystemId.PS2]?.map { it.title })
        assertEquals(listOf("Celeste", "Hollow Knight"), bySystem[SystemId.SWITCH]?.map { it.title })
        assertEquals(listOf("Pokemon X"), bySystem[SystemId.N3DS]?.map { it.title })
        assertEquals(listOf("Chrono Trigger"), bySystem[SystemId.NDS]?.map { it.title })
        assertEquals(listOf("Super Metroid"), bySystem[SystemId.SNES]?.map { it.title })
        assertEquals(listOf("Persona 3 Portable"), bySystem[SystemId.PSP]?.map { it.title })
    }

    @Test
    fun `returns empty list cleanly when ROMs root does not exist or is empty`() {
        val missing = File(tmp.root, "does-not-exist")
        assertTrue(RomScanner(missing).scanAll().isEmpty())

        val empty = tmp.newFolder("emptyROMs")
        assertTrue(RomScanner(empty).scanAll().isEmpty())
    }

    @Test
    fun `scanSystem filters to requested system only`() {
        val romsRoot = tmp.newFolder("ROMs2")
        File(romsRoot, "gc").apply {
            mkdirs()
            File(this, "Luigi's Mansion (USA).rvz").writeText("rom")
        }
        File(romsRoot, "psx").apply {
            mkdirs()
            File(this, "Final Fantasy VII.chd").writeText("rom")
        }

        val gcGames = RomScanner(romsRoot).scanSystem(SystemId.GC)
        assertEquals(1, gcGames.size)
        assertEquals(SystemId.GC, gcGames.first().systemId)
        assertEquals("Luigi's Mansion", gcGames.first().title)
    }
}
