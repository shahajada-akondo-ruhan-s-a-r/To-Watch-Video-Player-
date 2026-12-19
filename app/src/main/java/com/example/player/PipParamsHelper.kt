package com.example.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import com.example.R
import com.example.utils.LocaleHelper

enum class PipActionKind {
    REWIND,
    PLAY,
    PAUSE,
    NEXT,
    FORWARD
}

object PipParamsHelper {
    const val ACTION_PIP_CONTROL = "com.towatch.videoplayer.PIP_CONTROL"
    const val EXTRA_PIP_COMMAND = "pip_command"

    const val CMD_REWIND = "rewind"
    const val CMD_PLAY_PAUSE = "play_pause"
    const val CMD_NEXT = "next"
    const val CMD_FORWARD = "forward"

    /**
     * Pure helper returning the 3 Picture-in-Picture RemoteAction slots:
     * [Rewind 10s, Play/Pause, Next (if queued) or Forward 10s].
     */
    fun resolvePipActions(isPlaying: Boolean, hasNext: Boolean): List<PipActionKind> {
        return listOf(
            PipActionKind.REWIND,
            if (isPlaying) PipActionKind.PAUSE else PipActionKind.PLAY,
            if (hasNext) PipActionKind.NEXT else PipActionKind.FORWARD
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun buildPipParams(
        context: Context,
        videoWidth: Int,
        videoHeight: Int,
        isPlaying: Boolean,
        hasNext: Boolean,
        sourceRect: Rect? = null,
        autoEnterPipEnabled: Boolean = false
    ): PictureInPictureParams {
        val aspect = LocaleHelper.computeSafePipAspectRatio(videoWidth, videoHeight)
        val actions = resolvePipActions(isPlaying = isPlaying, hasNext = hasNext).mapIndexed { index, kind ->
            createRemoteAction(context, kind, requestCode = 400 + index)
        }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((aspect * 1000).toInt(), 1000))
            .setActions(actions)
        sourceRect?.takeIf { !it.isEmpty }?.let { builder.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterPipEnabled && isPlaying)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createRemoteAction(
        context: Context,
        kind: PipActionKind,
        requestCode: Int
    ): RemoteAction {
        val (iconRes, title, command) = when (kind) {
            PipActionKind.REWIND -> Triple(R.drawable.ic_pip_replay_10, "Rewind 10s", CMD_REWIND)
            PipActionKind.PLAY -> Triple(R.drawable.ic_pip_play, "Play", CMD_PLAY_PAUSE)
            PipActionKind.PAUSE -> Triple(R.drawable.ic_pip_pause, "Pause", CMD_PLAY_PAUSE)
            PipActionKind.NEXT -> Triple(R.drawable.ic_pip_next, "Next", CMD_NEXT)
            PipActionKind.FORWARD -> Triple(R.drawable.ic_pip_forward_10, "Forward 10s", CMD_FORWARD)
        }

        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_PIP_COMMAND, command)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            Icon.createWithResource(context, iconRes),
            title,
            title,
            pendingIntent
        )
    }
}
