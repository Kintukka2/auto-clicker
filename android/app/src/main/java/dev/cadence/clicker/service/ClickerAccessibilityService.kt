package dev.cadence.clicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.cadence.clicker.data.AppSettings
import dev.cadence.clicker.data.ConfigRepository
import dev.cadence.clicker.data.LiveState
import dev.cadence.clicker.engine.Engine
import dev.cadence.clicker.engine.GestureSink
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.RunStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Performs gestures and hosts the floating overlay. Only permission the app needs.
 */
class ClickerAccessibilityService : AccessibilityService(), GestureSink {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: Engine
    private lateinit var overlay: OverlayController
    private lateinit var glow: ScreenGlow
    private lateinit var recGlow: ScreenGlow
    private val config by lazy { ConfigRepository.get(this) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        engine = Engine(this, scope, LiveState.status, LiveState.stats)
        overlay = OverlayController(
            this, scope, config,
            onToggle = { toggleRun() },
            onClose = { hideOverlay() },
            dispatch = { path, ms -> dispatchPath(path, ms) },
            onRecordingChanged = { on -> if (on && screenGlowOn()) recGlow.show() else recGlow.hide() },
        )
        LiveState.status.value = RunStatus.Ready
        glow = ScreenGlow(this)
        recGlow = ScreenGlow(this, android.graphics.Color.parseColor("#FF5A6E"))
        // Edge glow while a run (or its countdown) is active, if the setting is on.
        scope.launch {
            LiveState.status.combine(AppSettings.get(this@ClickerAccessibilityService).screenGlow) { status, on ->
                on && (status == RunStatus.Running || status is RunStatus.Countdown)
            }.collect { show -> if (show) glow.show() else glow.hide() }
        }
    }

    fun showOverlay() = overlay.show()

    /** Show the floating controls and start recording straight away. */
    fun recordOnScreen() = overlay.showAndRecord()

    private fun screenGlowOn(): Boolean = AppSettings.get(this).screenGlow.value

    fun hideOverlay() {
        engine.stop()
        overlay.hide()
    }

    /**
     * Start or stop. Reads the config at the moment of the press, so a run always uses the
     * targets and settings currently on screen, never a copy cached earlier.
     */
    fun toggleRun() {
        if (overlay.isRecording) return
        if (engine.isActive) {
            engine.stop()
        } else {
            engine.start(config.config.value)
        }
    }

    val isRunning: Boolean get() = ::engine.isInitialized && engine.isActive

    // GestureSink -------------------------------------------------------------

    override suspend fun perform(action: ActionType, x: Float, y: Float, endX: Float, endY: Float, durationMs: Long): Boolean {
        val screen = overlay.screenSize()
        fun cx(v: Float) = v.coerceIn(0f, (screen.x - 1).toFloat())
        fun cy(v: Float) = v.coerceIn(0f, (screen.y - 1).toFloat())
        val path = Path().apply {
            moveTo(cx(x), cy(y))
            if (action == ActionType.Swipe) lineTo(cx(endX), cy(endY))
        }
        return dispatchPath(path, durationMs)
    }

    /** Dispatch one stroke along [path] and suspend until the system reports it done. */
    private suspend fun dispatchPath(path: Path, durationMs: Long): Boolean {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1)))
            .build()
        return suspendCancellableCoroutine { cont ->
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)
            if (!accepted && cont.isActive) cont.resume(false)
        }
    }

    override fun onFired(index: Int) {
        LiveState.fired.tryEmit(index)
    }

    override fun onRunningChanged(running: Boolean) {
        overlay.setRunning(running)
    }

    // Emergency stop: volume down while a run is active. Consumed only then.
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && ::engine.isInitialized &&
            (engine.isActive || LiveState.status.value is RunStatus.Countdown)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) engine.stop()
            return true
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() {
        if (::engine.isInitialized) engine.stop()
    }

    override fun onDestroy() {
        if (::engine.isInitialized) engine.stop()
        if (::overlay.isInitialized) overlay.hide()
        if (::glow.isInitialized) glow.hide()
        if (::recGlow.isInitialized) recGlow.hide()
        scope.cancel()
        instance = null
        LiveState.status.value = RunStatus.Off
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: ClickerAccessibilityService? = null
            private set

        /** True when the user has switched Cadence on in Accessibility settings. */
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, ClickerAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}
