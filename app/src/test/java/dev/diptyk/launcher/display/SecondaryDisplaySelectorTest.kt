package dev.diptyk.launcher.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecondaryDisplaySelectorTest {

    @Test
    fun `returns null when only default display 0 exists`() {
        val candidates = listOf(
            DisplayCandidate(displayId = 0, isPresentation = false, isValid = true)
        )
        assertNull(SecondaryDisplaySelector.select(candidates))
    }

    @Test
    fun `prefers presentation secondary display over generic non-default display`() {
        val candidates = listOf(
            DisplayCandidate(displayId = 0, isPresentation = false, isValid = true),
            DisplayCandidate(displayId = 2, isPresentation = false, isValid = true),
            DisplayCandidate(displayId = 4, isPresentation = true, isValid = true),
        )
        assertEquals(4, SecondaryDisplaySelector.select(candidates)?.displayId)
    }

    @Test
    fun `falls back to valid non-default display when none flagged presentation`() {
        val candidates = listOf(
            DisplayCandidate(displayId = 0, isPresentation = false, isValid = true),
            DisplayCandidate(displayId = 4, isPresentation = false, isValid = true),
        )
        assertEquals(4, SecondaryDisplaySelector.select(candidates)?.displayId)
    }

    @Test
    fun `skips invalid secondary displays`() {
        val candidates = listOf(
            DisplayCandidate(displayId = 0, isPresentation = false, isValid = true),
            DisplayCandidate(displayId = 4, isPresentation = true, isValid = false),
        )
        assertNull(SecondaryDisplaySelector.select(candidates))
    }
}
