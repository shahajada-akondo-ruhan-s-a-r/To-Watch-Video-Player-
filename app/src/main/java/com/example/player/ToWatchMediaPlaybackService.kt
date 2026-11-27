package com.example.player

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@UnstableApi
class ToWatchMediaPlaybackService : MediaSessionService() {

    override fun onCreate() {
        super.onCreate()
        ToWatchPlayerManager.getInstance(applicationContext).getOrCreateMediaSession()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return ToWatchPlayerManager.getInstance(applicationContext).getOrCreateMediaSession()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val manager = ToWatchPlayerManager.getInstance(applicationContext)
        val player = manager.exoPlayer
        if (!manager.uiState.value.isAudioOnly || !player.playWhenReady || player.mediaItemCount == 0) {
            manager.pausePlayback(resetAudioOnly = true)
            stopSelf()
        }
    }
}
