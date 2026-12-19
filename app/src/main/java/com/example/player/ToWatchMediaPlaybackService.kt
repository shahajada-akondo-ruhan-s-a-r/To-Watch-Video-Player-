package com.example.player

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.data.repository.MediaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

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
        val state = manager.uiState.value
        val activeVideo = state.currentVideo
        val isPrivate = activeVideo != null && (activeVideo.isHidden || activeVideo.id.startsWith("vault_"))

        // Always persist the latest position synchronously before potentially stopping the service
        if (activeVideo != null && !isPrivate) {
            val pos = try { player.currentPosition } catch (_: Exception) { manager.progressState.value.positionMs }
            val dur = try { player.duration } catch (_: Exception) { manager.progressState.value.durationMs }
            val ended = try {
                player.playbackState == androidx.media3.common.Player.STATE_ENDED
            } catch (_: Exception) {
                state.isEnded
            }
            val normalized = ToWatchPlayerManager.normalizeProgressForPersistence(pos, dur, ended)
            if (normalized != null) {
                runCatching {
                    runBlocking(Dispatchers.IO) {
                        withTimeoutOrNull(1_500L) {
                            MediaRepository(applicationContext).updatePlaybackPosition(activeVideo.id, normalized)
                        }
                    }
                }
            }
        }

        val keepRunning = !isPrivate && state.isAudioOnly && player.playWhenReady && player.mediaItemCount > 0
        if (!keepRunning) {
            manager.pausePlayback(resetAudioOnly = true, saveProgress = false)
            stopSelf()
        }
    }
}
