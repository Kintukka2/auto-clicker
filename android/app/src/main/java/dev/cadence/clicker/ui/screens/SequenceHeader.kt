package dev.cadence.clicker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.ui.components.ControlShape
import dev.cadence.clicker.ui.components.GlassCard
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.components.PanelShape
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What a library header can do. The activity wires these to [dev.cadence.clicker.data.Sequences]
 * or [dev.cadence.clicker.data.Clickers].
 */
class SequenceActions(
    val onRename: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onSaveAs: () -> Unit = {},
    val onLoad: (String) -> Unit = {},
    val onNew: () -> Unit = {},
    val onDuplicate: (String) -> Unit = {},
    val onDelete: (String) -> Unit = {},
)

fun relativeTime(t: Long, now: Long = System.currentTimeMillis()): String {
    val s = ((now - t) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86_400 -> "${s / 3600} h ago"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(t))
    }
}

/** One saved item as the header's list shows it. */
data class LibraryItem(val id: String, val name: String, val detail: String, val updatedAt: Long)

fun sequenceDetail(s: SavedSequence) = "${s.targets.size} step${if (s.targets.size == 1) "" else "s"}"

fun clickerDetail(c: SavedClicker): String {
    val action = when (c.target?.action) { dev.cadence.clicker.model.ActionType.LongPress -> "hold"; dev.cadence.clicker.model.ActionType.Swipe -> "swipe"; else -> "tap" }
    val at = c.target?.let { " at ${it.x.toInt()}, ${it.y.toInt()}" } ?: ""
    return "Every ${formatInterval(c.intervalMs)} · $action$at"
}

/**
 * Name, saved-items list, Save and Save as. Shared by Single target (clickers) and Sequence;
 * everything saved here is what the Presets tab lists. Same controls as the Windows app.
 */
