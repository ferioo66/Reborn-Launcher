package com.reborn.launcher.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.MediaFiles
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class GreetingPlayer(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private class Background(val setVolume: (Float) -> Unit, val release: () -> Unit)

    fun play(settings: LauncherSettings) {
        job?.cancel()
        job = scope.launch {
            delay(settings.soundDelaySec * 1000L)
            val abandon = requestFocus()
            var background: Background? = null
            var limiter: Job? = null
            try {
                val bg = startBackground(settings.backgroundVolume)
                background = bg
                limiter = launch {
                    delay(20_000)
                    bg.setVolume(0f)
                }
                delay(400)
                if (!playVoiceFile(settings.voiceVolume)) {
                    speak(settings.greeting, settings.voiceVolume)
                }
                for (step in 23 downTo 0) {
                    bg.setVolume(settings.backgroundVolume * step / 24f)
                    delay(50)
                }
            } finally {
                limiter?.cancel()
                background?.release?.invoke()
                abandon()
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    private fun requestFocus(): () -> Unit {
        val listener = AudioManager.OnAudioFocusChangeListener { }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(listener)
                .build()
            audio.requestAudioFocus(request)
            val abandon: () -> Unit = { audio.abandonAudioFocusRequest(request) }
            abandon
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(
                listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
            val abandon: () -> Unit = {
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(listener)
            }
            abandon
        }
    }

    private fun createPlayer(name: String, volume: Float): MediaPlayer? {
        val file = MediaFiles.file(app, name)
        if (!file.exists()) return null
        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(attributes)
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.setVolume(volume, volume)
            player
        } catch (e: Exception) {
            player.release()
            null
        }
    }

    private fun startBackground(volume: Float): Background {
        val player = createPlayer(MediaFiles.BACKGROUND, volume)
        if (player != null) {
            player.start()
            return Background({ player.setVolume(it, it) }, { player.release() })
        }
        val track = chime()
        track.setVolume(volume)
        track.play()
        return Background({ track.setVolume(it) }, { track.release() })
    }

    private fun chime(): AudioTrack {
        val rate = 44100
        val samples = ShortArray(rate * 5 / 2) { i ->
            val t = i.toDouble() / rate
            fun tone(freq: Double, start: Double): Double {
                val local = t - start
                if (local < 0) return 0.0
                val attack = (local / 0.02).coerceAtMost(1.0)
                return sin(2 * PI * freq * local) * exp(-2.2 * local) * attack
            }
            ((tone(659.25, 0.0) + tone(523.25, 0.6)) * 0.45 * Short.MAX_VALUE).toInt().toShort()
        }
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack(
            attributes, format, samples.size * 2,
            AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
        )
        track.write(samples, 0, samples.size)
        return track
    }

    private suspend fun playVoiceFile(volume: Float): Boolean {
        val player = createPlayer(MediaFiles.VOICE, volume) ?: return false
        try {
            withTimeoutOrNull(20_000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    player.setOnCompletionListener { if (cont.isActive) cont.resume(Unit) }
                    player.setOnErrorListener { _, _, _ ->
                        if (cont.isActive) cont.resume(Unit)
                        true
                    }
                    player.start()
                }
            }
        } finally {
            player.release()
        }
        return true
    }

    private suspend fun speak(text: String, volume: Float) {
        var engine: TextToSpeech? = null
        try {
            val status = withTimeoutOrNull(8_000) {
                suspendCancellableCoroutine<Int> { cont ->
                    engine = TextToSpeech(app) { if (cont.isActive) cont.resume(it) }
                }
            }
            val tts = engine ?: return
            if (status != TextToSpeech.SUCCESS) return
            tts.setAudioAttributes(attributes)
            tts.language = Locale.US
            val femaleHints = listOf("female", "-x-sfg", "-x-tpf", "-x-tpc", "-x-iob", "en-gb-x-gba")
            runCatching {
                tts.voices?.firstOrNull { voice ->
                    voice.locale.language == "en" &&
                        !voice.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features &&
                        femaleHints.any { it in voice.name.lowercase() }
                }?.let { tts.voice = it }
            }
            tts.setSpeechRate(0.94f)
            tts.setPitch(1.04f)
            withTimeoutOrNull(30_000) {
                suspendCancellableCoroutine<Unit> { cont ->
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    })
                    val params = Bundle().apply {
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume)
                    }
                    val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "greeting")
                    if (result != TextToSpeech.SUCCESS && cont.isActive) cont.resume(Unit)
                }
            }
        } finally {
            engine?.stop()
            engine?.shutdown()
        }
    }
}
