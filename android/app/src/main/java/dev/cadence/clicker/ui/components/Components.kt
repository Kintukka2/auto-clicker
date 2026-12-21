package dev.cadence.clicker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.LocalReducedMotion
import dev.cadence.clicker.ui.theme.T
import kotlin.math.cos
import kotlin.math.sin

val PanelShape = RoundedCornerShape(20.dp)
val ControlShape = RoundedCornerShape(10.dp)

/** Glass panel: faint white fill, hairline border, soft top highlight. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(PanelShape)
            .background(
                Brush.verticalGradient(listOf(Color(0x0FFFFFFF), Color(0x05FFFFFF)))
            )
            .border(1.dp, C.Hairline, PanelShape)
            .padding(padding),
    ) { content() }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = T.Label, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** The Cadence mark: a ring, a center dot and one orbiting dot. */
@Composable
fun CadenceMark(size: Dp = 28.dp, live: Boolean = false, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val angle = if (live && !reduced) {
        val t = rememberInfiniteTransition(label = "orbit")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "a").value
    } else -45f
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val ringR = r * 0.62f
        drawCircle(
            brush = Brush.linearGradient(listOf(C.Violet500, C.Orchid)),
            radius = ringR,
            style = Stroke(width = r * 0.16f),
        )
        drawCircle(C.Text, radius = r * 0.2f)
        val rad = Math.toRadians(angle.toDouble())
        val dot = Offset(center.x + (ringR * cos(rad)).toFloat(), center.y + (ringR * sin(rad)).toFloat())
        drawCircle(C.Ember, radius = r * 0.16f, center = dot)
    }
}

data class PillStyle(val dot: Color, val text: String)

fun pillFor(status: RunStatus): PillStyle = when (status) {
    RunStatus.Off -> PillStyle(C.TextFaint, "Setup needed")
    RunStatus.Ready -> PillStyle(C.Lime, "Ready")
    is RunStatus.Countdown -> PillStyle(C.Violet300, "Armed ${status.secondsLeft}")
    RunStatus.Running -> PillStyle(C.Ember, "Running")
}

@Composable
fun StatusPill(status: RunStatus, modifier: Modifier = Modifier) {
    val style = pillFor(status)
    val dot by animateColorAsState(style.dot, tween(220), label = "dot")
    val reduced = LocalReducedMotion.current
    val pulse = if (status == RunStatus.Running && !reduced) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            1f, 0.35f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p",
        ).value
    } else 1f
    Row(
        modifier
            .clip(CircleShape)
            .background(C.Glass)
            .border(1.dp, C.Hairline, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .drawBehind {
                    drawCircle(dot.copy(alpha = 0.25f * pulse), radius = size.minDimension)
                    drawCircle(dot.copy(alpha = pulse))
                },
        )
        Spacer(Modifier.width(8.dp))
        Text(style.text, style = T.Body.copy(color = C.Text))
    }
}

/**
 * The Core: big round start / stop control with a violet halo. Breathes when idle,
 * turns ember while running.
 */
@Composable
fun CoreButton(
    running: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 208.dp,
    /** Home shows its hint under the circle instead; the subtitle then only goes to TalkBack. */
    showSubtitle: Boolean = true,
    /** Halo box size relative to the circle. */
    haloScale: Float = 1.45f,
) {
    val reduced = LocalReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(150), label = "press")
    val breathe = if (!reduced) {
        rememberInfiniteTransition(label = "breathe").animateFloat(
            0.85f, 1f,
            infiniteRepeatable(tween(if (running) 500 else 2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b",
        ).value
    } else 1f
    val orbit = if (!reduced) {
        rememberInfiniteTransition(label = "orbit").animateFloat(
            -60f, 300f, infiniteRepeatable(tween(if (running) 1600 else 14000, easing = LinearEasing)), label = "o",
        ).value
    } else -60f
    val coreSize = size
    val glowA by animateColorAsState(if (running) C.Ember else C.Violet500, tween(400), label = "ga")
    val glowB by animateColorAsState(if (running) C.Orchid else C.Violet900, tween(400), label = "gb")

    Box(
        modifier
            .size(size * haloScale)
            .drawBehind {
                // Halo
                drawCircle(
                    Brush.radialGradient(
                        0f to glowA.copy(alpha = 0.55f * breathe),
                        0.5f to glowB.copy(alpha = 0.32f * breathe),
                        1f to Color.Transparent,
                    ),
                    radius = this.size.minDimension / 2f,
                )
                // Orbit ring with one ember satellite: the Cadence mark at full size.
                val orbitR = coreSize.toPx() / 2f * 1.16f
                drawCircle(Color.White.copy(alpha = 0.07f), radius = orbitR, style = Stroke(1.dp.toPx()))
                val rad = Math.toRadians(orbit.toDouble())
                val sat = Offset(center.x + (orbitR * cos(rad)).toFloat(), center.y + (orbitR * sin(rad)).toFloat())
                drawCircle(C.Ember.copy(alpha = 0.35f), radius = 9.dp.toPx(), center = sat)
                drawCircle(C.Ember, radius = 4.5.dp.toPx(), center = sat)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .scale(pressScale)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        0f to (if (running) C.Ember.copy(alpha = 0.35f) else C.Violet700.copy(alpha = 0.55f)),
                        0.7f to C.Surface2,
                        1f to C.Bg,
                    ),
                )
                .border(
                    BorderStroke(1.5.dp, Brush.linearGradient(listOf(glowA.copy(alpha = 0.9f), C.Hairline, glowB.copy(alpha = 0.7f)))),
                    CircleShape,
                )
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "$title. $subtitle" },
            contentAlignment = Alignment.Center,
        ) {
            // Inner hairline ring
            Canvas(Modifier.size(size * 0.78f)) {
                drawCircle(Color(0x1AFFFFFF), style = Stroke(1.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = T.Display.copy(fontSize = 34.sp), textAlign = TextAlign.Center)
                if (showSubtitle) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, style = T.BodyMuted, textAlign = TextAlign.Center, modifier = Modifier.width(size * 0.74f))
                }
            }
        }
    }
}


