package com.reborn.launcher.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.TripTracker
import com.reborn.launcher.obd.ObdManager
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("‹ Back", fontSize = 18.sp) }
        Text(title, color = TextPrimary, fontSize = 22.sp)
    }
}

private fun seconds(ms: Long): String =
    if (ms <= 0) "—" else String.format(Locale.US, "%.1f s", ms / 1000f)

@Composable
fun SportScreen(settings: LauncherSettings, onBack: () -> Unit, onBest: (Int, Long) -> Unit) {
    val obd by ObdManager.state.collectAsState()
    val trip by TripTracker.state.collectAsState()
    val accent = LocalAccent.current
    val speed = if (obd.connected) obd.speedKmh else trip.speedKmh
    var target by remember { mutableStateOf(100) }
    var elapsed by remember { mutableStateOf(0L) }
    var status by remember { mutableStateOf("Stop to arm the timer") }
    val saveBest by rememberUpdatedState(onBest)

    LaunchedEffect(target) {
        var armed = false
        var startedAt = 0L
        elapsed = 0L
        status = "Stop to arm the timer"
        while (true) {
            val o = ObdManager.state.value
            val v = if (o.connected) o.speedKmh else TripTracker.state.value.speedKmh
            val now = SystemClock.elapsedRealtime()
            if (v == null) {
                armed = false
                startedAt = 0L
                status = "No speed signal"
            } else if (v <= 1) {
                armed = true
                startedAt = 0L
                status = "Ready"
            } else if (armed && startedAt == 0L) {
                startedAt = now
                status = "Running"
            }
            if (startedAt > 0L && v != null) {
                elapsed = now - startedAt
                if (v >= target) {
                    saveBest(target, elapsed)
                    status = "Finished"
                    armed = false
                    startedAt = 0L
                }
            }
            delay(50)
        }
    }

    Column(Modifier.fillMaxSize().background(PitchBlack).padding(12.dp)) {
        ScreenHeader("Sport", onBack)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                    val d = size.minDimension * 0.9f
                    val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                    val stroke = Stroke(d * 0.07f, cap = StrokeCap.Round)
                    val sweep = 270f * ((obd.rpm ?: 0) / 8000f).coerceIn(0f, 1f)
                    drawArc(CardBlack, 135f, 270f, false, topLeft, Size(d, d), style = stroke)
                    drawArc(accent, 135f, sweep, false, topLeft, Size(d, d), style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(speed?.toString() ?: "—", color = TextPrimary, fontSize = 72.sp)
                    Text(if (obd.connected) "km/h (OBD)" else "km/h (GPS)", color = TextMuted)
                    Text("${obd.rpm ?: "—"} rpm", color = accent, fontSize = 20.sp)
                }
            }
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 80, 100).forEach { t ->
                        if (t == target) Button(onClick = {}) { Text("0–$t") }
                        else OutlinedButton(onClick = { target = t }) { Text("0–$t") }
                    }
                }
                Text(seconds(elapsed), color = TextPrimary, fontSize = 56.sp)
                Text(status, color = TextMuted)
                val best = when (target) {
                    60 -> settings.best060Ms
                    80 -> settings.best080Ms
                    else -> settings.best0100Ms
                }
                Text("Personal best: ${seconds(best)}", color = accent, fontSize = 20.sp)
            }
        }
    }
}
