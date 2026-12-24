package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.CoverCache
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ShelfWindowTest {
    private fun game(n: Int, system: SystemId = SystemId.GC) =
        GameEntry("$system:$n", system, "Game $n", "$n", File("$n.rvz"))

    private class Case(var game: GameEntry? = null)
    private var created = 0
    private var destroyed = 0
    private var bindings = 0
    private val window = ShelfWindow<Case>(
        acquire = { path -> if (path.endsWith("ps1.glb")) null else Case().also { created++ } },
        release = { destroyed++ },
        bind = { slot, game -> slot.game = game; bindings++ },
    )

    @Test
    fun tenThousandGamesReuseOnlyNineCasesWithOneRebindPerStep() {
        val games = List(10_000) { game(it) }
        for (center in games.indices) {
            window.update(games, center)
            val actual = mutableSetOf<Int>()
            window.forEach { index, slot ->
                assertSame(games[index], slot.game)
                actual += index
            }
            assertTrue(center in actual)
            assertTrue(actual.size <= 9)
            assertTrue(actual.all { kotlin.math.abs(it - center) <= 4 })
        }
        assertEquals(9, created)
        assertEquals(games.size, bindings)
        window.clear()
        window.clear()
        assertEquals(created, destroyed)
    }

    @Test
    fun refreshAndListReplacementsOnlyAffectCurrentBindings() {
        val games = List(100) { game(it) }
        window.update(games, 50)
        assertEquals(9, bindings)
        window.update(games.toList(), 50)
        window.refresh(games.first())
        assertEquals(9, bindings)
        window.refresh(games[50])
        assertEquals(10, bindings)
        window.update(games.reversed(), 50)
        window.forEach { index, slot -> assertSame(games[99 - index], slot.game) }
        window.update(emptyList(), 0)
        assertEquals(created, destroyed)
        window.refresh(games[50])
        window.forEach { _, _ -> fail("empty view must release all slots") }
    }

    @Test
    fun missingModelDoesNotShiftSubsequentGamesAndDifferentModelsAreNotReused() {
        window.update(listOf(game(0), game(1), game(2)), 1)
        window.update(listOf(game(0, SystemId.PSX), game(1, SystemId.SWITCH), game(2)), 1)
        val actual = mutableListOf<Int>()
        window.forEach { index, _ -> actual += index }
        assertEquals(listOf(1, 2), actual.sorted())
        assertEquals(4, created)
        assertEquals(2, destroyed)
    }

    @Test
    fun stillShelfSkipsGpuWorkUntilInteractionOrTextureUpdate() {
        val shelf = ShelfController().apply { setGames(listOf(game(0), game(1))) }
        val frames = ShelfFrameState()
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        assertFalse(frames.beginIfNeeded(shelf))
        frames.invalidate()
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        shelf.toggleInspect()
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        shelf.rotateInspection(30f, 20f)
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        shelf.step(1)
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        shelf.dragScroll(1f)
        assertTrue(frames.beginIfNeeded(shelf))
    }

    @Test
    fun reversingAMoveBeforeItSettlesMustStillRenderTheReturnTrip() {
        val shelf = ShelfController().apply { setGames(listOf(game(0), game(1))) }
        val frames = ShelfFrameState()
        frames.rendered(shelf)
        shelf.toggleInspect()
        assertTrue(frames.beginIfNeeded(shelf))
        shelf.exitInspect()
        assertTrue(frames.beginIfNeeded(shelf))
        frames.rendered(shelf)
        assertFalse(frames.beginIfNeeded(shelf))
    }

    @Test
    fun discontinuousJumpsNeverLeaveCameraOutsidePopulatedShelf() {
        val spacing = ShelfController.CASE_SPACING
        assertEquals(9999f * spacing, ShelfWindow.nextCameraX(0f, 9999f * spacing), 0f)
        assertEquals(0f, ShelfWindow.nextCameraX(9999f * spacing, 0f), 0f)
        val x = ShelfWindow.nextCameraX(0f, spacing)
        assertTrue(x > 0f && x < spacing)
        assertEquals(spacing, ShelfWindow.nextCameraX(spacing - 0.00001f, spacing), 0f)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onlyTheLatestCoverCanReachARecycledSlotAndDestroyCancelsPendingWork() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val cache = CoverCache(File("unused"))
        val decoder = ShelfCoverLoader(cache, dispatcher, dispatcher)
        val delivered = mutableListOf<String>()
        val first = decoder.load(game(1)) { delivered += "old"; it.recycle() }
        first.cancel()
        decoder.load(game(2)) { delivered += "current"; it.recycle() }
        testScheduler.advanceUntilIdle()
        decoder.load(game(3)) { delivered += "destroyed"; it.recycle() }
        decoder.close()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("current"), delivered)
    }

    @Test
    fun largeSidecarsAreDownsampledBeforeAllocation() {
        assertEquals(1, ShelfWindow.sampleSize(512, 768))
        assertEquals(2, ShelfWindow.sampleSize(769, 440))
        assertEquals(16, ShelfWindow.sampleSize(10000, 8000))
        assertEquals(16, ShelfWindow.sampleSize(1, 12288))
    }
}
