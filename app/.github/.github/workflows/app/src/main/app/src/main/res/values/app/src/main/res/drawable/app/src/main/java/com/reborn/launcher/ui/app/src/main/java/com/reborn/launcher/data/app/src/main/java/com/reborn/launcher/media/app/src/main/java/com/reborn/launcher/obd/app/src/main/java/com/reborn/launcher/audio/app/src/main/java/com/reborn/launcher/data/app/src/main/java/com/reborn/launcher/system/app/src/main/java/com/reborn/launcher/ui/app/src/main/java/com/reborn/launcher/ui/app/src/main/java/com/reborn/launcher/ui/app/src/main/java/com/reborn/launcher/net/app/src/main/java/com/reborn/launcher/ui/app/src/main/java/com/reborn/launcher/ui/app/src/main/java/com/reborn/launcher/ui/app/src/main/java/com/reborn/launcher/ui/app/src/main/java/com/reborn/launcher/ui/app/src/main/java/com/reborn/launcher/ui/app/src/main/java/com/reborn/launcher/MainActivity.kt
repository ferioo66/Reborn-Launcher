package com.reborn.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.reborn.launcher.audio.GreetingPlayer
import com.reborn.launcher.data.IntroMode
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.SettingsRepository
import com.reborn.launcher.data.TripTracker
import com.reborn.launcher.obd.ObdManager
import com.reborn.launcher.ui.DiagnosticsScreen
import com.reborn.launcher.ui.GoodbyeOverlay
import com.reborn.launcher.ui.HomeScreen
import com.reborn.launcher.ui.IntroOverlay
import com.reborn.launcher.ui.PitchBlack
import com.reborn.launcher.ui.RebornTheme
import com.reborn.launcher.ui.Screen
import com.reborn.launcher.ui.SettingsScreen
import com.reborn.launcher.ui.SportScreen
import com.reborn.launcher.ui.VisualizerScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var repository: SettingsRepository
    private lateinit var greeting: GreetingPlayer

    private var settings by mutableStateOf<LauncherSettings?>(null)
    private var screen by mutableStateOf(Screen.HOME)
    private var introRun by mutableStateOf(0)
    private var showIntro by mutableStateOf(false)
    private var goodbye by mutableStateOf<Pair<Long, Float>?>(null)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onSleep()
                Intent.ACTION_SCREEN_ON -> onWake()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SettingsRepository(this)
        greeting = GreetingPlayer(this)
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        lifecycleScope.launch {
            repository.settings.collect { s ->
                val first = settings == null
                settings = s
                ObdManager.start(this@MainActivity, s.obdMode, s.btAddress, s.wifiHost, s.wifiPort)
                if (first && !welcomed && s.setupDone && welcomeDue(s)) welcome()
            }
        }

        setContent { settings?.let { App(it) } }
    }

    private fun welcomeDue(s: LauncherSettings): Boolean =
        s.introMode == IntroMode.EVERY_START ||
            System.currentTimeMillis() - s.lastSleepAt >= 15 * 60_000L

    private fun welcome() {
        val s = settings ?: return
        welcomed = true
        introRun++
        showIntro = true
        greeting.play(s)
    }

    private fun onSleep() {
        val s = settings ?: return
        greeting.stop()
        showIntro = false
        update { it.copy(lastSleepAt = System.currentTimeMillis()) }
        if (s.goodbyeEnabled) {
            val trip = TripTracker.state.value
            goodbye = (SystemClock.elapsedRealtime() - trip.startedAt) to trip.distanceMeters
        }
    }

    private fun onWake() {
        val s = settings ?: return
        goodbye = null
        screen = Screen.HOME
        TripTracker.resetTrip()
        if (s.setupDone && welcomeDue(s)) welcome()
    }

    private fun update(transform: (LauncherSettings) -> LauncherSettings) {
        lifecycleScope.launch { repository.update(transform) }
    }

    @Composable
    private fun App(s: LauncherSettings) {
        val lights = remember { Animatable(0.35f) }
        var lightRun by remember { mutableStateOf(0) }
        LaunchedEffect(lightRun) {
            if (lightRun > 0) {
                lights.animateTo(1f, tween(500))
                delay(2500)
                lights.animateTo(0.35f, tween(1200))
            }
        }

        RebornTheme(s.theme) {
            Surface(Modifier.fillMaxSize(), color = PitchBlack) {
                Box(Modifier.fillMaxSize()) {
                    BackHandler { if (s.setupDone) screen = Screen.HOME }
                    val current = if (s.setupDone) screen else Screen.SETTINGS
                    when (current) {
                        Screen.HOME -> HomeScreen(s, lights.value, { screen = it }) { tiles ->
                            update { it.copy(tiles = tiles) }
                        }
                        Screen.VISUALIZER -> VisualizerScreen { screen = Screen.HOME }
                        Screen.SPORT -> SportScreen(s, { screen = Screen.HOME }) { target, ms ->
                            fun better(old: Long) = if (old == 0L || ms < old) ms else old
                            update {
                                when (target) {
                                    60 -> it.copy(best060Ms = better(it.best060Ms))
                                    80 -> it.copy(best080Ms = better(it.best080Ms))
                                    else -> it.copy(best0100Ms = better(it.best0100Ms))
                                }
                            }
                        }
                        Screen.DIAGNOSTICS -> DiagnosticsScreen { screen = Screen.HOME }
                        Screen.SETTINGS -> SettingsScreen(
                            settings = s,
                            update = ::update,
                            onTest = { welcome() },
                            onDone = {
                                screen = Screen.HOME
                                if (!s.setupDone) {
                                    update { it.copy(setupDone = true) }
                                    welcome()
                                }
                            }
                        )
                    }
                    if (showIntro) {
                        key(introRun) {
                            IntroOverlay(onReveal = { lightRun++ }, onFinished = { showIntro = false })
                        }
                    }
                    goodbye?.let { (duration, distance) ->
                        GoodbyeOverlay(s, duration, distance) { goodbye = null }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        TripTracker.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        screen = Screen.HOME
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        greeting.stop()
        super.onDestroy()
    }

    private companion object {
        var welcomed = false
    }
}
