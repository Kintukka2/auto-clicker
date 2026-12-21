package dev.cadence.clicker.model

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(8)

@Serializable
enum class Mode { Single, Sequence }

@Serializable
enum class ActionType { Tap, LongPress, Swipe }

@Serializable
enum class StopKind { Never, AfterCycles, AfterSeconds }

/** A point on the screen, in absolute display pixels. */
@Serializable
data class Target(
    val x: Float,
    val y: Float,
    val action: ActionType = ActionType.Tap,
    /** Wait after this step, in ms (Sequence mode). */
    val delayAfterMs: Long = 250,
    /** Press length for LongPress, travel time for Swipe. */
    val durationMs: Long = 400,
    /** Swipe end point. Defaults to 300 px above the start. */
    val endX: Float = x,
    val endY: Float = y - 300f,
    /** Stable id, used to mark steps that were just added. */
    val id: String = newId(),
    /** Run this step this many times in a row before moving on (each followed by its wait). */
    val repetitions: Int = 1,
    /** Press length of a Tap, in ms. */
    val tapMs: Long = 8,
)

@Serializable
data class ClickConfig(
    val mode: Mode = Mode.Single,
    val intervalMs: Long = 100,
    /** Timing variation: each delay lands within ± this percent (0..50). */
    val timingPct: Int = 10,
    /** Position drift: taps land up to this many screen pixels from the point (0..20). */
    val driftPx: Int = 0,
    /** Pre-1.1 single slider (0..100). Read once and migrated, never written back. */
    val humanize: Int? = null,
    val stopKind: StopKind = StopKind.Never,
    val stopCycles: Int = 100,
    val stopSeconds: Int = 60,
    /** 0, 3 or 5 */
    val countdownSeconds: Int = 3,
    val targets: List<Target> = emptyList(),
    /** Name of the current sequence, shown in the header. */
    val sequenceName: String = "New-Sequence1",
    /** Library entry the current sequence was loaded from or saved to. */
    val savedId: String? = null,
    /** True when the sequence differs from its saved copy (or was never saved). */
    val dirty: Boolean = false,

    // ---- Single-target setup (a "clicker"), kept apart from the sequence since 1.2 ----
    /** The point Single mode taps. Null only in configs written before 1.2. */
    val singleTarget: Target? = null,
    /** Single mode's own stop rule. Null only in configs written before 1.2. */
    val singleStopKind: StopKind? = null,
    val singleStopCycles: Int = 100,
    val singleStopSeconds: Int = 60,
    /** Name of the open clicker, shown in its header. */
    val clickerName: String = "New-Clicker1",
    /** Library entry the open clicker was loaded from or saved to. */
    val clickerSavedId: String? = null,
    /** True when the clicker differs from its saved copy. */
    val clickerDirty: Boolean = false,
) {
    /**
     * Upgrades older configs: turns the pre-1.1 "humanize" value into the two Feel controls,
     * and (pre-1.2) splits Single mode's target and stop rule out of the shared fields.
     */
    fun migrated(): ClickConfig {
        var c = this
        humanize?.let { h ->
            val level = h.coerceIn(0, 100)
            c = c.copy(timingPct = (level * 0.4).toInt(), driftPx = Math.round(level * 0.12f), humanize = null)
        }
        if (c.singleTarget == null && c.targets.isNotEmpty()) c = c.copy(singleTarget = c.targets.first().copy(id = newId()))
        if (c.singleStopKind == null) c = c.copy(singleStopKind = c.stopKind, singleStopCycles = c.stopCycles, singleStopSeconds = c.stopSeconds)
        return c
    }

    /** Stop rule of the mode on screen. */
    val activeStopKind: StopKind get() = if (mode == Mode.Single) singleStopKind ?: stopKind else stopKind
    val activeStopCycles: Int get() = if (mode == Mode.Single) singleStopCycles else stopCycles
    val activeStopSeconds: Int get() = if (mode == Mode.Single) singleStopSeconds else stopSeconds

    /** Change the stop rule of the mode on screen. */
    fun withActiveStop(kind: StopKind = activeStopKind, cycles: Int = activeStopCycles, seconds: Int = activeStopSeconds): ClickConfig =
        if (mode == Mode.Single) copy(singleStopKind = kind, singleStopCycles = cycles, singleStopSeconds = seconds)
        else copy(stopKind = kind, stopCycles = cycles, stopSeconds = seconds)

    /** Targets of the mode on screen: the single point, or the sequence. */
    val activeTargets: List<Target> get() = if (mode == Mode.Single) listOfNotNull(singleTarget ?: targets.firstOrNull()) else targets

    /** Replace target [index] of the mode on screen. */
    fun withActiveTarget(index: Int, t: Target): ClickConfig =
        if (mode == Mode.Single) copy(singleTarget = t)
        else if (index in targets.indices) copy(targets = targets.toMutableList().also { it[index] = t }) else this

    /** The config the engine runs: Single mode's own target and stop rule swapped in. */
    fun effective(): ClickConfig =
        if (mode == Mode.Single) copy(targets = activeTargets, stopKind = activeStopKind, stopCycles = singleStopCycles, stopSeconds = singleStopSeconds)
        else this

    /** The parts that make up a clicker; comparing these tells whether it changed. */
    fun clickerFields() = listOf(intervalMs, singleTarget?.copy(id = ""), singleStopKind, singleStopCycles, singleStopSeconds, clickerName)
}

/** A single-target setup in the library. */
@Serializable
data class SavedClicker(
    val id: String,
    val name: String,
    val intervalMs: Long = 100,
    val target: Target? = null,
    val stopKind: StopKind = StopKind.Never,
    val stopCycles: Int = 100,
    val stopSeconds: Int = 60,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A sequence in the library. */
@Serializable
data class SavedSequence(
    val id: String,
    val name: String,
    val targets: List<Target>,
    val stopKind: StopKind = StopKind.Never,
    val stopCycles: Int = 100,
    val stopSeconds: Int = 60,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Pre-1.2 preset. Read once to move it into the clicker/sequence libraries. */
@Serializable
data class Preset(
    val name: String,
    val config: ClickConfig,
    val savedAt: Long = System.currentTimeMillis(),
)

/** Live state of the clicker, shared by the service, the overlay and the app. */
sealed interface RunStatus {
    data object Off : RunStatus          // accessibility service not connected
    data object Ready : RunStatus
    data class Countdown(val secondsLeft: Int) : RunStatus
    data object Running : RunStatus
}

data class RunStats(
    val clicks: Long = 0,
    val cycles: Long = 0,
    val elapsedMs: Long = 0,
    /** Measured taps per second over the last second. */
    val liveRate: Double = 0.0,
)
