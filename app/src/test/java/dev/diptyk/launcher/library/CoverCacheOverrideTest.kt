package dev.diptyk.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoverCacheOverrideTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `prefers cover override over local sidecar and network`() {
        val cacheDir = tmp.newFolder("covers")
        val romDir = tmp.newFolder("gc")
        val romFile = File(romDir, "Metroid Prime.rvz").apply { writeText("rom") }
        File(romDir, "Metroid Prime.png").apply { writeBytes(byteArrayOf(1, 2, 3)) } // sidecar
        val overrideFile = tmp.newFile("override_cover.png").apply { writeBytes(byteArrayOf(9, 9, 9)) }

        val game = GameEntry(
            id = "gc:Metroid Prime",
            systemId = SystemId.GC,
            title = "Metroid Prime",
            rawFileName = "Metroid Prime",
            romFile = romFile,
        )

        var networkCalls = 0
        val cache = CoverCache(cacheDir) {
            networkCalls++
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        }

        val metadata = GameMetadata(coverOverridePath = overrideFile.absolutePath)
        val resolved = cache.resolveCover(game, metadata)

        assertNotNull(resolved)
        assertEquals(overrideFile.absolutePath, resolved!!.absolutePath)
        assertEquals(0, networkCalls)
    }

    @Test
    fun `prefers cover override over cached download`() {
        val cacheDir = tmp.newFolder("covers2")
        val romFile = tmp.newFile("Zelda.rvz")
        val overrideFile = tmp.newFile("zelda_override.png").apply { writeBytes(byteArrayOf(7, 7, 7)) }

        val game = GameEntry(
            id = "snes:Zelda",
            systemId = SystemId.SNES,
            title = "Zelda",
            rawFileName = "Zelda",
            romFile = romFile,
        )

        // First, populate cache via download
        var networkCalls = 0
        val cache = CoverCache(cacheDir) {
            networkCalls++
            byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        }
        val cached = cache.resolveCover(game)
        assertNotNull(cached)
        assertEquals(1, networkCalls)

        // Now with override, should prefer override
        val metadata = GameMetadata(coverOverridePath = overrideFile.absolutePath)
        val resolved = cache.resolveCover(game, metadata)
        assertNotNull(resolved)
        assertEquals(overrideFile.absolutePath, resolved!!.absolutePath)
        assertEquals(1, networkCalls) // No additional network calls
    }

    @Test
    fun `falls back to sidecar when override path does not exist`() {
        val cacheDir = tmp.newFolder("covers3")
        val romDir = tmp.newFolder("gc3")
        val romFile = File(romDir, "Wind Waker.rvz").apply { writeText("rom") }
        val sidecar = File(romDir, "Wind Waker.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val game = GameEntry(
            id = "gc:Wind Waker",
            systemId = SystemId.GC,
            title = "Wind Waker",
            rawFileName = "Wind Waker",
            romFile = romFile,
        )

        var networkCalls = 0
        val cache = CoverCache(cacheDir) {
            networkCalls++
            null
        }

        val metadata = GameMetadata(coverOverridePath = "/nonexistent/override.png")
        val resolved = cache.resolveCover(game, metadata)

        assertNotNull(resolved)
        assertEquals(sidecar.absolutePath, resolved!!.absolutePath)
        assertEquals(0, networkCalls)
    }

    @Test
    fun `falls back to sidecar when override path is null`() {
        val cacheDir = tmp.newFolder("covers4")
        val romDir = tmp.newFolder("gc4")
        val romFile = File(romDir, "Mario.rvz").apply { writeText("rom") }
        val sidecar = File(romDir, "Mario.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val game = GameEntry(
            id = "gc:Mario",
            systemId = SystemId.GC,
            title = "Mario",
            rawFileName = "Mario",
            romFile = romFile,
        )

        var networkCalls = 0
        val cache = CoverCache(cacheDir) {
            networkCalls++
            null
        }

        val resolved = cache.resolveCover(game, null)
        assertNotNull(resolved)
        assertEquals(sidecar.absolutePath, resolved!!.absolutePath)
        assertEquals(0, networkCalls)
    }

    @Test
    fun `resolveLocalOnly prefers override over sidecar`() {
        val romDir = tmp.newFolder("gc5")
        val romFile = File(romDir, "Link.rvz").apply { writeText("rom") }
        File(romDir, "Link.png").apply { writeBytes(byteArrayOf(1, 2, 3)) } // sidecar
        val overrideFile = tmp.newFile("link_override.png").apply { writeBytes(byteArrayOf(8, 8, 8)) }

        val game = GameEntry(
            id = "snes:Link",
            systemId = SystemId.SNES,
            title = "Link",
            rawFileName = "Link",
            romFile = romFile,
        )

        val cache = CoverCache(tmp.newFolder("covers5"))
        val metadata = GameMetadata(coverOverridePath = overrideFile.absolutePath)
        val resolved = cache.resolveLocalOnly(game, metadata)

        assertNotNull(resolved)
        assertEquals(overrideFile.absolutePath, resolved!!.absolutePath)
    }

    @Test
    fun `resolveLocalOnly falls back to sidecar when override missing`() {
        val romDir = tmp.newFolder("gc6")
        val romFile = File(romDir, "Samus.rvz").apply { writeText("rom") }
        val sidecar = File(romDir, "Samus.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val game = GameEntry(
            id = "gc:Samus",
            systemId = SystemId.GC,
            title = "Samus",
            rawFileName = "Samus",
            romFile = romFile,
        )

        val cache = CoverCache(tmp.newFolder("covers6"))
        val metadata = GameMetadata(coverOverridePath = "/nonexistent/file.png")
        val resolved = cache.resolveLocalOnly(game, metadata)

        assertNotNull(resolved)
        assertEquals(sidecar.absolutePath, resolved!!.absolutePath)
    }

    @Test
    fun overrideIsUsedByTheOrdinaryFetcherAndRendererEntryPoints() {
        val custom = tmp.newFile("custom.png").apply { writeText("image") }
        val cache = CoverCache(tmp.newFolder("auto"), details = { GameMetadata(coverOverridePath = custom.path) }) {
            error("Must not download an overridden cover")
        }
        val entry = GameEntry("gc:title", SystemId.GC, "Test", "Test", tmp.newFile("test.rvz"))
        assertEquals(custom, cache.resolveLocalOnly(entry))
        assertEquals(custom, cache.resolveWithCandidates(entry, listOf("Test")))
    }
}
