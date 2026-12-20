package dev.cadence.clicker.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.widthIn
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

private val BarShape = RoundedCornerShape(28.dp)

/** Floating control bar shown over other apps. Stateless so it can be previewed and screenshot-tested. */
@Composable
fun ControlBar(
    status: RunStatus,
    clicks: Long,
    sequence: Boolean,
    targetCount: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val live = status == RunStatus.Running || status is RunStatus.Countdown
    val border by animateColorAsState(if (live) C.Ember.copy(alpha = 0.55f) else C.HairlineStrong, tween(220), label = "bb")
    Row(
        modifier
            .padding(8.dp)
            .shadow(24.dp, BarShape, ambientColor = C.Violet500, spotColor = C.Violet500)
            .clip(BarShape)
            .background(Brush.verticalGradient(listOf(Color(0xF21A1622), Color(0xF2131113))))
            .border(1.dp, border, BarShape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Drag handle
        Box(
            Modifier
                .size(44.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onDrag(drag.x, drag.y)
                    }
                }
                .semantics { contentDescription = "Drag to move" },
            contentAlignment = Alignment.Center,
        ) { CadenceMark(size = 26.dp, live = status == RunStatus.Running) }

        PlayButton(status, onToggle)

        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(180)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.padding(horizontal = 12.dp).widthIn(min = 64.dp)) {
                    Text(
                        text = when (status) {
                            is RunStatus.Countdown -> "${status.secondsLeft}"
                            else -> formatCount(clicks)
                        },
                        style = T.Mono.copy(fontSize = 18.sp, color = if (live) C.Text else C.Text),
                    )
                    Text(
                        text = when (status) {
                            is RunStatus.Countdown -> "starting"
                            RunStatus.Running -> "taps"
                            RunStatus.Ready -> if (sequence) "$targetCount targets" else "ready"
                            RunStatus.Off -> "off"
                        },
                        style = T.Label.copy(fontSize = 11.sp),
                    )
                }
                if (sequence) {
                    BarIcon(Glyph.Plus, "Add target", enabled = !live, onClick = onAdd)
                    BarIcon(Glyph.Minus, "Remove last target", enabled = !live && targetCount > 1, onClick = onRemove)
                }
                Spacer(Modifier.width(2.dp))
                Box(Modifier.width(1.dp).height(28.dp).background(C.Hairline))
                Spacer(Modifier.width(2.dp))
                BarIcon(Glyph.Close, "Close controls", onClick = onClose)
            }
        }
        BarIcon(if (collapsed) Glyph.ChevronDown else Glyph.ChevronUp, if (collapsed) "Expand" else "Collapse", onClick = onCollapse, rotateHint = true)
    }
}

@Composable
private fun PlayButton(status: RunStatus, onClick: () -> Unit) {
    val live = status == RunStatus.Running || status is RunStatus.Countdown
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (live) C.EmberGradient else C.PrimaryGradient)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (live) "Stop" else "Start" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (live) Glyph.Stop else Glyph.Play, C.Text, size = 22.dp)
    }
}

@Composable
private fun BarIcon(glyph: Glyph, description: String, enabled: Boolean = true, rotateHint: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(glyph, if (enabled) C.TextMuted else C.TextFaint.copy(alpha = 0.5f), size = 20.dp)
    }
}

fun formatCount(n: Long): String = when {
    n < 10_000 -> "%,d".format(n)
    n < 1_000_000 -> "%.1fk".format(n / 1000.0)
    else -> "%.2fM".format(n / 1_000_000.0)
}

