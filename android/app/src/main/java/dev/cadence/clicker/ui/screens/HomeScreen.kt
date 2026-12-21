package dev.cadence.clicker.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.engine.Humanize
import dev.cadence.clicker.engine.StopRules
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.ui.components.CadenceMark
import dev.cadence.clicker.ui.components.CadenceSlider
import dev.cadence.clicker.ui.components.ChipRow
import dev.cadence.clicker.ui.components.CoreButton
import dev.cadence.clicker.ui.components.GlassCard
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.components.PrimaryButton
import dev.cadence.clicker.ui.components.Readout
import dev.cadence.clicker.ui.components.SectionLabel
import dev.cadence.clicker.ui.components.Segmented
import dev.cadence.clicker.ui.components.StatusPill
import dev.cadence.clicker.ui.components.Stepper
import dev.cadence.clicker.ui.overlay.formatCount
import dev.cadence.clicker.ui.overlay.label
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T
import java.util.Locale

private val INTERVAL_PRESETS = listOf(10L, 50L, 100L, 250L, 1000L)
private val SECTION_GAP = 12.dp

/**
 * Home, top to bottom: mode, the Core, the library header, what the mode runs (steps or
 * target + interval), then one Run settings card. Detailed step editing lives in a bottom
 * sheet here and in the overlay's editor.
 */
@Composable
fun HomeContent(
    config: ClickConfig,
    status: RunStatus,
    stats: RunStats,
    overlayShown: Boolean,
    onCore: () -> Unit,
    onConfig: ((ClickConfig) -> ClickConfig) -> Unit,
    modifier: Modifier = Modifier,
    library: List<SavedSequence> = emptyList(),
    clickers: List<SavedClicker> = emptyList(),
    newIds: Set<String> = emptySet(),
    sequenceActions: SequenceActions = SequenceActions(),
    clickerActions: SequenceActions = SequenceActions(),
    libraryOpenInitially: Boolean = false,
    /** Open the floating controls (the overlay editor). */
    onEditOnScreen: () -> Unit = onCore,
    /** Open the floating controls and start recording. */
    onRecordOnScreen: () -> Unit = onCore,
    /** Tap on a step row / the target row: the activity opens the step sheet for that index. */
    onEditStep: (Int) -> Unit = {},
    /** Which Run settings row starts expanded (screenshots). */
    initiallyExpanded: RunSetting? = null,
) {
    val running = status == RunStatus.Running || status is RunStatus.Countdown
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        // Top bar
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CadenceMark(size = 28.dp, live = status == RunStatus.Running)
            Spacer(Modifier.width(10.dp))
            Text("Cadence", style = T.Title, modifier = Modifier.weight(1f))
            StatusPill(status)
        }
        Spacer(Modifier.height(12.dp))

        // Mode decides everything below, so it comes first.
        Segmented(
            options = Mode.entries,
            selected = config.mode,
            label = { if (it == Mode.Single) "Single target" else "Sequence" },
            onSelect = { m -> onConfig { it.copy(mode = m) } },
        )

        // Hero
        Hero(status, stats, overlayShown, running, onCore)

        // Library header: name, saved list, Save / Save as
        AnimatedContent(targetState = config.mode, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "header") { m ->
            if (m == Mode.Sequence) SequenceHeader(config, library, sequenceActions, Modifier.padding(bottom = SECTION_GAP), libraryOpenInitially)
            else ClickerHeader(config, clickers, clickerActions, Modifier.padding(bottom = SECTION_GAP), libraryOpenInitially)
        }

        // What runs
        if (config.mode == Mode.Sequence) {
            StepsCard(config.targets, newIds, onEditStep, onEditOnScreen, onRecordOnScreen)
        } else {
            ClickerCard(config, onConfig, onEditStep, onEditOnScreen)
        }
        Spacer(Modifier.height(SECTION_GAP))

        RunSettingsCard(config, onConfig, initiallyExpanded)
        Spacer(Modifier.height(24.dp))
    }
}

// ---- hero ---------------------------------------------------------------------------------

