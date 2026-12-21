package dev.cadence.clicker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Minimal line icons drawn on a 24-unit grid, 1.75 stroke. No icon font needed. */
enum class Glyph { Play, Stop, Plus, Minus, ChevronDown, ChevronUp, Close, Home, Stack, Shield, Grip, Trash, Check, Bolt, Battery, Volume, Copy, Save, Library, FilePlus, Sparkle, Crosshair, ListNumbered, Search, Upload, Download, Record, Swipe, Settings, Eye, EyeOff, Undo, Pause, Tap, ArrowLeft, ArrowRight, Hold }

@Composable
fun Icon(glyph: Glyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val s = Stroke(width = 1.75f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(vararg pts: Float, close: Boolean = false) = Path().apply {
            moveTo(pts[0] * u, pts[1] * u)
            var i = 2
            while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
            if (close) close()
        }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), s.width, StrokeCap.Round)
        when (glyph) {
            Glyph.Play -> drawPath(p(8f, 5.5f, 18.5f, 12f, 8f, 18.5f, close = true), tint)
            Glyph.Stop -> drawRoundRect(tint, Offset(6.5f * u, 6.5f * u), Size(11f * u, 11f * u), CornerRadius(2.5f * u))
            Glyph.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            Glyph.Minus -> line(5f, 12f, 19f, 12f)
            Glyph.ChevronDown -> drawPath(p(6f, 9f, 12f, 15f, 18f, 9f), tint, style = s)
            Glyph.ChevronUp -> drawPath(p(6f, 15f, 12f, 9f, 18f, 15f), tint, style = s)
            Glyph.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            Glyph.Home -> {
                drawCircle(tint, 7.5f * u, Offset(12f * u, 12f * u), style = s)
                drawCircle(tint, 2.2f * u, Offset(12f * u, 12f * u))
            }
            Glyph.Stack -> {
                drawPath(p(12f, 4f, 20f, 8.5f, 12f, 13f, 4f, 8.5f, close = true), tint, style = s)
                drawPath(p(4f, 12.5f, 12f, 17f, 20f, 12.5f), tint, style = s)
                drawPath(p(4f, 16f, 12f, 20.5f, 20f, 16f), tint, style = s)
            }
            Glyph.Shield -> {
                drawPath(p(12f, 3.5f, 19f, 6.5f, 19f, 12f, 12f, 20.5f, 5f, 12f, 5f, 6.5f, close = true), tint, style = s)
                drawPath(p(9f, 12f, 11.2f, 14.2f, 15.2f, 10f), tint, style = s)
            }
            Glyph.Grip -> listOf(9f, 15f).forEach { x -> listOf(7f, 12f, 17f).forEach { y -> drawCircle(tint, 1.4f * u, Offset(x * u, y * u)) } }
            Glyph.Trash -> {
                line(5f, 7f, 19f, 7f)
                drawPath(p(7f, 7f, 8f, 19.5f, 16f, 19.5f, 17f, 7f), tint, style = s)
                drawPath(p(9.5f, 7f, 10f, 4.5f, 14f, 4.5f, 14.5f, 7f), tint, style = s)
            }
            Glyph.Check -> drawPath(p(5.5f, 12.5f, 10f, 17f, 18.5f, 7.5f), tint, style = s)
            Glyph.Bolt -> drawPath(p(13f, 3.5f, 6f, 13.5f, 11.5f, 13.5f, 10.5f, 20.5f, 18f, 10f, 12.5f, 10f, close = true), tint, style = s)
            Glyph.Battery -> {
                drawRoundRect(tint, Offset(3.5f * u, 7.5f * u), Size(15f * u, 9f * u), CornerRadius(2f * u), style = s)
                line(21f, 10.5f, 21f, 13.5f)
                drawRoundRect(tint, Offset(6f * u, 10f * u), Size(7f * u, 4f * u), CornerRadius(0.8f * u))
            }
            Glyph.Copy -> {
                drawRoundRect(tint, Offset(8.5f * u, 8.5f * u), Size(11f * u, 11f * u), CornerRadius(2f * u), style = s)
                drawPath(p(15.5f, 8.5f, 15.5f, 5.5f, 4.5f, 5.5f, 4.5f, 15.5f, 8.5f, 15.5f), tint, style = s)
            }
            Glyph.Save -> {
                drawPath(p(5f, 4.5f, 16f, 4.5f, 19.5f, 8f, 19.5f, 19.5f, 5f, 19.5f, close = true), tint, style = s)
                drawPath(p(8f, 4.5f, 8f, 9f, 15f, 9f, 15f, 4.5f), tint, style = s)
                drawRoundRect(tint, Offset(8f * u, 13f * u), Size(8.5f * u, 6.5f * u), CornerRadius(1f * u), style = s)
            }
            Glyph.Crosshair -> {
                drawCircle(tint, 7f * u, Offset(12f * u, 12f * u), style = s)
                drawCircle(tint, 1.6f * u, Offset(12f * u, 12f * u))
                line(12f, 2.5f, 12f, 5.5f); line(12f, 18.5f, 12f, 21.5f); line(2.5f, 12f, 5.5f, 12f); line(18.5f, 12f, 21.5f, 12f)
            }
            Glyph.ListNumbered -> {
                line(10f, 6f, 20f, 6f); line(10f, 12f, 20f, 12f); line(10f, 18f, 20f, 18f)
                listOf(6f, 12f, 18f).forEach { y -> drawCircle(tint, 1.5f * u, Offset(5f * u, y * u)) }
            }
            Glyph.Upload -> {
                drawPath(p(4.5f, 14.5f, 4.5f, 19.5f, 19.5f, 19.5f, 19.5f, 14.5f), tint, style = s)
                line(12f, 15f, 12f, 4.5f); line(7.5f, 9f, 12f, 4.5f); line(16.5f, 9f, 12f, 4.5f)
            }
            Glyph.Download -> {
                drawPath(p(4.5f, 14.5f, 4.5f, 19.5f, 19.5f, 19.5f, 19.5f, 14.5f), tint, style = s)
                line(12f, 4.5f, 12f, 15f); line(7.5f, 10.5f, 12f, 15f); line(16.5f, 10.5f, 12f, 15f)
            }
            Glyph.Search -> {
                drawCircle(tint, 6f * u, Offset(10.5f * u, 10.5f * u), style = s)
                line(15f, 15f, 20f, 20f)
            }
            Glyph.Library -> {
                line(5f, 5f, 5f, 19f); line(9f, 5f, 9f, 19f)
                drawPath(p(12.5f, 6f, 15.5f, 5.2f, 19.5f, 18.6f, 16.5f, 19.4f, close = true), tint, style = s)
            }
            Glyph.FilePlus -> {
                drawPath(p(6f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 6f, 20.5f, close = true), tint, style = s)
                line(12.25f, 10.5f, 12.25f, 16.5f); line(9.25f, 13.5f, 15.25f, 13.5f)
            }
            Glyph.Sparkle -> drawPath(p(12f, 3.5f, 13.8f, 10.2f, 20.5f, 12f, 13.8f, 13.8f, 12f, 20.5f, 10.2f, 13.8f, 3.5f, 12f, 10.2f, 10.2f, close = true), tint)
            Glyph.Record -> {
                drawCircle(tint, 8f * u, Offset(12f * u, 12f * u), style = s)
                drawCircle(tint, 4f * u, Offset(12f * u, 12f * u))
            }
            Glyph.Swipe -> {
                drawCircle(tint, 2.2f * u, Offset(6f * u, 12f * u))
                line(9.5f, 12f, 19f, 12f); line(15.5f, 8.5f, 19f, 12f); line(15.5f, 15.5f, 19f, 12f)
            }
            Glyph.Tap -> {
                drawCircle(tint, 7.5f * u, Offset(12f * u, 12f * u), style = s)
                line(12f, 9f, 12f, 15f); line(9f, 12f, 15f, 12f)
            }
            Glyph.Hold -> {
                drawCircle(tint, 7.5f * u, Offset(12f * u, 12f * u), style = s)
                line(12f, 12f, 12f, 7.5f); line(12f, 12f, 15.5f, 13.5f)
            }
            Glyph.Settings -> {
                drawCircle(tint, 3f * u, Offset(12f * u, 12f * u), style = s)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val c = kotlin.math.cos(a).toFloat(); val sn = kotlin.math.sin(a).toFloat()
                    line(12f + c * 6f, 12f + sn * 6f, 12f + c * 8.5f, 12f + sn * 8.5f)
                }
                drawCircle(tint, 6f * u, Offset(12f * u, 12f * u), style = s)
            }
            Glyph.Eye -> {
                drawPath(p(3f, 12f, 7.5f, 6.8f, 12f, 5.5f, 16.5f, 6.8f, 21f, 12f, 16.5f, 17.2f, 12f, 18.5f, 7.5f, 17.2f, close = true), tint, style = s)
                drawCircle(tint, 2.6f * u, Offset(12f * u, 12f * u), style = s)
            }
            Glyph.EyeOff -> {
                drawPath(p(3f, 12f, 7.5f, 6.8f, 12f, 5.5f, 16.5f, 6.8f, 21f, 12f, 16.5f, 17.2f, 12f, 18.5f, 7.5f, 17.2f, close = true), tint, style = s)
                line(4.5f, 4.5f, 19.5f, 19.5f)
            }
            Glyph.Undo -> {
                drawPath(p(9f, 5.5f, 4.5f, 10f, 9f, 14.5f), tint, style = s)
                drawPath(p(4.5f, 10f, 14.5f, 10f, 18f, 11.5f, 19.5f, 14.5f, 18f, 17.5f, 14.5f, 19f, 9.5f, 19f), tint, style = s)
            }
            Glyph.Pause -> {
                drawRoundRect(tint, Offset(7f * u, 6f * u), Size(3.5f * u, 12f * u), CornerRadius(1f * u))
                drawRoundRect(tint, Offset(13.5f * u, 6f * u), Size(3.5f * u, 12f * u), CornerRadius(1f * u))
            }
            Glyph.ArrowLeft -> { line(19f, 12f, 5f, 12f); line(10.5f, 6.5f, 5f, 12f); line(10.5f, 17.5f, 5f, 12f) }
            Glyph.ArrowRight -> { line(5f, 12f, 19f, 12f); line(13.5f, 6.5f, 19f, 12f); line(13.5f, 17.5f, 19f, 12f) }
            Glyph.Volume -> {
                drawPath(p(4f, 9.5f, 8f, 9.5f, 12.5f, 5.5f, 12.5f, 18.5f, 8f, 14.5f, 4f, 14.5f, close = true), tint, style = s)
                line(16f, 12f, 20f, 12f)
            }
        }
    }
}

