package dev.diptyk.launcher.display

/**
 * Logical surface hosted by a physical display.
 * - [STUDIO]: photorealistic Cycles lighting-state showcase ([dev.diptyk.launcher.ui.TopStudioView]).
 * - [INTERACTION]: interactive 3D shelf, console switcher, and laptop/settings panel ([InteractionSurfaceHost]).
 */
enum class DisplaySurfaceRole {
    STUDIO,
    INTERACTION,
}

data class DisplaySurfaceAssignment(
    val primaryRole: DisplaySurfaceRole,
    val secondaryRole: DisplaySurfaceRole?,
)

/**
 * Pure display-role planner ensuring that [DisplaySurfaceRole.STUDIO] and
 * [DisplaySurfaceRole.INTERACTION] exchange physical displays cleanly without
 * ever assigning the same role to both displays.
 */
object DisplaySwapPlanner {

    fun resolve(
        swapScreens: Boolean,
        secondaryDisplayAvailable: Boolean,
    ): DisplaySurfaceAssignment {
        val primaryRole = if (swapScreens) {
            DisplaySurfaceRole.INTERACTION
        } else {
            DisplaySurfaceRole.STUDIO
        }
        val secondaryRole = when {
            !secondaryDisplayAvailable -> null
            swapScreens -> DisplaySurfaceRole.STUDIO
            else -> DisplaySurfaceRole.INTERACTION
        }
        return DisplaySurfaceAssignment(
            primaryRole = primaryRole,
            secondaryRole = secondaryRole,
        )
    }

    fun isSecondaryAlreadyMatched(
        attachedDisplayId: Int?,
        attachedRole: DisplaySurfaceRole?,
        isPresentationShowing: Boolean,
        targetDisplayId: Int?,
        targetRole: DisplaySurfaceRole?,
    ): Boolean {
        if (targetDisplayId == null || targetRole == null) {
            return attachedDisplayId == null && attachedRole == null && !isPresentationShowing
        }
        return isPresentationShowing &&
            attachedDisplayId == targetDisplayId &&
            attachedRole == targetRole
    }
}