@Composable
private fun Hero(status: RunStatus, stats: RunStats, overlayShown: Boolean, running: Boolean, onCore: () -> Unit) {
    val title = when {
        status == RunStatus.Off -> "Set up"
        running -> "Stop"
        overlayShown -> "Start"
        else -> "Open"
    }
    val hint = when {
        status == RunStatus.Off -> "Turn on Accessibility first"
        status is RunStatus.Countdown -> "Starting in ${status.secondsLeft}…"
        running -> "Tap to stop, or press volume down"
        overlayShown -> "Starts the run on the floating controls"
        else -> "Opens the floating controls"
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CoreButton(running = running, title = title, subtitle = hint, onClick = onCore, size = 184.dp, showSubtitle = false, haloScale = 1.3f)
        Text(hint, style = T.Secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(SECTION_GAP))
        if (running) {
            // Live numbers only while something is running.
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Readout("Taps", formatCount(stats.clicks), Modifier.weight(1f), accent = C.Ember)
                    VDivider()
                    Readout("Rate", String.format(Locale.US, "%.1f/s", stats.liveRate), Modifier.weight(1f).padding(start = 16.dp))
                    VDivider()
                    Readout("Elapsed", formatElapsed(stats.elapsedMs), Modifier.weight(1f).padding(start = 16.dp))
                }
            }
            Spacer(Modifier.height(SECTION_GAP))
        } else if (stats.clicks > 0) {
            LastRun(stats)
            Spacer(Modifier.height(SECTION_GAP))
        }
    }
}

@Composable
private fun LastRun(stats: RunStats) {
    Row(
        Modifier.clip(CircleShape).background(C.Glass).border(1.dp, C.Hairline, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Last run", style = T.Secondary)
        Spacer(Modifier.width(8.dp))
        Text("${formatCount(stats.clicks)} taps · ${formatElapsed(stats.elapsedMs)}", style = T.Mono.copy(fontSize = 13.sp))
    }
}

@Composable
private fun VDivider() {
    Box(Modifier.width(1.dp).height(40.dp).background(C.Hairline))
}

// ---- sequence -----------------------------------------------------------------------------

@Composable
private fun StepsCard(
    steps: List<Target>,
    newIds: Set<String>,
    onEditStep: (Int) -> Unit,
    onEditOnScreen: () -> Unit,
    onRecordOnScreen: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("STEPS", style = T.Label)
                if (steps.isNotEmpty()) Text("  ·  ${steps.size}", style = T.Label.copy(color = C.TextFaint))
                Spacer(Modifier.weight(1f))
                if (steps.isNotEmpty()) TextButton("Edit on screen", onEditOnScreen)
            }
            if (steps.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 8.dp)) {
                    Text("No steps yet. Record what you do, or add taps from the floating bar.", style = T.Secondary)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton("Record on screen", onRecordOnScreen, Modifier.fillMaxWidth())
                }
            } else {
                val added = steps.count { it.id in newIds }
                if (added > 0) {
                    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(C.Ember))
                        Spacer(Modifier.width(8.dp))
                        Text("$added new step${if (added == 1) "" else "s"}. Save to keep ${if (added == 1) "it" else "them"}.", style = T.Secondary.copy(color = C.Ember))
                    }
                }
                steps.forEachIndexed { i, t ->
                    StepRow(i, t, t.id in newIds) { onEditStep(i) }
                }
            }
        }
    }
}

fun ActionType.glyph(): Glyph = when (this) {
    ActionType.Tap -> Glyph.Tap
    ActionType.LongPress -> Glyph.Hold
    ActionType.Swipe -> Glyph.Swipe
}

/** One 56dp row: index, action, where, and the wait after it. Tap to edit. */
@Composable
fun StepRow(index: Int, t: Target, isNew: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = 8.dp, bottom = 4.dp)
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (isNew) C.Ember.copy(alpha = 0.06f) else Color.Transparent)
            .border(1.dp, if (isNew) C.Ember.copy(alpha = 0.55f) else Color.Transparent, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "Step ${index + 1}, ${t.action.label()}${if (isNew) ", new" else ""}. Then wait ${t.delayAfterMs} milliseconds. Tap to edit."
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, if (isNew) C.Ember else C.Violet500, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("${index + 1}", style = T.Mono.copy(fontSize = 12.sp)) }
        Spacer(Modifier.width(12.dp))
        Icon(t.action.glyph(), if (isNew) C.Ember else C.Violet300, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.action.label(), style = T.Body.copy(fontWeight = FontWeight.Medium))
                if (t.repetitions > 1) {
                    Spacer(Modifier.width(6.dp))
                    Text("×${t.repetitions}", style = T.Mono.copy(fontSize = 12.sp, color = C.Violet300))
                }
                if (isNew) {
                    Spacer(Modifier.width(8.dp))
                    NewTag()
                }
            }
            Text("${t.x.toInt()}, ${t.y.toInt()}", style = T.Mono.copy(fontSize = 12.sp, color = C.TextMuted))
        }
        Text("then ", style = T.Secondary)
        Text(formatInterval(t.delayAfterMs), style = T.Mono.copy(fontSize = 13.sp, color = C.Text))
        Spacer(Modifier.width(4.dp))
        Icon(Glyph.ArrowRight, C.TextFaint, size = 16.dp)
    }
}

