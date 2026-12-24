package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleCarouselControllerTest {

    @Test
    fun `groups all 22 emulated consoles across the six carousel groups`() {
        val controller = ConsoleCarouselController()
        assertEquals(Brand.NINTENDO, controller.activeBrand)
        assertEquals(11, controller.systems.size)

        controller.selectBrand(Brand.SONY)
        assertEquals(4, controller.systems.size)
        assertTrue(controller.systems.all { it.brand == Brand.SONY })

        controller.selectBrand(Brand.SEGA)
        assertEquals(4, controller.systems.size)
        assertTrue(controller.systems.all { it.brand == Brand.SEGA })
        assertEquals(SystemId.MASTERSYSTEM, controller.systems.last().id)

        controller.selectBrand(Brand.SNK)
        assertEquals(listOf(SystemId.NEOGEO), controller.systems.map { it.id })

        controller.selectBrand(Brand.NEC)
        assertEquals(listOf(SystemId.PCENGINE), controller.systems.map { it.id })

        controller.selectBrand(Brand.ARCADE)
        assertEquals(listOf(SystemId.ARCADE), controller.systems.map { it.id })
    }

    @Test
    fun `cycling every group reaches all 22 systems exactly once`() {
        val controller = ConsoleCarouselController()
        val visited = LinkedHashSet<SystemId>()

        repeat(SystemRegistry.brands.size) {
            controller.systems.forEach { visited.add(it.id) }
            controller.cycleBrand(1)
        }

        assertEquals(Brand.NINTENDO, controller.activeBrand)
        assertEquals(SystemRegistry.all.size, visited.size)
        assertEquals(22, visited.size)
    }

    @Test
    fun `cycleBrand wraps cleanly and step scrolls horizontally within the brand`() {
        val controller = ConsoleCarouselController()
        assertEquals(Brand.NINTENDO, controller.activeBrand)
        assertEquals(SystemId.GC, controller.selectedSystem.id)

        controller.step(1)
        assertEquals(SystemId.WII, controller.selectedSystem.id)
        assertEquals(ConsoleCarouselController.CONSOLE_SPACING, controller.targetCameraX, 0.001f)

        controller.cycleBrand(1)
        assertEquals(Brand.SONY, controller.activeBrand)
        assertEquals(0, controller.selectedIndex)
        assertEquals(SystemId.PS2, controller.selectedSystem.id)

        controller.step(-1)
        assertEquals(SystemId.PSVITA, controller.selectedSystem.id)

        controller.cycleBrand(1)
        assertEquals(Brand.SEGA, controller.activeBrand)
        assertEquals(SystemId.DREAMCAST, controller.selectedSystem.id)

        controller.cycleBrand(1)
        assertEquals(Brand.SNK, controller.activeBrand)
        assertEquals(SystemId.NEOGEO, controller.selectedSystem.id)

        controller.cycleBrand(1)
        assertEquals(Brand.NEC, controller.activeBrand)
        assertEquals(SystemId.PCENGINE, controller.selectedSystem.id)

        controller.cycleBrand(1)
        assertEquals(Brand.ARCADE, controller.activeBrand)
        assertEquals(SystemId.ARCADE, controller.selectedSystem.id)

        controller.cycleBrand(1)
        assertEquals(Brand.NINTENDO, controller.activeBrand)

        // Single-system groups keep step() stable instead of overflowing
        controller.selectBrand(Brand.ARCADE)
        controller.step(1)
        assertEquals(SystemId.ARCADE, controller.selectedSystem.id)
        controller.step(-1)
        assertEquals(SystemId.ARCADE, controller.selectedSystem.id)
    }

    @Test
    fun `setActiveConsoleId jumps directly to matching brand and console`() {
        val controller = ConsoleCarouselController()

        controller.setActiveConsoleId("ps2")
        assertEquals(Brand.SONY, controller.activeBrand)
        assertEquals(SystemId.PS2, controller.selectedSystem.id)

        controller.setActiveConsoleId("saturn")
        assertEquals(Brand.SEGA, controller.activeBrand)
        assertEquals(SystemId.SATURN, controller.selectedSystem.id)
        assertEquals(2, controller.selectedIndex)

        controller.setActiveConsoleId("mastersystem")
        assertEquals(Brand.SEGA, controller.activeBrand)
        assertEquals(SystemId.MASTERSYSTEM, controller.selectedSystem.id)
        assertEquals(3, controller.selectedIndex)

        assertEquals(true, controller.setActiveConsoleId("neogeo"))
        assertEquals(Brand.SNK, controller.activeBrand)
        assertEquals(SystemId.NEOGEO, controller.selectedSystem.id)

        assertTrue(controller.setActiveConsoleId("pcengine"))
        assertEquals(Brand.NEC, controller.activeBrand)
        assertEquals(SystemId.PCENGINE, controller.selectedSystem.id)

        assertTrue(controller.setActiveConsoleId("arcade"))
        assertEquals(Brand.ARCADE, controller.activeBrand)
        assertEquals(SystemId.ARCADE, controller.selectedSystem.id)

        assertTrue(controller.setActiveConsoleId("dreamcast"))
        assertEquals(Brand.SEGA, controller.activeBrand)
        assertEquals(SystemId.DREAMCAST, controller.selectedSystem.id)

        // Staying inside the active brand reports no brand change
        assertEquals(false, controller.setActiveConsoleId("saturn"))
        assertEquals(SystemId.SATURN, controller.selectedSystem.id)
    }

    @Test
    fun `poseFor brings active 3D console forward and scales it up relative to neighbors`() {
        val controller = ConsoleCarouselController()
        controller.selectBrand(Brand.SONY) // PS2 (0), PSX (1), PSP (2), PSVITA (3)
        controller.step(1) // PSX selected

        val activePose = controller.poseFor(1, elapsedSeconds = 0f)
        val neighborPose = controller.poseFor(0, elapsedSeconds = 0f)

        assertTrue("Active console should sit closer to camera", activePose.z > neighborPose.z)
        assertTrue("Active console should be slightly larger", activePose.scale > neighborPose.scale)
    }
}
