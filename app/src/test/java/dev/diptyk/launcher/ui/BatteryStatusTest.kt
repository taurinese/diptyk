package dev.diptyk.launcher.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BatteryStatusTest {
    @Test
    fun acceptsEmptyFullAndScaledLevels() {
        assertEquals(0.0, batteryFraction(0, 100))
        assertEquals(1.0, batteryFraction(100, 100))
        assertEquals(0.75, batteryFraction(3, 4))
    }

    @Test
    fun rejectsMissingOrInconsistentReadings() {
        assertNull(batteryFraction(-1, 100))
        assertNull(batteryFraction(50, -1))
        assertNull(batteryFraction(0, 0))
        assertNull(batteryFraction(101, 100))
    }
}
