package com.reborn.launcher.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaInfo(
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val hasSession: Boolean = false
)

object NowPlaying {
    private val mutableState = MutableStateFlow(MediaInfo())
    val state = mutableState.asStateFlow()

    private var controller: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = attach(emptyList())
    }

    fun hasAccess(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.contains(context.packageName) == true

    internal fun attach(controllers: List<MediaController>) {
        controller?.unregisterCallback(callback)
        controller = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull()
        controller?.registerCallback(callback, handler)
        publish()
    }

    private fun publish() {
        val c = controller
        val meta = c?.metadata
        mutableState.value = MediaInfo(
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING,
            hasSession = c != null
        )
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) {
            c.transportControls.pause()
        } else {
            c.transportControls.play()
        }
    }
}

class MediaListenerService : NotificationListenerService() {
    private var manager: MediaSessionManager? = null
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener {
        NowPlaying.attach(it.orEmpty())
    }

    override fun onListenerConnected() {
        val component = ComponentName(this, MediaListenerService::class.java)
        val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        manager = m
        try {
            m.addOnActiveSessionsChangedListener(listener, component, Handler(Looper.getMainLooper()))
            NowPlaying.attach(m.getActiveSessions(component))
        } catch (e: SecurityException) {
            NowPlaying.attach(emptyList())
        }
    }

    override fun onListenerDisconnected() {
        manager?.removeOnActiveSessionsChangedListener(listener)
        NowPlaying.attach(emptyList())
    }
}
