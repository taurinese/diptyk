package dev.diptyk.launcher.display

import android.hardware.display.DisplayManager
import android.view.Display

data class DisplayCandidate(
    val displayId: Int,
    val isPresentation: Boolean,
    val isValid: Boolean,
)

object SecondaryDisplaySelector {

    fun select(candidates: List<DisplayCandidate>): DisplayCandidate? {
        val validSecondary = candidates.filter { it.isValid && it.displayId != Display.DEFAULT_DISPLAY }
        return validSecondary.firstOrNull { it.isPresentation } ?: validSecondary.firstOrNull()
    }

    fun findSecondaryDisplay(displayManager: DisplayManager): Display? {
        val presentationIds = displayManager
            .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .map { it.displayId }
            .toSet()

        val allDisplays = displayManager.displays
        val candidates = allDisplays.map { d ->
            DisplayCandidate(
                displayId = d.displayId,
                isPresentation = d.displayId in presentationIds,
                isValid = d.isValid,
            )
        }
        val selected = select(candidates) ?: return null
        return allDisplays.firstOrNull { it.displayId == selected.displayId }
    }
}
