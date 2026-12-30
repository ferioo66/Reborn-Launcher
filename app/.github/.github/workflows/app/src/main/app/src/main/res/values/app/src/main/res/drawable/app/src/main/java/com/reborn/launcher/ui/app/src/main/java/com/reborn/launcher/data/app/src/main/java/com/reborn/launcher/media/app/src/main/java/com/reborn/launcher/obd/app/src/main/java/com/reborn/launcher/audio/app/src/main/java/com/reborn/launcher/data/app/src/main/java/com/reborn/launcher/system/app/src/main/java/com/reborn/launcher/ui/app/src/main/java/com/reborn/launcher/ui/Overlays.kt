package com.reborn.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reborn.launcher.data.LauncherSettings
import java.util.Locale
import kotlinx.coroutines.delay

fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)
}

private fun Modifier.blockTouches(): Modifier =
    pointerInput(Unit) { detectTapGestures { } }

@Composable
fun IntroOverlay(onReveal: () -> Unit, onFinished: () -> Unit) {
    val accent = LocalAccent.current
    val logo = remember { Animatable(0f) }
    val line = remember { Animatable(0f) }
    val overlay = remember { Animatable(1f) }
    val reveal by rememberUpdatedState(onReveal)
    val finished by rememberUpdatedState(onFinished)

    LaunchedEffect(Unit) {
        logo.animateTo(1f, tween(600))
        delay(900)
        line.animateTo(1f, tween(500))
        reveal()
        overlay.animateTo(0f, tween(1400, easing = FastOutSlowInEasing))
        finished()
    }

    Box(
        Modifier.fillMaxSize().alpha(overlay.value).background(PitchBlack).blockTouches(),
        contentAlignment = Alignment.Center
    ) {
        HondaEmblem(Modifier.size(200.dp).alpha(logo.value))
        Canvas(Modifier.fillMaxWidth()) {
            val half = size.width * 0.45f * line.value
            if (half > 0f) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, accent, Color.White, accent, Color.Transparent),
                        startX = center.x - half,
                        endX = center.x + half
                    ),
                    start = Offset(center.x - half, center.y),
                    end = Offset(center.x + half, center.y),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

@Composable
fun GoodbyeOverlay(
    settings: LauncherSettings,
    durationMs: Long,
    distanceMeters: Float,
    onFinished: () -> Unit
) {
    val content = remember { Animatable(1f) }
    var lightsOn by remember { mutableStateOf(true) }
    val finished by rememberUpdatedState(onFinished)

    LaunchedEffect(Unit) {
        repeat(8) {
            delay(350)
            lightsOn = !lightsOn
        }
        delay(1200)
        content.animateTo(0f, tween(1000))
        finished()
    }

    Box(Modifier.fillMaxSize().background(PitchBlack).blockTouches()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp).alpha(content.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Goodbye, ${settings.driverName}", color = TextPrimary, fontSize = 36.sp)
            CarHero(settings, if (lightsOn) 0.9f else 0f, Modifier.weight(1f).fillMaxWidth())
            val km = String.format(Locale.US, "%.1f", distanceMeters / 1000f)
            Text("Trip ${formatDuration(durationMs)}  •  $km km", color = TextMuted, fontSize = 22.sp)
        }
    }
}
