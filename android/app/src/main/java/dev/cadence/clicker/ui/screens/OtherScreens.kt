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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.Preset
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.ui.components.Dot
import dev.cadence.clicker.ui.components.GhostButton
import dev.cadence.clicker.ui.components.GlassCard
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.components.PrimaryButton
import dev.cadence.clicker.ui.components.SectionLabel
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun ScreenHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp)) {
        Text(title, style = T.Display)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = T.BodyMuted)
    }
}

fun presetSummary(p: Preset): String {
    val c = p.config
    val what = if (c.mode == Mode.Single) "Every ${formatInterval(c.intervalMs)}" else "${c.targets.size} targets"
    val stop = when (c.stopKind) {
        StopKind.Never -> "no limit"
        StopKind.AfterCycles -> "${c.stopCycles} ${if (c.mode == Mode.Single) "taps" else "cycles"}"
        StopKind.AfterSeconds -> formatSeconds(c.stopSeconds)
    }
    val feel = listOfNotNull(
        if (c.timingPct > 0) "±${c.timingPct}% timing" else null,
        if (c.driftPx > 0) "${c.driftPx} px drift" else null,
    ).joinToString(" · ")
    val human = if (feel.isEmpty()) "" else " · $feel"
    return "$what · $stop$human"
}

@Composable
fun PresetsContent(
    presets: List<Preset>,
    draftName: String,
    onDraftName: (String) -> Unit,
    onSave: () -> Unit,
    onLoad: (Preset) -> Unit,
    onDelete: (Preset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        ScreenHeader("Presets", "Save a setup once, load it in one tap. Targets keep their positions.")

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("Save current setup")
                Spacer(Modifier.height(10.dp))
                val shape = RoundedCornerShape(10.dp)
                Box(
                    Modifier.fillMaxWidth().clip(shape).background(C.Surface2).border(1.dp, C.Hairline, shape)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    if (draftName.isEmpty()) Text("Name, e.g. Daily rewards", style = T.Body.copy(color = C.TextFaint))
                    BasicTextField(
                        value = draftName,
                        onValueChange = onDraftName,
                        singleLine = true,
                        textStyle = T.Body,
                        cursorBrush = SolidColor(C.Violet300),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onSave() }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Preset name" },
                    )
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Save preset", onSave, Modifier.fillMaxWidth())
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Saved") { Text("${presets.size}", style = T.Mono.copy(color = C.TextMuted)) }
        Spacer(Modifier.height(10.dp))

        if (presets.isEmpty()) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Nothing saved yet. Set things up on Home, then save them here.", style = T.BodyMuted)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { p ->
                    PresetRow(p, onLoad = { onLoad(p) }, onDelete = { onDelete(p) })
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PresetRow(p: Preset, onLoad: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(C.Glass)
            .border(1.dp, C.Hairline, shape)
            .clickable(role = Role.Button, onClick = onLoad)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(C.Violet500.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(if (p.config.mode == Mode.Single) Glyph.Home else Glyph.Stack, C.Violet300, size = 18.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = T.Emphasis)
            Spacer(Modifier.height(2.dp))
            Text(presetSummary(p), style = T.BodyMuted)
            Text(SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(p.savedAt)), style = T.Label.copy(color = C.TextFaint))
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDelete)
                .semantics { contentDescription = "Delete ${p.name}" },
            contentAlignment = Alignment.Center,
        ) { Icon(Glyph.Trash, C.TextMuted, size = 18.dp) }
    }
}

