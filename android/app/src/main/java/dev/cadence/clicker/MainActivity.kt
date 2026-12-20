package dev.cadence.clicker

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cadence.clicker.data.ConfigRepository
import dev.cadence.clicker.data.LiveState
import dev.cadence.clicker.data.PresetStore
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.service.ClickerAccessibilityService
import dev.cadence.clicker.ui.screens.AppShell
import dev.cadence.clicker.ui.screens.HomeContent
import dev.cadence.clicker.ui.screens.PresetsContent
import dev.cadence.clicker.ui.screens.SetupContent
import dev.cadence.clicker.ui.screens.Tab
import dev.cadence.clicker.ui.theme.CadenceTheme

class MainActivity : ComponentActivity() {

    private val serviceEnabled = mutableStateOf(false)
    private val batteryUnrestricted = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val configRepo = ConfigRepository.get(this)
        val presetStore = PresetStore.get(this)
        val reducedMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            val config by configRepo.config.collectAsStateWithLifecycle()
            val status by LiveState.status.collectAsStateWithLifecycle()
            val stats by LiveState.stats.collectAsStateWithLifecycle()
            val overlayShown by LiveState.overlayShown.collectAsStateWithLifecycle()
            val presets by presetStore.presets.collectAsStateWithLifecycle()
            val enabled by serviceEnabled
            val unrestricted by batteryUnrestricted
            var tab by remember { mutableStateOf(Tab.Home) }
            var draftName by remember { mutableStateOf("") }
            val view = LocalView.current

            // If the system says the service is on but it hasn't connected yet, still show Off.
            val effectiveStatus = if (!enabled) RunStatus.Off else status

            CadenceTheme(reducedMotion = reducedMotion) {
                AppShell(tab = tab, onTab = { tab = it }, setupNeeded = !enabled) { t ->
                    when (t) {
                        Tab.Home -> HomeContent(
                            config = config,
                            status = effectiveStatus,
                            stats = stats,
                            overlayShown = overlayShown,
                            onCore = {
                                val svc = ClickerAccessibilityService.instance
                                if (!enabled || svc == null) {
                                    tab = Tab.Setup
                                } else {
                                    view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
                                    when {
                                        svc.isRunning || status is RunStatus.Countdown -> svc.toggleRun()
                                        overlayShown -> { svc.toggleRun(); moveTaskToBack(true) }
                                        else -> { svc.showOverlay(); moveTaskToBack(true) }
                                    }
                                }
                            },
                            onConfig = { configRepo.update(it) },
                            onSavePreset = { tab = Tab.Presets },
                        )
                        Tab.Presets -> PresetsContent(
                            presets = presets,
                            draftName = draftName,
                            onDraftName = { draftName = it },
                            onSave = {
                                presetStore.save(draftName, config)
                                draftName = ""
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            },
                            onLoad = { p ->
                                configRepo.update { p.config }
                                tab = Tab.Home
                            },
                            onDelete = { presetStore.delete(it.name) },
                        )
                        Tab.Setup -> SetupContent(
                            serviceEnabled = enabled,
                            batteryUnrestricted = unrestricted,
                            onOpenAccessibility = {
                                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            },
                            onOpenBattery = { openBatterySettings() },
                            onOpenAppInfo = {
                                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        serviceEnabled.value = ClickerAccessibilityService.isEnabled(this)
        batteryUnrestricted.value = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBatterySettings() {
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        runCatching { startActivity(request) }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
