package dev.cadence.clicker.service

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.cadence.clicker.R
import dev.cadence.clicker.data.Clickers
import dev.cadence.clicker.data.ConfigRepository
import dev.cadence.clicker.data.LiveState
import dev.cadence.clicker.data.Sequences
import dev.cadence.clicker.engine.PausableClock
import dev.cadence.clicker.engine.Recording
import dev.cadence.clicker.engine.TouchSample
import dev.cadence.clicker.engine.activeTargets
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.model.newId
import dev.cadence.clicker.ui.overlay.BarActions
import dev.cadence.clicker.ui.overlay.BarState
import dev.cadence.clicker.ui.overlay.ControlBar
import dev.cadence.clicker.ui.overlay.EditorEvent
import dev.cadence.clicker.ui.overlay.EditorState
import dev.cadence.clicker.ui.overlay.HintPill
import dev.cadence.clicker.ui.overlay.RecordingHud
import dev.cadence.clicker.ui.overlay.SaveNameDialog
import dev.cadence.clicker.ui.overlay.SequenceEditor
import dev.cadence.clicker.ui.overlay.openEditor
import dev.cadence.clicker.ui.overlay.reduce
import dev.cadence.clicker.ui.theme.C
import dev.cadence.clicker.ui.theme.CadenceTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Owns everything Cadence draws over other apps: the vertical control bar, the numbered
 * step markers (and swipe bands), the recording layer and HUD, the re-aim layer, the
 * "Edit sequence" panel and the save prompt.
 */
