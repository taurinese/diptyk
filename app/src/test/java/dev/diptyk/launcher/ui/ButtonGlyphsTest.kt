package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ButtonGlyphsTest {

    @Test
    fun `maps Sony consoles to PlayStation geometric glyphs with distinct accents`() {
        val sonySystems = listOf(SystemId.PSX, SystemId.PS2, SystemId.PSP, SystemId.PSVITA)
        sonySystems.forEach { systemId ->
            val set = ButtonGlyphs.forSystem(systemId)
            assertEquals("□", set.favorite.symbol)
            assertEquals("△", set.inspect.symbol)
            assertEquals("✕", set.play.symbol)
            assertEquals("○", set.back.symbol)
            assertNotEquals(set.play.accentHex, set.back.accentHex)
        }
    }

    @Test
    fun `maps Nintendo and Sega consoles to X Y A B glyphs`() {
        val systems = listOf(
            SystemId.N3DS,
            SystemId.NDS,
            SystemId.GC,
            SystemId.WII,
            SystemId.SWITCH,
            SystemId.SNES,
            SystemId.GBA,
            SystemId.DREAMCAST,
            SystemId.MEGADRIVE,
            SystemId.SATURN,
        )
        systems.forEach { systemId ->
            val set = ButtonGlyphs.forSystem(systemId)
            assertEquals("X", set.favorite.symbol)
            assertEquals("Y", set.inspect.symbol)
            assertEquals("A", set.play.symbol)
            assertEquals("B", set.back.symbol)
        }
    }

    @Test
    fun `defaults to X Y A B when system is null`() {
        val set = ButtonGlyphs.forSystem(null)
        assertEquals(ButtonGlyphs.forBrand(Brand.NINTENDO), set)
    }
}
