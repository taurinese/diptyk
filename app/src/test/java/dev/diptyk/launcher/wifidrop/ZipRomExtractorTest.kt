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
}
