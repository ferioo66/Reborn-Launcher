package com.reborn.launcher.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.reborn.launcher.media.NowPlaying
import com.reborn.launcher.system.AppActions
import java.io.File
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

@Composable
fun MapCard(latitude: Double?, longitude: Double?, carPlayPackage: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val accent = LocalAccent.current
    val map = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(16.0)
        }
    }
    val marker = remember(map) {
        Marker(map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            setInfoWindow(null)
        }
    }

    DisposableEffect(owner, map) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) map.onResume()
            if (event == Lifecycle.Event.ON_PAUSE) map.onPause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            map.onPause()
            map.onDetach()
        }
    }

    Box(modifier.clip(RoundedCornerShape(28.dp)).background(CardBlack)) {
        AndroidView(
            factory = { map },
            modifier = Modifier.fillMaxSize().clipToBounds(),
            update = { view ->
                val matrix = ColorMatrix(
                    floatArrayOf(
                        -0.75f, 0f, 0f, 0f, 200f + accent.red * 20f,
                        0f, -0.75f, 0f, 0f, 200f + accent.green * 20f,
                        0f, 0f, -0.75f, 0f, 205f + accent.blue * 20f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                view.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
                marker.icon = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent.toArgb())
                    setStroke(4, android.graphics.Color.WHITE)
                    setSize(30, 30)
                }
                if (latitude != null && longitude != null) {
                    val point = GeoPoint(latitude, longitude)
                    marker.position = point
                    if (marker !in view.overlays) view.overlays.add(marker)
                    view.controller.setCenter(point)
                }
                view.invalidate()
            }
        )
        Text(
            "CarPlay",
            color = PitchBlack,
            fontSize = 16.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent)
                .clickable { AppActions.openCarPlay(context, carPlayPackage) }
                .padding(horizontal = 18.dp, vertical = 12.dp)
        )
        Text(
            "© OpenStreetMap contributors",
            color = TextMuted,
            fontSize = 9.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 6.dp)
        )
    }
}

@Composable
fun GlyphButton(glyph: Glyph, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(glyph, LocalAccent.current, Modifier.size(28.dp))
    }
}

@Composable
fun NowPlayingCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val media by NowPlaying.state.collectAsState()
    val hasAccess = NowPlaying.hasAccess(context)

    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(CardBlack).padding(10.dp)
    ) {
        Text(
            when {
                !hasAccess -> "Tap to allow Notification Access"
                media.title.isNotBlank() -> media.title
                else -> "Nothing playing"
            },
            color = TextPrimary,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(enabled = !hasAccess) {
                AppActions.openNotificationAccess(context)
            }
        )
        Text(media.artist, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GlyphButton(Glyph.PREVIOUS) { NowPlaying.previous() }
            GlyphButton(if (media.playing) Glyph.PAUSE else Glyph.PLAY) { NowPlaying.playPause() }
            GlyphButton(Glyph.NEXT) { NowPlaying.next() }
            GlyphButton(Glyph.PHONE) { AppActions.openPhone(context) }
            GlyphButton(Glyph.MUSIC) { AppActions.openMusic(context) }
        }
    }
}
