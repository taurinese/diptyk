package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FallbackCoverGeneratorTest {

    @Test
    fun `generates minimalist fallback bitmap with expected dimensions for any game`() {
        val game = GameEntry(
            id = "gc:Metroid Prime",
            systemId = SystemId.GC,
            title = "Metroid Prime: Echoes Special Edition",
            rawFileName = "Metroid Prime",
            romFile = File("/sdcard/ROMs/gc/Metroid Prime.rvz"),
        )

        val bmp = FallbackCoverGenerator.generate(game)
        assertNotNull(bmp)
        assertEquals(FallbackCoverGenerator.WIDTH, bmp.width)
        assertEquals(FallbackCoverGenerator.HEIGHT, bmp.height)
        assertFalse(bmp.isRecycled)
        bmp.recycle()
    }

    @Test
    fun `handles blank titles safely without throwing`() {
        val game = GameEntry(
            id = "ps2:untitled",
            systemId = SystemId.PS2,
            title = "   ",
            rawFileName = "untitled",
            romFile = File("/sdcard/ROMs/ps2/untitled.chd"),
        )

        val bmp = FallbackCoverGenerator.generate(game)
        assertTrue(bmp.width > 0 && bmp.height > 0)
        bmp.recycle()
    }
}
