package dev.diptyk.launcher.companion

import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which games may show a companion, and on which physical panel. */
class CompanionPolicyTest {

    @Test
    fun `the companion panel is the built-in second screen`() {
        assertEquals(4, CompanionPolicy.COMPANION_DISPLAY_ID)
    }

    @Test
    fun `dual screen systems keep both panels for themselves`() {
        assertEquals(setOf(SystemId.NDS, SystemId.N3DS), CompanionPolicy.EXCLUDED_SYSTEMS)
        assertFalse(CompanionPolicy.supports(SystemId.NDS))
        assertFalse(CompanionPolicy.supports(SystemId.N3DS))
    }

    @Test
    fun `single screen systems may host a companion`() {
        listOf(SystemId.GC, SystemId.PS2, SystemId.GBA, SystemId.SNES, SystemId.SWITCH)
            .forEach { assertTrue(it.folderName, CompanionPolicy.supports(it)) }
    }

    @Test
    fun `game ids resolve to their system so the journal can hide the opt-in`() {
        assertEquals(SystemId.NDS, CompanionPolicy.systemOf("nds:Metroid Prime Hunters"))
        assertEquals(SystemId.GC, CompanionPolicy.systemOf("gc:Metroid Prime"))
        assertEquals(SystemId.N3DS, CompanionPolicy.systemOf("n3ds:Ocarina of Time 3D"))
        assertNull(CompanionPolicy.systemOf("Metroid Prime"))
        assertNull(CompanionPolicy.systemOf(""))
    }

    @Test
    fun `ids of dual screen systems and unknown ids are not eligible`() {
        assertFalse(CompanionPolicy.supportsGame("nds:Metroid Prime Hunters"))
        assertFalse(CompanionPolicy.supportsGame("n3ds:Ocarina of Time 3D"))
        assertTrue(CompanionPolicy.supportsGame("gc:Metroid Prime"))
        assertFalse(CompanionPolicy.supportsGame("Metroid Prime"))
    }

    @Test
    fun `system resolution is not confused by a prefix that only shares the start`() {
        assertNull(CompanionPolicy.systemOf("gc2:Unknown"))
        assertEquals(SystemId.GC, CompanionPolicy.systemOf("gc:a:b"))
    }
}
