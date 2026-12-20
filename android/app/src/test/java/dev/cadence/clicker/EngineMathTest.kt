package dev.cadence.clicker

import dev.cadence.clicker.data.SequenceNames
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

    @Test fun `exact timing and drift leave interval and point untouched`() {
        val r = Random(1)
        repeat(100) {
            assertEquals(100L, Humanize.interval(100, 0, r))
            assertEquals(50f to 60f, Humanize.point(50f, 60f, 0, r))
        }
    }

    @Test fun `timing variation stays inside its band`() {
        val r = Random(7)
        val seen = (1..5000).map { Humanize.interval(1000, 40, r) }
        assertTrue(seen.all { it in 600L..1400L })
        assertTrue("spread is used", seen.min() < 650 && seen.max() > 1350)
    }

    @Test fun `timing spread is a percent of the delay and is capped at 50`() {
        assertEquals(200L, Humanize.intervalSpreadMs(1000, 20))
        assertEquals(0L, Humanize.intervalSpreadMs(1000, 0))
        assertEquals(500L, Humanize.intervalSpreadMs(1000, 150))
    }

    @Test fun `interval never drops below the floor`() {
        val r = Random(3)
        repeat(2000) { assertTrue(Humanize.interval(10, 50, r) >= Humanize.MIN_INTERVAL_MS) }
        assertEquals(Humanize.MIN_INTERVAL_MS, Humanize.interval(0, 0, r))
    }

    @Test fun `drift stays inside its radius and is independent of timing`() {
        val r = Random(11)
        repeat(5000) {
            val (x, y) = Humanize.point(500f, 500f, 8, r)
            assertTrue(hypot(x - 500.0, y - 500.0) <= 8.0001)
        }
        repeat(500) {
            val (x, y) = Humanize.point(500f, 500f, 99, r) // capped at 20 px
            assertTrue(hypot(x - 500.0, y - 500.0) <= 20.0001)
        }
    }

    @Test fun `old humanize setting migrates to timing and drift`() {
        val old = ClickConfig(humanize = 50).migrated()
        assertEquals(20, old.timingPct)
        assertEquals(6, old.driftPx)
        assertEquals(null, old.humanize)
        val untouched = ClickConfig(timingPct = 5, driftPx = 2)
        assertEquals(untouched, untouched.migrated())
    }

    @Test fun `old json without the new fields still loads`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val c = json.decodeFromString(ClickConfig.serializer(), """{"mode":"Sequence","humanize":25,"targets":[{"x":1.0,"y":2.0}]}""").migrated()
        assertEquals(10, c.timingPct)
        assertEquals(3, c.driftPx)
        assertEquals(1, c.targets.size)
        assertTrue(c.targets[0].id.isNotEmpty())
    }

    @Test fun `auto names count up from the highest saved`() {
        assertEquals("New-Sequence1", SequenceNames.nextAutoName(emptyList()))
        assertEquals("New-Sequence4", SequenceNames.nextAutoName(listOf("New-Sequence1", "New-Sequence3", "Daily")))
        assertEquals("New-Sequence11", SequenceNames.nextAutoName(listOf("New-Sequence10", "New-Sequence2")))
    }

    @Test fun `unique names add a counter`() {
        assertEquals("Daily", SequenceNames.uniqueName(listOf("Other"), "Daily"))
        assertEquals("Daily (2)", SequenceNames.uniqueName(listOf("Daily"), "Daily"))
        assertEquals("Daily (3)", SequenceNames.uniqueName(listOf("Daily", "Daily (2)"), "Daily (2)"))
        assertEquals("Untitled", SequenceNames.uniqueName(emptyList(), "  "))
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
