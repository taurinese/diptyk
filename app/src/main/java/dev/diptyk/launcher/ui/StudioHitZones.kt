package dev.diptyk.launcher.ui

import dev.diptyk.launcher.state.StudioZone

/**
 * Normalized [0..1] hit regions aligned with the Blender Cycles 16:9 studio framing
 * (top-screen Display 0: TV/Console bottom-left, Floating Bookshelf upper-right, Laptop bottom-right).
 */
object StudioHitZones {

    private data class RectNorm(val x0: Float, val y0: Float, val x1: Float, val y1: Float) {
        fun contains(x: Float, y: Float): Boolean = x in x0..x1 && y in y0..y1
    }

    private val tvRegion = RectNorm(x0 = 0.08f, y0 = 0.36f, x1 = 0.49f, y1 = 0.84f)
    private val shelfRegion = RectNorm(x0 = 0.40f, y0 = 0.04f, x1 = 0.90f, y1 = 0.38f)
    private val pcRegion = RectNorm(x0 = 0.60f, y0 = 0.48f, x1 = 0.94f, y1 = 0.84f)

    fun hitTest(normX: Float, normY: Float): StudioZone? {
        if (normX !in 0f..1f || normY !in 0f..1f) return null
        return when {
            shelfRegion.contains(normX, normY) -> StudioZone.SHELF
            tvRegion.contains(normX, normY) -> StudioZone.TV
            pcRegion.contains(normX, normY) -> StudioZone.PC
            else -> null
        }
    }
}
