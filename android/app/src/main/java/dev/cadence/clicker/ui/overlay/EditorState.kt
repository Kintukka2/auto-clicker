package dev.cadence.clicker.ui.overlay

import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.model.newId

/**
 * Draft held by the overlay's "Edit sequence" panel. Every change goes to [current];
 * [original] is what Cancel restores. Undo walks back through [history].
 */
data class EditorState(
    val original: ClickConfig,
    val current: ClickConfig,
    val selected: Int = 0,
    val history: List<Pair<ClickConfig, Int>> = emptyList(),
) {
    val steps: List<Target> get() = current.activeTargets
    val single: Boolean get() = current.mode == Mode.Single
    val step: Target? get() = steps.getOrNull(selected)
    val changed: Boolean get() = current != original
    val canUndo: Boolean get() = history.isNotEmpty()
}

sealed interface EditorEvent {
    data class Select(val index: Int) : EditorEvent
    data object Duplicate : EditorEvent
    data object Delete : EditorEvent
    data class MoveBy(val delta: Int) : EditorEvent
    data class SetAction(val action: ActionType) : EditorEvent
    data class SetWait(val ms: Long) : EditorEvent
    data class SetPress(val ms: Long) : EditorEvent
    data class SetRepetitions(val n: Int) : EditorEvent
    data class SetStop(val kind: StopKind, val cycles: Int? = null, val seconds: Int? = null) : EditorEvent
    data class SetTiming(val pct: Int) : EditorEvent
    data class SetDrift(val px: Int) : EditorEvent
    /** Re-aim result: put the selected step (start point) here, keeping a swipe's shape. */
    data class Place(val x: Float, val y: Float) : EditorEvent
    data object Undo : EditorEvent
}

fun openEditor(config: ClickConfig, selected: Int = 0): EditorState =
    EditorState(config, config, selected.coerceIn(0, (config.activeTargets.size - 1).coerceAtLeast(0)))

/** Pure reducer: easy to test, and Cancel is simply "use [EditorState.original]". */
fun EditorState.reduce(e: EditorEvent): EditorState {
    fun edit(next: ClickConfig, sel: Int = selected): EditorState =
        if (next == current) copy(selected = sel)
        else copy(current = next, selected = sel.coerceIn(0, (next.activeTargets.size - 1).coerceAtLeast(0)), history = (history + (current to selected)).takeLast(50))

    fun withStep(transform: (Target) -> Target): EditorState {
        val t = step ?: return this
        return edit(current.withActiveTarget(selected, transform(t)))
    }

    return when (e) {
        is EditorEvent.Select -> copy(selected = e.index.coerceIn(0, (steps.size - 1).coerceAtLeast(0)))
        EditorEvent.Duplicate -> {
            val t = step
            if (single || t == null) this
            else edit(current.copy(targets = current.targets.toMutableList().apply { add(selected + 1, t.copy(id = newId())) }), selected + 1)
        }
        EditorEvent.Delete ->
            if (single || steps.size <= 1) this
            else edit(current.copy(targets = current.targets.filterIndexed { i, _ -> i != selected }), selected.coerceAtMost(steps.size - 2))
        is EditorEvent.MoveBy -> {
            val to = selected + e.delta
            if (single || to !in steps.indices) this
            else edit(current.copy(targets = current.targets.toMutableList().apply { add(to, removeAt(selected)) }), to)
        }
        is EditorEvent.SetAction -> withStep {
            if (it.action == e.action) it
            else when (e.action) {
                // A new swipe points up by 300 px unless it already had an end point elsewhere.
                ActionType.Swipe -> it.copy(action = e.action, endX = if (it.endX == it.x && it.endY == it.y) it.x else it.endX, endY = if (it.endX == it.x && it.endY == it.y) it.y - 300f else it.endY, durationMs = it.durationMs.coerceAtLeast(50))
                ActionType.LongPress -> it.copy(action = e.action, durationMs = it.durationMs.coerceAtLeast(400))
                ActionType.Tap -> it.copy(action = e.action)
            }
        }
        is EditorEvent.SetWait ->
            if (single) edit(current.copy(intervalMs = e.ms.coerceIn(1, 3_600_000)))
            else withStep { it.copy(delayAfterMs = e.ms.coerceIn(0, 3_600_000)) }
        is EditorEvent.SetPress -> withStep {
            when (it.action) {
                ActionType.Tap -> it.copy(tapMs = e.ms.coerceIn(1, 1_000))
                ActionType.LongPress, ActionType.Swipe -> it.copy(durationMs = e.ms.coerceIn(50, 60_000))
            }
        }
        is EditorEvent.SetRepetitions -> withStep { it.copy(repetitions = e.n.coerceIn(1, 10_000)) }
        is EditorEvent.SetStop -> edit(
            current.withActiveStop(
                kind = e.kind,
                cycles = (e.cycles ?: current.activeStopCycles).coerceIn(1, 1_000_000),
                seconds = (e.seconds ?: current.activeStopSeconds).coerceIn(1, 86_400),
            ),
        )
        is EditorEvent.SetTiming -> edit(current.copy(timingPct = e.pct.coerceIn(0, 50)))
        is EditorEvent.SetDrift -> edit(current.copy(driftPx = e.px.coerceIn(0, 20)))
        is EditorEvent.Place -> withStep { it.copy(x = e.x, y = e.y, endX = it.endX + (e.x - it.x), endY = it.endY + (e.y - it.y)) }
        EditorEvent.Undo -> history.lastOrNull()?.let { (c, sel) -> copy(current = c, selected = sel, history = history.dropLast(1)) } ?: this
    }
}

/** Label for a step's action, as shown in the editor and the step chips. */
fun ActionType.label(): String = when (this) {
    ActionType.Tap -> "Tap"
    ActionType.LongPress -> "Hold"
    ActionType.Swipe -> "Swipe"
}