@Composable
fun SetupContent(
    serviceEnabled: Boolean,
    batteryUnrestricted: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenAppInfo: () -> Unit,
    modifier: Modifier = Modifier,
    screenGlow: Boolean = true,
    onScreenGlow: (Boolean) -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        ScreenHeader("Setup", "Two switches, once. Cadence asks for nothing else.")

        StepCard(
            number = 1,
            title = "Turn on Cadence in Accessibility",
            body = "This lets Cadence tap the screen and show its floating controls. It does not read what is on your screen.",
            done = serviceEnabled,
            doneText = "On",
            todoText = "Off",
        ) {
            if (!serviceEnabled) {
                PrimaryButton("Open Accessibility settings", onOpenAccessibility, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text(
                    "Installed the APK yourself and the switch is greyed out? Open App info, tap ⋮ in the top corner, choose Allow restricted settings, then try again.",
                    style = T.BodyMuted,
                )
                Spacer(Modifier.height(10.dp))
                GhostButton("Open App info", onOpenAppInfo, Modifier.fillMaxWidth())
            } else {
                Text("Installed apps → Cadence → On", style = T.Mono.copy(color = C.TextMuted))
            }
        }

        Spacer(Modifier.height(12.dp))

        StepCard(
            number = 2,
            title = "Don't let Android stop it",
            body = "Long runs can be cut off by battery saving. Set Cadence to Unrestricted so it keeps going.",
            done = batteryUnrestricted,
            doneText = "Unrestricted",
            todoText = "Optimized",
        ) {
            if (!batteryUnrestricted) GhostButton("Allow background use", onOpenBattery, Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(12.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("How to stop")
                Spacer(Modifier.height(12.dp))
                HowRow(Glyph.Stop, "Tap stop on the floating bar.")
                HowRow(Glyph.Volume, "Press volume down. Works anywhere while a run is going.")
                HowRow(Glyph.Close, "Close the bar to end the run and hide the targets.")
            }
        }

        Spacer(Modifier.height(12.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SectionLabel("Preferences")
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Switch) { onScreenGlow(!screenGlow) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Screen glow while running", style = T.Emphasis)
                        Spacer(Modifier.height(2.dp))
                        Text("A faint orange edge around the screen so you can tell a run is going. Taps pass straight through it.", style = T.BodyMuted)
                    }
                    Spacer(Modifier.width(12.dp))
                    CadenceSwitch(screenGlow)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CadenceSwitch(on: Boolean) {
    val track by androidx.compose.animation.animateColorAsState(if (on) C.Violet500.copy(alpha = 0.45f) else C.Surface2, label = "track")
    val offset by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 2.dp, label = "thumb")
    Box(
        Modifier.width(44.dp).height(26.dp).clip(RoundedCornerShape(50)).background(track)
            .border(1.dp, if (on) C.Violet500.copy(alpha = 0.6f) else C.Hairline, RoundedCornerShape(50)),
    ) {
        Box(
            Modifier.padding(start = offset, top = 3.dp).size(20.dp).clip(CircleShape)
                .background(if (on) C.Text else C.TextMuted),
        )
    }
}

@Composable
private fun HowRow(glyph: Glyph, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(C.Surface2), contentAlignment = Alignment.Center) {
            Icon(glyph, C.Violet300, size = 16.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = T.Body, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StepCard(
    number: Int,
    title: String,
    body: String,
    done: Boolean,
    doneText: String,
    todoText: String,
    actions: @Composable () -> Unit,
) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape)
                        .background(if (done) C.Lime.copy(alpha = 0.14f) else Color.Transparent)
                        .border(1.dp, if (done) C.Lime.copy(alpha = 0.6f) else C.HairlineStrong, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(Glyph.Check, C.Lime, size = 16.dp)
                    else Text("$number", style = T.Mono.copy(color = C.TextMuted))
                }
                Spacer(Modifier.width(12.dp))
                Text("STEP $number", style = T.Label, modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (done) C.Lime else C.TextFaint)
                    Spacer(Modifier.width(6.dp))
                    Text(if (done) doneText else todoText, style = T.Body.copy(color = if (done) C.Lime else C.TextMuted))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = T.Title)
            Spacer(Modifier.height(6.dp))
            Text(body, style = T.BodyMuted)
            Spacer(Modifier.height(14.dp))
            actions()
        }
    }
}

fun formatInterval(ms: Long): String = when {
    ms >= 1000 && ms % 1000 == 0L -> "${ms / 1000} s"
    ms >= 1000 -> String.format(Locale.US, "%.1f s", ms / 1000.0)
    else -> "$ms ms"
}