/** Segmented control with a sliding violet selection. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(C.Surface2)
            .border(1.dp, C.Hairline, ControlShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { option ->
            val isSel = option == selected
            val bg by animateColorAsState(if (isSel) C.Violet500.copy(alpha = 0.22f) else Color.Transparent, tween(150), label = "seg")
            val fg by animateColorAsState(if (isSel) C.Text else C.TextMuted, tween(150), label = "segfg")
            val border by animateColorAsState(if (isSel) C.Violet500.copy(alpha = 0.55f) else Color.Transparent, tween(150), label = "segb")
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .border(1.dp, border, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Tab) { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(option), style = T.Body.copy(color = fg))
            }
        }
    }
}

/** Row of small pill chips (interval presets, countdown). */
@Composable
fun ChipRow(
    values: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    mono: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEachIndexed { i, v ->
            val sel = i == selectedIndex
            val bg by animateColorAsState(if (sel) C.Violet500.copy(alpha = 0.2f) else C.Glass, tween(150), label = "chip")
            val border by animateColorAsState(if (sel) C.Violet300.copy(alpha = 0.6f) else C.Hairline, tween(150), label = "chipb")
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, border, CircleShape)
                    .clickable(role = Role.RadioButton) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(v, style = (if (mono) T.Mono else T.Body).copy(color = if (sel) C.Text else C.TextMuted))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CadenceSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, steps: Int = 0, range: ClosedFloatingPointRange<Float> = 0f..1f, label: String = "Slider") {
    val interaction = remember { MutableInteractionSource() }
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        steps = steps,
        modifier = modifier.semantics { contentDescription = label },
        interactionSource = interaction,
        thumb = {
            Box(
                Modifier
                    .size(22.dp)
                    .drawBehind {
                        drawCircle(C.Violet500.copy(alpha = 0.28f), radius = size.minDimension * 0.72f)
                        drawCircle(C.Text)
                        drawCircle(C.Violet500, radius = size.minDimension * 0.18f)
                    },
            )
        },
        track = { state ->
            val fraction = ((state.value - state.valueRange.start) / (state.valueRange.endInclusive - state.valueRange.start)).coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color(0x1FFFFFFF)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(C.Violet500, C.Orchid))),
                )
            }
        },
    )
}

/** − value + stepper for numbers. */
@Composable
fun Stepper(
    value: String,
    unit: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Decrease", onMinus)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            Text(value, style = if (large) T.MonoLarge else T.Mono.copy(fontSize = 22.sp))
            Spacer(Modifier.width(6.dp))
            Text(unit, style = T.Mono.copy(color = C.TextMuted), modifier = Modifier.padding(bottom = if (large) 6.dp else 3.dp))
        }
        StepButton("+", "Increase", onPlus)
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(C.Glass)
            .border(1.dp, C.Hairline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(symbol, style = T.Title.copy(color = C.Violet300)) }
}

/** Big monospace number with a label. */
@Composable
fun Readout(label: String, value: String, modifier: Modifier = Modifier, accent: Color = C.Text) {
    Column(modifier) {
        Text(label.uppercase(), style = T.Label)
        Spacer(Modifier.height(6.dp))
        Text(value, style = T.Mono.copy(fontSize = 24.sp, color = accent))
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(ControlShape)
            .background(if (enabled) C.PrimaryGradient else Brush.linearGradient(listOf(C.Surface2, C.Surface2)))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.Emphasis.copy(color = if (enabled) C.Text else C.TextFaint)) }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.Violet300) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(ControlShape)
            .background(C.Glass)
            .border(1.dp, C.HairlineStrong, ControlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = T.Emphasis.copy(color = color)) }
}

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(color))
}

@Composable
fun RowScope.Hairline() {
    Box(Modifier.width(1.dp).height(36.dp).background(C.Hairline))
}
