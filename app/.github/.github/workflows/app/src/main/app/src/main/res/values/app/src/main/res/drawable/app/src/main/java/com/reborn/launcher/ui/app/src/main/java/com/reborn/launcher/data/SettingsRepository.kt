package com.reborn.launcher.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.reborn.launcher.ui.AccentTheme
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "reborn_settings")

enum class ObdMode { NONE, BLUETOOTH, WIFI }

enum class IntroMode { EVERY_START, AFTER_15_MIN }

enum class TileType(val label: String) {
    RPM("RPM"),
    COOLANT("Coolant °C"),
    BATTERY("Battery V"),
    FUEL("Fuel %"),
    SPEED("Speed km/h"),
    LOAD("Engine load %"),
    DRIVE_TIME("Drive time"),
    DATE("Date"),
    OUTSIDE_TEMP("Outside °C"),
    GPS_SPEED("GPS km/h")
}

data class NormPoint(val x: Float, val y: Float)

object MediaFiles {
    const val CAR = "car_hero.png"
    const val BACKGROUND = "welcome_bg"
    const val VOICE = "welcome_voice"

    fun file(context: Context, name: String): File = File(context.filesDir, name)
}

fun defaultGreeting(name: String): String =
    "Welcome aboard to Honda Airlines, $name, please fasten your seatbelt, we are ready to take off"

data class LauncherSettings(
    val driverName: String = "Khan",
    val greetingText: String = "",
    val theme: AccentTheme = AccentTheme.RACING_RED,
    val obdMode: ObdMode = ObdMode.NONE,
    val btAddress: String = "",
    val wifiHost: String = "192.168.0.10",
    val wifiPort: Int = 35000,
    val introMode: IntroMode = IntroMode.EVERY_START,
    val soundDelaySec: Int = 0,
    val backgroundVolume: Float = 0.35f,
    val voiceVolume: Float = 1f,
    val goodbyeEnabled: Boolean = true,
    val headlightLeft: NormPoint? = null,
    val headlightRight: NormPoint? = null,
    /** Blank means: find an installed app labelled DiPlay. */
    val carPlayPackage: String = "",
    val tiles: List<TileType> = DEFAULT_TILES,
    val best060Ms: Long = 0L,
    val best080Ms: Long = 0L,
    val best0100Ms: Long = 0L,
    val setupDone: Boolean = false,
    val lastSleepAt: Long = 0L
) {
    val greeting: String get() = greetingText.ifBlank { defaultGreeting(driverName) }

    companion object {
        val DEFAULT_TILES = listOf(TileType.RPM, TileType.COOLANT, TileType.BATTERY, TileType.FUEL)
    }
}

private object Keys {
    val driverName = stringPreferencesKey("driver_name")
    val greeting = stringPreferencesKey("greeting")
    val theme = stringPreferencesKey("theme")
    val obdMode = stringPreferencesKey("obd_mode")
    val btAddress = stringPreferencesKey("bt_address")
    val wifiHost = stringPreferencesKey("wifi_host")
    val wifiPort = intPreferencesKey("wifi_port")
    val introMode = stringPreferencesKey("intro_mode")
    val soundDelay = intPreferencesKey("sound_delay")
    val bgVolume = floatPreferencesKey("bg_volume")
    val voiceVolume = floatPreferencesKey("voice_volume")
    val goodbye = booleanPreferencesKey("goodbye")
    val leftX = floatPreferencesKey("left_x")
    val leftY = floatPreferencesKey("left_y")
    val rightX = floatPreferencesKey("right_x")
    val rightY = floatPreferencesKey("right_y")
    val carPlay = stringPreferencesKey("carplay_package")
    val tiles = stringPreferencesKey("tiles")
    val best060 = longPreferencesKey("best_060")
    val best080 = longPreferencesKey("best_080")
    val best0100 = longPreferencesKey("best_0100")
    val setupDone = booleanPreferencesKey("setup_done")
    val lastSleepAt = longPreferencesKey("last_sleep_at")
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    enumValues<T>().firstOrNull { it.name == this } ?: default

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<LauncherSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { read(it) }

