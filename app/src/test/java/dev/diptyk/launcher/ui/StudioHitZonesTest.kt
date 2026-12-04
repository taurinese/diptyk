package dev.diptyk.launcher.ui

import dev.diptyk.launcher.state.StudioZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StudioHitZonesTest {

    @Test
    fun `tapping TV or GameCube region selects TV zone`() {
        assertEquals(StudioZone.TV, StudioHitZones.hitTest(normX = 0.24f, normY = 0.58f))
        assertEquals(StudioZone.TV, StudioHitZones.hitTest(normX = 0.41f, normY = 0.72f))
    }

    @Test
    fun `tapping upper floating walnut bookshelf selects SHELF zone`() {
        assertEquals(StudioZone.SHELF, StudioHitZones.hitTest(normX = 0.62f, normY = 0.22f))
        assertEquals(StudioZone.SHELF, StudioHitZones.hitTest(normX = 0.48f, normY = 0.18f))
    }

    @Test
    fun `tapping right-side Space-Black laptop selects PC zone`() {
        assertEquals(StudioZone.PC, StudioHitZones.hitTest(normX = 0.76f, normY = 0.64f))
        assertEquals(StudioZone.PC, StudioHitZones.hitTest(normX = 0.88f, normY = 0.75f))
    }

    @Test
    fun `tapping empty wall or desk margins returns null`() {
        assertNull(StudioHitZones.hitTest(normX = 0.05f, normY = 0.10f))
        assertNull(StudioHitZones.hitTest(normX = 0.50f, normY = 0.95f))
    }

    @Test
    fun `out-of-bounds coordinates return null safely`() {
        assertNull(StudioHitZones.hitTest(normX = -0.1f, normY = 0.5f))
        assertNull(StudioHitZones.hitTest(normX = 1.2f, normY = 0.5f))
    }
}
