package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.util.Size
import android.util.SizeF
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.database.entities.VideoEntity
import com.example.data.repository.MediaRepository
import com.example.player.ToWatchPlayerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.firstOrNull
import java.util.Collections

import android.content.res.Configuration
import com.example.data.datastore.PreferencesManager

enum class WidgetLayoutTier {
    COMPACT,
    STANDARD,
    EXPANDED
}

enum class WidgetThemePalette {
    LIGHT,
    DARK,
    AMOLED
}

class ToWatchMiniPlayerWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_PLAY_PAUSE = "com.towatch.videoplayer.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_PREV = "com.towatch.videoplayer.WIDGET_PREV"
        const val ACTION_WIDGET_NEXT = "com.towatch.videoplayer.WIDGET_NEXT"
        const val ACTION_WIDGET_REWIND = "com.towatch.videoplayer.WIDGET_REWIND"
        const val ACTION_WIDGET_FORWARD = "com.towatch.videoplayer.WIDGET_FORWARD"

        const val ACTION_RESUME_PLAYBACK = "com.towatch.videoplayer.ACTION_RESUME_PLAYBACK"
        const val ACTION_OPEN_DIRECTORIES = "com.towatch.videoplayer.ACTION_OPEN_DIRECTORIES"
        const val ACTION_OPEN_SHARE = "com.towatch.videoplayer.ACTION_OPEN_SHARE"
        const val ACTION_OPEN_SAVED = "com.towatch.videoplayer.ACTION_OPEN_SAVED"
        const val EXTRA_VIDEO_ID = "extra_video_id"

        private val widgetScope = CoroutineScope(
            SupervisorJob() +
                Dispatchers.IO +
                CoroutineExceptionHandler { _, _ -> }
        )
        private val artCache = LruCache<String, Bitmap>(8)
        private val initializedWidgetIds: MutableSet<Int> = Collections.synchronizedSet(mutableSetOf())
        @Volatile
        private var cachedAppIconBitmap: Bitmap? = null
        @Volatile
        private var cachedThemePalette: WidgetThemePalette? = null

        fun resolveWidgetLayoutTier(minWidthDp: Int, minHeightDp: Int): WidgetLayoutTier {
            return when {
                minHeightDp >= 110 && minWidthDp >= 200 -> WidgetLayoutTier.EXPANDED
                minWidthDp in 1 until 220 -> WidgetLayoutTier.COMPACT
                else -> WidgetLayoutTier.STANDARD
            }
        }

        fun resolveLayoutResId(tier: WidgetLayoutTier): Int = when (tier) {
            WidgetLayoutTier.COMPACT -> R.layout.widget_mini_player_compact
            WidgetLayoutTier.STANDARD -> R.layout.widget_mini_player
            WidgetLayoutTier.EXPANDED -> R.layout.widget_mini_player_expanded
        }

        fun resolveWidgetThemePalette(themeMode: String, isSystemNight: Boolean): WidgetThemePalette =
            when (themeMode.lowercase()) {
                "light" -> WidgetThemePalette.LIGHT
                "amoled" -> WidgetThemePalette.AMOLED
                "dark" -> WidgetThemePalette.DARK
                else -> if (isSystemNight) WidgetThemePalette.DARK else WidgetThemePalette.LIGHT
            }

        private fun readCurrentThemePalette(context: Context): WidgetThemePalette {
            val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val mode = runCatching {
                runBlocking(Dispatchers.IO) {
                    withTimeoutOrNull(400L) {
                        PreferencesManager(context.applicationContext).preferencesFlow.firstOrNull()?.themeMode
                    }
                }
            }.getOrNull() ?: "system"
            return resolveWidgetThemePalette(mode, isNight)
        }

        private fun applyThemeToRemoteViews(
            views: RemoteViews,
            tier: WidgetLayoutTier,
            palette: WidgetThemePalette
        ) {
            val bgRes = when (palette) {
                WidgetThemePalette.LIGHT -> R.drawable.widget_mini_bg_light
                WidgetThemePalette.DARK -> R.drawable.widget_mini_bg
                WidgetThemePalette.AMOLED -> R.drawable.widget_mini_bg_amoled
            }
            val titleColor = if (palette == WidgetThemePalette.LIGHT) Color.parseColor("#FF1A1822") else Color.WHITE
            val subtitleColor = if (palette == WidgetThemePalette.LIGHT) Color.parseColor("#FF6D28D9") else Color.parseColor("#FFC4B5FD")
            val iconTint = if (palette == WidgetThemePalette.LIGHT) Color.parseColor("#FF1A1822") else Color.WHITE
            val playBgRes = if (palette == WidgetThemePalette.LIGHT) R.drawable.widget_play_circle_bg_light else R.drawable.widget_play_circle_bg
            val rippleBgRes = if (palette == WidgetThemePalette.LIGHT) R.drawable.widget_btn_ripple_light else R.drawable.widget_btn_ripple

            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            views.setTextColor(R.id.widget_title, titleColor)
            views.setTextColor(R.id.widget_subtitle, subtitleColor)
            views.setInt(R.id.widget_btn_play_pause, "setBackgroundResource", playBgRes)
            views.setInt(R.id.widget_btn_next, "setColorFilter", iconTint)
            views.setInt(R.id.widget_btn_next, "setBackgroundResource", rippleBgRes)

            if (tier != WidgetLayoutTier.COMPACT) {
                views.setInt(R.id.widget_btn_prev, "setColorFilter", iconTint)
                views.setInt(R.id.widget_btn_prev, "setBackgroundResource", rippleBgRes)
                views.setInt(R.id.widget_btn_rewind, "setColorFilter", iconTint)
                views.setInt(R.id.widget_btn_rewind, "setBackgroundResource", rippleBgRes)
                views.setInt(R.id.widget_btn_forward, "setColorFilter", iconTint)
                views.setInt(R.id.widget_btn_forward, "setBackgroundResource", rippleBgRes)
            }
        }

        fun computeProgressPermille(positionMs: Long, durationMs: Long): Int {
            if (durationMs <= 0L) return 0
            return ((positionMs.coerceAtLeast(0L) * 1000L) / durationMs).toInt().coerceIn(0, 1000)
        }

        fun formatWidgetSubtitle(
            folderName: String,
            positionMs: Long,
            durationMs: Long,
            showTimer: Boolean
        ): String {
            val folder = folderName.ifBlank { "To Watch" }
            return when {
                showTimer && durationMs > 0L ->
                    "$folder • ${MediaRepository.formatDuration(positionMs)} / ${MediaRepository.formatDuration(durationMs)}"
                showTimer ->
                    "$folder • ${MediaRepository.formatDuration(positionMs)}"
                durationMs > 0L ->
                    "$folder • ${MediaRepository.formatDuration(0L)} / ${MediaRepository.formatDuration(durationMs)}"
                else ->
                    "$folder • Tap Play to resume"
            }
        }

        fun clearHiddenArtwork(context: Context? = null) {
            artCache.evictAll()
            context?.let { notifyStateChanged(it) }
        }

        fun notifyStateChanged(context: Context) {
            try {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext) ?: return
                val ids = manager.getAppWidgetIds(
                    ComponentName(appContext, ToWatchMiniPlayerWidgetProvider::class.java)
                )
                if (ids.isEmpty()) return
                widgetScope.launch {
                    try {
                        pushWidgetUpdates(appContext, manager, ids)
                    } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {}
        }

        /**
         * Fast 1-second progression tick using partiallyUpdateAppWidget to update timestamp,
         * progress bar, and play/pause state with zero thumbnail flicker.
         */
        fun notifyProgressTick(
            context: Context,
            positionMs: Long,
            durationMs: Long,
            isPlaying: Boolean
        ) {
            try {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext) ?: return
                val ids = manager.getAppWidgetIds(
                    ComponentName(appContext, ToWatchMiniPlayerWidgetProvider::class.java)
                )
                if (ids.isEmpty()) return

                val uninitialized = ids.filter { !initializedWidgetIds.contains(it) }.toIntArray()
                val initialized = ids.filter { initializedWidgetIds.contains(it) }.toIntArray()

                if (initialized.isNotEmpty()) {
                    val rawActive = ToWatchPlayerManager.getInstance(appContext).uiState.value.currentVideo
                    val isPrivateActive = rawActive != null && (rawActive.isHidden || rawActive.id.startsWith("vault_"))
                    if (isPrivateActive) {
                        widgetScope.launch {
                            try {
                                pushWidgetUpdates(appContext, manager, initialized)
                            } catch (_: Throwable) {}
                        }
                    } else {
                        val effectiveDuration = durationMs.takeIf { it > 0L } ?: rawActive?.duration ?: 0L
                        val permille = computeProgressPermille(positionMs, effectiveDuration)
                        val subtitle = if (rawActive != null) {
                            formatWidgetSubtitle(
                                folderName = rawActive.folderName,
                                positionMs = positionMs,
                                durationMs = effectiveDuration,
                                showTimer = true
                            )
                        } else {
                            appContext.getString(R.string.widget_default_subtitle)
                        }

                        val isNight = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                            Configuration.UI_MODE_NIGHT_YES
                        val palette = cachedThemePalette ?: resolveWidgetThemePalette("system", isNight)

                        for (widgetId in initialized) {
                            val opts = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrNull()
                            val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250) ?: 250
                            val minH = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56) ?: 56
                            val tier = resolveWidgetLayoutTier(minW, minH)
                            val partial = RemoteViews(appContext.packageName, resolveLayoutResId(tier)).apply {
                                setTextViewText(R.id.widget_subtitle, subtitle)
                                setProgressBar(R.id.widget_progress, 1000, permille, false)
                                setImageViewResource(
                                    R.id.widget_btn_play_pause,
                                    if (isPlaying) R.drawable.ic_pip_pause else R.drawable.ic_pip_play
                                )
                                applyThemeToRemoteViews(this, tier, palette)
                            }
                            manager.partiallyUpdateAppWidget(widgetId, partial)
                        }
                    }
                }

                if (uninitialized.isNotEmpty()) {
                    widgetScope.launch {
                        try {
                            pushWidgetUpdates(appContext, manager, uninitialized)
                        } catch (_: Throwable) {}
                    }
                }
            } catch (_: Throwable) {}
        }

        private suspend fun pushWidgetUpdates(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            if (appWidgetIds.isEmpty()) return
            val playerManager = ToWatchPlayerManager.getInstance(context)
            val state = playerManager.uiState.value
            val repo = MediaRepository(context)

            val publicCurrentVideo = state.currentVideo?.takeUnless { it.isHidden || it.id.startsWith("vault_") }
            val targetVideo: VideoEntity? = publicCurrentVideo ?: withContext(Dispatchers.IO) {
                repo.continueWatchingVideos.firstOrNull()?.firstOrNull { !it.isHidden && !it.id.startsWith("vault_") }
                    ?: repo.allVisibleVideos.firstOrNull()?.firstOrNull { !it.isHidden && !it.id.startsWith("vault_") }
            }

            val progressSnapshot = playerManager.progressState.value
            val isActiveLoaded = targetVideo != null && publicCurrentVideo?.id == targetVideo.id
            val effectiveIsPlaying = state.isPlaying && isActiveLoaded
            val title = targetVideo?.title ?: context.getString(R.string.widget_default_title)
            val effectiveDuration = when {
                isActiveLoaded -> targetVideo?.duration?.coerceAtLeast(progressSnapshot.durationMs) ?: progressSnapshot.durationMs
                targetVideo != null -> targetVideo.duration
                else -> 0L
            }
            val effectivePosition = when {
                isActiveLoaded -> progressSnapshot.positionMs
                targetVideo != null -> targetVideo.playbackPosition
                else -> 0L
            }
            val permille = computeProgressPermille(effectivePosition, effectiveDuration)
            val subtitle = if (targetVideo != null) {
                formatWidgetSubtitle(
                    folderName = targetVideo.folderName,
                    positionMs = effectivePosition,
                    durationMs = effectiveDuration,
                    showTimer = isActiveLoaded || effectivePosition > 0L
                )
            } else {
                context.getString(R.string.widget_default_subtitle)
            }

            val palette = readCurrentThemePalette(context).also { cachedThemePalette = it }

            val artBitmap = targetVideo?.let { loadRoundedArtwork(context, it) }
                ?: loadRoundedAppIcon(context)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_RESUME_PLAYBACK
                if (targetVideo != null) {
                    putExtra(EXTRA_VIDEO_ID, targetVideo.id)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                200,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (appWidgetId in appWidgetIds) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val compact = buildTierRemoteViews(
                        context = context,
                        tier = WidgetLayoutTier.COMPACT,
                        palette = palette,
                        title = title,
                        subtitle = subtitle,
                        permille = permille,
                        isPlaying = effectiveIsPlaying,
                        artBitmap = artBitmap,
                        openPendingIntent = openPendingIntent
                    )
                    val standard = buildTierRemoteViews(
                        context = context,
                        tier = WidgetLayoutTier.STANDARD,
                        palette = palette,
                        title = title,
                        subtitle = subtitle,
                        permille = permille,
                        isPlaying = effectiveIsPlaying,
                        artBitmap = artBitmap,
                        openPendingIntent = openPendingIntent
                    )
                    val expanded = buildTierRemoteViews(
                        context = context,
                        tier = WidgetLayoutTier.EXPANDED,
                        palette = palette,
                        title = title,
                        subtitle = subtitle,
                        permille = permille,
                        isPlaying = effectiveIsPlaying,
                        artBitmap = artBitmap,
                        openPendingIntent = openPendingIntent
                    )
                    val sizeMap = mapOf(
                        SizeF(130f, 56f) to compact,
                        SizeF(230f, 56f) to standard,
                        SizeF(230f, 115f) to expanded
                    )
                    appWidgetManager.updateAppWidget(appWidgetId, RemoteViews(sizeMap))
                } else {
                    val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                    val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
                    val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56)
                    val tier = resolveWidgetLayoutTier(minW, minH)
                    val views = buildTierRemoteViews(
                        context = context,
                        tier = tier,
                        palette = palette,
                        title = title,
                        subtitle = subtitle,
                        permille = permille,
                        isPlaying = effectiveIsPlaying,
                        artBitmap = artBitmap,
                        openPendingIntent = openPendingIntent
                    )
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
                initializedWidgetIds.add(appWidgetId)
            }
        }

        private fun buildTierRemoteViews(
            context: Context,
            tier: WidgetLayoutTier,
            palette: WidgetThemePalette,
            title: String,
            subtitle: String,
            permille: Int,
            isPlaying: Boolean,
            artBitmap: Bitmap?,
            openPendingIntent: PendingIntent
        ): RemoteViews {
            val layoutId = resolveLayoutResId(tier)
            val views = RemoteViews(context.packageName, layoutId)
            applyThemeToRemoteViews(views, tier, palette)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_subtitle, subtitle)
            views.setProgressBar(R.id.widget_progress, 1000, permille, false)
            views.setImageViewResource(
                R.id.widget_btn_play_pause,
                if (isPlaying) R.drawable.ic_pip_pause else R.drawable.ic_pip_play
            )
            if (artBitmap != null) {
                views.setImageViewBitmap(R.id.widget_artwork, artBitmap)
            } else {
                views.setImageViewResource(R.id.widget_artwork, R.drawable.widget_artwork_fallback)
            }

            views.setOnClickPendingIntent(R.id.widget_artwork, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_info_area, openPendingIntent)
            views.setOnClickPendingIntent(
                R.id.widget_btn_play_pause,
                createActionPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 203)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_next,
                createActionPendingIntent(context, ACTION_WIDGET_NEXT, 205)
            )

            if (tier != WidgetLayoutTier.COMPACT) {
                views.setOnClickPendingIntent(
                    R.id.widget_btn_prev,
                    createActionPendingIntent(context, ACTION_WIDGET_PREV, 201)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_rewind,
                    createActionPendingIntent(context, ACTION_WIDGET_REWIND, 202)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_forward,
                    createActionPendingIntent(context, ACTION_WIDGET_FORWARD, 204)
                )
            }
            return views
        }

        private fun createActionPendingIntent(
            context: Context,
            action: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, ToWatchMiniPlayerWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun loadRoundedAppIcon(context: Context): Bitmap? {
            cachedAppIconBitmap?.let { return it }
            return try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val raw = BitmapFactory.decodeResource(context.resources, R.drawable.to_watch_launcher, opts)
                    ?: return null
                cropAndRoundCenter(raw, 160, 26f).also {
                    if (!raw.isRecycled && raw !== it) raw.recycle()
                    cachedAppIconBitmap = it
                }
            } catch (_: Exception) {
                null
            }
        }

        private fun loadRoundedArtwork(context: Context, video: VideoEntity): Bitmap? {
            artCache.get(video.uri)?.let { return it }

            var raw: Bitmap? = null
            // Priority 0: Reuse already-extracted app disk thumbnail cache (zero MediaMetadataRetriever cost)
            try {
                val cacheDir = com.example.ui.components.VideoNativeThumbnailFetcher.getNativeDiskCacheDir(context)
                val cachedThumb = java.io.File(cacheDir, "nat_${video.uri.hashCode()}.webp")
                if (cachedThumb.exists() && cachedThumb.length() > 0L) {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    raw = BitmapFactory.decodeFile(cachedThumb.absolutePath, opts)
                }
            } catch (_: Exception) {}

            val uri = Uri.parse(video.uri)
            if (raw == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val embedded = retriever.embeddedPicture
                    if (embedded != null && embedded.isNotEmpty()) {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        raw = BitmapFactory.decodeByteArray(embedded, 0, embedded.size, opts)
                    }
                } catch (_: Exception) {
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {}
                }
            }

            if (raw == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    raw = context.contentResolver.loadThumbnail(uri, Size(192, 192), null)
                } catch (_: Exception) {}
            }

            if (raw == null) {
                val frameRetriever = MediaMetadataRetriever()
                try {
                    frameRetriever.setDataSource(context, uri)
                    raw = frameRetriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } catch (_: Exception) {
                } finally {
                    try {
                        frameRetriever.release()
                    } catch (_: Exception) {}
                }
            }

            val source = com.example.ui.components.VideoNativeThumbnailFetcher.ensureSoftwareBitmap(raw)
                ?: return null
            val rounded = cropAndRoundCenter(source, 160, 24f)
            if (!source.isRecycled && source !== rounded) {
                source.recycle()
            }
            artCache.put(video.uri, rounded)
            return rounded
        }

        private fun cropAndRoundCenter(source: Bitmap, targetPx: Int, radiusPx: Float): Bitmap {
            if (source.isRecycled || source.width <= 0 || source.height <= 0) {
                return Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            }
            val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat())
            canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

            val scale = maxOf(
                targetPx.toFloat() / source.width.coerceAtLeast(1),
                targetPx.toFloat() / source.height.coerceAtLeast(1)
            )
            val drawW = source.width * scale
            val drawH = source.height * scale
            val left = (targetPx - drawW) / 2f
            val top = (targetPx - drawH) / 2f
            val dst = RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(source, null, dst, paint)
            return out
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                pushWidgetUpdates(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                pushWidgetUpdates(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { initializedWidgetIds.remove(it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in setOf(
                ACTION_WIDGET_PLAY_PAUSE,
                ACTION_WIDGET_PREV,
                ACTION_WIDGET_NEXT,
                ACTION_WIDGET_REWIND,
                ACTION_WIDGET_FORWARD
            )
        ) {
            return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                val playerManager = ToWatchPlayerManager.getInstance(appContext)
                val hasActiveItem = withContext(Dispatchers.Main) {
                    playerManager.uiState.value.currentVideo != null &&
                        playerManager.exoPlayer.mediaItemCount > 0
                }

                if (hasActiveItem) {
                    withContext(Dispatchers.Main) {
                        playerManager.ensureMediaServiceConnected()
                        when (action) {
                            ACTION_WIDGET_PLAY_PAUSE -> {
                                if (!playerManager.exoPlayer.isPlaying) {
                                    playerManager.setAudioOnly(true)
                                }
                                playerManager.togglePlayPause()
                            }
                            ACTION_WIDGET_PREV -> playerManager.playPreviousInQueue()
                            ACTION_WIDGET_NEXT -> playerManager.playNextInQueue()
                            ACTION_WIDGET_REWIND -> playerManager.seekDelta(-10_000L)
                            ACTION_WIDGET_FORWARD -> playerManager.seekDelta(10_000L)
                        }
                    }
                } else {
                    val repo = MediaRepository(appContext)
                    val allVisible = repo.allVisibleVideos.firstOrNull().orEmpty()
                    val latestContinue = repo.continueWatchingVideos.firstOrNull()?.firstOrNull()
                    val target = latestContinue ?: allVisible.firstOrNull()
                    if (target != null) {
                        val folderQueue = allVisible.filter {
                            it.folderName.equals(target.folderName, ignoreCase = true)
                        }.ifEmpty { listOf(target) }
                        val idx = folderQueue.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
                        val basePos = ToWatchPlayerManager.computeSanitizedResumePosition(
                            savedPositionMs = target.playbackPosition,
                            durationMs = target.duration,
                            autoResume = true
                        )
                        val startPos = when (action) {
                            ACTION_WIDGET_REWIND -> (basePos - 10_000L).coerceAtLeast(0L)
                            ACTION_WIDGET_FORWARD -> if (target.duration > 0L) {
                                (basePos + 10_000L).coerceAtMost(target.duration)
                            } else {
                                basePos + 10_000L
                            }
                            else -> basePos
                        }
                        withContext(Dispatchers.Main) {
                            playerManager.ensureMediaServiceConnected()
                            playerManager.setAudioOnly(true)
                            playerManager.setQueue(folderQueue, idx)
                            playerManager.playVideo(target, startPos)
                        }
                    }
                }

                val mgr = AppWidgetManager.getInstance(appContext)
                val ids = mgr.getAppWidgetIds(
                    ComponentName(appContext, ToWatchMiniPlayerWidgetProvider::class.java)
                )
                pushWidgetUpdates(appContext, mgr, ids)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
