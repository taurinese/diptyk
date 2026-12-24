package dev.diptyk.launcher.wifidrop

import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipRomExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `auto-extracts 3ds and nds ROMs from zip into exact target folders`() {
        val root = tempFolder.newFolder("sdcard")
        val zipFile = tempFolder.newFile("zelda_3ds.zip")
        val payload = "FAKE_3DS_ROM_PAYLOAD".toByteArray()

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("Legend of Zelda - A Link Between Worlds (Europe).3ds"))
            zos.write(payload)
            zos.closeEntry()
        }

        val extracted = ZipRomExtractor.extract(zipFile, root, explicitTarget = null)
        assertEquals(1, extracted.size)
        assertEquals(SystemId.N3DS, extracted.first().systemId)
        assertEquals("ROMs/n3ds", extracted.first().relativeDir)
        assertTrue(extracted.first().file.exists())
        assertArrayEquals(payload, extracted.first().file.readBytes())
    }

    @Test
    fun `defends against Zip-Slip path traversal entries`() {
        val root = tempFolder.newFolder("sdcard_slip")
        val zipFile = tempFolder.newFile("evil.zip")
        val payload = "SAFE_BYTES".toByteArray()

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside/Pokemon.nds"))
            zos.write(payload)
            zos.closeEntry()
        }

        val extracted = ZipRomExtractor.extract(zipFile, root, explicitTarget = null)
        assertEquals(1, extracted.size)
        val outFile = extracted.first().file
        assertTrue(outFile.canonicalPath.startsWith(root.canonicalPath + File.separator))
        assertEquals("nds", outFile.parentFile?.name)
        assertEquals("Pokemon.nds", outFile.name)
    }

    @Test
    fun `shouldAutoUnzip keeps explicit psvita zip intact and unzips other systems`() {
        assertTrue(ZipRomExtractor.shouldAutoUnzip("Zelda.zip", null))
        assertTrue(ZipRomExtractor.shouldAutoUnzip("Zelda.zip", "n3ds"))
        assertFalse(ZipRomExtractor.shouldAutoUnzip("GravityRush.zip", "psvita"))
        assertFalse(ZipRomExtractor.shouldAutoUnzip("Metroid.rvz", null))
    }

    @Test
    fun `zip native consoles keep the archive intact regardless of casing`() {
        assertTrue(ZipRomExtractor.acceptsIntactZip("psvita"))
        assertTrue(ZipRomExtractor.acceptsIntactZip(" PSVita "))
        assertFalse(ZipRomExtractor.acceptsIntactZip("psx"))
        assertFalse(ZipRomExtractor.acceptsIntactZip(null))
        assertFalse(ZipRomExtractor.shouldAutoUnzip("Gravity Rush.zip", " psVITA "))
        assertTrue(ZipRomExtractor.shouldAutoUnzip("Gravity Rush.zip", " nds "))
    }

    @Test
    fun `reports every skipped entry with a precise reason`() {
        val root = tempFolder.newFolder("sdcard_skips")
        val zipFile = tempFolder.newFile("mixed.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            val entries = listOf(
                "a/demo.nds" to "A",
                "b/demo.nds" to "B",
                "cover.png" to "IMG",
                "nested/inner.zip" to "ZIP",
            )
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data.toByteArray())
                zos.closeEntry()
            }
        }

        val extraction = ZipRomExtractor.extractDetailed(zipFile, root)
        assertEquals(1, extraction.roms.size)
        assertEquals("demo.nds", extraction.roms.first().file.name)
        assertEquals(3, extraction.skipped.size)
        assertEquals(ZipSkipReason.DUPLICATE, extraction.skipped.first { it.name == "b/demo.nds" }.reason)
        assertEquals(ZipSkipReason.UNSUPPORTED_EXTENSION, extraction.skipped.first { it.name == "cover.png" }.reason)
        assertEquals(ZipSkipReason.NESTED_ARCHIVE, extraction.skipped.first { it.name == "nested/inner.zip" }.reason)
        assertEquals(listOf("b/demo.nds", "cover.png", "nested/inner.zip"), extraction.skippedNames)
    }

    @Test
    fun `keeps cue and bin tracks together for an explicit target`() {
        val root = tempFolder.newFolder("sdcard_tracks")
        val zipFile = tempFolder.newFile("ridge_racer.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            for (name in listOf("Ridge Racer.cue", "Ridge Racer.bin")) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(name.toByteArray())
                zos.closeEntry()
            }
        }

        val extraction = ZipRomExtractor.extractDetailed(zipFile, root, explicitTarget = "saturn")
        assertTrue(extraction.skipped.isEmpty())
        assertEquals(setOf("Ridge Racer.cue", "Ridge Racer.bin"), extraction.roms.map { it.file.name }.toSet())
        assertTrue(extraction.roms.all { it.relativeDir == "ROMs/saturn" })
        assertTrue(extraction.roms.all { it.file.parentFile?.name == "saturn" })
        assertTrue(extraction.roms.all { it.systemId == SystemId.SATURN })
    }

    @Test
    fun `pairs a bin entry with its cue entry when no target is given`() {
        val root = tempFolder.newFolder("sdcard_pairing")
        val zipFile = tempFolder.newFile("paired.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            for (name in listOf("Ridge Racer.cue", "Ridge Racer.bin")) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(name.toByteArray())
                zos.closeEntry()
            }
        }

        val extraction = ZipRomExtractor.extractDetailed(zipFile, root)
        assertTrue(extraction.roms.isEmpty())
        assertEquals(2, extraction.skipped.size)
        assertTrue(extraction.skipped.all { it.reason == ZipSkipReason.AMBIGUOUS_TARGET })
        val bin = extraction.skipped.first { it.name == "Ridge Racer.bin" }
        assertEquals(listOf(SystemId.PSX, SystemId.SATURN), bin.candidates)
    }

    @Test
    fun `rejects an explicit target that cannot host the archive entries`() {
        val root = tempFolder.newFolder("sdcard_invalid")
        val zipFile = tempFolder.newFile("gba_pack.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("Metroid Fusion.gba"))
            zos.write("GBA".toByteArray())
            zos.closeEntry()
        }

        val extraction = ZipRomExtractor.extractDetailed(zipFile, root, explicitTarget = "ps2")
        assertTrue(extraction.roms.isEmpty())
        assertEquals(1, extraction.skipped.size)
        assertEquals(ZipSkipReason.INVALID_TARGET, extraction.skipped.first().reason)
        assertEquals(listOf(SystemId.GBA), extraction.skipped.first().candidates)
        assertFalse(File(root, "ROMs/ps2/Metroid Fusion.gba").exists())
    }
}
