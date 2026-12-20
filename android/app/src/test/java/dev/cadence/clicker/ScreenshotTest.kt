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
import dev.cadence.clicker.model.Preset
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.ui.overlay.ControlBar
import dev.cadence.clicker.ui.screens.AppShell
import dev.cadence.clicker.ui.screens.HomeContent
import dev.cadence.clicker.ui.screens.PresetsContent
import dev.cadence.clicker.ui.screens.SetupContent
import dev.cadence.clicker.ui.screens.Tab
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
        humanize = 35,
        stopKind = StopKind.AfterCycles,
        stopCycles = 250,
        targets = listOf(
            Target(300f, 900f, ActionType.Tap, delayAfterMs = 200),
            Target(700f, 1300f, ActionType.Swipe, delayAfterMs = 500, durationMs = 300),
            Target(540f, 1800f, ActionType.LongPress, delayAfterMs = 1000, durationMs = 800),
        ),
    )

    @Composable
    private fun Shell(tab: Tab, setupNeeded: Boolean = false, content: @Composable () -> Unit) {
        CadenceTheme(reducedMotion = true) { AppShell(tab, {}, setupNeeded) { content() } }
    }

    @Test fun homeReady() = captureRoboImage("$OUT/android-home.png") {
        Shell(Tab.Home) {
            HomeContent(
                ClickConfig(intervalMs = 100, humanize = 20), RunStatus.Ready,
                RunStats(clicks = 1284, elapsedMs = 128_400, liveRate = 0.0), overlayShown = false, {}, {}, {},
            )
        }
    }

    @Test fun homeRunning() = captureRoboImage("$OUT/android-home-running.png") {
        Shell(Tab.Home) {
            HomeContent(
                ClickConfig(intervalMs = 50, humanize = 20), RunStatus.Running,
                RunStats(clicks = 4821, elapsedMs = 83_000, liveRate = 17.2), overlayShown = true, {}, {}, {},
            )
        }
    }

    @Test @Config(qualifiers = "w411dp-h1900dp-night-xxhdpi")
    fun homeSequenceFull() = captureRoboImage("$OUT/android-home-sequence.png") {
        Shell(Tab.Home) {
            HomeContent(sequence, RunStatus.Ready, RunStats(), overlayShown = false, {}, {}, {})
        }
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

    @Test fun presets() = captureRoboImage("$OUT/android-presets.png") {
        Shell(Tab.Presets) {
            PresetsContent(
                presets = listOf(
                    Preset("Daily rewards", sequence, savedAt = 1_766_200_000_000),
                    Preset("Idle farm", ClickConfig(intervalMs = 50, humanize = 15), savedAt = 1_766_100_000_000),
                    Preset("Slow and steady", ClickConfig(intervalMs = 2000, stopKind = StopKind.AfterSeconds, stopSeconds = 1800), savedAt = 1_766_000_000_000),
                ),
                draftName = "", onDraftName = {}, onSave = {}, onLoad = {}, onDelete = {},
            )
        }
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
