package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.SystemSpec
import kotlin.math.sin

data class ConsolePose(
    val x: Float,
    val y: Float,
    val z: Float,
    val rotY: Float,
    val scale: Float,
)

/**
 * Pure deterministic controller for the brand-grouped horizontal 3D console carousel on Display 4.
 * Strictly groups the 22 emulated systems by [Brand]: Nintendo, Sony, Sega, SNK,
 * NEC and the multi-vendor Arcade group.
 */
class ConsoleCarouselController {

    var activeBrand: Brand = Brand.NINTENDO
        private set

    var systems: List<SystemSpec> = SystemRegistry.byBrand(activeBrand)
        private set

    var selectedIndex: Int = 0
        private set

    var targetCameraX: Float = 0f
        private set

    val selectedSystem: SystemSpec
        get() = systems[selectedIndex]

    fun selectBrand(brand: Brand) {
        if (brand == activeBrand && systems.isNotEmpty()) return
        activeBrand = brand
        systems = SystemRegistry.byBrand(brand)
        selectedIndex = 0
        targetCameraX = 0f
    }

    fun cycleBrand(delta: Int) {
        val brands = SystemRegistry.brands
        val idx = brands.indexOf(activeBrand).coerceAtLeast(0)
        val next = brands[Math.floorMod(idx + delta, brands.size)]
        selectBrand(next)
    }

    fun step(delta: Int) {
        if (systems.isEmpty()) return
        selectedIndex = Math.floorMod(selectedIndex + delta, systems.size)
        targetCameraX = selectedIndex * CONSOLE_SPACING
    }

    fun dragScroll(deltaPx: Float) {
        if (systems.isEmpty()) return
        val maxX = (systems.lastIndex * CONSOLE_SPACING).coerceAtLeast(0f)
        targetCameraX = (targetCameraX - deltaPx * DRAG_SCROLL_SENSITIVITY).coerceIn(0f, maxX)
        selectedIndex = Math.round(targetCameraX / CONSOLE_SPACING).coerceIn(0, systems.lastIndex)
    }

    fun snapToSelected() {
        if (systems.isEmpty()) return
        targetCameraX = selectedIndex * CONSOLE_SPACING
    }

    fun setActiveConsoleId(consoleId: String): Boolean {
        val spec = SystemRegistry.byFolderName(consoleId) ?: return false
        val brandChanged = spec.brand != activeBrand
        activeBrand = spec.brand
        systems = SystemRegistry.byBrand(activeBrand)
        val idx = systems.indexOfFirst { it.id == spec.id }
        selectedIndex = if (idx >= 0) idx else 0
        targetCameraX = selectedIndex * CONSOLE_SPACING
        return brandChanged
    }

    fun poseFor(index: Int, elapsedSeconds: Float): ConsolePose {
        val baseX = index * CONSOLE_SPACING
        return if (index == selectedIndex) {
            val gentleYaw = 0.28f + sin(elapsedSeconds * 0.7f) * 0.26f
            ConsolePose(
                x = baseX,
                y = 0.012f,
                z = 0.09f,
                rotY = gentleYaw,
                scale = 1.12f,
            )
        } else {
            ConsolePose(
                x = baseX,
                y = 0.0f,
                z = -0.02f,
                rotY = -0.25f,
                scale = 0.88f,
            )
        }
    }

    companion object {
        const val CONSOLE_SPACING = 0.34f
        private const val DRAG_SCROLL_SENSITIVITY = 0.0018f
    }
}
