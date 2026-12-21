package dev.cadence.clicker.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.components.Segmented
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T

private val PanelShape = RoundedCornerShape(28.dp)
private val FieldShape = RoundedCornerShape(12.dp)
private val PanelBg = Brush.verticalGradient(listOf(Color(0xFA1C1726), Color(0xFA120F17)))

/**
 * The overlay's "Edit sequence" panel. Stateless: the overlay owns the [EditorState]
 * and feeds every change back through [onEvent].
 */
@Composable
fun SequenceEditor(
    state: EditorState,
    newIds: Set<String>,
    onEvent: (EditorEvent) -> Unit,
    onReaim: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val step = state.step
    Column(
        modifier
            .padding(10.dp)
            .shadow(32.dp, PanelShape, ambientColor = C.Violet500, spotColor = C.Violet500)
            .clip(PanelShape)
            .background(PanelBg)
            .border(1.dp, C.HairlineStrong, PanelShape)
            .widthIn(max = 480.dp)
            .fillMaxWidth(),
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (state.single) "Edit clicker" else "Edit sequence", style = T.Title)
                    Text(
                        if (state.single) state.current.clickerName else "${state.current.sequenceName} · ${state.steps.size} ${if (state.steps.size == 1) "step" else "steps"}",
                        style = T.BodyMuted.copy(fontSize = 12.sp),
                    )
                }
                ToolButton(Glyph.Undo, "Undo", enabled = state.canUndo) { onEvent(EditorEvent.Undo) }
            }

            if (!state.single) {
                Spacer(Modifier.height(16.dp))
                // Step chips
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.steps.forEachIndexed { i, t ->
                        StepChip(i + 1, t.action, selected = i == state.selected, isNew = t.id in newIds) { onEvent(EditorEvent.Select(i)) }
                    }
                }
            }

            if (step != null) {
                Spacer(Modifier.height(14.dp))
                // Toolbar for the selected step
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(FieldShape)
                        .background(C.Glass)
                        .border(1.dp, C.Hairline, FieldShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    ToolButton(Glyph.Crosshair, "Re-aim step", onClick = onReaim)
                    if (!state.single) {
                        ToolButton(Glyph.Copy, "Duplicate step") { onEvent(EditorEvent.Duplicate) }
                        ToolButton(Glyph.ArrowLeft, "Move earlier", enabled = state.selected > 0) { onEvent(EditorEvent.MoveBy(-1)) }
                        ToolButton(Glyph.ArrowRight, "Move later", enabled = state.selected < state.steps.lastIndex) { onEvent(EditorEvent.MoveBy(1)) }
                        ToolButton(Glyph.Trash, "Delete step", enabled = state.steps.size > 1, danger = true) { onEvent(EditorEvent.Delete) }
                    }
                }

                Spacer(Modifier.height(16.dp))
                FieldLabel(if (state.single) "Action" else "Step ${state.selected + 1} action")
                Segmented(
                    options = listOf(ActionType.Tap, ActionType.LongPress, ActionType.Swipe),
                    selected = step.action,
                    label = { it.label() },
                    onSelect = { onEvent(EditorEvent.SetAction(it)) },
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        FieldLabel(if (state.single) "Interval" else "Wait after")
                        WaitField(
                            ms = if (state.single) state.current.intervalMs else step.delayAfterMs,
                            onChange = { onEvent(EditorEvent.SetWait(it)) },
                            description = if (state.single) "Interval" else "Wait after",
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        FieldLabel(
                            when (step.action) {
                                ActionType.Tap -> "Tap duration"
                                ActionType.LongPress -> "Hold for"
                                ActionType.Swipe -> "Swipe time"
                            },
                        )
                        NumberField(
                            value = if (step.action == ActionType.Tap) step.tapMs else step.durationMs,
                            unit = "ms",
                            description = "Press duration",
                            onChange = { onEvent(EditorEvent.SetPress(it)) },
                        )
                    }
                }
                if (!state.single) {
                    Spacer(Modifier.height(12.dp))
                    FieldLabel("Repeat this step")
                    NumberField(step.repetitions.toLong(), "times", "Repetitions", onChange = { onEvent(EditorEvent.SetRepetitions(it.toInt())) })
                }
            }

            // Whole-sequence settings
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.Hairline))
            Spacer(Modifier.height(16.dp))
            FieldLabel("Stop after")
            val kind = state.current.activeStopKind
            Segmented(
                options = listOf(StopKind.Never, StopKind.AfterCycles, StopKind.AfterSeconds),
                selected = kind,
                label = {
                    when (it) {
                        StopKind.Never -> "Never"
                        StopKind.AfterCycles -> if (state.single) "Taps" else "Loops"
                        StopKind.AfterSeconds -> "Time"
                    }
                },
                onSelect = { onEvent(EditorEvent.SetStop(it)) },
            )
            when (kind) {
                StopKind.AfterCycles -> {
                    Spacer(Modifier.height(8.dp))
                    NumberField(state.current.activeStopCycles.toLong(), if (state.single) "taps" else "loops", "Stop after count", onChange = { onEvent(EditorEvent.SetStop(kind, cycles = it.toInt())) })
                }
                StopKind.AfterSeconds -> {
                    Spacer(Modifier.height(8.dp))
                    NumberField(state.current.activeStopSeconds.toLong(), "seconds", "Stop after time", onChange = { onEvent(EditorEvent.SetStop(kind, seconds = it.toInt())) })
                }
                StopKind.Never -> Unit
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    FieldLabel("Timing variation")
                    MiniStepper(if (state.current.timingPct == 0) "Exact" else "±${state.current.timingPct}%", "Timing variation",
                        onMinus = { onEvent(EditorEvent.SetTiming(state.current.timingPct - 5)) },
                        onPlus = { onEvent(EditorEvent.SetTiming(state.current.timingPct + 5)) })
                }
                Column(Modifier.weight(1f)) {
                    FieldLabel("Position drift")
                    MiniStepper(if (state.current.driftPx == 0) "Exact" else "${state.current.driftPx} px", "Position drift",
                        onMinus = { onEvent(EditorEvent.SetDrift(state.current.driftPx - 1)) },
                        onPlus = { onEvent(EditorEvent.SetDrift(state.current.driftPx + 1)) })
                }
            }
        }

        // Footer
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0x33000000))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FooterButton("Cancel", primary = false, modifier = Modifier.weight(1f), onClick = onCancel)
            FooterButton("Done", primary = true, modifier = Modifier.weight(1f), onClick = onDone)
        }
    }
}

