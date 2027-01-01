package com.reborn.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reborn.launcher.data.LauncherSettings
import com.reborn.launcher.data.TileType
import com.reborn.launcher.data.TripState
import com.reborn.launcher.data.TripTracker
import com.reborn.launcher.obd.ObdData
import com.reborn.launcher.obd.ObdManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

enum class Screen { HOME, VISUALIZER, SPORT, DIAGNOSTICS, SETTINGS }

private val obdTiles = setOf(
    TileType.RPM, TileType.COOLANT, TileType.BATTERY, TileType.FUEL, TileType.SPEED, TileType.LOAD
)
private val fallbackTiles = listOf(TileType.DRIVE_TIME, TileType.DATE, TileType.OUTSIDE_TEMP, TileType.GPS_SPEED)

private fun tileValue(type: TileType, obd: ObdData, trip: TripState, now: Long): String {
    val value: Any? = when (type) {
        TileType.RPM -> obd.rpm
        TileType.COOLANT -> obd.coolantC
        TileType.BATTERY -> obd.volts
        TileType.FUEL -> obd.fuelPct
        TileType.SPEED -> obd.speedKmh
        TileType.LOAD -> obd.loadPct
        TileType.DRIVE_TIME -> formatDuration((android.os.SystemClock.elapsedRealtime() - trip.startedAt))
        TileType.DATE -> SimpleDateFormat("EEE d MMM", Locale.US).format(Date(now))
        TileType.OUTSIDE_TEMP -> trip.outsideTempC?.roundToInt()
        TileType.GPS_SPEED -> trip.speedKmh
    }
    return value?.toString() ?: "—"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatTile(
    type: TileType,
    value: String,
    onPick: (TileType) -> Unit,
    modifier: Modifier
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CardBlack)
                .border(1.dp, LocalAccent.current.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .combinedClickable(onClick = {}, onLongClick = { menu = true })
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = TextPrimary, fontSize = 22.sp, maxLines = 1)
            Text(type.label, color = TextMuted, fontSize = 11.sp, maxLines = 1)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            TileType.values().forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        menu = false
                        onPick(option)
                    }
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    settings: LauncherSettings,
    headlightAlpha: Float,
    onOpen: (Screen) -> Unit,
    onTilesChange: (List<TileType>) -> Unit
) {
    val obd by ObdManager.state.collectAsState()
    val trip by TripTracker.state.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().carbonFiber()) {
        val count = if (maxWidth / maxHeight >= 2.2f) 4 else 3
        Row(Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(0.6f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Welcome, ${settings.driverName}",
                        color = TextPrimary,
                        fontSize = 20.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    GlyphButton(Glyph.WAVE) { onOpen(Screen.VISUALIZER) }
                    GlyphButton(Glyph.GAUGE) { onOpen(Screen.SPORT) }
                    GlyphButton(Glyph.ENGINE) { onOpen(Screen.DIAGNOSTICS) }
                    GlyphButton(Glyph.SETTINGS) { onOpen(Screen.SETTINGS) }
                }
                CarHero(settings, headlightAlpha, Modifier.weight(1f).fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val visible = settings.tiles.take(count)
                    val spare = fallbackTiles.filter { it !in visible }.toMutableList()
                    visible.forEachIndexed { index, chosen ->
                        val shown = if (!obd.connected && chosen in obdTiles) {
                            spare.removeFirstOrNull() ?: chosen
                        } else chosen
                        StatTile(
                            type = shown,
                            value = tileValue(shown, obd, trip, now),
                            onPick = { picked ->
                                onTilesChange(settings.tiles.toMutableList().also { it[index] = picked })
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Column(
                Modifier.weight(0.4f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                MapCard(
                    trip.latitude, trip.longitude, settings.carPlayPackage,
                    Modifier.fillMaxWidth().fillMaxHeight(0.65f)
                )
                NowPlayingCard(Modifier.fillMaxWidth())
            }
        }
    }
}
