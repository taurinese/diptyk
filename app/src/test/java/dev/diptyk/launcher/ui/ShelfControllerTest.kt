package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShelfControllerTest {

    private fun sampleGames(): List<GameEntry> = listOf(
        GameEntry("gc:melee", SystemId.GC, "Super Smash Bros. Melee", "Melee", File("melee.rvz")),
        GameEntry("gc:metroid", SystemId.GC, "Metroid Prime", "Metroid", File("metroid.rvz")),
        GameEntry("ps2:sotc", SystemId.PS2, "Shadow of the Colossus", "SotC", File("sotc.chd")),
    )

    @Test
    fun `active game stays centered on single-row shelf and pulls forward`() {
        val ctrl = ShelfController()
        ctrl.setGames(sampleGames())

        assertEquals(0, ctrl.selectedIndex)
        assertEquals(0f, ctrl.targetCameraX, 0.0001f)

        ctrl.step(1)
        assertEquals(1, ctrl.selectedIndex)
        assertEquals(ShelfController.CASE_SPACING, ctrl.targetCameraX, 0.0001f)

        val activePose = ctrl.poseFor(1)
        val neighborPose = ctrl.poseFor(0)
        assertTrue("Active box should sit forward of neighbors", activePose.z > neighborPose.z)
    }

    @Test
    fun `stepping wraps cleanly and exits inspection mode`() {
        val ctrl = ShelfController()
        ctrl.setGames(sampleGames())
        ctrl.toggleInspect()
        assertTrue(ctrl.isInspecting)

        ctrl.step(-1)
        assertEquals(2, ctrl.selectedIndex)
        assertFalse(ctrl.isInspecting)
    }

    @Test
    fun `inspection supports free 360 Y rotation and clamps X tilt`() {
        val ctrl = ShelfController()
        ctrl.setGames(sampleGames())
        ctrl.toggleInspect()

        ctrl.rotateInspection(deltaX = 400f, deltaY = 500f)
        val pose = ctrl.poseFor(0)
        assertTrue(pose.z > 0.2f)
        assertEquals(ShelfController.MAX_INSPECT_TILT, pose.rotX, 0.001f)

        ctrl.exitInspect()
        assertFalse(ctrl.isInspecting)
    }

    @Test
    fun `empty library is handled safely without crashes`() {
        val ctrl = ShelfController()
        ctrl.setGames(emptyList())

        assertNull(ctrl.selectedGame)
        ctrl.step(1)
        ctrl.toggleInspect()
        assertFalse(ctrl.isInspecting)
    }
}
