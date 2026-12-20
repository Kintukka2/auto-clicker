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
) {
    /** Turns a pre-1.1 "humanize" value into the two new controls. */
    fun migrated(): ClickConfig {
        val h = humanize ?: return this
        val level = h.coerceIn(0, 100)
        return copy(timingPct = (level * 0.4).toInt(), driftPx = Math.round(level * 0.12f), humanize = null)
    }
}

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
