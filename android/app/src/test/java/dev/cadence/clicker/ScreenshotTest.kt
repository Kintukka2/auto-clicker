package dev.cadence.clicker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.ui.overlay.ControlBar
import dev.cadence.clicker.ui.screens.AppShell
import dev.cadence.clicker.ui.screens.HomeContent
import dev.cadence.clicker.ui.screens.PresetsContent
import dev.cadence.clicker.ui.screens.PresetActions
import dev.cadence.clicker.ui.screens.PresetEntry
import dev.cadence.clicker.ui.screens.PresetFilter
import dev.cadence.clicker.ui.screens.clickerDetail
import dev.cadence.clicker.ui.screens.sequenceDetail
import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.ui.screens.SetupContent
import dev.cadence.clicker.ui.screens.SaveAsDialogContent
import dev.cadence.clicker.ui.screens.Tab
import dev.cadence.clicker.service.GlowView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.fillMaxWidth
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.CadenceTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT = "build/screenshots"
private const val PHONE = "w411dp-h891dp-night-xxhdpi"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class ScreenshotTest {

    private val sequence = ClickConfig(
        mode = Mode.Sequence,
        timingPct = 14,
        driftPx = 4,
        stopKind = StopKind.AfterCycles,
        stopCycles = 250,
        targets = listOf(
            Target(300f, 900f, ActionType.Tap, delayAfterMs = 200),
            Target(700f, 1300f, ActionType.Swipe, delayAfterMs = 500, durationMs = 300),
            Target(540f, 1800f, ActionType.LongPress, delayAfterMs = 1000, durationMs = 800),
        ),
        sequenceName = "Daily rewards",
        savedId = "s1",
    )

    private val now = 1_766_200_000_000L
    private val saved = listOf(
        SavedSequence("s1", "Daily rewards", sequence.targets, updatedAt = now - 3 * 60_000),
        SavedSequence("s2", "New-Sequence2", sequence.targets.take(2), updatedAt = now - 2 * 3_600_000),
        SavedSequence("s3", "Card picker", sequence.targets.take(1), updatedAt = now - 3 * 86_400_000L),
    )

    /** The sequence after two taps were added from the floating bar. */
    private val grown = sequence.copy(
        targets = sequence.targets + listOf(
            Target(820f, 600f, ActionType.Tap, delayAfterMs = 300, id = "n1"),
            Target(260f, 1500f, ActionType.Tap, delayAfterMs = 300, id = "n2"),
        ),
        dirty = true,
    )

    @Composable
    private fun Shell(tab: Tab, setupNeeded: Boolean = false, content: @Composable () -> Unit) {
        CadenceTheme(reducedMotion = true) { AppShell(tab, {}, setupNeeded) { content() } }
    }

    @Test fun homeReady() = captureRoboImage("$OUT/android-home.png") {
        Shell(Tab.Home) {
            HomeContent(
                ClickConfig(intervalMs = 100, timingPct = 8, driftPx = 2), RunStatus.Ready,
                RunStats(clicks = 1284, elapsedMs = 128_400, liveRate = 0.0), overlayShown = false, {}, {},
            )
        }
    }

    @Test fun homeRunning() = captureRoboImage("$OUT/android-home-running.png") {
        Shell(Tab.Home) {
            HomeContent(
                ClickConfig(intervalMs = 50, timingPct = 8, driftPx = 2), RunStatus.Running,
                RunStats(clicks = 4821, elapsedMs = 83_000, liveRate = 17.2), overlayShown = true, {}, {},
            )
        }
    }

    @Test @Config(qualifiers = "w411dp-h1900dp-night-xxhdpi")
    fun homeSequenceFull() = captureRoboImage("$OUT/android-home-sequence.png") {
        Shell(Tab.Home) {
            HomeContent(sequence, RunStatus.Ready, RunStats(), overlayShown = false, {}, {})
        }
    }

    @Test @Config(qualifiers = "w411dp-h2300dp-night-xxhdpi")
    fun homeSequenceNewSteps() = captureRoboImage("$OUT/android-sequence-new-steps.png") {
        Shell(Tab.Home) {
            HomeContent(
                grown, RunStatus.Ready, RunStats(), overlayShown = true, {}, {},
                library = saved, newIds = setOf("n1", "n2"),
            )
        }
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-night-xxhdpi")
    fun homeSequenceLibrary() = captureRoboImage("$OUT/android-sequence-library.png") {
        Shell(Tab.Home) {
            HomeContent(
                sequence, RunStatus.Ready, RunStats(), overlayShown = false, {}, {},
                library = saved, libraryOpenInitially = true,
            )
        }
    }

    @Test @Config(qualifiers = "w411dp-h520dp-night-xxhdpi")
    fun saveAsDialog() = captureRoboImage("$OUT/android-save-as.png") {
        CadenceTheme(reducedMotion = true) {
            Box(Modifier.fillMaxSize().background(Color(0xCC07060A)), contentAlignment = Alignment.Center) {
                Box(Modifier.padding(24.dp).fillMaxWidth()) {
                    SaveAsDialogContent("Daily rewards copy", {}, {}, focus = false)
                }
            }
        }
    }

    @Test fun screenGlow() = captureRoboImage("$OUT/android-screen-glow.png") {
        Shell(Tab.Home) {
            Box {
                HomeContent(
                    ClickConfig(intervalMs = 50, timingPct = 8, driftPx = 2), RunStatus.Running,
                    RunStats(clicks = 4821, elapsedMs = 83_000, liveRate = 17.2), overlayShown = true, {}, {},
                )
            }
        }
        AndroidView(factory = { GlowView(it) }, modifier = Modifier.fillMaxSize())
    }

    @Test fun setup() = captureRoboImage("$OUT/android-setup.png") {
        Shell(Tab.Setup, setupNeeded = true) {
            SetupContent(serviceEnabled = false, batteryUnrestricted = false, {}, {}, {})
        }
    }

    @Test fun setupDone() = captureRoboImage("$OUT/android-setup-done.png") {
        Shell(Tab.Setup) {
            SetupContent(serviceEnabled = true, batteryUnrestricted = true, {}, {}, {})
        }
    }

    private val clickerSetup = ClickConfig(
        intervalMs = 50, timingPct = 6, driftPx = 2,
        singleTarget = Target(540f, 1200f), singleStopKind = StopKind.AfterSeconds, singleStopSeconds = 1800,
        clickerName = "Idle farm", clickerSavedId = "c1",
    )
    private val savedClickers = listOf(
        SavedClicker("c1", "Idle farm", 50, Target(540f, 1200f), StopKind.AfterSeconds, stopSeconds = 1800, updatedAt = now - 20 * 60_000),
        SavedClicker("c2", "New-Clicker2", 250, Target(300f, 700f, ActionType.LongPress), updatedAt = now - 5 * 3_600_000),
        SavedClicker("c3", "Slow and steady", 2000, Target(900f, 1600f), updatedAt = now - 2 * 86_400_000L),
    )

    @Test @Config(qualifiers = "w411dp-h1500dp-night-xxhdpi")
    fun homeClicker() = captureRoboImage("$OUT/android-home-clicker.png") {
        Shell(Tab.Home) {
            HomeContent(
                clickerSetup.copy(clickerDirty = true), RunStatus.Ready, RunStats(), overlayShown = false, {}, {},
                clickers = savedClickers,
            )
        }
    }

    @Test @Config(qualifiers = "w411dp-h1250dp-night-xxhdpi")
    fun homeClickerLibrary() = captureRoboImage("$OUT/android-clicker-library.png") {
        Shell(Tab.Home) {
            HomeContent(
                clickerSetup, RunStatus.Ready, RunStats(), overlayShown = false, {}, {},
                clickers = savedClickers, libraryOpenInitially = true,
            )
        }
    }

    private val presetEntries = savedClickers.map {
        PresetEntry(Mode.Single, it.id, it.name, clickerDetail(it), it.updatedAt, open = it.id == "c1")
    } + saved.map {
        PresetEntry(Mode.Sequence, it.id, it.name, sequenceDetail(it), it.updatedAt, open = it.id == "s1")
    }

    @Test @Config(qualifiers = "w411dp-h1100dp-night-xxhdpi")
    fun presets() = captureRoboImage("$OUT/android-presets.png") {
        Shell(Tab.Presets) { PresetsContent(presetEntries, PresetActions(), now = now) }
    }

    @Test fun presetsFiltered() = captureRoboImage("$OUT/android-presets-sequences.png") {
        Shell(Tab.Presets) { PresetsContent(presetEntries, PresetActions(), initialFilter = PresetFilter.Sequences, now = now) }
    }

    @Composable
    private fun BarStage(content: @Composable () -> Unit) {
        CadenceTheme(reducedMotion = true) {
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B2F3A), Color(0xFF14161C)))),
                contentAlignment = Alignment.TopCenter,
            ) { Column(Modifier.padding(top = 80.dp).wrapContentSize()) { content() } }
        }
    }

    @Test @Config(qualifiers = "w411dp-h420dp-night-xxhdpi")
    fun overlayBar() = captureRoboImage("$OUT/android-overlay.png") {
        BarStage {
            ControlBar(RunStatus.Ready, 0, sequence = true, targetCount = 3, collapsed = false, {}, {}, {}, {}, {}, { _, _ -> })
            ControlBar(RunStatus.Running, 12_840, sequence = true, targetCount = 3, collapsed = false, {}, {}, {}, {}, {}, { _, _ -> })
            ControlBar(RunStatus.Countdown(3), 0, sequence = false, targetCount = 1, collapsed = false, {}, {}, {}, {}, {}, { _, _ -> })
            ControlBar(RunStatus.Running, 532, sequence = false, targetCount = 1, collapsed = true, {}, {}, {}, {}, {}, { _, _ -> })
        }
    }
}