@Composable
private fun NewTag() {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF2A1A16))
            .border(1.dp, C.Ember.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) { Text("NEW", style = T.Label.copy(fontSize = 9.sp, color = C.Ember, letterSpacing = 0.1.sp)) }
}

@Composable
internal fun TextButton(text: String, onClick: () -> Unit, color: Color = C.Violet300) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.Body.copy(color = color, fontWeight = FontWeight.Medium, fontSize = 14.sp)) }
}

// ---- single target ----------------------------------------------------------------------

@Composable
private fun ClickerCard(
    config: ClickConfig,
    onConfig: ((ClickConfig) -> ClickConfig) -> Unit,
    onEditStep: (Int) -> Unit,
    onEditOnScreen: () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 16.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TARGET", style = T.Label, modifier = Modifier.weight(1f))
                TextButton("Aim on screen", onEditOnScreen)
            }
            val t = config.activeTargets.firstOrNull()
            if (t == null) {
                Text("Open the floating controls and drag the crosshair to aim.", style = T.Secondary, modifier = Modifier.padding(end = 8.dp, bottom = 8.dp))
            } else {
                // Same row as a sequence step, without the index's meaning: "then" is the interval.
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { onEditStep(0) }
                        .semantics(mergeDescendants = true) { contentDescription = "Target, ${t.action.label()} at ${t.x.toInt()}, ${t.y.toInt()}. Tap to edit." }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, C.Violet500, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(t.action.glyph(), C.Violet300, size = 16.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.action.label(), style = T.Body.copy(fontWeight = FontWeight.Medium))
                        Text("${t.x.toInt()}, ${t.y.toInt()}", style = T.Mono.copy(fontSize = 12.sp, color = C.TextMuted))
                    }
                    Icon(Glyph.ArrowRight, C.TextFaint, size = 16.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("INTERVAL", style = T.Label, modifier = Modifier.weight(1f))
                Text(String.format(Locale.US, "≈ %.1f taps/s", StopRules.nominalRate(config.intervalMs)), style = T.Mono.copy(fontSize = 13.sp, color = C.Violet300))
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(end = 8.dp)) {
                Stepper(
                    value = config.intervalMs.toString(),
                    unit = "ms",
                    onMinus = { onConfig { it.copy(intervalMs = stepInterval(it.intervalMs, -1)) } },
                    onPlus = { onConfig { it.copy(intervalMs = stepInterval(it.intervalMs, +1)) } },
                )
                Spacer(Modifier.height(10.dp))
                ChipRow(
                    values = INTERVAL_PRESETS.map { if (it >= 1000) "${it / 1000}s" else "$it" },
                    selectedIndex = INTERVAL_PRESETS.indexOf(config.intervalMs),
                    onSelect = { i -> onConfig { it.copy(intervalMs = INTERVAL_PRESETS[i]) } },
                )
                if (config.intervalMs < 20) {
                    Spacer(Modifier.height(8.dp))
                    Text("Android delivers about 50–100 taps a second at most.", style = T.Secondary)
                }
            }
        }
    }
}

// ---- run settings ------------------------------------------------------------------------

enum class RunSetting { Stop, Delay, Timing, Drift }

