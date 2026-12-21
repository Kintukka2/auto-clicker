package dev.cadence.clicker.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * A very subtle ember glow around the screen edge while a run is active. It is a
 * full-screen accessibility overlay that can't be touched or focused, so every tap —
 * yours and Cadence's — goes straight through to the app underneath.
 */
class ScreenGlow(private val context: Context, private val color: Int = Color.parseColor("#FF8A36")) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: GlowView? = null

    val isShown: Boolean get() = view != null

    fun show() {
        if (view != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val v = GlowView(context, color)
        runCatching { wm.addView(v, params) }.onSuccess { view = v }
    }

    fun hide() {
        view?.let { v ->
            v.stop()
            runCatching { wm.removeView(v) }
        }
        view = null
    }
}

/** Draws a soft band in [color] on all four edges, breathing slowly. */
class GlowView(context: Context, private val color: Int = Color.parseColor("#FF8A36")) : View(context) {
    private val d = resources.displayMetrics.density
    private val band = 18 * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
        color = this@GlowView.color
    }
    private var level = 0.7f
    private val pulse = ValueAnimator.ofFloat(0.55f, 1f).apply {
        duration = 1800
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { level = it.animatedValue as Float; invalidate() }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val animationsOn = android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) != 0f
        if (animationsOn) pulse.start()
    }

    fun stop() = pulse.cancel()

    private fun edge(x0: Float, y0: Float, x1: Float, y1: Float) =
        LinearGradient(x0, y0, x1, y1, Color.argb((70 * level).toInt(), Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT, Shader.TileMode.CLAMP)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.shader = edge(0f, 0f, 0f, band); canvas.drawRect(0f, 0f, w, band, paint)
        paint.shader = edge(0f, h, 0f, h - band); canvas.drawRect(0f, h - band, w, h, paint)
        paint.shader = edge(0f, 0f, band, 0f); canvas.drawRect(0f, 0f, band, h, paint)
        paint.shader = edge(w, 0f, w - band, 0f); canvas.drawRect(w - band, 0f, w, h, paint)
        line.alpha = (120 * level).toInt()
        val inset = line.strokeWidth / 2
        canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 28 * d, 28 * d, line)
    }
}
