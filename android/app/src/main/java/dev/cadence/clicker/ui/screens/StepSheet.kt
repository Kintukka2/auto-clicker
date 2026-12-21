package dev.cadence.clicker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.ui.components.ControlShape
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.components.PrimaryButton
import dev.cadence.clicker.ui.components.Segmented
import dev.cadence.clicker.ui.components.Stepper
import dev.cadence.clicker.ui.overlay.EditorEvent
import dev.cadence.clicker.ui.overlay.label
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T

/**
 * Edits one step from Home. Each change goes straight to the config through the same
 * reducer the overlay editor uses ([dev.cadence.clicker.ui.overlay.reduce]), so both
 * places behave alike. In Single mode it edits the target's action and press length.
 */
@Composable
fun StepSheetContent(
    config: ClickConfig,
    index: Int,
    onEvent: (EditorEvent) -> Unit,
    onDone: () -> Unit,
    onDelete: () -> Unit,
    onAimOnScreen: () -> Unit,
) {
    val single = config.mode == Mode.Single
    val steps = config.activeTargets
    val t = steps.getOrNull(index) ?: return
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
        // Title
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).border(1.5.dp, C.Violet500, CircleShape), contentAlignment = Alignment.Center) {
                if (single) Icon(Glyph.Crosshair, C.Violet300, size = 16.dp)
                else Text("${index + 1}", style = T.Mono.copy(fontSize = 13.sp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (single) "Target" else "Step ${index + 1} of ${steps.size}", style = T.Title)
                Text("${t.x.toInt()}, ${t.y.toInt()}", style = T.Mono.copy(fontSize = 12.sp, color = C.TextMuted))
            }
            TextButton("Aim on screen", onAimOnScreen)
        }
        Spacer(Modifier.height(16.dp))

        SheetLabel("Action")
        Segmented(
            options = ActionType.entries,
            selected = t.action,
            label = { it.label() },
            onSelect = { onEvent(EditorEvent.SetAction(it)) },
        )
        Spacer(Modifier.height(16.dp))

        if (!single) {
            SheetLabel("Then wait")
            Stepper(
                value = t.delayAfterMs.toString(), unit = "ms",
                onMinus = { onEvent(EditorEvent.SetWait(stepWait(t.delayAfterMs, -1))) },
                onPlus = { onEvent(EditorEvent.SetWait(stepWait(t.delayAfterMs, +1))) },
            )
            Spacer(Modifier.height(16.dp))
        }

        SheetLabel(when (t.action) { ActionType.Tap -> "Tap length"; ActionType.LongPress -> "Hold for"; ActionType.Swipe -> "Swipe time" })
        if (t.action == ActionType.Tap) {
            Stepper(
                value = t.tapMs.toString(), unit = "ms",
                onMinus = { onEvent(EditorEvent.SetPress(stepTapMs(t.tapMs, -1))) },
                onPlus = { onEvent(EditorEvent.SetPress(stepTapMs(t.tapMs, +1))) },
            )
        } else {
            Stepper(
                value = t.durationMs.toString(), unit = "ms",
                onMinus = { onEvent(EditorEvent.SetPress(stepInterval(t.durationMs, -1))) },
                onPlus = { onEvent(EditorEvent.SetPress(stepInterval(t.durationMs, +1))) },
            )
        }

        if (!single) {
            Spacer(Modifier.height(16.dp))
            SheetLabel("Repeat this step")
            Stepper(
                value = t.repetitions.toString(), unit = if (t.repetitions == 1) "time" else "times",
                onMinus = { onEvent(EditorEvent.SetRepetitions(stepRepetitions(t.repetitions, -1))) },
                onPlus = { onEvent(EditorEvent.SetRepetitions(stepRepetitions(t.repetitions, +1))) },
            )
        }

        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!single) {
                val canDelete = steps.size > 1
                Row(
                    Modifier.heightIn(min = 48.dp).clip(ControlShape)
                        .border(1.dp, if (canDelete) C.Danger.copy(alpha = 0.45f) else C.Hairline, ControlShape)
                        .clickable(enabled = canDelete, role = Role.Button, onClick = onDelete)
                        .semantics { contentDescription = "Delete step ${index + 1}" }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Glyph.Trash, if (canDelete) C.Danger else C.TextFaint, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete", style = T.Body.copy(color = if (canDelete) C.Danger else C.TextFaint, fontWeight = FontWeight.Medium))
                }
            }
            PrimaryButton("Done", onDone, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text.uppercase(), style = T.Label, modifier = Modifier.padding(bottom = 8.dp))
}

/** Grab handle + surface used around [StepSheetContent] in screenshots (the app uses ModalBottomSheet). */
@Composable
fun SheetSurface(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.Surface).border(1.dp, C.Hairline, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(36.dp).height(4.dp).clip(CircleShape).background(C.HairlineStrong))
        content()
    }
}