    suspend fun update(transform: (LauncherSettings) -> LauncherSettings) {
        store.edit { write(it, transform(read(it))) }
    }

    private fun read(p: Preferences): LauncherSettings {
        val d = LauncherSettings()
        val tiles = p[Keys.tiles]?.split(",")
            ?.mapNotNull { name -> TileType.values().firstOrNull { it.name == name } }
        return LauncherSettings(
            driverName = p[Keys.driverName] ?: d.driverName,
            greetingText = p[Keys.greeting] ?: d.greetingText,
            theme = p[Keys.theme].toEnum(d.theme),
            obdMode = p[Keys.obdMode].toEnum(d.obdMode),
            btAddress = p[Keys.btAddress] ?: d.btAddress,
            wifiHost = p[Keys.wifiHost] ?: d.wifiHost,
            wifiPort = p[Keys.wifiPort] ?: d.wifiPort,
            introMode = p[Keys.introMode].toEnum(d.introMode),
            soundDelaySec = p[Keys.soundDelay] ?: d.soundDelaySec,
            backgroundVolume = p[Keys.bgVolume] ?: d.backgroundVolume,
            voiceVolume = p[Keys.voiceVolume] ?: d.voiceVolume,
            goodbyeEnabled = p[Keys.goodbye] ?: d.goodbyeEnabled,
            headlightLeft = point(p[Keys.leftX], p[Keys.leftY]),
            headlightRight = point(p[Keys.rightX], p[Keys.rightY]),
            carPlayPackage = p[Keys.carPlay] ?: d.carPlayPackage,
            tiles = if (tiles?.size == 4) tiles else d.tiles,
            best060Ms = p[Keys.best060] ?: 0L,
            best080Ms = p[Keys.best080] ?: 0L,
            best0100Ms = p[Keys.best0100] ?: 0L,
            setupDone = p[Keys.setupDone] ?: false,
            lastSleepAt = p[Keys.lastSleepAt] ?: 0L
        )
    }

    private fun point(x: Float?, y: Float?): NormPoint? =
        if (x != null && y != null) NormPoint(x, y) else null

    private fun write(p: MutablePreferences, s: LauncherSettings) {
        p[Keys.driverName] = s.driverName
        p[Keys.greeting] = s.greetingText
        p[Keys.theme] = s.theme.name
        p[Keys.obdMode] = s.obdMode.name
        p[Keys.btAddress] = s.btAddress
        p[Keys.wifiHost] = s.wifiHost
        p[Keys.wifiPort] = s.wifiPort
        p[Keys.introMode] = s.introMode.name
        p[Keys.soundDelay] = s.soundDelaySec.coerceIn(0, 5)
        p[Keys.bgVolume] = s.backgroundVolume.coerceIn(0f, 1f)
        p[Keys.voiceVolume] = s.voiceVolume.coerceIn(0f, 1f)
        p[Keys.goodbye] = s.goodbyeEnabled
        val left = s.headlightLeft
        if (left != null) {
            p[Keys.leftX] = left.x
            p[Keys.leftY] = left.y
        } else {
            p.remove(Keys.leftX)
            p.remove(Keys.leftY)
        }
        val right = s.headlightRight
        if (right != null) {
            p[Keys.rightX] = right.x
            p[Keys.rightY] = right.y
        } else {
            p.remove(Keys.rightX)
            p.remove(Keys.rightY)
        }
        p[Keys.carPlay] = s.carPlayPackage
        p[Keys.tiles] = s.tiles.joinToString(",") { it.name }
        p[Keys.best060] = s.best060Ms
        p[Keys.best080] = s.best080Ms
        p[Keys.best0100] = s.best0100Ms
        p[Keys.setupDone] = s.setupDone
        p[Keys.lastSleepAt] = s.lastSleepAt
    }
}