/** Compact rows (label, value); tap one to open its control. One open at a time. */
@Composable
fun RunSettingsCard(config: ClickConfig, onConfig: ((ClickConfig) -> ClickConfig) -> Unit, initiallyExpanded: RunSetting? = null) {
    var open by rememberSaveable { mutableStateOf(initiallyExpanded) }
    fun toggle(s: RunSetting) { open = if (open == s) null else s }
    val single = config.mode == Mode.Single
    GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("RUN SETTINGS", style = T.Label)
            }
            SettingRow(
                "Stop after",
                when (config.activeStopKind) {
                    StopKind.Never -> "Never"
                    StopKind.AfterCycles -> "${formatCount(config.activeStopCycles.toLong())} ${if (single) "taps" else "loops"}"
                    StopKind.AfterSeconds -> formatSeconds(config.activeStopSeconds)
                },
                open == RunSetting.Stop, { toggle(RunSetting.Stop) },
            ) {
                Segmented(
                    options = StopKind.entries,
                    selected = config.activeStopKind,
                    label = { when (it) { StopKind.Never -> "Never"; StopKind.AfterCycles -> if (single) "Taps" else "Loops"; StopKind.AfterSeconds -> "Time" } },
                    onSelect = { k -> onConfig { it.withActiveStop(kind = k) } },
                )
                if (config.activeStopKind != StopKind.Never) {
                    Spacer(Modifier.height(10.dp))
                    if (config.activeStopKind == StopKind.AfterCycles) {
                        Stepper(
                            value = config.activeStopCycles.toString(), unit = if (single) "taps" else "loops",
                            onMinus = { onConfig { it.withActiveStop(cycles = stepCount(it.activeStopCycles, -1)) } },
                            onPlus = { onConfig { it.withActiveStop(cycles = stepCount(it.activeStopCycles, +1)) } },
                        )
                    } else {
                        Stepper(
                            value = formatSeconds(config.activeStopSeconds), unit = "",
                            onMinus = { onConfig { it.withActiveStop(seconds = stepSeconds(it.activeStopSeconds, -1)) } },
                            onPlus = { onConfig { it.withActiveStop(seconds = stepSeconds(it.activeStopSeconds, +1)) } },
                        )
                    }
                }
            }
            RowDivider()
            SettingRow("Start delay", if (config.countdownSeconds == 0) "None" else "${config.countdownSeconds} s", open == RunSetting.Delay, { toggle(RunSetting.Delay) }) {
                val delays = listOf(0, 3, 5)
                ChipRow(
                    values = delays.map { if (it == 0) "None" else "${it}s" },
                    selectedIndex = delays.indexOf(config.countdownSeconds),
                    onSelect = { i -> onConfig { it.copy(countdownSeconds = delays[i]) } },
                )
                Spacer(Modifier.height(6.dp))
                Text("Time to switch to the app before the first tap.", style = T.Secondary)
            }
            RowDivider()
            SettingRow("Timing variation", if (config.timingPct == 0) "Exact" else "±${config.timingPct}%", open == RunSetting.Timing, { toggle(RunSetting.Timing) }) {
                CadenceSlider(
                    value = config.timingPct / Humanize.MAX_TIMING_PCT.toFloat(),
                    onChange = { v -> onConfig { it.copy(timingPct = Math.round(v * Humanize.MAX_TIMING_PCT)) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Timing variation",
                )
                val base = if (single) config.intervalMs else (config.targets.firstOrNull()?.delayAfterMs ?: 250)
                Text(
                    if (config.timingPct == 0) "Every delay is exactly as set."
                    else "Each delay lands within ${config.timingPct}% either side (about ±${Humanize.intervalSpreadMs(base, config.timingPct)} ms here).",
                    style = T.Secondary,
                )
            }
            RowDivider()
            SettingRow("Position drift", if (config.driftPx == 0) "Exact" else "${config.driftPx} px", open == RunSetting.Drift, { toggle(RunSetting.Drift) }) {
                CadenceSlider(
                    value = config.driftPx / Humanize.MAX_DRIFT_PX.toFloat(),
                    onChange = { v -> onConfig { it.copy(driftPx = Math.round(v * Humanize.MAX_DRIFT_PX)) } },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Position drift",
                )
                Text(
                    if (config.driftPx == 0) "Every tap hits the exact pixel." else "Taps land up to ${config.driftPx} screen pixels from the target.",
                    style = T.Secondary,
                )
            }
        }
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.Hairline))
}

@Composable
private fun SettingRow(
    label: String,
    value: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chev")
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onToggle)
                .semantics(mergeDescendants = true) { contentDescription = "$label, $value. ${if (expanded) "Collapse" else "Change"}" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = T.Body, modifier = Modifier.weight(1f))
            Text(value, style = T.Mono.copy(color = C.Violet300), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            Icon(Glyph.ChevronDown, C.TextFaint, size = 16.dp, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) { content() }
        }
    }
}

// ---- number ladders + formatting (shared with tests) ---------------------------------

/** Steps through a 1-2-5 ladder: 10, 20, 50, 100, 200, 500, 1000 … */
fun stepInterval(current: Long, direction: Int): Long {
    val ladder = generateSequence(10L) { it * 10 }.takeWhile { it <= 100_000 }
        .flatMap { sequenceOf(it, it * 2, it * 5) }.filter { it <= 600_000 }.toList()
    return if (direction > 0) ladder.firstOrNull { it > current } ?: ladder.last()
    else ladder.lastOrNull { it < current } ?: ladder.first()
}

/** Wait after a step: like [stepInterval] but can go down to 0. */
fun stepWait(current: Long, direction: Int): Long =
    if (direction < 0 && current <= 10) 0 else if (direction > 0 && current < 10) 10 else stepInterval(current, direction)

/** Press length of a tap. */
fun stepTapMs(current: Long, direction: Int): Long {
    val ladder = listOf(1L, 5L, 8L, 10L, 20L, 30L, 50L, 100L, 200L, 300L, 500L, 1000L)
    return if (direction > 0) ladder.firstOrNull { it > current } ?: ladder.last()
    else ladder.lastOrNull { it < current } ?: ladder.first()
}

fun stepRepetitions(current: Int, direction: Int): Int {
    val ladder = listOf(1, 2, 3, 4, 5, 10, 20, 50, 100, 250, 500, 1000)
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
