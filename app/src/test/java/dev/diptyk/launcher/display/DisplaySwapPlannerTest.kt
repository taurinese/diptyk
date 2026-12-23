package dev.diptyk.launcher.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplaySwapPlannerTest {

    @Test
    fun `default mode assigns studio to primary and interaction to secondary when available`() {
        val assignment = DisplaySwapPlanner.resolve(
            swapScreens = false,
            secondaryDisplayAvailable = true,
        )
        assertEquals(DisplaySurfaceRole.STUDIO, assignment.primaryRole)
        assertEquals(DisplaySurfaceRole.INTERACTION, assignment.secondaryRole)
        assertNotEquals(assignment.primaryRole, assignment.secondaryRole)
    }

    @Test
    fun `swapped mode assigns interaction to primary and studio to secondary when available`() {
        val assignment = DisplaySwapPlanner.resolve(
            swapScreens = true,
            secondaryDisplayAvailable = true,
        )
        assertEquals(DisplaySurfaceRole.INTERACTION, assignment.primaryRole)
        assertEquals(DisplaySurfaceRole.STUDIO, assignment.secondaryRole)
        assertNotEquals(assignment.primaryRole, assignment.secondaryRole)
    }

    @Test
    fun `default mode without secondary display assigns studio to primary and null to secondary`() {
        val assignment = DisplaySwapPlanner.resolve(
            swapScreens = false,
            secondaryDisplayAvailable = false,
        )
        assertEquals(DisplaySurfaceRole.STUDIO, assignment.primaryRole)
        assertNull(assignment.secondaryRole)
    }

    @Test
    fun `swapped mode without secondary display keeps interaction on primary and null on secondary`() {
        val assignment = DisplaySwapPlanner.resolve(
            swapScreens = true,
            secondaryDisplayAvailable = false,
        )
        assertEquals(DisplaySurfaceRole.INTERACTION, assignment.primaryRole)
        assertNull(assignment.secondaryRole)
    }

    @Test
    fun `isSecondaryAlreadyMatched detects exact match to avoid redundant re-attaches`() {
        assertTrue(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = 4,
                attachedRole = DisplaySurfaceRole.STUDIO,
                isPresentationShowing = true,
                targetDisplayId = 4,
                targetRole = DisplaySurfaceRole.STUDIO,
            ),
        )
        assertTrue(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = null,
                attachedRole = null,
                isPresentationShowing = false,
                targetDisplayId = null,
                targetRole = null,
            ),
        )
    }

    @Test
    fun `isSecondaryAlreadyMatched returns false when display id, role, or showing state differs`() {
        assertFalse(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = 4,
                attachedRole = DisplaySurfaceRole.INTERACTION,
                isPresentationShowing = true,
                targetDisplayId = 4,
                targetRole = DisplaySurfaceRole.STUDIO,
            ),
        )
        assertFalse(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = 4,
                attachedRole = DisplaySurfaceRole.STUDIO,
                isPresentationShowing = true,
                targetDisplayId = 5,
                targetRole = DisplaySurfaceRole.STUDIO,
            ),
        )
        assertFalse(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = 4,
                attachedRole = DisplaySurfaceRole.STUDIO,
                isPresentationShowing = false,
                targetDisplayId = 4,
                targetRole = DisplaySurfaceRole.STUDIO,
            ),
        )
        assertFalse(
            DisplaySwapPlanner.isSecondaryAlreadyMatched(
                attachedDisplayId = 4,
                attachedRole = DisplaySurfaceRole.STUDIO,
                isPresentationShowing = true,
                targetDisplayId = null,
                targetRole = null,
            ),
        )
    }
}
