package dev.cadence.clicker.engine

import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.Target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

/** Where the engine sends gestures. The accessibility service implements this. */
interface GestureSink {
    /** Perform one gesture and suspend until the system reports it done. Returns false if it was cancelled. */
    suspend fun perform(action: ActionType, x: Float, y: Float, endX: Float, endY: Float, durationMs: Long): Boolean
    fun onFired(index: Int) {}
    fun onRunningChanged(running: Boolean) {}
}

/**
 * Runs a [ClickConfig]: countdown, then a loop of gestures with humanized timing,
 * until stopped or a stop rule fires.
 */
class Engine(
    private val sink: GestureSink,
    private val scope: CoroutineScope,
    private val status: MutableStateFlow<RunStatus>,
    private val stats: MutableStateFlow<RunStats>,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val random: Random = Random.Default,
) {
    private var job: Job? = null
    val isActive: Boolean get() = job?.isActive == true

    fun start(raw: ClickConfig) {
        if (isActive) return
        // Single mode runs its own target and stop rule, never the sequence's.
        val config = raw.effective()
        val targets = activeTargets(config)
        if (targets.isEmpty()) return
        job = scope.launch { run(config, targets) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun toggle(config: ClickConfig) = if (isActive) stop() else start(config)

    private suspend fun run(config: ClickConfig, targets: List<Target>) {
        try {
            for (s in config.countdownSeconds downTo 1) {
                status.value = RunStatus.Countdown(s)
                delay(1000)
            }
            status.value = RunStatus.Running
            sink.onRunningChanged(true)
            stats.value = RunStats()

            val start = clock()
            val recent = ArrayDeque<Long>()
            var clicks = 0L
            var cycles = 0L

            val order = stepOrder(targets)
            outer@ while (coroutineContext.isActive) {
                for (i in order) {
                    val t = targets[i]
                    val (x, y) = Humanize.point(t.x, t.y, config.driftPx, random)
                    val (ex, ey) = Humanize.point(t.endX, t.endY, config.driftPx, random)
                    val duration = gestureDuration(t)
                    sink.perform(t.action, x, y, ex, ey, duration)
                    sink.onFired(i)
                    clicks++

                    val now = clock()
                    recent.addLast(now)
                    while (recent.isNotEmpty() && now - recent.first() > 1000) recent.removeFirst()
                    val elapsed = now - start
                    val rate = if (elapsed < 1000) 1000.0 * clicks / elapsed.coerceAtLeast(1) else recent.size.toDouble()
                    stats.value = RunStats(clicks, cycles, elapsed, rate)

                    val wait = if (config.mode == Mode.Single) config.intervalMs else t.delayAfterMs
                    delay(Humanize.interval(wait, config.timingPct, random))
                    if (StopRules.shouldStop(config.copy(stopKind = timeOnly(config)), cycles, clock() - start)) break@outer
                }
                cycles++
                stats.value = stats.value.copy(cycles = cycles, elapsedMs = clock() - start)
                if (StopRules.shouldStop(config, cycles, clock() - start)) break
            }
        } finally {
            status.value = RunStatus.Ready
            sink.onRunningChanged(false)
            stats.value = stats.value.copy(liveRate = 0.0)
        }
    }

    /** Inside a cycle we only check the time rule; the cycle rule is checked at cycle end. */
    private fun timeOnly(config: ClickConfig) =
        if (config.stopKind == dev.cadence.clicker.model.StopKind.AfterSeconds) config.stopKind
        else dev.cadence.clicker.model.StopKind.Never
}

fun activeTargets(config: ClickConfig): List<Target> = config.activeTargets

/** Indexes of the steps in the order one loop runs them, with each step's repetitions expanded. */
fun stepOrder(targets: List<Target>): List<Int> =
    targets.flatMapIndexed { i, t -> List(t.repetitions.coerceIn(1, 10_000)) { i } }

/** How long the finger stays down for a step. */
fun gestureDuration(t: Target): Long = when (t.action) {
    ActionType.Tap -> t.tapMs.coerceIn(1, 1_000)
    ActionType.LongPress, ActionType.Swipe -> t.durationMs.coerceIn(50, 60_000)
}
