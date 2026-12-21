package dev.cadence.clicker.engine

import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.Target
import kotlin.math.hypot

/** One finished touch, as captured by the recording layer. Times are on the recording clock (pauses removed). */
data class TouchSample(
    val downX: Float,
    val downY: Float,
    val upX: Float,
    val upY: Float,
    val downAtMs: Long,
    val upAtMs: Long,
)

/** Thresholds for telling a tap, a hold and a swipe apart. */
data class GestureRules(
    /** Movement (px) above which a touch is a swipe. */
    val swipeSlopPx: Float = 48f,
    /** Press length (ms) at or above which a still touch is a hold. */
    val holdMs: Long = 400,
)

/** Classify one touch into a step. The wait after it is filled in by [Recording.toTargets]. */
fun classify(t: TouchSample, rules: GestureRules = GestureRules()): Target {
    val pressed = (t.upAtMs - t.downAtMs).coerceAtLeast(1)
    val moved = hypot(t.upX - t.downX, t.upY - t.downY)
    return when {
        moved >= rules.swipeSlopPx -> Target(
            x = t.downX, y = t.downY, endX = t.upX, endY = t.upY,
            action = ActionType.Swipe, durationMs = pressed.coerceIn(50, 60_000),
        )
        pressed >= rules.holdMs -> Target(
            x = t.downX, y = t.downY, action = ActionType.LongPress, durationMs = pressed.coerceAtMost(60_000),
        )
        else -> Target(x = t.downX, y = t.downY, action = ActionType.Tap, tapMs = pressed.coerceIn(1, 1_000))
    }
}

object Recording {
    /** Wait given to the last recorded step (nothing follows it to measure against). */
    const val LAST_WAIT_MS = 500L

    /**
     * Turn touches into steps. Each step waits from the moment its finger lifts until the
     * next touch starts, so playback keeps the rhythm you recorded.
     */
    fun toTargets(samples: List<TouchSample>, rules: GestureRules = GestureRules()): List<Target> {
        val sorted = samples.sortedBy { it.downAtMs }
        return sorted.mapIndexed { i, s ->
            val next = sorted.getOrNull(i + 1)
            val wait = if (next == null) LAST_WAIT_MS else (next.downAtMs - s.upAtMs).coerceIn(0, 600_000)
            classify(s, rules).copy(delayAfterMs = wait)
        }
    }
}

/** Clock for a recording that can be paused: time spent paused doesn't count. */
class PausableClock(private val now: () -> Long) {
    private var pausedAt: Long? = null
    private var pausedTotal = 0L
    val isPaused: Boolean get() = pausedAt != null

    fun pause() { if (pausedAt == null) pausedAt = now() }
    fun resume() { pausedAt?.let { pausedTotal += now() - it }; pausedAt = null }

    /** Convert a raw timestamp to recording time. */
    fun toActive(raw: Long): Long = raw - pausedTotal - (pausedAt?.let { (raw - it).coerceAtLeast(0) } ?: 0)
    fun elapsed(start: Long): Long = toActive(now()) - start
}
