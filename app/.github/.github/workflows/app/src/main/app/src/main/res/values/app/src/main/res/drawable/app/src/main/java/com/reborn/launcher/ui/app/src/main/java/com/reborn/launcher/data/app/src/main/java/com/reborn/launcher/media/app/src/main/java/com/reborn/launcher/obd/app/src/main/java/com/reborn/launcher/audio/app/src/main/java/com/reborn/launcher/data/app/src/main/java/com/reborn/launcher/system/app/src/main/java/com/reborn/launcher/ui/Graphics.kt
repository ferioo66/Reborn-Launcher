package com.reborn.launcher.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.MediaFiles
import com.reborn.launcher.data.NormPoint
import java.io.File
import kotlin.math.roundToInt

private fun fitRect(area: Size, aspect: Float): Rect {
    var width = area.width
    var height = width / aspect
    if (height > area.height) {
        height = area.height
        width = height * aspect
    }
    val left = (area.width - width) / 2f
    val top = (area.height - height) / 2f
    return Rect(left, top, left + width, top + height)
}

private fun decode(file: File) = if (!file.exists()) null else {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1920) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
}

@Composable
fun CarHero(
    settings: LauncherSettings,
    headlightAlpha: Float,
    modifier: Modifier = Modifier,
    onTap: ((NormPoint) -> Unit)? = null
) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val file = MediaFiles.file(context, MediaFiles.CAR)
    val image = remember(file.lastModified()) { decode(file) }
    val aspect = if (image != null) image.width.toFloat() / image.height else 2.4f

    val tapModifier = if (onTap == null) Modifier else Modifier.pointerInput(aspect, onTap) {
        detectTapGestures { position ->
            val r = fitRect(size.toSize(), aspect)
            if (r.contains(position)) {
                onTap(NormPoint((position.x - r.left) / r.width, (position.y - r.top) / r.height))
            }
        }
    }

    Canvas(modifier.then(tapModifier)) {
        val r = fitRect(size, aspect)
        if (image != null) {
            drawImage(
                image = image,
                dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()),
                dstSize = IntSize(r.width.roundToInt(), r.height.roundToInt())
            )
        } else {
            drawSilhouette(r, accent)
        }
        val fallback = image == null
        val left = settings.headlightLeft ?: if (fallback) NormPoint(0.075f, 0.6f) else null
        val right = settings.headlightRight
        listOfNotNull(left, right).forEach { p ->
            drawGlow(Offset(r.left + p.x * r.width, r.top + p.y * r.height), r.width * 0.11f, headlightAlpha)
        }
    }
}

private fun DrawScope.drawGlow(center: Offset, radius: Float, alpha: Float) {
    if (alpha <= 0f || radius <= 0f) return
    val a = alpha.coerceIn(0f, 1f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = a),
                Color(0xFFBFE3FF).copy(alpha = a * 0.45f),
                Color.Transparent
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center,
        blendMode = BlendMode.Plus
    )
}

private fun DrawScope.drawSilhouette(r: Rect, accent: Color) {
    fun x(v: Float) = r.left + v * r.width
    fun y(v: Float) = r.top + v * r.height
    val body = Path().apply {
        moveTo(x(0.04f), y(0.74f))
        quadraticBezierTo(x(0.03f), y(0.56f), x(0.12f), y(0.52f))
        lineTo(x(0.27f), y(0.45f))
        cubicTo(x(0.40f), y(0.20f), x(0.50f), y(0.18f), x(0.62f), y(0.22f))
        quadraticBezierTo(x(0.72f), y(0.28f), x(0.82f), y(0.42f))
        lineTo(x(0.94f), y(0.45f))
        quadraticBezierTo(x(0.98f), y(0.60f), x(0.95f), y(0.74f))
        close()
    }
    drawPath(body, Color(0xFF1B1F29))
    drawPath(body, accent, style = Stroke(r.width * 0.005f, join = StrokeJoin.Round))
    val glass = Path().apply {
        moveTo(x(0.31f), y(0.45f))
        cubicTo(x(0.41f), y(0.26f), x(0.50f), y(0.23f), x(0.61f), y(0.26f))
        lineTo(x(0.75f), y(0.43f))
        close()
    }
    drawPath(glass, Color(0xFF07080B))
    listOf(0.22f, 0.77f).forEach { wheel ->
        val c = Offset(x(wheel), y(0.74f))
        drawCircle(PitchBlack, r.width * 0.078f, c)
        drawCircle(Color(0xFF2A2F3B), r.width * 0.064f, c)
        drawCircle(Color(0xFFB8BEC9), r.width * 0.040f, c, style = Stroke(r.width * 0.008f))
    }
}

