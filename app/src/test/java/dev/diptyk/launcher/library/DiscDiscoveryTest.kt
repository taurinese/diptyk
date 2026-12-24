package dev.diptyk.launcher.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class DiscDiscoveryTest {
    @TempDir lateinit var root: File

    private fun fixture(path: String, contents: String = "fixture") = root.resolve(path).apply {
        parentFile!!.mkdirs()
        writeText(contents)
    }

    @Test
    fun `supported systems group only their own discs and keep stable launch paths`() {
        val supported = setOf(SystemId.PSX, SystemId.DREAMCAST, SystemId.SATURN)
        for (system in supported) {
            val folder = system.folderName
            val ext = if (system == SystemId.DREAMCAST) "gdi" else "iso"
            fixture("$folder/set/parts/Disc 1.CHD")
            fixture("$folder/set/Disc 2.$ext")
            fixture("$folder/set/Étoile (FR).M3U", "\uFEFF#EXTM3U\r\n\r\n ./parts/Disc 1.CHD \r\n#EXTINF:0,Second\r\nDisc 2.$ext")
            fixture("$folder/other/Disc 1.CHD")
        }
        fixture("ps2/ignored.m3u", "Single.chd")
        fixture("ps2/Single.chd")
        fixture("megadrive/Cartridge.bin")

        val scanner = RomScanner(root)
        val report = scanner.scan()
        assertEquals(supported, SystemRegistry.all.filter { "m3u" in it.extensions }.map { it.id }.toSet())
        assertEquals(8, report.roots.single().gameCount)
        for (system in supported) {
            val games = scanner.scanSystem(system)
            assertEquals(games, report.games.filter { it.systemId == system })
            assertEquals(listOf("other/Disc 1.CHD", "set/Étoile (FR).M3U"), games.map { it.relativePath })
            val playlist = games.last()
            assertEquals("${system.folderName}:Étoile (FR)", playlist.id)
            assertEquals("Étoile", playlist.title)
            assertEquals(root.resolve("${system.folderName}/set/Étoile (FR).M3U"), playlist.romFile)
            assertEquals(2, report.roots.single().systems.single { it.systemId == system }.gameCount)
        }
        assertEquals("megadrive:Cartridge", scanner.scanSystem(SystemId.MEGADRIVE).single().id)
        assertEquals("ps2:Single", scanner.scanSystem(SystemId.PS2).single().id)
    }

    @Test
    fun `bad playlists never claim even one disc and appear in diagnostics`() {
        val one = fixture("psx/One.chd")
        fixture("psx/Two.chd")
        fixture("psx/.hidden.chd")
        fixture("psx/notes.txt")
        fixture("psx/nested/file.cdi")
        fixture("psx/https:/host/Two.chd")
        fixture("psx/C:/Two.chd")
        val invalid = listOf(
            "missing.chd", one.absolutePath, "nested/../Two.chd", "..\\Two.chd",
            "https://host/Two.chd", "file:Two.chd", "C:\\Two.chd", "\\\\host\\Two.chd",
            "nested/file.cdi", "notes.txt", ".hidden.chd", "empty.m3u", "One.chd\u0000",
        ).mapIndexed { i, path -> fixture("psx/bad$i.m3u", "One.chd\n$path") } + listOf(
            fixture("psx/empty.m3u", " # comment\n\n"),
            fixture("psx/large.m3u", "#" + "x".repeat(65536) + "\nOne.chd"),
            fixture("psx/encoding.m3u", "One.chd\n#").apply { appendBytes(byteArrayOf(-1)) },
        )
        val report = RomScanner(root).scan()
        val psx = report.roots.single().systems.single { it.systemId == SystemId.PSX }
        assertEquals(setOf("One.chd", "Two.chd", "https:/host/Two.chd", "C:/Two.chd"), report.games.map { it.relativePath }.toSet())
        assertEquals((invalid.map { it.name } + listOf("notes.txt", "nested/file.cdi")).sorted(), psx.unsupportedFiles)
    }

    @Test
    fun `binary data in a comment invalidates the entire playlist even before a valid disc`() {
        val disc = fixture("psx/parts/Set.chd")
        val list = fixture("psx/Set.m3u", "#EXTM3U\u0000\nparts/Set.chd")
        val scanner = RomScanner(root.resolve("psx"))
        assertEquals(disc, scanner.scanAll().single().romFile)
        list.writeText("#EXTM3U\nparts/Set.chd")
        val game = scanner.scanAll().single()
        assertEquals(list, game.romFile)
        assertEquals("psx:Set", game.id)
    }

    @Test
    fun `references cannot bypass the walk through links or another root`() {
        val local = fixture("a/psx/Local.chd")
        val remote = fixture("b/psx/Other.chd")
        Files.createSymbolicLink(local.resolveSibling("linked").toPath(), remote.parentFile!!.toPath())
        fixture("a/psx/Bad.m3u", "Local.chd\nlinked/Other.chd")
        fixture("a/psx/Absent.m3u", "Local.chd\nOther.chd")
        val report = RomScanner(listOf(root.resolve("a"), root.resolve("b"))).scan()
        assertEquals(listOf(local, remote), report.games.map { it.romFile })
        assertTrue(report.issues.any { it.kind == ScanIssueKind.SYMLINK })
    }

    @Test
    fun `unreadable playlists and discs cannot suppress other games`() {
        val disc = fixture("psx/Disc.chd")
        val playlist = fixture("psx/Game.m3u", "Disc.chd")
        val scanner = RomScanner(root)
        for (file in listOf(playlist, disc)) {
            try {
                assumeTrue(file.setReadable(false) && !file.canRead())
                assertEquals(disc, scanner.scanAll().single().romFile)
            } finally {
                file.setReadable(true)
            }
        }
    }

    @Test
    fun `cue sheets claim only explicitly matched tracks and can themselves be grouped`() {
        val bin = fixture("saturn/tracks/Audio 1.BIN")
        val iso = fixture("saturn/data.iso")
        val cue = fixture("saturn/Disc.cue", "FILE \"tracks/Audio 1.BIN\" BINARY\n  TRACK 01 AUDIO\nfile data.iso BINARY")
        val other = fixture("saturn/other/data.iso")
        fixture("saturn/orphan.bin")
        val scanner = RomScanner(root)
        val report = scanner.scan()
        assertEquals(setOf(cue, other), report.games.map { it.romFile }.toSet())
        assertEquals(listOf("orphan.bin"), report.roots.single().systems.single { it.systemId == SystemId.SATURN }.unsupportedFiles)

        val playlist = fixture("saturn/Set.m3u", "Disc.cue\nSecond.chd")
        val second = fixture("saturn/Second.chd")
        assertEquals(setOf(playlist, other), scanner.scanAll().map { it.romFile }.toSet())
        assertEquals("fixture", bin.readText())
        assertEquals("fixture", iso.readText())

        cue.appendText("\nFILE \"Missing.bin\" BINARY")
        assertEquals(setOf(cue, iso, other, second), scanner.scanAll().map { it.romFile }.toSet())
    }
}