class OverlayController(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    private val config: ConfigRepository,
    private val onToggle: () -> Unit,
    private val onClose: () -> Unit,
    /** Perform a gesture for the app underneath (used to pass recorded touches through). */
    private val dispatch: suspend (Path, Long) -> Boolean,
    /** Recording started or stopped (the service shows a red edge glow while it runs). */
    private val onRecordingChanged: (Boolean) -> Unit,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private var owner: OverlayLifecycleOwner? = null
    private val jobs = mutableListOf<Job>()

    // Windows
    private var bar: ComposeView? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var band: SwipeBandView? = null
    private var bandParams: WindowManager.LayoutParams? = null
    private val markers = mutableListOf<Marker>()
    private var hud: ComposeView? = null
    private var capture: View? = null
    private var captureParams: WindowManager.LayoutParams? = null
    private var aim: View? = null
    private var panel: ComposeView? = null

    // UI state read by the composables
    private var collapsed by mutableStateOf(false)
    private var markersVisible by mutableStateOf(true)
    private var recording by mutableStateOf(false)
    private var paused by mutableStateOf(false)
    private var recElapsed by mutableLongStateOf(0L)
    private var recSteps by mutableStateOf(0)
    private var editor by mutableStateOf<EditorState?>(null)
    private var hint by mutableStateOf<String?>(null)
    private var naming by mutableStateOf<Pair<String, String>?>(null)  // title, initial name

    private var running = false
    private var recClock: PausableClock? = null
    private var recStart = 0L
    private val samples = mutableListOf<TouchSample>()
    private var recTicker: Job? = null

    private class Marker(val view: MarkerView, val params: WindowManager.LayoutParams, val index: Int, val isEnd: Boolean)

    fun screenSize(): Point =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            @Suppress("DEPRECATION")
            Point().also { wm.defaultDisplay.getRealSize(it) }
        }

    private fun baseParams(width: Int, height: Int, x: Int, y: Int, touchable: Boolean = true, focusable: Boolean = false) = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (focusable) 0 else WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
        if (focusable) softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun compose(content: @Composable () -> Unit): ComposeView {
        val o = owner ?: OverlayLifecycleOwner().also { it.start(); owner = it }
        return ComposeView(service).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setViewTreeViewModelStoreOwner(o)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { CadenceTheme { content() } }
        }
    }

    // ---- show / hide -------------------------------------------------------------------

    fun show() {
        if (bar != null) return
        ensureSinglePoint()

        val s = screenSize()
        val params = baseParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, s.x - dp(76), dp(140))
        val view = compose {
            val cfg by config.config.collectAsState()
            val status by LiveState.status.collectAsState()
            val stats by LiveState.stats.collectAsState()
            ControlBar(
                BarState(
                    status = status,
                    clicks = stats.clicks,
                    sequence = cfg.mode == Mode.Sequence,
                    steps = cfg.targets.size,
                    collapsed = collapsed,
                    markersVisible = markersVisible,
                    recording = recording,
                ),
                BarActions(
                    onToggle = { haptic(); onToggle() },
                    onRecord = { if (recording) stopRecording() else startRecording() },
                    onAddTap = { addStep(ActionType.Tap) },
                    onAddSwipe = { addStep(ActionType.Swipe) },
                    onRemove = { removeLastStep() },
                    onSave = { save() },
                    onSettings = { openPanel(0) },
                    onToggleMarkers = { markersVisible = !markersVisible; applyMarkerVisibility() },
                    onClose = onClose,
                    onCollapse = { collapsed = !collapsed },
                    onDrag = { dx, dy -> moveBar(dx, dy) },
                    onDragEnd = { snapBar() },
                ),
            )
        }
        // Swipe bands sit under the markers; nothing on that layer takes touches.
        val bp = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0, 0, touchable = false)
        val bv = SwipeBandView(service)
        wm.addView(bv, bp)
        band = bv
        bandParams = bp

        wm.addView(view, params)
        bar = view
        barParams = params
        rebuildMarkers(config.config.value)

        // Rebuild markers whenever what they show changes (mode, steps, positions, NEW marks).
        jobs += scope.launch {
            config.config
                .map { c -> c.mode to activeTargets(c) }
                .distinctUntilChanged()
                .combine(LiveState.newIds) { shape, ids -> shape to ids }
                .distinctUntilChanged()
                .collect {
                    ensureSinglePoint()
                    if (!recording) rebuildMarkers(config.config.value)
                }
        }
        jobs += scope.launch {
            LiveState.fired.collect { i -> markers.firstOrNull { it.index == i && !it.isEnd }?.view?.flash() }
        }
        LiveState.overlayShown.value = true
    }

    fun hide() {
        if (recording) stopRecording()
        closePanel()
        removeAim()
        jobs.forEach { it.cancel() }
        jobs.clear()
        markers.forEach { runCatching { wm.removeView(it.view) } }
        markers.clear()
        listOf<View?>(band, bar, hud).forEach { v -> v?.let { runCatching { wm.removeView(it) } } }
        band = null
        bar = null
        hud = null
        owner?.stop()
        owner = null
        LiveState.overlayShown.value = false
    }

    /** While running, markers must let the injected taps fall through to the app below. */
    fun setRunning(isRunning: Boolean) {
        running = isRunning
        if (isRunning) closePanel()
        markers.forEach { it.view.running = isRunning }
        applyMarkerVisibility()
    }

    private fun applyMarkerVisibility() {
        val visible = markersVisible && !recording
        val touchable = visible && !running
        markers.forEach { m ->
            m.view.visibility = if (visible) View.VISIBLE else View.GONE
            m.params.flags = if (touchable) m.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else m.params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            runCatching { wm.updateViewLayout(m.view, m.params) }
        }
        band?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    // ---- steps ---------------------------------------------------------------------------

    /** Single mode always has one point to aim; sequences may start empty (add or record). */
    private fun ensureSinglePoint() {
        val c = config.config.value
        if (c.mode == Mode.Single && c.singleTarget == null) {
            val s = screenSize()
            config.update { it.copy(singleTarget = it.targets.firstOrNull()?.copy(id = newId()) ?: Target(s.x / 2f, s.y / 2f)) }
        }
    }

    private fun addStep(action: ActionType) {
        val s = screenSize()
        val before = config.config.value
        val n = before.targets.size
        val off = dp(36) * (n % 5)
        val x = s.x / 2f - dp(72) + off
        val y = s.y / 2f - dp(72) + off
        val target = if (action == ActionType.Swipe) Target(x, y, action = ActionType.Swipe, endX = x, endY = y - dp(180), durationMs = 300)
        else Target(x, y)
        // Steps added to a saved sequence are marked new until it is saved or left.
        if (before.savedId != null) LiveState.newIds.value = LiveState.newIds.value + target.id
        config.update { it.copy(mode = Mode.Sequence, targets = it.targets + target) }
        haptic()
    }

    private fun removeLastStep() {
        val last = config.config.value.targets.lastOrNull() ?: return
        config.update { c -> c.copy(targets = c.targets.dropLast(1)) }
        LiveState.newIds.value = LiveState.newIds.value - last.id
    }

    // ---- bar position --------------------------------------------------------------------

    private fun moveBar(dx: Float, dy: Float) {
        val p = barParams ?: return
        val v = bar ?: return
        p.x = (p.x + dx).roundToInt()
        p.y = (p.y + dy).roundToInt().coerceIn(0, (screenSize().y - v.height).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(v, p) }
    }

    /** Snap the bar to whichever side of the screen it's closer to. */
    private fun snapBar() {
        val p = barParams ?: return
        val v = bar ?: return
        val s = screenSize()
        val target = if (p.x + v.width / 2 < s.x / 2) 0 else s.x - v.width
        ValueAnimator.ofInt(p.x, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                p.x = it.animatedValue as Int
                runCatching { wm.updateViewLayout(v, p) }
            }
            start()
        }
    }

    private fun raiseBar() {
        val b = bar ?: return
        val p = barParams ?: return
        runCatching { wm.removeView(b); wm.addView(b, p) }
    }

    // ---- markers -------------------------------------------------------------------------

    private fun rebuildMarkers(cfg: ClickConfig) {
        markers.forEach { runCatching { wm.removeView(it.view) } }
        markers.clear()
        val size = dp(56)
        val half = size / 2
        val numbered = cfg.mode == Mode.Sequence
        val fresh = LiveState.newIds.value
        val bands = mutableListOf<SwipeBandView.Band>()
        activeTargets(cfg).forEachIndexed { i, t ->
            val isNew = t.id in fresh
            addMarker(i, false, t.x, t.y, if (numbered) "${i + 1}" else "", size, half, isNew)
            if (t.action == ActionType.Swipe) {
                addMarker(i, true, t.endX, t.endY, if (numbered) "${i + 1}" else "", size, half, isNew)
                bands += SwipeBandView.Band(i, t.x, t.y, t.endX, t.endY, isNew)
            }
        }
        band?.setBands(bands)
        raiseBar()
        hud?.let { h -> (h.layoutParams as? WindowManager.LayoutParams)?.let { p -> runCatching { wm.removeView(h); wm.addView(h, p) } } }
        if (running) markers.forEach { it.view.running = true }
        applyMarkerVisibility()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addMarker(index: Int, isEnd: Boolean, cx: Float, cy: Float, label: String, size: Int, half: Int, isNew: Boolean) {
        val params = baseParams(size, size, (cx - half).roundToInt(), (cy - half).roundToInt())
        val view = MarkerView(service, label, isEnd, isNew)
        var downX = 0f
        var downY = 0f
        var downAt = 0L
        var startX = 0
        var startY = 0
        var dragged = false
        val slop = dp(8)
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; downAt = e.eventTime; startX = params.x; startY = params.y
                    dragged = false
                    (v as MarkerView).lifted = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop) dragged = true
                    if (dragged) {
                        params.x = startX + (e.rawX - downX).roundToInt()
                        params.y = startY + (e.rawY - downY).roundToInt()
                        runCatching { wm.updateViewLayout(v, params) }
                        band?.move(index, isEnd, params.x + half.toFloat(), params.y + half.toFloat())
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    (v as MarkerView).lifted = false
                    if (!dragged && e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - downAt < 400) {
                        // A tap on a marker opens the editor on that step.
                        openPanel(index)
                    } else {
                        commitPosition(index, isEnd, params.x + half.toFloat(), params.y + half.toFloat())
                        haptic(v)
                    }
                    true
                }
                else -> false
            }
        }
        wm.addView(view, params)
        markers += Marker(view, params, index, isEnd)
    }

    private fun commitPosition(index: Int, isEnd: Boolean, x: Float, y: Float) {
        config.update { c ->
            val t = c.activeTargets.getOrNull(index) ?: return@update c
            val moved = if (isEnd) t.copy(endX = x, endY = y)
            // Move the swipe end with the start so the swipe keeps its shape.
            else t.copy(x = x, y = y, endX = t.endX + (x - t.x), endY = t.endY + (y - t.y))
            c.withActiveTarget(index, moved)
        }
    }

    // ---- recording -----------------------------------------------------------------------

    /** Home's "Record on screen": show the floating controls and start recording at once. */
    fun showAndRecord() {
        show()
        startRecording()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun startRecording() {
        if (recording || running) return
        closePanel()
        recording = true
        paused = false
        samples.clear()
        recSteps = 0
        val clock = PausableClock { SystemClock.uptimeMillis() }
        recClock = clock
        recStart = clock.toActive(SystemClock.uptimeMillis())
        recElapsed = 0
        applyMarkerVisibility()
        onRecordingChanged(true)

        // Full-screen layer that sees every touch, then passes it on to the app below.
        val cp = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0, 0)
        val layer = View(service)
        layer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val points = ArrayList<PointF>()
        var downAt = 0L
        var busy = false
        layer.setOnTouchListener { _, e ->
            if (busy || paused) return@setOnTouchListener true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    points.clear(); points += PointF(e.rawX, e.rawY); downAt = e.eventTime
                }
                MotionEvent.ACTION_MOVE -> if (points.size < 400) points += PointF(e.rawX, e.rawY)
                MotionEvent.ACTION_UP -> {
                    points += PointF(e.rawX, e.rawY)
                    val first = points.first()
                    val last = points.last()
                    val sample = TouchSample(first.x, first.y, last.x, last.y, clock.toActive(downAt), clock.toActive(e.eventTime))
                    samples += sample
                    recSteps = samples.size
                    val pressed = (e.eventTime - downAt).coerceIn(1, 60_000)
                    val path = Path().apply {
                        moveTo(first.x, first.y)
                        if (dev.cadence.clicker.engine.classify(sample).action == ActionType.Swipe) points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    // Step aside while the touch is replayed, so it lands on the app underneath.
                    busy = true
                    setCaptureTouchable(false)
                    scope.launch {
                        dispatch(path, pressed)
                        busy = false
                        if (recording && !paused) setCaptureTouchable(true)
                    }
                }
                MotionEvent.ACTION_CANCEL -> points.clear()
            }
            true
        }
        wm.addView(layer, cp)
        capture = layer
        captureParams = cp

        // HUD above everything, near the top.
        val hp = baseParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, dp(44)).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        val h = compose {
            RecordingHud(
                elapsedMs = recElapsed, steps = recSteps, paused = paused,
                onPause = { togglePause() }, onStop = { stopRecording() },
            )
        }
        wm.addView(h, hp)
        hud = h
        raiseBar()
        recTicker = scope.launch {
            while (isActive && recording) {
                recElapsed = clock.elapsed(recStart)
                delay(250)
            }
        }
        hint = null
        Toast.makeText(service, "Recording. Use the app as normal, then press Stop.", Toast.LENGTH_SHORT).show()
    }

    private fun setCaptureTouchable(on: Boolean) {
        val v = capture ?: return
        val p = captureParams ?: return
        p.flags = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun togglePause() {
        val clock = recClock ?: return
        paused = !paused
        if (paused) clock.pause() else clock.resume()
        setCaptureTouchable(!paused)
    }

    private fun stopRecording() {
        if (!recording) return
        recording = false
        paused = false
        recTicker?.cancel()
        capture?.let { runCatching { wm.removeView(it) } }
        capture = null
        hud?.let { runCatching { wm.removeView(it) } }
        hud = null
        onRecordingChanged(false)

        val recorded = Recording.toTargets(samples)
        samples.clear()
        if (recorded.isNotEmpty()) {
            val hadSteps = config.config.value.targets.isNotEmpty()
            if (hadSteps) LiveState.newIds.value = LiveState.newIds.value + recorded.map { it.id }
            config.update { it.copy(mode = Mode.Sequence, targets = it.targets + recorded) }
            Toast.makeText(service, "Added ${recorded.size} ${if (recorded.size == 1) "step" else "steps"}.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(service, "Nothing recorded.", Toast.LENGTH_SHORT).show()
        }
        rebuildMarkers(config.config.value)
    }

    // ---- editor panel --------------------------------------------------------------------

    private fun openPanel(selected: Int) {
        if (running || recording) return
        val c = config.config.value
        if (c.activeTargets.isEmpty()) {
            Toast.makeText(service, "Add or record a step first.", Toast.LENGTH_SHORT).show()
            return
        }
        editor = openEditor(c, selected)
        showPanelWindow()
    }

    private fun showPanelWindow() {
        if (panel != null) return
        val p = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0, 0, focusable = true)
        val v = compose {
            val newIds by LiveState.newIds.collectAsState()
            Box(
                Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color(0x8C05040A))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { },
                contentAlignment = Alignment.BottomCenter,
            ) {
                val ed = editor
                val name = naming
                if (name != null) {
                    SaveNameDialog(name.first, name.second, onSave = { finishSave(it) }, onCancel = { naming = null; closePanel() })
                } else if (ed != null) {
                    SequenceEditor(
                        state = ed,
                        newIds = newIds,
                        onEvent = { e -> editor = editor?.reduce(e) },
                        onReaim = { startAim() },
                        onCancel = { closePanel() },
                        onDone = { applyEditor() },
                    )
                }
            }
        }
        wm.addView(v, p)
        panel = v
    }

    private fun applyEditor() {
        val ed = editor ?: return
        if (ed.changed) {
            config.update { live ->
                // Take the edited steps and settings; keep anything the panel doesn't touch.
                ed.current.copy(sequenceName = live.sequenceName, savedId = live.savedId, clickerName = live.clickerName, clickerSavedId = live.clickerSavedId)
            }
        }
        closePanel()
    }

    private fun closePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        editor = null
        naming = null
    }

    // ---- re-aim --------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private fun startAim() {
        val ed = editor ?: return
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
        val p = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, 0, 0)
        val layer = AimView(service, "${ed.selected + 1}")
        layer.setOnTouchListener { v, e ->
            (v as AimView).point(e.rawX, e.rawY)
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                editor = editor?.reduce(EditorEvent.Place(e.rawX, e.rawY))
                removeAim()
                haptic(v)
                showPanelWindow()
            }
            true
        }
        wm.addView(layer, p)
        aim = layer
        val hp = baseParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, dp(44)).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        val h = compose {
            HintPill(
                if (ed.single) "Tap where the point should go" else "Tap where step ${ed.selected + 1} should go",
                accent = C.Violet300, action = "Cancel",
                onAction = { removeAim(); showPanelWindow() },
            )
        }
        wm.addView(h, hp)
        hud = h
    }

    private fun removeAim() {
        aim?.let { runCatching { wm.removeView(it) } }
        aim = null
        if (!recording) {
            hud?.let { runCatching { wm.removeView(it) } }
            hud = null
        }
    }

    // ---- save ----------------------------------------------------------------------------

    private fun save() {
        val c = config.config.value
        if (c.mode == Mode.Sequence) {
            if (c.targets.isEmpty()) {
                Toast.makeText(service, "Nothing to save yet.", Toast.LENGTH_SHORT).show()
                return
            }
            if (c.savedId != null) {
                val s = Sequences.get(service).save()
                Toast.makeText(service, "Saved “${s.name}”.", Toast.LENGTH_SHORT).show()
            } else {
                naming = "Save sequence" to c.sequenceName
                showPanelWindow()
            }
        } else {
            if (c.clickerSavedId != null) {
                val s = Clickers.get(service).save()
                Toast.makeText(service, "Saved “${s.name}”.", Toast.LENGTH_SHORT).show()
            } else {
                naming = "Save clicker" to c.clickerName
                showPanelWindow()
            }
        }
    }

    private fun finishSave(name: String) {
        val c = config.config.value
        val saved = if (c.mode == Mode.Sequence) Sequences.get(service).saveAs(name).name else Clickers.get(service).saveAs(name).name
        naming = null
        closePanel()
        Toast.makeText(service, "Saved “$saved” to Presets.", Toast.LENGTH_SHORT).show()
    }

    private fun haptic(v: View? = bar) {
        v?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }

    val isRecording: Boolean get() = recording
}

