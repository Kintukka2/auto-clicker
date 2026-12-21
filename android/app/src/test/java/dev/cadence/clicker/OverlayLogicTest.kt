package dev.cadence.clicker

import dev.cadence.clicker.engine.GestureRules
import dev.cadence.clicker.engine.PausableClock
import dev.cadence.clicker.engine.Recording
import dev.cadence.clicker.engine.TouchSample
import dev.cadence.clicker.engine.classify
import dev.cadence.clicker.engine.gestureDuration
import dev.cadence.clicker.engine.stepOrder
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.ui.overlay.EditorEvent
import dev.cadence.clicker.ui.overlay.openEditor
import dev.cadence.clicker.ui.overlay.reduce
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayLogicTest {

    private fun touch(x: Float, y: Float, x2: Float = x, y2: Float = y, down: Long, up: Long) = TouchSample(x, y, x2, y2, down, up)

    // ---- gesture classification --------------------------------------------------------

    @Test fun shortStillTouchIsTap() {
        val t = classify(touch(100f, 200f, 104f, 203f, down = 0, up = 60))
        assertEquals(ActionType.Tap, t.action)
        assertEquals(100f, t.x)
        assertEquals(60L, t.tapMs)
    }

    @Test fun longStillTouchIsHold() {
        val t = classify(touch(100f, 200f, 110f, 205f, down = 0, up = 650))
        assertEquals(ActionType.LongPress, t.action)
        assertEquals(650L, t.durationMs)
    }

    @Test fun holdThresholdIsInclusive() {
        assertEquals(ActionType.LongPress, classify(touch(0f, 0f, down = 0, up = 400)).action)
        assertEquals(ActionType.Tap, classify(touch(0f, 0f, down = 0, up = 399)).action)
    }

    @Test fun movedTouchIsSwipeWithEndAndDuration() {
        val t = classify(touch(500f, 1500f, 500f, 900f, down = 1000, up = 1280))
        assertEquals(ActionType.Swipe, t.action)
        assertEquals(500f, t.endX)
        assertEquals(900f, t.endY)
        assertEquals(280L, t.durationMs)
    }

    @Test fun slopIsConfigurable() {
        val s = touch(0f, 0f, 30f, 0f, down = 0, up = 50)
        assertEquals(ActionType.Tap, classify(s, GestureRules(swipeSlopPx = 48f)).action)
        assertEquals(ActionType.Swipe, classify(s, GestureRules(swipeSlopPx = 20f)).action)
    }

    @Test fun delaysAreGapsBetweenTouches() {
        val steps = Recording.toTargets(
            listOf(
                touch(10f, 10f, down = 0, up = 50),          // tap
                touch(20f, 20f, down = 850, up = 1400),      // hold, starts 800 ms after the tap lifted
                touch(30f, 30f, 30f, 500f, down = 1600, up = 1900), // swipe, 200 ms after the hold
            ),
        )
        assertEquals(listOf(ActionType.Tap, ActionType.LongPress, ActionType.Swipe), steps.map { it.action })
        assertEquals(listOf(800L, 200L, Recording.LAST_WAIT_MS), steps.map { it.delayAfterMs })
    }

    @Test fun samplesAreOrderedByStartTime() {
        val steps = Recording.toTargets(listOf(touch(2f, 2f, down = 500, up = 540), touch(1f, 1f, down = 0, up = 40)))
        assertEquals(listOf(1f, 2f), steps.map { it.x })
        assertEquals(460L, steps[0].delayAfterMs)
    }

    @Test fun pausedTimeDoesNotCount() {
        var now = 0L
        val clock = PausableClock { now }
        now = 1_000; val first = clock.toActive(now)
        clock.pause(); now = 6_000; clock.resume()   // paused for 5 s
        now = 6_300; val second = clock.toActive(now)
        assertEquals(300L, second - first)
        assertEquals(1_300L, clock.elapsed(0))
    }

    // ---- engine: repetitions ------------------------------------------------------------

    @Test fun repetitionsExpandInPlace() {
        val steps = listOf(Target(0f, 0f), Target(1f, 1f, repetitions = 3), Target(2f, 2f, repetitions = 0))
        assertEquals(listOf(0, 1, 1, 1, 2), stepOrder(steps))
    }

    @Test fun tapUsesItsOwnDuration() {
        assertEquals(43L, gestureDuration(Target(0f, 0f, tapMs = 43)))
        assertEquals(700L, gestureDuration(Target(0f, 0f, action = ActionType.LongPress, durationMs = 700)))
    }

    @Test fun oldTargetsWithoutNewFieldsLoad() {
        val json = Json { ignoreUnknownKeys = true }
        val t = json.decodeFromString(Target.serializer(), """{"x":1.0,"y":2.0,"action":"Tap","delayAfterMs":300}""")
        assertEquals(1, t.repetitions)
        assertEquals(8L, t.tapMs)
    }

    // ---- editor reducer -----------------------------------------------------------------

    private val seq = ClickConfig(
        mode = Mode.Sequence,
        targets = listOf(Target(10f, 10f, id = "a"), Target(20f, 20f, id = "b"), Target(30f, 30f, id = "c")),
    )

    @Test fun editsStayInDraftUntilDone() {
        var s = openEditor(seq, selected = 1)
        s = s.reduce(EditorEvent.SetAction(ActionType.LongPress))
            .reduce(EditorEvent.SetPress(900))
            .reduce(EditorEvent.SetWait(1500))
            .reduce(EditorEvent.SetRepetitions(4))
        val b = s.current.targets[1]
        assertEquals(ActionType.LongPress, b.action)
        assertEquals(900L, b.durationMs)
        assertEquals(1500L, b.delayAfterMs)
        assertEquals(4, b.repetitions)
        assertTrue(s.changed)
        // Cancel = keep the original.
        assertEquals(seq, s.original)
    }

    @Test fun duplicateDeleteAndMove() {
        var s = openEditor(seq, selected = 0)
        s = s.reduce(EditorEvent.Duplicate)
        assertEquals(4, s.steps.size)
        assertEquals(1, s.selected)
        assertEquals(10f, s.steps[1].x)
        s = s.reduce(EditorEvent.MoveBy(1))
        assertEquals(listOf("a", "b"), s.steps.take(1).map { it.id } + s.steps[1].id)
        assertEquals(2, s.selected)
        s = s.reduce(EditorEvent.Delete)
        assertEquals(3, s.steps.size)
        assertEquals(listOf("a", "b", "c"), s.steps.map { it.id })
    }

    @Test fun deleteKeepsAtLeastOneStep() {
        var s = openEditor(seq.copy(targets = seq.targets.take(1)))
        s = s.reduce(EditorEvent.Delete)
        assertEquals(1, s.steps.size)
        assertFalse(s.changed)
    }

    @Test fun undoWalksBack() {
        var s = openEditor(seq, selected = 2)
        s = s.reduce(EditorEvent.SetWait(999)).reduce(EditorEvent.Delete)
        assertEquals(2, s.steps.size)
        s = s.reduce(EditorEvent.Undo)
        assertEquals(3, s.steps.size)
        assertEquals(999L, s.steps[2].delayAfterMs)
        s = s.reduce(EditorEvent.Undo)
        assertEquals(seq, s.current)
        assertFalse(s.canUndo)
    }

    @Test fun placeMovesSwipeWithItsShape() {
        val swipe = ClickConfig(mode = Mode.Sequence, targets = listOf(Target(100f, 100f, action = ActionType.Swipe, endX = 100f, endY = 400f)))
        val s = openEditor(swipe).reduce(EditorEvent.Place(200f, 150f))
        val t = s.steps[0]
        assertEquals(200f, t.x); assertEquals(150f, t.y)
        assertEquals(200f, t.endX); assertEquals(450f, t.endY)
    }

    @Test fun singleModeEditsIntervalAndItsOwnStop() {
        val single = ClickConfig(mode = Mode.Single, singleTarget = Target(5f, 5f), singleStopKind = StopKind.Never)
        var s = openEditor(single)
        s = s.reduce(EditorEvent.SetWait(250)).reduce(EditorEvent.SetStop(StopKind.AfterCycles, cycles = 40))
        assertEquals(250L, s.current.intervalMs)
        assertEquals(StopKind.AfterCycles, s.current.singleStopKind)
        assertEquals(40, s.current.singleStopCycles)
        assertEquals(StopKind.Never, s.current.stopKind) // sequence's rule untouched
        // Duplicate/delete do nothing for a single point.
        assertEquals(1, s.reduce(EditorEvent.Duplicate).steps.size)
    }

    @Test fun feelSettingsAreClamped() {
        val s = openEditor(seq).reduce(EditorEvent.SetTiming(90)).reduce(EditorEvent.SetDrift(-3))
        assertEquals(50, s.current.timingPct)
        assertEquals(0, s.current.driftPx)
    }
}