/** Name prompt for saving a new sequence or clicker from the overlay. */
@Composable
fun SaveNameDialog(title: String, initial: String, onSave: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        modifier
            .padding(16.dp)
            .shadow(32.dp, PanelShape, ambientColor = C.Violet500, spotColor = C.Violet500)
            .clip(PanelShape)
            .background(PanelBg)
            .border(1.dp, C.HairlineStrong, PanelShape)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .padding(20.dp),
    ) {
        Text(title, style = T.Title)
        Spacer(Modifier.height(14.dp))
        BasicTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            singleLine = true,
            textStyle = T.Emphasis,
            cursorBrush = SolidColor(C.Violet300),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onSave(name.trim()) }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .clip(FieldShape)
                .background(C.Surface2)
                .border(1.dp, C.Violet500.copy(alpha = 0.5f), FieldShape)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .semantics { contentDescription = "Name" },
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FooterButton("Cancel", primary = false, modifier = Modifier.weight(1f), onClick = onCancel)
            FooterButton("Save", primary = true, enabled = name.isNotBlank(), modifier = Modifier.weight(1f)) { onSave(name.trim()) }
        }
    }
}

@Composable
private fun FieldLabel(text: String) = Text(text.uppercase(), style = T.Label.copy(fontSize = 10.sp), modifier = Modifier.padding(bottom = 6.dp))

