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
        // A 1.1+ config keeps its Feel values; only Single mode's own stop rule gets filled in.
        val newer = ClickConfig(timingPct = 5, driftPx = 2, singleStopKind = dev.cadence.clicker.model.StopKind.Never)
        assertEquals(newer, newer.migrated())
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

    @Test fun `clicker auto names use their own counter`() {
        assertEquals("New-Clicker1", SequenceNames.nextAutoName(listOf("New-Sequence5"), SequenceNames.CLICKER))
        assertEquals("New-Clicker3", SequenceNames.nextAutoName(listOf("New-Clicker2", "Idle"), SequenceNames.CLICKER))
    }

    @Test fun `old presets move into the clicker and sequence libraries`() {
        val seq = dev.cadence.clicker.model.ClickConfig(
            mode = dev.cadence.clicker.model.Mode.Sequence,
            targets = listOf(dev.cadence.clicker.model.Target(1f, 2f), dev.cadence.clicker.model.Target(3f, 4f)),
            stopKind = dev.cadence.clicker.model.StopKind.AfterCycles, stopCycles = 7,
        )
        val single = dev.cadence.clicker.model.ClickConfig(
            intervalMs = 50, targets = listOf(dev.cadence.clicker.model.Target(10f, 20f)),
            stopKind = dev.cadence.clicker.model.StopKind.AfterSeconds, stopSeconds = 90,
        )
        val emptySeq = dev.cadence.clicker.model.ClickConfig(mode = dev.cadence.clicker.model.Mode.Sequence, intervalMs = 300)
        val presets = listOf(
            dev.cadence.clicker.model.Preset("Daily", seq, savedAt = 3),
            dev.cadence.clicker.model.Preset("Farm", single, savedAt = 2),
            dev.cadence.clicker.model.Preset("Farm", emptySeq, savedAt = 1),
        )
        val (clickers, sequences) = dev.cadence.clicker.data.PresetMigration.map(presets, listOf("Farm"), listOf("Daily"))
        assertEquals(listOf("Daily (2)"), sequences.map { it.name })
        assertEquals(2, sequences[0].targets.size)
        assertEquals(dev.cadence.clicker.model.StopKind.AfterCycles, sequences[0].stopKind)
        assertEquals(7, sequences[0].stopCycles)
        // A sequence preset with no targets has nothing to run as a sequence: kept as a clicker.
        assertEquals(listOf("Farm (2)", "Farm (3)"), clickers.map { it.name })
        assertEquals(50L, clickers[0].intervalMs)
        assertEquals(10f, clickers[0].target!!.x)
        assertEquals(dev.cadence.clicker.model.StopKind.AfterSeconds, clickers[0].stopKind)
        assertEquals(90, clickers[0].stopSeconds)
        assertEquals(300L, clickers[1].intervalMs)
    }

    @Test fun `single mode runs its own target and stop rule`() {
        val c = dev.cadence.clicker.model.ClickConfig(
            mode = dev.cadence.clicker.model.Mode.Single,
            targets = listOf(dev.cadence.clicker.model.Target(1f, 1f, id = "seq")),
            singleTarget = dev.cadence.clicker.model.Target(9f, 9f, id = "one"),
            stopKind = dev.cadence.clicker.model.StopKind.AfterCycles,
            singleStopKind = dev.cadence.clicker.model.StopKind.Never,
        ).effective()
        assertEquals(listOf("one"), c.targets.map { it.id })
        assertEquals(dev.cadence.clicker.model.StopKind.Never, c.stopKind)
        // Sequence mode is untouched.
        val s = c.copy(mode = dev.cadence.clicker.model.Mode.Sequence, targets = listOf(dev.cadence.clicker.model.Target(1f, 1f, id = "seq")))
        assertEquals(listOf("seq"), s.effective().targets.map { it.id })
    }

    @Test fun `pre 1_2 config splits out the single target and stop rule`() {
        val old = dev.cadence.clicker.model.ClickConfig(
            targets = listOf(dev.cadence.clicker.model.Target(5f, 6f)),
            stopKind = dev.cadence.clicker.model.StopKind.AfterCycles, stopCycles = 42,
        ).migrated()
        assertEquals(5f, old.singleTarget!!.x)
        assertEquals(dev.cadence.clicker.model.StopKind.AfterCycles, old.singleStopKind)
        assertEquals(42, old.singleStopCycles)
    }

    @Test fun `presets filter and search`() {
        val e = listOf(
            dev.cadence.clicker.ui.screens.PresetEntry(dev.cadence.clicker.model.Mode.Single, "a", "Idle farm", "Every 50 ms", 1, false),
            dev.cadence.clicker.ui.screens.PresetEntry(dev.cadence.clicker.model.Mode.Sequence, "b", "Daily", "3 steps", 2, true),
        )
        assertEquals(listOf("b", "a"), dev.cadence.clicker.ui.screens.filterPresets(e, dev.cadence.clicker.ui.screens.PresetFilter.All, "").map { it.id })
        assertEquals(listOf("a"), dev.cadence.clicker.ui.screens.filterPresets(e, dev.cadence.clicker.ui.screens.PresetFilter.Clickers, "").map { it.id })
        assertEquals(listOf("b"), dev.cadence.clicker.ui.screens.filterPresets(e, dev.cadence.clicker.ui.screens.PresetFilter.All, "dai").map { it.id })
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
