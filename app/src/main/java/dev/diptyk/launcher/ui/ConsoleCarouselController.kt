package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemId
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

    private val catalog = SystemRegistry.brands.associateWith(SystemRegistry::byBrand)
    private var groups = catalog

    var brands = SystemRegistry.brands
        private set

    var activeBrand: Brand = brands.first()
        private set

    val systems: List<SystemSpec>
        get() = groups.getValue(activeBrand)

    var selectedIndex: Int = 0
        private set

    var targetCameraX: Float = 0f
        private set

    val selectedSystem: SystemSpec
        get() = systems[selectedIndex]

    fun updateVisibility(counts: Map<SystemId, Int>, hideEmpty: Boolean) {
        // A pending scan or empty library must always leave a navigable carousel.
        val next = if (hideEmpty) {
            catalog.mapValues { (_, specs) -> specs.filter { (counts[it.id] ?: 0) > 0 } }
                .filterValues { it.isNotEmpty() }
                .ifEmpty { catalog }
        } else catalog
        if (groups == next) return

        val focused = selectedSystem
        groups = next
        brands = groups.keys.toList()
        if (activeBrand !in groups) activeBrand = brands.first()
        selectedIndex = systems.indexOf(focused).coerceAtLeast(0)
        snapToSelected()
    }

    fun isVisible(spec: SystemSpec): Boolean = spec in groups[spec.brand].orEmpty()

    fun selectBrand(brand: Brand) {
        if (brand == activeBrand || brand !in groups) return
        activeBrand = brand
        selectedIndex = 0
        targetCameraX = 0f
    }

    fun cycleBrand(delta: Int) {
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
        val spec = SystemRegistry.byFolderName(consoleId.trim()) ?: return false
        if (!isVisible(spec)) return false
        val brandChanged = spec.brand != activeBrand
        activeBrand = spec.brand
        selectedIndex = systems.indexOf(spec)
        snapToSelected()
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
