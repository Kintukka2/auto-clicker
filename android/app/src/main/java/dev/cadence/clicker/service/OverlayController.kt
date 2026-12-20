package dev.cadence.clicker.service

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.cadence.clicker.data.ConfigRepository
import dev.cadence.clicker.data.LiveState
import dev.cadence.clicker.engine.activeTargets
import dev.cadence.clicker.model.ActionType
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.Target
import dev.cadence.clicker.ui.overlay.ControlBar
import dev.cadence.clicker.ui.theme.CadenceTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Owns the floating control bar and the target marker windows. */
class OverlayController(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    private val config: ConfigRepository,
    private val onToggle: () -> Unit,
    private val onClose: () -> Unit,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).roundToInt()

    private var bar: ComposeView? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var owner: OverlayLifecycleOwner? = null
    private val markers = mutableListOf<Marker>()
    private val jobs = mutableListOf<Job>()
    private var running = false
    private var collapsed by mutableStateOf(false)

    private class Marker(val view: MarkerView, val params: WindowManager.LayoutParams, val index: Int, val isEnd: Boolean)

    fun screenSize(): Point =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            @Suppress("DEPRECATION")
            Point().also { wm.defaultDisplay.getRealSize(it) }
        }

    private fun baseParams(width: Int, height: Int, x: Int, y: Int) = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    fun show() {
        if (bar != null) return
        ensureTargets()

        val lifecycleOwner = OverlayLifecycleOwner().also { it.start(); owner = it }
        val params = baseParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, dp(16), dp(120))
        val view = ComposeView(service).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val cfg by config.config.collectAsState()
                val status by LiveState.status.collectAsState()
                val stats by LiveState.stats.collectAsState()
                CadenceTheme {
                    ControlBar(
                        status = status,
                        clicks = stats.clicks,
                        sequence = cfg.mode == Mode.Sequence,
                        targetCount = cfg.targets.size,
                        collapsed = collapsed,
                        onToggle = { haptic(this); onToggle() },
                        onAdd = { addTarget() },
                        onRemove = { removeLastTarget() },
                        onCollapse = { collapsed = !collapsed },
                        onClose = onClose,
                        onDrag = { dx, dy -> moveBar(dx, dy) },
                    )
                }
            }
        }
        wm.addView(view, params)
        bar = view
        barParams = params
        rebuildMarkers(config.config.value)

        // Rebuild markers when the set of visible targets changes shape (count, mode, actions)
        // or when steps gain/lose their "new" mark.
        jobs += scope.launch {
            config.config
                .map { c -> Triple(c.mode, activeTargets(c).map { it.action }, activeTargets(c).map { it.id }) }
                .distinctUntilChanged()
                .combine(LiveState.newIds) { shape, ids -> shape to ids }
                .distinctUntilChanged()
                .collect {
                    // Switching mode may leave the new mode without a point yet.
                    ensureTargets()
                    rebuildMarkers(config.config.value)
                }
        }
        jobs += scope.launch {
            LiveState.fired.collect { i -> markers.firstOrNull { it.index == i && !it.isEnd }?.view?.flash() }
        }
        LiveState.overlayShown.value = true
    }

    fun hide() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        markers.forEach { runCatching { wm.removeView(it.view) } }
        markers.clear()
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        owner?.stop()
        owner = null
        LiveState.overlayShown.value = false
    }

    /** While running, markers must let the injected taps fall through to the app below. */
    fun setRunning(isRunning: Boolean) {
        running = isRunning
        markers.forEach { m ->
            m.params.flags = if (isRunning) {
                m.params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                m.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            m.view.running = isRunning
            runCatching { wm.updateViewLayout(m.view, m.params) }
        }
    }

    private fun ensureTargets() {
        val c = config.config.value
        val s = screenSize()
        if (c.mode == Mode.Single && c.singleTarget == null) {
            config.update { it.copy(singleTarget = it.targets.firstOrNull()?.copy(id = dev.cadence.clicker.model.newId()) ?: Target(s.x / 2f, s.y / 2f)) }
        } else if (c.mode == Mode.Sequence && c.targets.isEmpty()) {
            config.update { it.copy(targets = listOf(Target(s.x / 2f, s.y / 2f))) }
        }
    }

    private fun addTarget() {
        val s = screenSize()
        val before = config.config.value
        val n = before.targets.size
        val off = dp(40) * (n % 5)
        val target = Target(s.x / 2f - dp(80) + off, s.y / 2f - dp(80) + off)
        // Steps added to a saved sequence are marked new until it is saved or left.
        if (before.savedId != null) LiveState.newIds.value = LiveState.newIds.value + target.id
        // From Single mode, the sequence starts with a copy of the single point.
        config.update {
            val seed = if (it.targets.isEmpty()) listOfNotNull(it.singleTarget?.copy(id = dev.cadence.clicker.model.newId())) else it.targets
            it.copy(mode = Mode.Sequence, targets = seed + target)
        }
        bar?.let { haptic(it) }
    }

    private fun removeLastTarget() {
        val last = config.config.value.targets.lastOrNull()
        config.update { c -> if (c.targets.size <= 1) c else c.copy(targets = c.targets.dropLast(1)) }
        if (last != null && config.config.value.targets.none { it.id == last.id }) {
            LiveState.newIds.value = LiveState.newIds.value - last.id
        }
    }

    private fun moveBar(dx: Float, dy: Float) {
        val p = barParams ?: return
        val v = bar ?: return
        p.x = (p.x + dx).roundToInt()
        p.y = (p.y + dy).roundToInt()
        runCatching { wm.updateViewLayout(v, p) }
    }

    private fun rebuildMarkers(cfg: ClickConfig) {
        markers.forEach { runCatching { wm.removeView(it.view) } }
        markers.clear()
        val size = dp(56)
        val half = size / 2
        val numbered = cfg.mode == Mode.Sequence
        val fresh = LiveState.newIds.value
        activeTargets(cfg).forEachIndexed { i, t ->
            val isNew = t.id in fresh
            addMarker(i, false, t.x, t.y, if (numbered) "${i + 1}" else "", size, half, isNew)
            if (t.action == ActionType.Swipe) {
                addMarker(i, true, t.endX, t.endY, if (numbered) "${i + 1}" else "", size, half, isNew)
            }
        }
        // Keep the bar above the markers.
        bar?.let { b -> barParams?.let { p -> runCatching { wm.removeView(b); wm.addView(b, p) } } }
        if (running) setRunning(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addMarker(index: Int, isEnd: Boolean, cx: Float, cy: Float, label: String, size: Int, half: Int, isNew: Boolean) {
        val params = baseParams(size, size, (cx - half).roundToInt(), (cy - half).roundToInt())
        val view = MarkerView(service, label, isEnd, isNew)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                    (v as MarkerView).lifted = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).roundToInt()
                    params.y = startY + (e.rawY - downY).roundToInt()
                    runCatching { wm.updateViewLayout(v, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    (v as MarkerView).lifted = false
                    val loc = IntArray(2)
                    v.getLocationOnScreen(loc)
                    val centerX = loc[0] + half.toFloat()
                    val centerY = loc[1] + half.toFloat()
                    commitPosition(index, isEnd, centerX, centerY)
                    haptic(v)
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
            val moved = if (isEnd) {
                t.copy(endX = x, endY = y)
            } else {
                // Move the swipe end with the start so the swipe keeps its shape.
                t.copy(x = x, y = y, endX = t.endX + (x - t.x), endY = t.endY + (y - t.y))
            }
            c.withActiveTarget(index, moved)
        }
        // A start-point move shifts the end marker too.
        if (!isEnd) {
            val t = config.config.value.activeTargets.getOrNull(index) ?: return
            markers.firstOrNull { it.index == index && it.isEnd }?.let { m ->
                m.params.x = (t.endX - m.params.width / 2).roundToInt()
                m.params.y = (t.endY - m.params.height / 2).roundToInt()
                runCatching { wm.updateViewLayout(m.view, m.params) }
            }
        }
    }

    private fun haptic(v: View) {
        v.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }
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
        textSize = 12 * d
        typeface = runCatching { ResourcesCompat.getFont(context, R.font.firacode_500) }.getOrNull() ?: Typeface.MONOSPACE
    }
    private var heat = 0f
    private var animator: ValueAnimator? = null

    var running = false
        set(value) { field = value; invalidate() }
    var lifted = false
        set(value) { field = value; invalidate() }

    init {
        contentDescription = (if (label.isEmpty()) "Target" else "Target $label") + if (isNew) ", new" else ""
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

        // Halo
        fill.color = ring
        fill.alpha = (if (running) 40 else 60) + (heat * 120).toInt()
        canvas.drawCircle(cx, cy, r * scale, fill)
        // Ring
        stroke.color = ring
        stroke.alpha = if (running) 170 else 255
        stroke.strokeWidth = 2 * d
        if (isEnd) stroke.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f) else stroke.pathEffect = null
        canvas.drawCircle(cx, cy, r * 0.72f * scale, stroke)
        stroke.pathEffect = null
        // Crosshair ticks
        stroke.strokeWidth = 1.5f * d
        val inner = r * 0.3f
        val outer = r * 0.95f
        canvas.drawLine(cx - outer, cy, cx - inner, cy, stroke)
        canvas.drawLine(cx + inner, cy, cx + outer, cy, stroke)
        canvas.drawLine(cx, cy - outer, cx, cy - inner, stroke)
        canvas.drawLine(cx, cy + inner, cx, cy + outer, stroke)
        // New-step badge
        if (isNew && !isEnd) {
            fill.color = ember
            fill.alpha = 255
            canvas.drawCircle(cx + r * 0.68f, cy - r * 0.68f, 4 * d, fill)
        }
        // Center
        if (label.isEmpty()) {
            fill.color = Color.parseColor("#F5F4F4")
            fill.alpha = 255
            canvas.drawCircle(cx, cy, 2.5f * d, fill)
        } else {
            canvas.drawText(if (isEnd) "→" else label, cx, cy - (text.descent() + text.ascent()) / 2, text)
        }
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