/** Numbered crosshair circle. Ember flash when its target fires; ember ring when newly added. */
class MarkerView(context: Context, private val label: String, private val isEnd: Boolean, private val isNew: Boolean = false) : View(context) {
    private val d = resources.displayMetrics.density
    private val violet = Color.parseColor("#7B5CF0")
    private val lavender = Color.parseColor("#ADA0F5")
    private val ember = Color.parseColor("#FF8A36")
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5F4F4")
        textAlign = Paint.Align.CENTER
        textSize = 13 * d
        typeface = runCatching { ResourcesCompat.getFont(context, R.font.firacode_500) }.getOrNull() ?: Typeface.MONOSPACE
    }
    private var heat = 0f
    private var animator: ValueAnimator? = null

    var running = false
        set(value) { field = value; invalidate() }
    var lifted = false
        set(value) { field = value; invalidate() }

    init {
        contentDescription = when {
            label.isEmpty() -> "Target"
            isEnd -> "Step $label swipe end"
            else -> "Step $label, tap to edit, drag to move"
        } + if (isNew) ", new" else ""
    }

    fun flash() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 260
            addUpdateListener { heat = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
        return Color.argb(255, ch(16), ch(8), ch(0))
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = width / 2f - 3 * d
        val base = if (isNew) ember else if (isEnd) lavender else violet
        val ring = mix(base, ember, heat)
        val scale = if (lifted) 1.08f else 1f

        // Glass disc
        fill.color = Color.parseColor("#120F17")
        fill.alpha = if (running) 120 else 190
        canvas.drawCircle(cx, cy, r * 0.74f * scale, fill)
        // Halo
        fill.color = ring
        fill.alpha = (if (running) 30 else 46) + (heat * 120).toInt()
        canvas.drawCircle(cx, cy, r * scale, fill)
        // Ring
        stroke.color = ring
        stroke.alpha = if (running) 170 else 255
        stroke.strokeWidth = 2 * d
        stroke.pathEffect = if (isEnd) android.graphics.DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f) else null
        canvas.drawCircle(cx, cy, r * 0.74f * scale, stroke)
        stroke.pathEffect = null
        // Crosshair ticks outside the disc
        stroke.strokeWidth = 1.5f * d
        val inner = r * 0.78f
        val outer = r * 0.98f
        canvas.drawLine(cx - outer, cy, cx - inner, cy, stroke)
        canvas.drawLine(cx + inner, cy, cx + outer, cy, stroke)
        canvas.drawLine(cx, cy - outer, cx, cy - inner, stroke)
        canvas.drawLine(cx, cy + inner, cx, cy + outer, stroke)
        // New-step badge
        if (isNew && !isEnd) {
            fill.color = ember
            fill.alpha = 255
            canvas.drawCircle(cx + r * 0.62f, cy - r * 0.62f, 4.5f * d, fill)
        }
        // Center
        if (label.isEmpty()) {
            fill.color = Color.parseColor("#F5F4F4")
            fill.alpha = 255
            canvas.drawCircle(cx, cy, 2.5f * d, fill)
        } else {
            text.alpha = if (isEnd) 170 else 255
            canvas.drawText(label, cx, cy - (text.descent() + text.ascent()) / 2, text)
        }
    }
}

