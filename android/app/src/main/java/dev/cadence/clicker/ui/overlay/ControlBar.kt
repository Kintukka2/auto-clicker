package dev.cadence.clicker.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.ui.components.CadenceMark
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T

private val BarShape = RoundedCornerShape(26.dp)
private val PanelBg = Brush.verticalGradient(listOf(Color(0xF51C1726), Color(0xF5120F17)))

/** What the bar shows; kept as plain data so the bar stays stateless. */
data class BarState(
    val status: RunStatus,
    val clicks: Long = 0,
    val sequence: Boolean = true,
    val steps: Int = 0,
    val collapsed: Boolean = false,
    val markersVisible: Boolean = true,
    val recording: Boolean = false,
)

class BarActions(
    val onToggle: () -> Unit = {},
    val onRecord: () -> Unit = {},
    val onAddTap: () -> Unit = {},
    val onAddSwipe: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onToggleMarkers: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onCollapse: () -> Unit = {},
    val onDrag: (Float, Float) -> Unit = { _, _ -> },
    val onDragEnd: () -> Unit = {},
)

/**
 * Vertical floating control bar shown over other apps. Drag it by the Cadence mark; it
 * snaps to the nearest screen edge. Collapsed, only the mark, Play and expand remain.
 */
@Composable
fun ControlBar(state: BarState, actions: BarActions, modifier: Modifier = Modifier) {
    val live = state.status == RunStatus.Running || state.status is RunStatus.Countdown
    val busy = live || state.recording
    val border by animateColorAsState(
        when {
            state.recording -> C.Danger.copy(alpha = 0.6f)
            live -> C.Ember.copy(alpha = 0.6f)
            else -> C.HairlineStrong
        },
        tween(220), label = "bar-border",
    )
    Column(
        modifier
            .padding(8.dp)
            .shadow(24.dp, BarShape, ambientColor = C.Violet500, spotColor = C.Violet500)
            .clip(BarShape)
            .background(PanelBg)
            .border(1.dp, border, BarShape)
            .padding(vertical = 6.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Drag handle
        Box(
            Modifier
                .size(44.dp, 34.dp)
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = actions.onDragEnd, onDragCancel = actions.onDragEnd) { change, drag ->
                        change.consume()
                        actions.onDrag(drag.x, drag.y)
                    }
                }
                .semantics { contentDescription = "Drag to move" },
            contentAlignment = Alignment.Center,
        ) { CadenceMark(size = 22.dp, live = state.status == RunStatus.Running) }

        PlayButton(state.status, enabled = !state.recording, onClick = actions.onToggle)

        // Count readout under Play
        Text(
            when (val s = state.status) {
                is RunStatus.Countdown -> "${s.secondsLeft}"
                RunStatus.Running -> formatCount(state.clicks)
                else -> if (state.sequence) "${state.steps}" else "1"
            },
            style = T.Mono.copy(fontSize = 12.sp, color = if (live) C.Ember else C.TextMuted),
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            when (state.status) {
                is RunStatus.Countdown -> "start"
                RunStatus.Running -> "taps"
                else -> if (state.sequence) (if (state.steps == 1) "step" else "steps") else "point"
            },
            style = T.Label.copy(fontSize = 9.sp, letterSpacing = 0.06.sp),
        )

        AnimatedVisibility(
            visible = !state.collapsed,
            enter = fadeIn(tween(160)) + expandVertically(tween(220)),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(180)),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Divider()
                if (state.sequence) {
                    BarIcon(Glyph.Record, "Record a sequence", enabled = !live, tint = if (state.recording) C.Danger else null, onClick = actions.onRecord)
                    BarIcon(Glyph.Tap, "Add tap", enabled = !busy, onClick = actions.onAddTap)
                    BarIcon(Glyph.Swipe, "Add swipe", enabled = !busy, onClick = actions.onAddSwipe)
                    BarIcon(Glyph.Minus, "Remove last step", enabled = !busy && state.steps > 0, onClick = actions.onRemove)
                    Divider()
                }
                BarIcon(Glyph.Save, "Save", enabled = !busy, onClick = actions.onSave)
                BarIcon(Glyph.Settings, if (state.sequence) "Edit sequence" else "Edit clicker", enabled = !busy, onClick = actions.onSettings)
                BarIcon(
                    if (state.markersVisible) Glyph.Eye else Glyph.EyeOff,
                    if (state.markersVisible) "Hide markers" else "Show markers",
                    onClick = actions.onToggleMarkers,
                )
                BarIcon(Glyph.Close, "Close controls", enabled = !state.recording, onClick = actions.onClose)
            }
        }
        BarIcon(if (state.collapsed) Glyph.ChevronDown else Glyph.ChevronUp, if (state.collapsed) "Expand" else "Collapse", onClick = actions.onCollapse, filled = true)
    }
}