@Composable
fun LibraryHeader(
    kind: String,
    name: String,
    dirty: Boolean,
    savedId: String?,
    items: List<LibraryItem>,
    actions: SequenceActions,
    emptyHint: String,
    modifier: Modifier = Modifier,
    libraryOpenInitially: Boolean = false,
    now: Long = System.currentTimeMillis(),
) {
    var open by rememberSaveable(kind) { mutableStateOf(libraryOpenInitially) }
    val canSave = dirty || savedId == null
    val lower = kind.lowercase(Locale.ROOT)
    GlassCard(modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Column {
            // Name + saved state
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = actions.onRename,
                    singleLine = true,
                    textStyle = T.Title,
                    cursorBrush = SolidColor(C.Violet300),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "$kind name" },
                )
                // Only call out the unsaved state; when saved, the "Saved" button says so.
                if (dirty || savedId == null) {
                    Spacer(Modifier.width(10.dp))
                    SavedState(dirty = dirty, linked = savedId != null)
                }
            }
            Spacer(Modifier.height(12.dp))
            // Actions: the saved list, Save as, and Save (the only filled button, and only when there's something to save).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LibraryButton(kind = lower, count = items.size, open = open, onClick = { open = !open }, modifier = Modifier.weight(1f))
                HeaderButton("Save as", null, primary = false, enabled = true, onClick = actions.onSaveAs)
                HeaderButton(if (canSave) "Save" else "Saved", if (canSave) Glyph.Save else Glyph.Check, primary = canSave, enabled = canSave, onClick = actions.onSave)
            }
            AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(Modifier.padding(top = 10.dp)) {
                    LibraryRow(
                        title = "New $lower",
                        subtitle = null,
                        leading = { Icon(Glyph.FilePlus, C.Violet300, size = 18.dp) },
                        onClick = { open = false; actions.onNew() },
                    )
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(C.Hairline))
                    Text("SAVED ${kind.uppercase(Locale.ROOT)}S", style = T.Label.copy(fontSize = 11.sp, color = C.TextFaint), modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp))
                    if (items.isEmpty()) {
                        Text(emptyHint, style = T.BodyMuted, modifier = Modifier.padding(10.dp))
                    }
                    items.forEach { s ->
                        val current = s.id == savedId
                        LibraryRow(
                            title = s.name,
                            subtitle = "${s.detail} · ${relativeTime(s.updatedAt, now)}",
                            current = current,
                            leading = { Box(Modifier.size(7.dp).clip(CircleShape).background(if (current) C.Lime else Color.Transparent)) },
                            onClick = { open = false; if (!current || dirty) actions.onLoad(s.id) },
                            trailing = {
                                SmallIcon(Glyph.Copy, "Duplicate ${s.name}") { actions.onDuplicate(s.id) }
                                SmallIcon(Glyph.Trash, "Delete ${s.name}", danger = true) { actions.onDelete(s.id) }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Header for Sequence mode. */
@Composable
fun SequenceHeader(
    config: ClickConfig,
    library: List<SavedSequence>,
    actions: SequenceActions,
    modifier: Modifier = Modifier,
    libraryOpenInitially: Boolean = false,
    now: Long = System.currentTimeMillis(),
) = LibraryHeader(
    kind = "Sequence",
    name = config.sequenceName,
    dirty = config.dirty,
    savedId = config.savedId,
    items = library.map { LibraryItem(it.id, it.name, sequenceDetail(it), it.updatedAt) },
    actions = actions,
    emptyHint = "Nothing saved yet. Tap Save to keep this one.",
    modifier = modifier,
    libraryOpenInitially = libraryOpenInitially,
    now = now,
)

/** Header for Single target mode. */
@Composable
fun ClickerHeader(
    config: ClickConfig,
    library: List<SavedClicker>,
    actions: SequenceActions,
    modifier: Modifier = Modifier,
    libraryOpenInitially: Boolean = false,
    now: Long = System.currentTimeMillis(),
) = LibraryHeader(
    kind = "Clicker",
    name = config.clickerName,
    dirty = config.clickerDirty,
    savedId = config.clickerSavedId,
    items = library.map { LibraryItem(it.id, it.name, clickerDetail(it), it.updatedAt) },
    actions = actions,
    emptyHint = "Nothing saved yet. Set up a clicker and tap Save.",
    modifier = modifier,
    libraryOpenInitially = libraryOpenInitially,
    now = now,
)

@Composable
private fun SavedState(dirty: Boolean, linked: Boolean) {
    val color by animateColorAsState(if (dirty || !linked) C.Ember else C.Lime.copy(alpha = 0.75f), label = "saved")
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Box(
            Modifier.size(8.dp)
                .then(if (dirty || !linked) Modifier.shadow(6.dp, CircleShape, ambientColor = C.Ember, spotColor = C.Ember) else Modifier)
                .clip(CircleShape).background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(if (dirty || !linked) "Unsaved" else "Saved", style = T.Secondary.copy(fontSize = 12.sp, color = if (dirty || !linked) C.Ember else C.TextMuted))
    }
}

@Composable
private fun LibraryButton(kind: String, count: Int, open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chev")
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(ControlShape)
            .background(C.Surface2.copy(alpha = 0.7f))
            .border(1.dp, if (open) C.Violet500.copy(alpha = 0.6f) else C.Hairline, ControlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$count saved ${kind}${if (count == 1) "" else "s"}. Show list" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Library, C.Violet300, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            if (count == 0) "None saved" else "$count saved",
            style = T.Body.copy(color = C.TextMuted, fontSize = 14.sp),
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        Icon(Glyph.ChevronDown, C.TextMuted, size = 16.dp, modifier = Modifier.rotate(turn))
    }
}

@Composable
internal fun HeaderButton(text: String, glyph: Glyph?, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(ControlShape)
            .then(
                if (primary) Modifier.background(C.PrimaryGradient)
                else Modifier.background(C.Glass).border(1.dp, C.HairlineStrong, ControlShape),
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = when { primary -> C.Text; enabled -> C.TextMuted; else -> C.TextFaint }
        if (glyph != null) {
            Icon(glyph, tint, size = 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = T.Body.copy(color = tint, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
    }
}

@Composable
private fun LibraryRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    current: Boolean = false,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (current) C.Violet500.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterStart) { leading() }
        Column(Modifier.weight(1f)) {
            Text(title, style = T.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = if (subtitle == null) C.TextMuted else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = T.Secondary.copy(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
internal fun SmallIcon(glyph: Glyph, description: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(glyph, if (danger) C.Danger.copy(alpha = 0.8f) else C.TextMuted, size = 17.dp) }
}

/** Body of the Save as dialog (also used directly in screenshot tests). */
@Composable
fun SaveAsDialogContent(
    initial: String,
    onCancel: () -> Unit,
    onConfirm: (String) -> Unit,
    focus: Boolean = true,
    title: String = "Save as a new sequence",
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focusRequester = remember { FocusRequester() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PanelShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1C1726), Color(0xFF141119))))
            .border(1.dp, C.HairlineStrong, PanelShape)
            .padding(20.dp),
    ) {
        Text(title, style = T.Title.copy(fontSize = 18.sp))
        Spacer(Modifier.height(4.dp))
        Text("The current one stays as it is.", style = T.BodyMuted)
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier.fillMaxWidth().clip(ControlShape).background(C.Surface2).border(1.dp, C.Violet500.copy(alpha = 0.6f), ControlShape)
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                textStyle = T.Body.copy(fontSize = 16.sp),
                cursorBrush = SolidColor(C.Violet300),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (value.text.isNotBlank()) onConfirm(value.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).semantics { contentDescription = "Name" },
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            HeaderButton("Cancel", null, primary = false, enabled = true, onClick = onCancel)
            HeaderButton("Save", Glyph.Save, primary = value.text.isNotBlank(), enabled = value.text.isNotBlank(), onClick = { onConfirm(value.text) })
        }
    }
    if (focus) androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
}
