package dev.cadence.clicker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.engine.Humanize
import dev.cadence.clicker.engine.StopRules
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.ui.components.CadenceMark
import dev.cadence.clicker.ui.components.CadenceSlider
import dev.cadence.clicker.ui.components.ChipRow
import dev.cadence.clicker.ui.components.CoreButton
import dev.cadence.clicker.ui.components.GhostButton
import dev.cadence.clicker.ui.components.GlassCard
import dev.cadence.clicker.ui.components.Readout
import dev.cadence.clicker.ui.components.SectionLabel
import dev.cadence.clicker.ui.components.Segmented
import dev.cadence.clicker.ui.components.StatusPill
import dev.cadence.clicker.ui.components.Stepper
import dev.cadence.clicker.ui.overlay.formatCount
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T
import java.util.Locale

private val INTERVAL_PRESETS = listOf(10L, 50L, 100L, 250L, 1000L)

/** Home: the Core, the live readout and every setting for the next run. */
@Composable
fun HomeContent(
    config: ClickConfig,
    status: RunStatus,
    stats: RunStats,
    overlayShown: Boolean,
    onCore: () -> Unit,
    onConfig: ((ClickConfig) -> ClickConfig) -> Unit,
    onSavePreset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val running = status == RunStatus.Running || status is RunStatus.Countdown
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        // Header
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CadenceMark(size = 28.dp, live = status == RunStatus.Running)
            Spacer(Modifier.width(10.dp))
            Text("Cadence", style = T.Title, modifier = Modifier.weight(1f))
            StatusPill(status)
        }

        // Core
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            CoreButton(
                running = running,
                title = when {
                    status == RunStatus.Off -> "Set up"
                    running -> "Stop"
                    overlayShown -> "Start"
                    else -> "Open"
                },
                subtitle = when {
                    status == RunStatus.Off -> "Turn on Accessibility first"
                    running -> "Or press volume down"
                    overlayShown -> "Starts the run"
                    else -> "Shows the floating controls"
                },
                onClick = onCore,
            )
        }

        // Readout
        GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Readout("Taps", formatCount(stats.clicks), Modifier.weight(1f), accent = if (running) C.Ember else C.Text)
                Divider()
                Readout("Rate", if (running || stats.liveRate > 0) String.format(Locale.US, "%.1f/s", stats.liveRate) else "—", Modifier.weight(1f).padding(start = 16.dp))
                Divider()
                Readout("Elapsed", formatElapsed(stats.elapsedMs), Modifier.weight(1f).padding(start = 16.dp))
            }
        }

        Spacer(Modifier.height(12.dp))

        // Mode
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("Mode")
                Spacer(Modifier.height(10.dp))
                Segmented(
                    options = Mode.entries,
                    selected = config.mode,
                    label = { if (it == Mode.Single) "Single target" else "Sequence" },
                    onSelect = { m -> onConfig { it.copy(mode = m) } },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (config.mode == Mode.Single) "Taps one point again and again. Drag the crosshair to aim it."
                    else "Runs your targets in order, then loops. Add targets from the floating bar.",
                    style = T.BodyMuted,
                )
                AnimatedVisibility(
                    visible = config.mode == Mode.Sequence && config.targets.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        config.targets.forEachIndexed { i, t ->
                            TargetRow(
                                index = i,
                                action = t.action,
                                delayMs = t.delayAfterMs,
                                durationMs = t.durationMs,
                                onAction = { a -> onConfig { c -> c.copy(targets = c.targets.mapIndexed { j, x -> if (j == i) x.copy(action = a) else x }) } },
                                onDelay = { d -> onConfig { c -> c.copy(targets = c.targets.mapIndexed { j, x -> if (j == i) x.copy(delayAfterMs = d) else x }) } },
                                onDuration = { d -> onConfig { c -> c.copy(targets = c.targets.mapIndexed { j, x -> if (j == i) x.copy(durationMs = d) else x }) } },
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Interval
        AnimatedVisibility(visible = config.mode == Mode.Single) {
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Column {
                    SectionLabel("Interval") {
                        Text(String.format(Locale.US, "≈ %.1f taps/s", StopRules.nominalRate(config.intervalMs)), style = T.Mono.copy(color = C.Violet300))
                    }
                    Spacer(Modifier.height(12.dp))
                    Stepper(
                        value = config.intervalMs.toString(),
                        unit = "ms",
                        large = true,
                        onMinus = { onConfig { it.copy(intervalMs = stepInterval(it.intervalMs, -1)) } },
                        onPlus = { onConfig { it.copy(intervalMs = stepInterval(it.intervalMs, +1)) } },
                    )
                    Spacer(Modifier.height(14.dp))
                    ChipRow(
                        values = INTERVAL_PRESETS.map { if (it >= 1000) "${it / 1000}s" else "$it" },
                        selectedIndex = INTERVAL_PRESETS.indexOf(config.intervalMs),
                        onSelect = { i -> onConfig { it.copy(intervalMs = INTERVAL_PRESETS[i]) } },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Android delivers about 50–100 taps per second at most, whatever you set.", style = T.BodyMuted)
                }
            }
        }

        // Humanize
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("Humanize") { Text("${config.humanize}%", style = T.Mono.copy(color = C.Violet300)) }
                CadenceSlider(
                    value = config.humanize / 100f,
                    onChange = { v -> onConfig { it.copy(humanize = (v * 100).toInt()) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                val base = if (config.mode == Mode.Single) config.intervalMs else (config.targets.firstOrNull()?.delayAfterMs ?: 250)
                Text(
                    if (config.humanize == 0) "Off. Every tap lands on the same pixel at the same beat."
                    else "Varies timing by ±${Humanize.intervalSpreadMs(base, config.humanize)} ms and position by up to ${"%.0f".format(Humanize.positionRadiusPx(config.humanize))} px.",
                    style = T.BodyMuted,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Stop + countdown
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("Stop")
                Spacer(Modifier.height(10.dp))
                Segmented(
                    options = StopKind.entries,
                    selected = config.stopKind,
                    label = { when (it) { StopKind.Never -> "Never"; StopKind.AfterCycles -> "After cycles"; StopKind.AfterSeconds -> "After time" } },
                    onSelect = { k -> onConfig { it.copy(stopKind = k) } },
                )
                AnimatedVisibility(visible = config.stopKind != StopKind.Never) {
                    Column(Modifier.padding(top = 12.dp)) {
                        if (config.stopKind == StopKind.AfterCycles) {
                            Stepper(
                                value = config.stopCycles.toString(), unit = if (config.mode == Mode.Single) "taps" else "cycles",
                                onMinus = { onConfig { it.copy(stopCycles = stepCount(it.stopCycles, -1)) } },
                                onPlus = { onConfig { it.copy(stopCycles = stepCount(it.stopCycles, +1)) } },
                            )
                        } else {
                            Stepper(
                                value = formatSeconds(config.stopSeconds), unit = "",
                                onMinus = { onConfig { it.copy(stopSeconds = stepSeconds(it.stopSeconds, -1)) } },
                                onPlus = { onConfig { it.copy(stopSeconds = stepSeconds(it.stopSeconds, +1)) } },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SectionLabel("Start delay")
                Spacer(Modifier.height(10.dp))
                val delays = listOf(0, 3, 5)
                ChipRow(
                    values = delays.map { "${it}s" },
                    selectedIndex = delays.indexOf(config.countdownSeconds),
                    onSelect = { i -> onConfig { it.copy(countdownSeconds = delays[i]) } },
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        GhostButton("Save as preset", onSavePreset, Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Divider() {
    Box(Modifier.width(1.dp).height(40.dp).background(C.Hairline))
}

@Composable
private fun TargetRow(
    index: Int,
    action: ActionType,
    delayMs: Long,
    durationMs: Long,
    onAction: (ActionType) -> Unit,
    onDelay: (Long) -> Unit,
    onDuration: (Long) -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(C.Surface2)
            .border(1.dp, C.Hairline, shape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, C.Violet500, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("${index + 1}", style = T.Mono.copy(fontSize = 12.sp)) }
            Spacer(Modifier.width(12.dp))
            Segmented(
                options = ActionType.entries,
                selected = action,
                label = { when (it) { ActionType.Tap -> "Tap"; ActionType.LongPress -> "Hold"; ActionType.Swipe -> "Swipe" } },
                onSelect = onAction,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Then wait", style = T.BodyMuted, modifier = Modifier.weight(1f))
            MiniStepper("$delayMs ms", { onDelay(stepInterval(delayMs, -1)) }, { onDelay(stepInterval(delayMs, +1)) })
        }
        if (action != ActionType.Tap) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (action == ActionType.Swipe) "Swipe time" else "Hold for", style = T.BodyMuted, modifier = Modifier.weight(1f))
                MiniStepper("$durationMs ms", { onDuration((durationMs - 100).coerceAtLeast(100)) }, { onDuration((durationMs + 100).coerceAtMost(10_000)) })
            }
        }
    }
}

@Composable
private fun MiniStepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMinus).semantics { contentDescription = "Decrease" },
            contentAlignment = Alignment.Center,
        ) { Icon(Glyph.Minus, C.Violet300, size = 18.dp) }
        Text(value, style = T.Mono, modifier = Modifier.width(76.dp), textAlign = TextAlign.Center)
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onPlus).semantics { contentDescription = "Increase" },
            contentAlignment = Alignment.Center,
        ) { Icon(Glyph.Plus, C.Violet300, size = 18.dp) }
    }
}

/** Steps through a 1-2-5 ladder: 10, 20, 50, 100, 200, 500, 1000 … */
fun stepInterval(current: Long, direction: Int): Long {
    val ladder = generateSequence(10L) { it * 10 }.takeWhile { it <= 100_000 }
        .flatMap { sequenceOf(it, it * 2, it * 5) }.filter { it <= 600_000 }.toList()
    return if (direction > 0) ladder.firstOrNull { it > current } ?: ladder.last()
    else ladder.lastOrNull { it < current } ?: ladder.first()
}

fun stepCount(current: Int, direction: Int): Int {
    val ladder = listOf(1, 5, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000, 10_000, 50_000, 100_000)
    return if (direction > 0) ladder.firstOrNull { it > current } ?: ladder.last()
    else ladder.lastOrNull { it < current } ?: ladder.first()
}

fun stepSeconds(current: Int, direction: Int): Int {
    val ladder = listOf(5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 14_400)
    return if (direction > 0) ladder.firstOrNull { it > current } ?: ladder.last()
    else ladder.lastOrNull { it < current } ?: ladder.first()
}

fun formatSeconds(s: Int): String = when {
    s < 60 -> "${s}s"
    s < 3600 -> if (s % 60 == 0) "${s / 60}m" else "${s / 60}m ${s % 60}s"
    else -> if (s % 3600 == 0) "${s / 3600}h" else "${s / 3600}h ${(s % 3600) / 60}m"
}

fun formatElapsed(ms: Long): String {
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return if (m >= 60) String.format(Locale.US, "%d:%02d:%02d", m / 60, m % 60, s) else String.format(Locale.US, "%d:%02d", m, s)
}
