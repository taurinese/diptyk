package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry

data class ShelfPose(
    val x: Float,
    val y: Float,
    val z: Float,
    val rotX: Float,
    val rotY: Float,
)

/**
 * Pure deterministic controller for the single-row centered 3D walnut shelf.
 * Drives camera centering, active box pull-forward, and 360-degree inspection.
 */
class ShelfController {

    private var _games: List<GameEntry> = emptyList()
    val games: List<GameEntry> get() = _games

    var selectedIndex: Int = 0
        private set

    var isInspecting: Boolean = false
        private set

    var targetCameraX: Float = 0f
        private set

    var inspectRotY: Float = DEFAULT_INSPECT_ROT_Y
        private set

    var inspectRotX: Float = DEFAULT_INSPECT_ROT_X
        private set

    val selectedGame: GameEntry?
        get() = _games.getOrNull(selectedIndex)

    fun setGames(list: List<GameEntry>) {
        _games = list
        selectedIndex = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
        isInspecting = false
        targetCameraX = selectedIndex * CASE_SPACING
    }

    fun step(delta: Int) {
        if (_games.isEmpty()) return
        isInspecting = false
        selectedIndex = Math.floorMod(selectedIndex + delta, _games.size)
        targetCameraX = selectedIndex * CASE_SPACING
    }

    fun selectIndex(index: Int) {
        if (_games.isEmpty()) return
        isInspecting = false
        selectedIndex = index.coerceIn(0, _games.lastIndex)
        targetCameraX = selectedIndex * CASE_SPACING
    }

    fun dragScroll(deltaPx: Float) {
        if (_games.isEmpty() || isInspecting) return
        val maxX = (_games.lastIndex * CASE_SPACING).coerceAtLeast(0f)
        targetCameraX = (targetCameraX - deltaPx * DRAG_SCROLL_SENSITIVITY).coerceIn(0f, maxX)
        val nearest = Math.round(targetCameraX / CASE_SPACING).coerceIn(0, _games.lastIndex)
        selectedIndex = nearest
    }

    fun snapToSelected() {
        if (_games.isEmpty()) return
        targetCameraX = selectedIndex * CASE_SPACING
    }

    fun toggleInspect() {
        if (_games.isEmpty()) return
        isInspecting = !isInspecting
        if (isInspecting) {
            inspectRotY = DEFAULT_INSPECT_ROT_Y
            inspectRotX = DEFAULT_INSPECT_ROT_X
        }
    }

    fun exitInspect() {
        isInspecting = false
    }

    fun rotateInspection(deltaX: Float, deltaY: Float) {
        if (!isInspecting) return
        inspectRotY += deltaX * INSPECT_ROT_SENSITIVITY
        inspectRotX = (inspectRotX + deltaY * INSPECT_TILT_SENSITIVITY)
            .coerceIn(-MAX_INSPECT_TILT, MAX_INSPECT_TILT)
    }

    fun poseFor(index: Int): ShelfPose {
        val game = _games[index]
        val fmt = SystemRegistry.specFor(game.systemId).caseFormat
        val baseX = index * CASE_SPACING
        val baseY = fmt.heightMeters / 2f

        return when {
            index == selectedIndex && isInspecting -> ShelfPose(
                x = targetCameraX,
                y = 0.105f,
                z = 0.24f,
                rotX = inspectRotX,
                rotY = inspectRotY,
            )
            index == selectedIndex -> ShelfPose(
                x = baseX,
                y = baseY + 0.005f,
                z = 0.075f,
                rotX = -0.04f,
                rotY = -0.14f,
            )
            else -> ShelfPose(
                x = baseX,
                y = baseY,
                z = -0.01f,
                rotX = 0f,
                rotY = -0.34f,
            )
        }
    }

    companion object {
        const val CASE_SPACING = 0.235f
        const val MAX_INSPECT_TILT = 0.55f
        private const val DEFAULT_INSPECT_ROT_Y = -0.16f
        private const val DEFAULT_INSPECT_ROT_X = 0.03f
        private const val DRAG_SCROLL_SENSITIVITY = 0.0014f
        private const val INSPECT_ROT_SENSITIVITY = 0.014f
        private const val INSPECT_TILT_SENSITIVITY = 0.009f
    }
}