@Composable
fun HondaEmblem(modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    Canvas(modifier) {
        val s = size.minDimension
        val ox = (size.width - s) / 2f
        val oy = (size.height - s) / 2f
        fun x(v: Float) = ox + v * s
        fun y(v: Float) = oy + v * s
        val metal = Brush.linearGradient(
            listOf(Color.White, Color(0xFF9AA1AD), Color(0xFFE9ECF1), Color(0xFF6B7280)),
            start = Offset(x(0f), y(0f)),
            end = Offset(x(1f), y(1f))
        )
        val frame = Path().apply {
            moveTo(x(0.20f), y(0.16f))
            quadraticBezierTo(x(0.50f), y(0.10f), x(0.80f), y(0.16f))
            quadraticBezierTo(x(0.91f), y(0.19f), x(0.88f), y(0.31f))
            lineTo(x(0.79f), y(0.76f))
            quadraticBezierTo(x(0.77f), y(0.86f), x(0.66f), y(0.87f))
            quadraticBezierTo(x(0.50f), y(0.89f), x(0.34f), y(0.87f))
            quadraticBezierTo(x(0.23f), y(0.86f), x(0.21f), y(0.76f))
            lineTo(x(0.12f), y(0.31f))
            quadraticBezierTo(x(0.09f), y(0.19f), x(0.20f), y(0.16f))
            close()
        }
        val letter = Path().apply {
            moveTo(x(0.25f), y(0.23f))
            lineTo(x(0.36f), y(0.23f))
            lineTo(x(0.40f), y(0.45f))
            quadraticBezierTo(x(0.50f), y(0.48f), x(0.60f), y(0.45f))
            lineTo(x(0.64f), y(0.23f))
            lineTo(x(0.75f), y(0.23f))
            lineTo(x(0.65f), y(0.79f))
            lineTo(x(0.56f), y(0.79f))
            lineTo(x(0.58f), y(0.56f))
            quadraticBezierTo(x(0.50f), y(0.54f), x(0.42f), y(0.56f))
            lineTo(x(0.44f), y(0.79f))
            lineTo(x(0.35f), y(0.79f))
            close()
        }
        drawPath(frame, accent.copy(alpha = 0.22f), style = Stroke(s * 0.11f))
        drawPath(frame, metal, style = Stroke(s * 0.045f, join = StrokeJoin.Round))
        drawPath(letter, metal)
    }
}

enum class Glyph { PREVIOUS, PLAY, PAUSE, NEXT, PHONE, MUSIC, HOME, WAVE, GAUGE, ENGINE, SETTINGS }

@Composable
fun GlyphIcon(glyph: Glyph, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        val stroke = Stroke(s * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(a: Offset, b: Offset) = drawLine(tint, a, b, s * 0.08f, StrokeCap.Round)
        fun triangle(a: Offset, b: Offset, c: Offset) = drawPath(Path().apply {
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(c.x, c.y)
            close()
        }, tint)
        when (glyph) {
            Glyph.PLAY -> triangle(p(0.3f, 0.18f), p(0.82f, 0.5f), p(0.3f, 0.82f))
            Glyph.PAUSE -> {
                line(p(0.36f, 0.22f), p(0.36f, 0.78f))
                line(p(0.64f, 0.22f), p(0.64f, 0.78f))
            }
            Glyph.PREVIOUS -> {
                line(p(0.22f, 0.25f), p(0.22f, 0.75f))
                triangle(p(0.8f, 0.22f), p(0.32f, 0.5f), p(0.8f, 0.78f))
            }
            Glyph.NEXT -> {
                line(p(0.78f, 0.25f), p(0.78f, 0.75f))
                triangle(p(0.2f, 0.22f), p(0.68f, 0.5f), p(0.2f, 0.78f))
            }
            Glyph.PHONE -> drawPath(Path().apply {
                moveTo(s * 0.2f, s * 0.2f)
                quadraticBezierTo(s * 0.2f, s * 0.8f, s * 0.8f, s * 0.8f)
                lineTo(s * 0.82f, s * 0.62f)
                lineTo(s * 0.64f, s * 0.56f)
                lineTo(s * 0.55f, s * 0.64f)
                quadraticBezierTo(s * 0.42f, s * 0.56f, s * 0.36f, s * 0.45f)
                lineTo(s * 0.44f, s * 0.36f)
                lineTo(s * 0.38f, s * 0.18f)
                close()
            }, tint, style = stroke)
            Glyph.MUSIC -> {
                line(p(0.42f, 0.72f), p(0.42f, 0.2f))
                line(p(0.42f, 0.2f), p(0.78f, 0.14f))
                line(p(0.78f, 0.14f), p(0.78f, 0.64f))
                drawCircle(tint, s * 0.13f, p(0.3f, 0.74f))
                drawCircle(tint, s * 0.13f, p(0.66f, 0.66f))
            }
            Glyph.HOME -> {
                line(p(0.14f, 0.48f), p(0.5f, 0.18f))
                line(p(0.5f, 0.18f), p(0.86f, 0.48f))
                line(p(0.26f, 0.44f), p(0.26f, 0.82f))
                line(p(0.26f, 0.82f), p(0.74f, 0.82f))
                line(p(0.74f, 0.82f), p(0.74f, 0.44f))
            }
            Glyph.WAVE -> listOf(0.2f, 0.55f, 0.8f, 0.45f, 0.25f).forEachIndexed { i, h ->
                line(p(0.18f + i * 0.16f, 0.5f - h / 2), p(0.18f + i * 0.16f, 0.5f + h / 2))
            }
            Glyph.GAUGE -> {
                drawArc(tint, 150f, 240f, false, p(0.12f, 0.16f), Size(s * 0.76f, s * 0.76f), style = stroke)
                line(p(0.5f, 0.54f), p(0.68f, 0.36f))
            }
            Glyph.ENGINE -> {
                drawRect(tint, p(0.22f, 0.36f), Size(s * 0.5f, s * 0.38f), style = stroke)
                line(p(0.34f, 0.22f), p(0.6f, 0.22f))
                line(p(0.47f, 0.22f), p(0.47f, 0.36f))
                line(p(0.86f, 0.42f), p(0.86f, 0.68f))
                line(p(0.72f, 0.55f), p(0.86f, 0.55f))
                line(p(0.1f, 0.45f), p(0.1f, 0.65f))
                line(p(0.1f, 0.55f), p(0.22f, 0.55f))
            }
            Glyph.SETTINGS -> listOf(0.25f to 0.65f, 0.5f to 0.35f, 0.75f to 0.55f).forEach { (y, knob) ->
                line(p(0.15f, y), p(0.85f, y))
                drawCircle(tint, s * 0.1f, p(knob, y))
            }
        }
    }
}
