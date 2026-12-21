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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.ui.components.Segmented
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.cadence.clicker.model.Mode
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
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp)) {
        Text(title, style = T.ScreenTitle)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = T.Secondary)
    }
}

/** One saved thing on the Presets tab: a clicker or a sequence. */
data class PresetEntry(
    val kind: Mode,
    val id: String,
    val name: String,
    val detail: String,
    val updatedAt: Long,
    val open: Boolean,
)

enum class PresetFilter(val label: String) { All("All"), Clickers("Clickers"), Sequences("Sequences") }

/** Callbacks for the Presets tab. Saving happens on Home; this tab only finds and tidies. */
class PresetActions(
    val onLoad: (PresetEntry) -> Unit = {},
    val onRename: (PresetEntry, String) -> Unit = { _, _ -> },
    val onDuplicate: (PresetEntry) -> Unit = {},
    val onDelete: (PresetEntry) -> Unit = {},
    val onImport: () -> Unit = {},
    val onExport: () -> Unit = {},
)

/** Filter + search, newest first. Pure so it can be unit-tested. */
fun filterPresets(entries: List<PresetEntry>, filter: PresetFilter, query: String): List<PresetEntry> {
    val q = query.trim().lowercase(Locale.ROOT)
    return entries
        .filter { filter == PresetFilter.All || (filter == PresetFilter.Clickers) == (it.kind == Mode.Single) }
        .filter { q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q) || it.detail.lowercase(Locale.ROOT).contains(q) }
        .sortedByDescending { it.updatedAt }
}

/**
 * Everything saved from Home — clickers and sequences — in one list. Load, rename, duplicate
 * or delete here; Save lives in the header on Home.
 *
 * A lazy list with stable keys: only the visible rows are composed, and filtering is cached
 * until the entries, filter or search change. "3 min ago" labels refresh once a minute, not
 * on every recomposition.
 */
@Composable
fun PresetsContent(
    entries: List<PresetEntry>,
    actions: PresetActions,
    modifier: Modifier = Modifier,
    initialFilter: PresetFilter = PresetFilter.All,
    now: Long? = null,
) {
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var query by rememberSaveable { mutableStateOf("") }
    val clock by produceState(now ?: System.currentTimeMillis(), now) {
        if (now != null) return@produceState
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val counts = remember(entries) { entries.count { it.kind == Mode.Single }.let { it to entries.size - it } }
    val shown = remember(entries, filter, query) { filterPresets(entries, filter, query) }
    val (clickers, sequences) = counts

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item(key = "header", contentType = "header") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) {
                    ScreenHeader(
                        "Presets",
                        if (entries.isEmpty()) "Everything you save on Home lands here."
                        else "$clickers clicker${if (clickers == 1) "" else "s"} · $sequences sequence${if (sequences == 1) "" else "s"}",
                    )
                }
                Row(Modifier.padding(top = 16.dp)) {
                    SmallIcon(Glyph.Upload, "Import presets") { actions.onImport() }
                    SmallIcon(Glyph.Download, "Export presets") { actions.onExport() }
                }
            }
        }
        item(key = "filter", contentType = "filter") {
            Column {
                Segmented(
                    options = PresetFilter.entries,
                    selected = filter,
                    label = { it.label },
                    onSelect = { filter = it },
                )
                Spacer(Modifier.height(8.dp))
                val shape = RoundedCornerShape(10.dp)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(C.Surface2).border(1.dp, C.Hairline, shape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Glyph.Search, C.TextFaint, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search", style = T.Body.copy(color = C.TextFaint))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = T.Body,
                            cursorBrush = SolidColor(C.Violet300),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search presets" },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (shown.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Glyph.Library, C.Violet300, size = 24.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(if (entries.isEmpty()) "No presets yet" else "Nothing matches", style = T.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (entries.isEmpty()) "Tap Save on Home, or import a file with the button above."
                            else "Try another word or filter.",
                            style = T.Secondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(shown, key = { "${it.kind}:${it.id}" }, contentType = { "row" }) { e ->
                Box(Modifier.padding(bottom = 8.dp)) { PresetRow(e, actions, clock) }
            }
        }
    }
}

