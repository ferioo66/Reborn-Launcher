package com.reborn.launcher.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val POINTS = 64

@SuppressLint("MissingPermission")
@Composable
fun VisualizerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val accent = LocalAccent.current
    var granted by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var mic by remember { mutableStateOf(false) }
    var wave by remember { mutableStateOf(FloatArray(POINTS)) }
    var message by remember { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }

    DisposableEffect(granted, mic) {
        var visualizer: Visualizer? = null
        if (granted && !mic) {
            try {
                val v = Visualizer(0)
                visualizer = v
                v.setCaptureSize(Visualizer.getCaptureSizeRange()[1])
                v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(source: Visualizer?, data: ByteArray?, rate: Int) {
                        if (data == null) return
                        wave = FloatArray(POINTS) { ((data[it * data.size / POINTS].toInt() and 0xFF) - 128) / 128f }
                    }

                    override fun onFftDataCapture(source: Visualizer?, data: ByteArray?, rate: Int) = Unit
                }, Visualizer.getMaxCaptureRate(), true, false)
                v.setEnabled(true)
                message = ""
            } catch (e: Exception) {
                message = "This unit blocks audio capture. Try the microphone."
            }
        }
        onDispose { visualizer?.release() }
    }

    LaunchedEffect(granted, mic) {
        if (!granted || !mic) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.IO) {
                var recorder: AudioRecord? = null
                try {
                    val minimum = AudioRecord.getMinBufferSize(
                        44100, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                    )
                    val r = AudioRecord(
                        MediaRecorder.AudioSource.MIC, 44100, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 4096)
                    )
                    recorder = r
                    r.startRecording()
                    val buffer = ShortArray(1024)
                    while (isActive) {
                        val n = r.read(buffer, 0, buffer.size)
                        if (n <= 0) break
                        wave = FloatArray(POINTS) { (buffer[it * n / POINTS] / 8000f).coerceIn(-1f, 1f) }
                    }
                } catch (e: IllegalStateException) {
                    message = "Microphone unavailable"
                } catch (e: IllegalArgumentException) {
                    message = "Microphone unavailable"
                } finally {
                    recorder?.release()
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(PitchBlack).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenHeader("Visualizer", onBack)
            Text("Microphone", color = TextMuted, modifier = Modifier.padding(horizontal = 12.dp))
            Switch(checked = mic, onCheckedChange = {
                mic = it
                wave = FloatArray(POINTS)
                if (it && !granted) permission.launch(Manifest.permission.RECORD_AUDIO)
            })
        }
        if (!granted) {
            Text("Android needs audio permission for the visualizer. Nothing is saved or uploaded.", color = TextMuted)
            Button(onClick = { permission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow") }
        }
        Text(message, color = TextMuted)
        Canvas(Modifier.fillMaxSize()) {
            val beat = wave.fold(0f) { sum, v -> sum + abs(v) } / POINTS
            listOf(1f to 1f, 0.65f to 0.5f, 0.35f to 0.25f).forEachIndexed { layer, (scale, alpha) ->
                val path = Path()
                wave.forEachIndexed { i, v ->
                    val x = size.width * i / (POINTS - 1)
                    val swell = sin(i * 0.25f + layer * 2f) * beat
                    val y = center.y + (v + swell) * scale * size.height * 0.4f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, accent.copy(alpha = alpha), style = Stroke((3f + beat * 24f).dp.toPx()))
            }
        }
    }
}
