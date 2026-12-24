package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class RomScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun rom(dir: File, relativeName: String): File {
        val file = File(dir, relativeName)
        file.parentFile?.mkdirs()
        file.writeText("rom")
        return file
    }

    private fun symlink(link: File, target: File): Boolean = runCatching {
        link.parentFile?.mkdirs()
        Files.createSymbolicLink(link.toPath(), target.toPath())
        true
    }.getOrDefault(false)

    private fun reportOf(root: File): RootScanReport =
        RomScanner(root).scan().roots.first()

    private fun RootScanReport.system(id: SystemId): SystemScanReport =
        systems.first { it.systemId == id }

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

    // --- recursion -------------------------------------------------------

    @Test
    fun `finds roms in nested subfolders of a system folder`() {
        val romsRoot = tmp.newFolder("ROMsNested")
        val gc = File(romsRoot, "gc")
        rom(gc, "Metroid Prime.rvz")
        rom(gc, "backup/F-Zero GX (USA).rvz")
        rom(gc, "backup/2019/Tales of Symphonia.iso")

        val games = RomScanner(romsRoot).scanAll()

        assertEquals(listOf("F-Zero GX", "Metroid Prime", "Tales of Symphonia"), games.map { it.title })
        assertTrue(games.all { it.systemId == SystemId.GC })
        val paths = games.associate { it.rawFileName to it.relativePath }
        assertEquals("Metroid Prime.rvz", paths["Metroid Prime"])
        assertEquals("backup/F-Zero GX (USA).rvz", paths["F-Zero GX (USA)"])
        assertEquals("backup/2019/Tales of Symphonia.iso", paths["Tales of Symphonia"])
    }

    @Test
    fun `legacy ids are preserved for top level roms`() {
        val romsRoot = tmp.newFolder("ROMsLegacyId")
        rom(File(romsRoot, "gc"), "Metroid Prime (USA).rvz")

        val game = RomScanner(romsRoot).scanAll().single()

        assertEquals("gc:Metroid Prime (USA)", game.id)
        assertEquals("Metroid Prime", game.title)
        assertEquals("Metroid Prime (USA)", game.rawFileName)
    }

    @Test fun reorderingRootsKeepsFileIdentity() {
        val a = tmp.newFolder("first")
        val b = tmp.newFolder("second")
        rom(a, "gc/game.rvz")
        rom(b, "gc/game.rvz")
        fun ids(vararg roots: File) = RomScanner(roots.toList()).scanAll().associate { it.romFile to it.id }
        assertEquals(ids(a, b), ids(b, a))
    }

    // --- multiple roots --------------------------------------------------

    @Test
    fun `scans multiple roots and merges their libraries`() {
        val rootA = tmp.newFolder("ROMsA")
        val rootB = tmp.newFolder("ROMsB")
        rom(File(rootA, "gc"), "Metroid Prime.rvz")
        rom(File(rootB, "gc"), "F-Zero GX.rvz")
        rom(File(rootB, "ps2"), "Shadow of the Colossus.chd")

        val scanner = RomScanner(listOf(rootA, rootB))
        val games = scanner.scanAll()

        assertEquals(3, games.size)
        assertEquals(listOf("F-Zero GX", "Metroid Prime"), games.filter { it.systemId == SystemId.GC }.map { it.title })
        assertEquals(listOf("Shadow of the Colossus"), games.filter { it.systemId == SystemId.PS2 }.map { it.title })
        assertEquals(3, scanner.scanSystem(SystemId.GC).size + scanner.scanSystem(SystemId.PS2).size)
        assertEquals(games, scanner.scan().games)
    }

    @Test
    fun `does not duplicate games when roots overlap`() {
        val romsRoot = tmp.newFolder("ROMsOverlap")
        rom(File(romsRoot, "gc"), "Metroid Prime.rvz")
        val nestedRoot = File(romsRoot, "gc")

        val report = RomScanner(listOf(romsRoot, romsRoot, nestedRoot)).scan()

        assertEquals(3, report.roots.size)
        assertNull(report.roots[0].duplicateOf)
        assertNotNull(report.roots[1].duplicateOf)
        assertEquals(1, report.games.size)
        assertEquals("gc:Metroid Prime", report.games.single().id)
        assertEquals(0, report.roots[2].gameCount)
        assertTrue(
            report.roots[2].systems.flatMap { it.issues }.any { it.kind == ScanIssueKind.DUPLICATE_PATH },
        )
    }

    @Test
    fun `a root that is itself a system folder is scanned`() {
        val systemRoot = tmp.newFolder("library", "ps2")
        rom(systemRoot, "Shadow of the Colossus.chd")

        val report = RomScanner(systemRoot).scan()

        assertEquals(ScanStatus.SCANNED, report.roots.single().status)
        assertEquals(1, report.roots.single().gameCount)
        val game = report.games.single()
        assertEquals("ps2:Shadow of the Colossus", game.id)
        assertEquals(SystemId.PS2, game.systemId)
    }

    // --- skipped entries -------------------------------------------------

    @Test
    fun `skips hidden files and hidden directories at any depth`() {
        val romsRoot = tmp.newFolder("ROMsHidden")
        val gc = File(romsRoot, "gc")
        rom(gc, "Metroid Prime.rvz")
        rom(gc, ".hidden/F-Zero GX.rvz")
        rom(gc, "backup/.staging/Tales of Symphonia.iso")
        rom(gc, "._Metroid Prime.rvz")

        val report = RomScanner(romsRoot).scan()

        assertEquals(listOf("Metroid Prime"), report.games.map { it.title })
        val skipped = report.roots.flatMap { r -> r.systems.flatMap { it.issues } }
        assertTrue(skipped.any { it.kind == ScanIssueKind.HIDDEN })
        assertTrue(skipped.filter { it.kind == ScanIssueKind.HIDDEN }.size >= 3)
    }

    @Test
    fun `skips symlinked files and directories and never loops on cycles`() {
        val romsRoot = tmp.newFolder("ROMsLinks")
        val gc = File(romsRoot, "gc")
        val real = rom(gc, "Metroid Prime.rvz")
        val outside = tmp.newFolder("outsideLibrary")
        rom(outside, "Outside Game.rvz")

        assumeTrue(symlink(File(gc, "linked.rvz"), real))
        assumeTrue(symlink(File(gc, "linkedDir"), outside))
        assumeTrue(symlink(File(gc, "loop"), gc))

        val report = RomScanner(romsRoot).scan()

        assertEquals(listOf("Metroid Prime"), report.games.map { it.title })
        val skipped = report.roots.flatMap { r -> r.systems.flatMap { it.issues } }
        assertTrue(skipped.any { it.kind == ScanIssueKind.SYMLINK })
    }

    // --- collision-free ids ----------------------------------------------

    @Test
    fun `same stem with different extensions gets distinct ids`() {
        val romsRoot = tmp.newFolder("ROMsSameStem")
        val gc = File(romsRoot, "gc")
        rom(gc, "Metroid Prime.rvz")
        rom(gc, "Metroid Prime.iso")

        val games = RomScanner(romsRoot).scanAll()

        assertEquals(2, games.size)
        assertEquals(setOf("Metroid Prime"), games.map { it.rawFileName }.toSet())
        assertEquals(setOf("gc:Metroid Prime.rvz", "gc:Metroid Prime.iso"), games.map { it.id }.toSet())
    }

    @Test
    fun `same stem in a subfolder keeps the top level legacy id`() {
        val romsRoot = tmp.newFolder("ROMsSameStemFolder")
        val gc = File(romsRoot, "gc")
        rom(gc, "Metroid Prime.rvz")
        rom(gc, "backup/Metroid Prime.rvz")

        val games = RomScanner(romsRoot).scanAll()

        assertEquals(2, games.size)
        assertEquals(setOf("gc:Metroid Prime", "gc:backup/Metroid Prime"), games.map { it.id }.toSet())
    }

    @Test
    fun `same stem across roots gets distinct ids`() {
        val rootA = tmp.newFolder("ROMsDupA")
        val rootB = tmp.newFolder("ROMsDupB")
        rom(File(rootA, "gc"), "Metroid Prime.rvz")
        rom(File(rootB, "gc"), "Metroid Prime.rvz")

        val games = RomScanner(listOf(rootA, rootB)).scanAll()

        assertEquals(2, games.size)
        assertEquals(2, games.map { it.id }.toSet().size)
        assertTrue(games.all { it.id.startsWith("gc:") && it.id.contains("Metroid Prime") })
        assertNotEquals(games[0].romFile.canonicalPath, games[1].romFile.canonicalPath)
    }

    // --- diagnostics -----------------------------------------------------

    @Test
    fun `reports missing, non directory, empty and unsupported roots`() {
        val missing = File(tmp.root, "not-there")
        val notADirectory = File(tmp.root, "a-file").apply { writeText("nope") }
        val emptyRoot = tmp.newFolder("emptyRoot")
        val unsupportedRoot = tmp.newFolder("unsupportedRoot").apply { rom(this, "readme.txt") }

        val report = RomScanner(listOf(missing, notADirectory, emptyRoot, unsupportedRoot)).scan()

        assertEquals(4, report.roots.size)
        assertEquals(ScanStatus.MISSING, report.roots[0].status)
        assertEquals(ScanStatus.NOT_A_DIRECTORY, report.roots[1].status)
        assertEquals(ScanStatus.EMPTY, report.roots[2].status)
        assertEquals(ScanStatus.UNSUPPORTED, report.roots[3].status)
        assertTrue(report.games.isEmpty())
        assertEquals(0, report.roots[0].gameCount)
    }

    @Test
    fun `reports inaccessible root and inaccessible system folder`() {
        val root = tmp.newFolder("ROMsUnreadable")
        rom(File(root, "gc"), "Metroid Prime.rvz")
        rom(File(root, "ps2"), "Shadow of the Colossus.chd")

        val gcDir = File(root, "gc")
        assumeTrue(gcDir.setReadable(false) && !gcDir.canRead())

        val report = RomScanner(root).scan()
        val rootReport = report.roots.single()
        assertEquals(ScanStatus.INACCESSIBLE, rootReport.system(SystemId.GC).status)
        assertEquals(ScanStatus.SCANNED, rootReport.system(SystemId.PS2).status)
        assertEquals(listOf("Shadow of the Colossus"), report.games.map { it.title })

        gcDir.setReadable(true)
        assumeTrue(root.setReadable(false) && !root.canRead())
        val blocked = RomScanner(root).scan()
        assertEquals(ScanStatus.INACCESSIBLE, blocked.roots.single().status)
        assertTrue(blocked.games.isEmpty())
        root.setReadable(true)
    }

    @Test
    fun `reports per system missing, empty and unsupported folders`() {
        val romsRoot = tmp.newFolder("ROMsDiag")
        rom(File(romsRoot, "gc"), "Metroid Prime.rvz")
        File(romsRoot, "ps2").mkdirs()
        rom(File(romsRoot, "snes"), "notes.txt")

        val rootReport = reportOf(romsRoot)

        assertEquals(ScanStatus.SCANNED, rootReport.status)
        assertEquals(1, rootReport.gameCount)
        assertEquals(ScanStatus.SCANNED, rootReport.system(SystemId.GC).status)
        assertEquals(ScanStatus.EMPTY, rootReport.system(SystemId.PS2).status)
        assertEquals(ScanStatus.UNSUPPORTED, rootReport.system(SystemId.SNES).status)
        assertEquals(listOf("notes.txt"), rootReport.system(SystemId.SNES).unsupportedFiles)
        assertEquals(ScanStatus.MISSING, rootReport.system(SystemId.NES).status)
        assertEquals(SystemRegistry.all.size, rootReport.systems.size)
    }

    @Test
    fun `scan reports the same games as scanAll`() {
        val romsRoot = tmp.newFolder("ROMsParity")
        rom(File(romsRoot, "gc"), "Metroid Prime.rvz")
        rom(File(romsRoot, "snes"), "Super Metroid.sfc")
        val scanner = RomScanner(romsRoot)

        assertEquals(scanner.scanAll(), scanner.scan().games)
        assertEquals(scanner.scanSystem(SystemId.SNES), scanner.scanAll().filter { it.systemId == SystemId.SNES })
    }
}
