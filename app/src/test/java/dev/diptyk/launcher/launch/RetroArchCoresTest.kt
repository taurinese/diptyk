package dev.diptyk.launcher.launch

import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroArchCoresTest {

    @Test
    fun `alternate cores are listed for retroarch systems without the registry default`() {
        val snes = RetroArchCores.coresFor(SystemId.SNES).map { it.id }
        assertTrue(snes.contains("bsnes_libretro_android.so"))
        assertFalse("Default core is offered through the registry entry", snes.contains("snes9x_libretro_android.so"))
    }

    @Test
    fun `retroarch is offered as an alternative for standalone systems that have cores`() {
        val psx = RetroArchCores.coresFor(SystemId.PSX).map { it.id }
        assertTrue(psx.isNotEmpty())
        assertEquals(emptyList<String>(), RetroArchCores.coresFor(SystemId.GC).map { it.id })
        assertEquals(emptyList<String>(), RetroArchCores.coresFor(SystemId.SWITCH).map { it.id })
    }

    @Test
    fun `known set covers every registry core and rejects everything else`() {
        for (spec in SystemRegistry.all) {
            val core = spec.retroArch?.coreFile ?: continue
            assertTrue("$core should be known", RetroArchCores.isKnown(core))
        }
        for (core in RetroArchCores.coresFor(SystemId.SNES)) {
            assertTrue(RetroArchCores.isKnown(core.id))
        }
        assertFalse(RetroArchCores.isKnown("evil_libretro_android.so"))
        assertFalse(RetroArchCores.isKnown("../../snes9x_libretro_android.so"))
        assertFalse(RetroArchCores.isKnown("snes9x_libretro_android.so "))
        assertFalse(RetroArchCores.isKnown(""))
    }

    @Test
    fun `core labels name the emulator and never leak a path`() {
        for (core in RetroArchCores.coresFor(SystemId.N64)) {
            assertFalse(core.id, core.label.contains("/"))
            assertTrue(core.label, core.label.isNotBlank())
        }
    }
}
