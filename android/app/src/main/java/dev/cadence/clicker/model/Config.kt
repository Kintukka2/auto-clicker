package dev.cadence.clicker.model

import kotlinx.serialization.Serializable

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
)

@Serializable
data class ClickConfig(
    val mode: Mode = Mode.Single,
    val intervalMs: Long = 100,
    /** 0..100 */
    val humanize: Int = 0,
    val stopKind: StopKind = StopKind.Never,
    val stopCycles: Int = 100,
    val stopSeconds: Int = 60,
    /** 0, 3 or 5 */
    val countdownSeconds: Int = 3,
    val targets: List<Target> = emptyList(),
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