/** Draws a translucent band from each swipe's start to its end, under the markers. */
class SwipeBandView(context: Context) : View(context) {
    data class Band(val index: Int, var sx: Float, var sy: Float, var ex: Float, var ey: Float, val isNew: Boolean)

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 30 * d
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.5f * d
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private var bands: List<Band> = emptyList()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun setBands(list: List<Band>) { bands = list; invalidate() }

    /** Follow a marker while it's being dragged. */
    fun move(index: Int, isEnd: Boolean, x: Float, y: Float) {
        val b = bands.firstOrNull { it.index == index } ?: return
        if (isEnd) { b.ex = x; b.ey = y } else { b.ex += x - b.sx; b.ey += y - b.sy; b.sx = x; b.sy = y }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        bands.forEach { b ->
            val c = if (b.isNew) Color.parseColor("#FF8A36") else Color.parseColor("#7B5CF0")
            paint.color = c
            paint.alpha = 46
            canvas.drawLine(b.sx, b.sy, b.ex, b.ey, paint)
            edge.color = c
            edge.alpha = 150
            canvas.drawLine(b.sx, b.sy, b.ex, b.ey, edge)
        }
    }
}

/** Full-screen layer for re-aiming a step: a crosshair follows your finger. */
class AimView(context: Context, private val label: String) : View(context) {
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ADA0F5"); alpha = 140; strokeWidth = 1 * d }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#ADA0F5"); strokeWidth = 2 * d }
    private var x = -1f
    private var y = -1f

    init { contentDescription = "Tap where step $label should go" }

    fun point(px: Float, py: Float) { x = px; y = py; invalidate() }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb(70, 11, 9, 16))
        if (x < 0) return
        canvas.drawLine(0f, y, width.toFloat(), y, line)
        canvas.drawLine(x, 0f, x, height.toFloat(), line)
        canvas.drawCircle(x, y, 18 * d, ring)
    }
}

/** Lifecycle plumbing so a ComposeView can live in a service window. */
class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
