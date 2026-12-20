package dev.cadence.clicker

import dev.cadence.clicker.engine.Humanize
import dev.cadence.clicker.engine.StopRules
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.ui.screens.formatElapsed
import dev.cadence.clicker.ui.screens.formatSeconds
import dev.cadence.clicker.ui.screens.stepInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class EngineMathTest {

    @Test fun `humanize off leaves interval and point untouched`() {
        val r = Random(1)
        repeat(100) {
            assertEquals(100L, Humanize.interval(100, 0, r))
            assertEquals(50f to 60f, Humanize.point(50f, 60f, 0, r))
        }
    }

    @Test fun `interval jitter stays inside plus minus 40 percent at full humanize`() {
        val r = Random(7)
        val seen = (1..5000).map { Humanize.interval(1000, 100, r) }
        assertTrue(seen.all { it in 600L..1400L })
        assertTrue("spread is used", seen.min() < 650 && seen.max() > 1350)
    }

    @Test fun `interval jitter scales with humanize level`() {
        assertEquals(200L, Humanize.intervalSpreadMs(1000, 50))
        assertEquals(0L, Humanize.intervalSpreadMs(1000, 0))
        assertEquals(400L, Humanize.intervalSpreadMs(1000, 150)) // clamped to 100 %
    }

    @Test fun `interval never drops below the floor`() {
        val r = Random(3)
        repeat(2000) { assertTrue(Humanize.interval(10, 100, r) >= Humanize.MIN_INTERVAL_MS) }
        assertEquals(Humanize.MIN_INTERVAL_MS, Humanize.interval(0, 0, r))
    }

    @Test fun `position jitter stays inside the radius`() {
        val r = Random(11)
        repeat(5000) {
            val (x, y) = Humanize.point(500f, 500f, 100, r)
            assertTrue(hypot(x - 500.0, y - 500.0) <= 12.0001)
        }
        assertEquals(6f, Humanize.positionRadiusPx(50), 0.0001f)
    }

    @Test fun `stop rules`() {
        val never = ClickConfig(stopKind = StopKind.Never)
        assertFalse(StopRules.shouldStop(never, 1_000_000, Long.MAX_VALUE / 2))

        val cycles = ClickConfig(stopKind = StopKind.AfterCycles, stopCycles = 10)
        assertFalse(StopRules.shouldStop(cycles, 9, 0))
        assertTrue(StopRules.shouldStop(cycles, 10, 0))

        val time = ClickConfig(stopKind = StopKind.AfterSeconds, stopSeconds = 5)
        assertFalse(StopRules.shouldStop(time, 0, 4_999))
        assertTrue(StopRules.shouldStop(time, 0, 5_000))

        val zero = ClickConfig(stopKind = StopKind.AfterCycles, stopCycles = 0)
        assertTrue("zero is treated as one", StopRules.shouldStop(zero, 1, 0))
        assertFalse(StopRules.shouldStop(zero, 0, 0))
    }

    @Test fun `nominal rate includes tap time`() {
        assertEquals(1000.0 / 108, StopRules.nominalRate(100), 1e-9)
        assertEquals(1000.0 / 18, StopRules.nominalRate(1), 1e-9) // floored to 10 ms
    }

    @Test fun `interval ladder`() {
        assertEquals(20L, stepInterval(10, +1))
        assertEquals(50L, stepInterval(20, +1))
        assertEquals(100L, stepInterval(50, +1))
        assertEquals(50L, stepInterval(100, -1))
        assertEquals(10L, stepInterval(10, -1))
        assertEquals(100L, stepInterval(75, +1))
    }

    @Test fun `formatting`() {
        assertEquals("45s", formatSeconds(45))
        assertEquals("2m", formatSeconds(120))
        assertEquals("1h", formatSeconds(3600))
        assertEquals("0:00", formatElapsed(0))
        assertEquals("1:05", formatElapsed(65_000))
        assertEquals("1:00:01", formatElapsed(3_601_000))
    }
}