@Composable
private fun StepChip(n: Int, action: ActionType, selected: Boolean, isNew: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(if (selected) Brush.linearGradient(listOf(C.Violet500, C.Orchid)) else SolidColor(C.Surface2))
                .border(1.dp, if (isNew && !selected) C.Ember.copy(alpha = 0.7f) else if (selected) Color.Transparent else C.Hairline, shape)
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { contentDescription = "Step $n, ${action.label()}" + if (isNew) ", new" else "" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$n", style = T.Mono.copy(fontSize = 14.sp, color = if (selected) C.Text else C.TextMuted))
            Spacer(Modifier.width(6.dp))
            Icon(
                when (action) { ActionType.Tap -> Glyph.Tap; ActionType.LongPress -> Glyph.Hold; ActionType.Swipe -> Glyph.Swipe },
                if (selected) C.Text else C.TextFaint, size = 14.dp,
            )
        }
        if (isNew) Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp).size(6.dp).clip(CircleShape).background(C.Ember))
    }
}

@Composable
private fun ToolButton(glyph: Glyph, description: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(glyph, when { !enabled -> C.TextFaint.copy(alpha = 0.4f); danger -> C.Danger; else -> C.Text.copy(alpha = 0.85f) }, size = 20.dp)
    }
}

@Composable
private fun FooterButton(text: String, primary: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (primary && enabled) C.PrimaryGradient else SolidColor(C.Surface2))
            .border(1.dp, if (primary) Color.Transparent else C.Hairline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.Emphasis.copy(color = if (enabled) C.Text else C.TextFaint)) }
}

/** Whole-number field. Commits whenever the text parses; keeps what you typed otherwise. */
@Composable
private fun NumberField(value: Long, unit: String, description: String, onChange: (Long) -> Unit, decimals: Boolean = false, display: String? = null) {
    var text by remember(value, display) { mutableStateOf(display ?: value.toString()) }
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(FieldShape)
            .background(C.Surface2)
            .border(1.dp, C.Hairline, FieldShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val clean = raw.filter { it.isDigit() || (decimals && it == '.') }.take(9)
                text = clean
                clean.toDoubleOrNull()?.let { onChange(it.toLong()) }
            },
            singleLine = true,
            textStyle = T.Mono.copy(fontSize = 18.sp),
            cursorBrush = SolidColor(C.Violet300),
            keyboardOptions = KeyboardOptions(keyboardType = if (decimals) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
        )
        Text(unit, style = T.Mono.copy(fontSize = 12.sp, color = C.TextFaint))
    }
}

/** Wait field with a ms / s unit switch. Stores milliseconds either way. */
@Composable
private fun WaitField(ms: Long, onChange: (Long) -> Unit, description: String) {
    var seconds by remember { mutableStateOf(ms >= 10_000 && ms % 100 == 0L) }
    var text by remember(ms, seconds) { mutableStateOf(if (seconds) trimZeros(ms / 1000.0) else ms.toString()) }
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(FieldShape)
            .background(C.Surface2)
            .border(1.dp, C.Hairline, FieldShape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                val clean = raw.filter { it.isDigit() || (seconds && it == '.') }.take(9)
                text = clean
                clean.toDoubleOrNull()?.let { onChange(if (seconds) (it * 1000).toLong() else it.toLong()) }
            },
            singleLine = true,
            textStyle = T.Mono.copy(fontSize = 18.sp),
            cursorBrush = SolidColor(C.Violet300),
            keyboardOptions = KeyboardOptions(keyboardType = if (seconds) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(C.Glass)
                .clickable(role = Role.Switch) { seconds = !seconds }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .semantics { contentDescription = if (seconds) "Seconds, switch to milliseconds" else "Milliseconds, switch to seconds" },
        ) { Text(if (seconds) "s" else "ms", style = T.Mono.copy(fontSize = 12.sp, color = C.Violet300)) }
    }
}

private fun trimZeros(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.')

@Composable
private fun MiniStepper(value: String, description: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(FieldShape)
            .background(C.Surface2)
            .border(1.dp, C.Hairline, FieldShape)
            .semantics { contentDescription = "$description: $value" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clickable(role = Role.Button, onClick = onMinus).semantics { contentDescription = "Less $description" }, contentAlignment = Alignment.Center) {
            Icon(Glyph.Minus, C.TextMuted, size = 16.dp)
        }
        Text(value, style = T.Mono.copy(fontSize = 14.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Box(Modifier.size(44.dp).clickable(role = Role.Button, onClick = onPlus).semantics { contentDescription = "More $description" }, contentAlignment = Alignment.Center) {
            Icon(Glyph.Plus, C.TextMuted, size = 16.dp)
        }
    }
}