@Composable
private fun PresetRow(e: PresetEntry, actions: PresetActions, now: Long) {
    val shape = RoundedCornerShape(14.dp)
    var name by remember(e.id, e.name) { mutableStateOf(e.name) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (e.open) C.Violet500.copy(alpha = 0.09f) else C.Glass)
            .border(1.dp, if (e.open) C.Violet500.copy(alpha = 0.5f) else C.Hairline, shape)
            .heightIn(min = 64.dp)
            .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(C.Violet500.copy(alpha = 0.15f))
                .semantics { contentDescription = if (e.kind == Mode.Single) "Clicker" else "Sequence" },
            contentAlignment = Alignment.Center,
        ) { Icon(if (e.kind == Mode.Single) Glyph.Crosshair else Glyph.ListNumbered, C.Violet300, size = 20.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = T.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                    cursorBrush = SolidColor(C.Violet300),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank() && name != e.name) actions.onRename(e, name) }),
                    modifier = Modifier.weight(1f, fill = false)
                        .onFocusChanged { if (!it.isFocused && name.isNotBlank() && name != e.name) actions.onRename(e, name) }
                        .semantics { contentDescription = "Preset name" },
                )
                if (e.open) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).border(1.dp, C.Lime.copy(alpha = 0.4f), RoundedCornerShape(50))
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) { Text("Open", style = T.Label.copy(fontSize = 10.sp, color = C.Lime, letterSpacing = 0.04.sp)) }
                }
            }
            Text(
                "${if (e.kind == Mode.Single) "Clicker" else "Sequence"} · ${e.detail} · ${relativeTime(e.updatedAt, now)}",
                style = T.Secondary.copy(fontSize = 12.sp),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        SmallIcon(Glyph.Copy, "Duplicate ${e.name}") { actions.onDuplicate(e) }
        SmallIcon(Glyph.Trash, "Delete ${e.name}", danger = true) { actions.onDelete(e) }
        Spacer(Modifier.width(2.dp))
        val bShape = RoundedCornerShape(10.dp)
        Box(
            Modifier.heightIn(min = 44.dp).clip(bShape).border(1.dp, C.Violet500.copy(alpha = 0.55f), bShape)
                .clickable(role = Role.Button) { actions.onLoad(e) }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(if (e.open) "Go to" else "Load", style = T.Body.copy(fontSize = 14.sp, color = C.Violet300, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)) }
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
    val allDone = serviceEnabled && batteryUnrestricted
    var showSteps by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        ScreenHeader("Setup", if (allDone) "Everything Cadence needs is on." else "Two switches, once. Nothing else is asked.")

        if (allDone) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(C.Lime.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Glyph.Check, C.Lime, size = 20.dp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("You're set", style = T.Title)
                            Text("Accessibility on · battery unrestricted", style = T.Secondary)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Disclosure(if (showSteps) "Hide steps" else "Show steps", showSteps) { showSteps = !showSteps }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        androidx.compose.animation.AnimatedVisibility(visible = !allDone || showSteps) {
            Column {
                StepCard(
                    number = 1,
                    title = "Turn on Cadence in Accessibility",
                    body = "Lets Cadence tap and show its floating controls. It doesn't read your screen.",
                    done = serviceEnabled,
                    doneText = "On",
                    todoText = "Off",
                ) {
                    if (!serviceEnabled) {
                        PrimaryButton("Open Accessibility settings", onOpenAccessibility, Modifier.fillMaxWidth())
                        RestrictedHelp(onOpenAppInfo)
                    }
                }
                Spacer(Modifier.height(12.dp))
                StepCard(
                    number = 2,
                    title = "Don't let Android stop it",
                    body = "Set battery use to Unrestricted so long runs keep going.",
                    done = batteryUnrestricted,
                    doneText = "Unrestricted",
                    todoText = "Optimized",
                ) {
                    if (!batteryUnrestricted) GhostButton("Allow background use", onOpenBattery, Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Column {
                SectionLabel("How to stop")
                Spacer(Modifier.height(4.dp))
                HowRow(Glyph.Stop, "Tap Stop on the floating bar")
                HowRow(Glyph.Volume, "Press volume down, from any app")
                HowRow(Glyph.Close, "Close the bar to end and hide it")
            }
        }

        Spacer(Modifier.height(12.dp))

        GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Column {
                SectionLabel("Preferences")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Switch) { onScreenGlow(!screenGlow) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Screen glow while running", style = T.Body)
                        Text("A faint orange edge. Taps pass through it.", style = T.Secondary)
                    }
                    Spacer(Modifier.width(12.dp))
                    CadenceSwitch(screenGlow)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** "Switch greyed out?" — the restricted-settings fix, hidden until asked for. */
@Composable
private fun RestrictedHelp(onOpenAppInfo: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(4.dp))
    Disclosure("Switch greyed out?", open) { open = !open }
    androidx.compose.animation.AnimatedVisibility(open) {
        Column {
            Text(
                "Sideloaded apps start restricted. Open App info, tap ⋮ at the top right, choose Allow restricted settings, then try again.",
                style = T.Secondary,
            )
            Spacer(Modifier.height(10.dp))
            GhostButton("Open App info", onOpenAppInfo, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Disclosure(text: String, open: Boolean, onClick: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "disc")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = T.Body.copy(color = C.Violet300, fontSize = 14.sp), modifier = Modifier.weight(1f))
        Icon(Glyph.ChevronDown, C.Violet300, size = 16.dp, modifier = Modifier.graphicsLayer { rotationZ = turn })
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
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(C.Surface2), contentAlignment = Alignment.Center) {
            Icon(glyph, C.Violet300, size = 16.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = T.Body, modifier = Modifier.weight(1f))
    }
}

/** Filled status pill: lime when done, ember when it still needs doing. */
@Composable
private fun StatusChip(done: Boolean, text: String) {
    val color = if (done) C.Lime else C.Ember
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (done) Icon(Glyph.Check, color, size = 14.dp) else Dot(color)
        Spacer(Modifier.width(6.dp))
        Text(text, style = T.Body.copy(fontSize = 13.sp, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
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
                StatusChip(done, if (done) doneText else todoText)
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = T.Title.copy(fontSize = 18.sp))
            Spacer(Modifier.height(4.dp))
            Text(body, style = T.Secondary)
            if (!done) Spacer(Modifier.height(14.dp))
            actions()
        }
    }
}

fun formatInterval(ms: Long): String = when {
    ms >= 1000 && ms % 1000 == 0L -> "${ms / 1000} s"
    ms >= 1000 -> String.format(Locale.US, "%.1f s", ms / 1000.0)
    else -> "$ms ms"
}
