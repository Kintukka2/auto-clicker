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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.cadence.clicker.data.AppSettings
import dev.cadence.clicker.data.SequenceLibrary
import dev.cadence.clicker.data.SequenceNames
import dev.cadence.clicker.data.Sequences
import dev.cadence.clicker.ui.screens.SaveAsDialogContent
import dev.cadence.clicker.ui.screens.SequenceActions
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.T
import kotlinx.coroutines.launch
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
        val library = SequenceLibrary.get(this)
        val sequences = Sequences.get(this).also { it.migrateIfNeeded() }
        val appSettings = AppSettings.get(this)
        val reducedMotion = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            val config by configRepo.config.collectAsStateWithLifecycle()
            val status by LiveState.status.collectAsStateWithLifecycle()
            val stats by LiveState.stats.collectAsStateWithLifecycle()
            val overlayShown by LiveState.overlayShown.collectAsStateWithLifecycle()
            val presets by presetStore.presets.collectAsStateWithLifecycle()
            val saved by library.items.collectAsStateWithLifecycle()
            val newIds by LiveState.newIds.collectAsStateWithLifecycle()
            val glowOn by appSettings.screenGlow.collectAsStateWithLifecycle()
            val snackbar = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            var saveAsOpen by remember { mutableStateOf(false) }

            /** Short message, optionally with Undo. */
            fun notify(message: String, onUndo: (() -> Unit)? = null) {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val r = snackbar.showSnackbar(message, actionLabel = if (onUndo != null) "Undo" else null, duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) onUndo?.invoke()
                }
            }

            val seqActions = SequenceActions(
                onRename = { name -> configRepo.update { it.copy(sequenceName = name) } },
                onSave = {
                    val s = sequences.save()
                    window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    notify("Saved “${s.name}”.")
                },
                onSaveAs = { saveAsOpen = true },
                onLoad = { id ->
                    val hadChanges = config.dirty && config.targets.isNotEmpty()
                    val before = sequences.load(id) ?: return@SequenceActions
                    val name = configRepo.config.value.sequenceName
                    if (hadChanges) notify("Loaded “$name”. Unsaved changes set aside.") { sequences.undoReplace(before) }
                    else notify("Loaded “$name”.")
                },
                onNew = {
                    val hadChanges = config.dirty && config.targets.isNotEmpty()
                    val before = sequences.newSequence()
                    if (hadChanges) notify("Started a new sequence.") { sequences.undoReplace(before) }
                    else notify("Started a new sequence.")
                },
                onDuplicate = { id -> sequences.duplicate(id)?.let { notify("Duplicated as “${it.name}”.") } },
                onDelete = { id ->
                    sequences.delete(id)?.let { (item, index) -> notify("Deleted “${item.name}”.") { sequences.undoDelete(item, index) } }
                },
            )
            val enabled by serviceEnabled
            val unrestricted by batteryUnrestricted
            var tab by remember { mutableStateOf(Tab.Home) }
            var draftName by remember { mutableStateOf("") }
            val view = LocalView.current

            // If the system says the service is on but it hasn't connected yet, still show Off.
            val effectiveStatus = if (!enabled) RunStatus.Off else status

            CadenceTheme(reducedMotion = reducedMotion) {
                AppShell(
                    tab = tab,
                    onTab = {
                        // Leaving Home clears the "new step" marks.
                        if (tab == Tab.Home && it != Tab.Home) LiveState.newIds.value = emptySet()
                        tab = it
                    },
                    setupNeeded = !enabled,
                    snackbar = {
                        SnackbarHost(snackbar) { data ->
                            Snackbar(
                                data,
                                containerColor = C.Surface2,
                                contentColor = C.Text,
                                actionColor = C.Ember,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                            )
                        }
                    },
                ) { t ->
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
                            library = saved,
                            newIds = newIds,
                            sequenceActions = seqActions,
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
                                // A preset never writes over a saved sequence: it loads unlinked.
                                val before = configRepo.config.value
                                configRepo.replace(p.config.copy(sequenceName = p.name, savedId = null, dirty = p.config.targets.isNotEmpty()))
                                tab = Tab.Home
                                notify("Loaded preset “${p.name}”.") { configRepo.replace(before) }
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
                            screenGlow = glowOn,
                            onScreenGlow = { appSettings.setScreenGlow(it) },
                        )
                    }
                }
                if (saveAsOpen) {
                    Dialog(onDismissRequest = { saveAsOpen = false }) {
                        SaveAsDialogContent(
                            initial = SequenceNames.uniqueName(saved.map { it.name }, "${config.sequenceName} copy"),
                            onCancel = { saveAsOpen = false },
                            onConfirm = { name ->
                                saveAsOpen = false
                                val s = sequences.saveAs(name)
                                notify("Saved “${s.name}”.")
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
