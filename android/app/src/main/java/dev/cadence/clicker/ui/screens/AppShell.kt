package dev.cadence.clicker.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.ui.components.Glyph
import dev.cadence.clicker.ui.components.Icon
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T

enum class Tab(val label: String, val glyph: Glyph) { Home("Home", Glyph.Home), Presets("Presets", Glyph.Stack), Setup("Setup", Glyph.Shield) }

/** Background glow + scrolling content + bottom nav. */
@Composable
fun AppShell(
    tab: Tab,
    onTab: (Tab) -> Unit,
    setupNeeded: Boolean,
    snackbar: @Composable () -> Unit = {},
    content: @Composable (Tab) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .drawBehind {
                // Violet light from the top, faint ember from the bottom right.
                drawRect(
                    Brush.radialGradient(
                        listOf(C.Violet900.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(size.width * 0.5f, -size.width * 0.15f),
                        radius = size.width * 1.1f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(C.Ember.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(size.width * 1.05f, size.height * 0.95f),
                        radius = size.width * 0.8f,
                    ),
                )
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                modifier = Modifier.weight(1f),
                label = "tab",
            ) { t ->
                // Presets scrolls itself (a lazy list); every other tab is one scrolling column.
                Column(
                    Modifier
                        .fillMaxSize()
                        .then(if (t == Tab.Presets) Modifier else Modifier.verticalScroll(rememberScrollState()))
                        .windowInsetsPadding(WindowInsets.statusBars),
                ) { content(t) }
            }
            BottomNav(tab, onTab, setupNeeded)
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, bottom = 86.dp),
        ) { snackbar() }
    }
}

@Composable
private fun BottomNav(tab: Tab, onTab: (Tab) -> Unit, setupNeeded: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, C.Bg.copy(alpha = 0.92f), C.Bg)))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        val shape = RoundedCornerShape(20.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(C.Surface.copy(alpha = 0.92f))
                .border(1.dp, C.Hairline, shape)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Tab.entries.forEach { t ->
                val sel = t == tab
                val bg by animateColorAsState(if (sel) C.Violet500.copy(alpha = 0.18f) else Color.Transparent, tween(180), label = "nav")
                val fg by animateColorAsState(if (sel) C.Text else C.TextMuted, tween(180), label = "navfg")
                Box(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .clickable(role = Role.Tab) { onTab(t) }
                        .semantics { selected = sel },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            Icon(t.glyph, if (sel) C.Violet300 else fg, size = 20.dp)
                            if (t == Tab.Setup && setupNeeded) {
                                Box(Modifier.align(Alignment.TopEnd).padding(0.dp).clip(RoundedCornerShape(50)).background(C.Ember).padding(3.dp))
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(t.label, style = T.Label.copy(fontSize = 11.sp, color = fg, letterSpacing = 0.04.sp))
                    }
                }
            }
        }
    }
}
