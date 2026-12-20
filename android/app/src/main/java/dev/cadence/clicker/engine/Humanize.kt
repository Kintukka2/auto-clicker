package dev.cadence.clicker.engine

import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.StopKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Pure timing / position math. Kept free of Android types so it can be unit tested. */
object Humanize {
    const val MIN_INTERVAL_MS = 10L
    const val INTERVAL_SPREAD = 0.4      // ±40 % of the interval at 100 % humanize
    const val POSITION_RADIUS_PX = 12f   // up to 12 px at 100 % humanize

    private fun level(humanize: Int) = humanize.coerceIn(0, 100) / 100.0

    /** Max deviation in ms either side of [baseMs]. */
    fun intervalSpreadMs(baseMs: Long, humanize: Int): Long =
        (INTERVAL_SPREAD * level(humanize) * baseMs).roundToLong()

    fun positionRadiusPx(humanize: Int): Float = (POSITION_RADIUS_PX * level(humanize)).toFloat()

    fun interval(baseMs: Long, humanize: Int, random: Random = Random): Long {
        val spread = intervalSpreadMs(baseMs, humanize)
        val offset = if (spread == 0L) 0L else random.nextLong(-spread, spread + 1)
        return max(MIN_INTERVAL_MS, baseMs + offset)
    }

    /** Uniformly random point inside a disc around (x, y). */
    fun point(x: Float, y: Float, humanize: Int, random: Random = Random): Pair<Float, Float> {
        val radius = positionRadiusPx(humanize)
        if (radius <= 0f) return x to y
        val angle = random.nextDouble(0.0, 2 * PI)
        val r = radius * sqrt(random.nextDouble())
        return (x + (r * cos(angle)).toFloat()) to (y + (r * sin(angle)).toFloat())
    }
}

object StopRules {
    fun shouldStop(config: ClickConfig, cycles: Long, elapsedMs: Long): Boolean = when (config.stopKind) {
        StopKind.Never -> false
        StopKind.AfterCycles -> cycles >= config.stopCycles.coerceAtLeast(1)
        StopKind.AfterSeconds -> elapsedMs >= config.stopSeconds.coerceAtLeast(1) * 1000L
    }

    /** Nominal taps per second for single mode, including the tap itself. */
    fun nominalRate(intervalMs: Long, tapMs: Long = Engine.TAP_MS): Double =
        1000.0 / (max(Humanize.MIN_INTERVAL_MS, intervalMs) + tapMs)
}
