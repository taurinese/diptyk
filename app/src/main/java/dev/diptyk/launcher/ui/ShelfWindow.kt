package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry
import kotlin.math.abs

/**
 * Ring of visible and prefetched cases. An index keeps its slot across single steps;
 * the case leaving one side is rebound to the new title on the opposite side.
 */
internal class ShelfWindow<T : Any>(
    private val acquire: (model: String) -> T?,
    private val release: (T) -> Unit,
    private val bind: (T, GameEntry) -> Unit,
) {
    private class Binding<T>(val index: Int, val game: GameEntry, val model: String, val slot: T)

    private val cases = arrayOfNulls<Binding<T>>(CAPACITY)

    fun update(games: List<GameEntry>, center: Int) {
        // Decode the selected title first, then its nearest neighbours.
        for (distance in 0..RADIUS) {
            place(games, center + distance)
            if (distance > 0) place(games, center - distance)
        }
    }

    private fun place(games: List<GameEntry>, index: Int) {
        val key = Math.floorMod(index, CAPACITY)
        val old = cases[key]
        val game = games.getOrNull(index)
        if (game == null) {
            if (old != null) release(old.slot)
            cases[key] = null
            return
        }
        if (old?.index == index && old.game == game) return
        val model = SystemRegistry.specFor(game.systemId).caseFormat.modelAsset
        val slot = if (old?.model == model) {
            old.slot
        } else {
            if (old != null) release(old.slot)
            cases[key] = null
            acquire(model) ?: return
        }
        cases[key] = Binding(index, game, model, slot)
        bind(slot, game)
    }

    fun refresh(game: GameEntry) {
        cases.forEach { if (it != null && it.game.romFile == game.romFile) bind(it.slot, it.game) }
    }

    fun forEach(action: (index: Int, slot: T) -> Unit) {
        cases.forEach { if (it != null) action(it.index, it.slot) }
    }

    fun clear() {
        forEach { _, slot -> release(slot) }
        cases.fill(null)
    }

    companion object {
        private const val RADIUS = 4
        const val CAPACITY = RADIUS * 2 + 1

        fun nextCameraX(current: Float, target: Float): Float {
            val distance = abs(target - current)
            // Do not fly over unpopulated indices on wrap-around or a long jump.
            if (distance > (RADIUS - 2) * ShelfController.CASE_SPACING || distance < 0.001f) return target
            return current + (target - current) * 0.14f
        }

        fun sampleSize(width: Int, height: Int): Int {
            var sample = 1
            while (maxOf(width, height) > 768L * sample) sample *= 2
            return sample
        }
    }
}

/** The controller also accepts input directly, so poll its pose but skip idle GPU frames. */
internal class ShelfFrameState {
    private var dirty = true
    private var cameraTarget = 0f
    private var inspecting = false
    private var rotationX = 0f
    private var rotationY = 0f

    fun invalidate() { dirty = true }

    fun beginIfNeeded(controller: ShelfController): Boolean {
        // Stay dirty during interpolation, even when the user reverses direction.
        dirty = dirty || cameraTarget != controller.targetCameraX || inspecting != controller.isInspecting ||
            rotationX != controller.inspectRotX || rotationY != controller.inspectRotY
        return dirty
    }

    fun rendered(controller: ShelfController) {
        cameraTarget = controller.targetCameraX
        inspecting = controller.isInspecting
        rotationX = controller.inspectRotX
        rotationY = controller.inspectRotY
        dirty = false
    }
}