@Composable
private fun Divider() = Box(Modifier.padding(vertical = 3.dp).width(26.dp).height(1.dp).background(C.Hairline))

@Composable
private fun PlayButton(status: RunStatus, enabled: Boolean, onClick: () -> Unit) {
    val live = status == RunStatus.Running || status is RunStatus.Countdown
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (live) C.EmberGradient else if (enabled) C.PrimaryGradient else Brush.linearGradient(listOf(C.Surface2, C.Surface2)))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (live) "Stop" else "Start" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (live) Glyph.Stop else Glyph.Play, if (enabled || live) C.Text else C.TextFaint, size = 20.dp)
    }
}

@Composable
private fun BarIcon(
    glyph: Glyph,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(Color(0x0FFFFFFF)) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(glyph, tint ?: if (enabled) C.Text.copy(alpha = 0.86f) else C.TextFaint.copy(alpha = 0.45f), size = 20.dp)
    }
}

/** Small pill shown while recording: elapsed time, steps captured, Pause and Stop. */
@Composable
fun RecordingHud(elapsedMs: Long, steps: Int, paused: Boolean, onPause: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier
            .padding(8.dp)
            .shadow(20.dp, shape, ambientColor = C.Danger, spotColor = C.Danger)
            .clip(shape)
            .background(PanelBg)
            .border(1.dp, C.Danger.copy(alpha = 0.55f), shape)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (paused) C.TextFaint else C.Danger))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(formatClock(elapsedMs), style = T.Mono.copy(fontSize = 16.sp))
            Text(
                if (paused) "Paused · $steps ${if (steps == 1) "step" else "steps"}" else "Recording · $steps ${if (steps == 1) "step" else "steps"}",
                style = T.Label.copy(fontSize = 10.sp, color = if (paused) C.TextMuted else C.Danger.copy(alpha = 0.9f)),
            )
        }
        Spacer(Modifier.width(12.dp))
        HudButton(if (paused) Glyph.Record else Glyph.Pause, if (paused) "Resume recording" else "Pause recording", Color(0x1FFFFFFF), onPause, outlined = true)
        Spacer(Modifier.width(4.dp))
        HudButton(Glyph.Stop, "Stop recording", C.Danger, onStop)
    }
}

@Composable
private fun HudButton(glyph: Glyph, description: String, bg: Color, onClick: () -> Unit, outlined: Boolean = false) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(bg)
            .then(if (outlined) Modifier.border(1.dp, C.HairlineStrong, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(glyph, C.Text, size = 18.dp) }
}

/** Hint pill shown while re-aiming a step, and for short confirmations ("Saved"). */
@Composable
fun HintPill(text: String, accent: Color = C.Violet300, action: String? = null, onAction: () -> Unit = {}, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .padding(8.dp)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(PanelBg)
            .border(1.dp, C.HairlineStrong, shape)
            .padding(start = 14.dp, end = if (action != null) 6.dp else 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(9.dp))
        Text(text, style = T.Body.copy(fontSize = 13.sp))
        if (action != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(C.Surface2)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(action, style = T.Body.copy(fontSize = 12.sp, color = C.TextMuted)) }
        }
    }
}

fun formatCount(n: Long): String = when {
    n < 10_000 -> "%,d".format(n)
    n < 1_000_000 -> "%.1fk".format(n / 1000.0)
    else -> "%.2fM".format(n / 1_000_000.0)
}

fun formatClock(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
}
