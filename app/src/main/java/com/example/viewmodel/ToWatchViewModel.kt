package com.example.viewmodel

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PlayerPreferences
import com.example.data.datastore.PreferencesManager
import com.example.data.repository.*
import com.example.player.ToWatchPlayerManager
import com.example.security.SecureVaultManager
import com.example.share.*
import com.example.utils.AppUpdateChecker
import com.example.utils.AppUpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ToWatchViewModel(application: Application) : AndroidViewModel(application) {

    val repository = MediaRepository(application)
    val preferencesManager = PreferencesManager(application)
    val playerManager = ToWatchPlayerManager.getInstance(application)
    val vaultManager = SecureVaultManager.getInstance(application)
    val shareManager = ToWatchShareManager(application, repository)

    private val playbackPersistenceMutex = Mutex()
    private val suppressionLock = Any()
    private var mutationSequence = 0L
    private var globalClearSequence = -1L
    private val videoClearSequence = mutableMapOf<String, Long>()
    private val suppressedContinueWatchingIds = mutableSetOf<String>()

    init {
        playerManager.onSavePositionRequest = { videoId, posMs, durMs, isEnded ->
            savePlaybackPosition(videoId, posMs, durMs, isEnded)
        }
        playerManager.onVideoPlaybackStarted = { videoId ->
            clearContinueWatchingSuppression(videoId)
        }
    }

    data class PendingMediaConsentRequest(
        val intentSender: IntentSender,
        val onApproved: () -> Unit = {},
        val onDenied: () -> Unit = {}
    )

    private val _pendingMediaConsent = MutableStateFlow<PendingMediaConsentRequest?>(null)
    val pendingMediaConsent: StateFlow<PendingMediaConsentRequest?> = _pendingMediaConsent.asStateFlow()

    fun consumePendingMediaConsent() {
        _pendingMediaConsent.value = null
    }

    private val _vaultOperationProgress = MutableStateFlow<Float?>(null)
    val vaultOperationProgress: StateFlow<Float?> = _vaultOperationProgress.asStateFlow()

    private val _inactivityRemainingSeconds = MutableStateFlow(60)
    val inactivityRemainingSeconds: StateFlow<Int> = _inactivityRemainingSeconds.asStateFlow()
    private var inactivityTimerJob: Job? = null

    val shareSessionState: StateFlow<TransferSessionState> = shareManager.sessionState
    val discoveredSharePeers: StateFlow<List<ShareDevicePeer>> = shareManager.discoveredPeers
    val shareDiscoveryStatus: StateFlow<com.example.share.ShareDiscoveryStatus> = shareManager.discoveryStatus
    val incomingShareRequest: StateFlow<com.example.share.IncomingTransferRequest?> = shareManager.incomingRequest
    val shareNotice: StateFlow<String?> = shareManager.shareNotice
    val shareDeviceName: String get() = shareManager.deviceName

    private val _shareSelectedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val shareSelectedVideoIds: StateFlow<Set<String>> = _shareSelectedVideoIds.asStateFlow()

    val preferences: StateFlow<PlayerPreferences> = preferencesManager.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerPreferences())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _lastUpdateCheckedAtMs = MutableStateFlow<Long?>(null)
    val lastUpdateCheckedAtMs: StateFlow<Long?> = _lastUpdateCheckedAtMs.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    val sortOrder: StateFlow<VideoSortOrder> = preferences
        .map { pref -> runCatching { VideoSortOrder.valueOf(pref.sortOrderKey) }.getOrDefault(VideoSortOrder.DATE_DESC) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, VideoSortOrder.DATE_DESC)

    val isGridView: StateFlow<Boolean> = preferences
        .map { it.isGridView }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _selectedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedVideoIds: StateFlow<Set<String>> = _selectedVideoIds.asStateFlow()

    private val _selectedStorageVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedStorageVideoIds: StateFlow<Set<String>> = _selectedStorageVideoIds.asStateFlow()

    private val _isPrivateVaultUnlocked = MutableStateFlow(false)
    val isPrivateVaultUnlocked: StateFlow<Boolean> = _isPrivateVaultUnlocked.asStateFlow()

    private val _librarySelectedTab = MutableStateFlow(0)
    val librarySelectedTab: StateFlow<Int> = _librarySelectedTab.asStateFlow()

    fun setLibrarySelectedTab(tab: Int) {
        _librarySelectedTab.value = tab.coerceIn(0, 1)
    }

    // Base flows from repository
    val rawVideos: StateFlow<List<VideoEntity>> = repository.allVisibleVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<VideoEntity>> = repository.continueWatchingVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lastResumableVideo: StateFlow<VideoEntity?> = combine(continueWatching, rawVideos) { cw, raw ->
        cw.firstOrNull() ?: raw.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val favorites: StateFlow<List<VideoEntity>> = repository.favoriteVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchLater: StateFlow<List<VideoEntity>> = repository.watchLaterVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hiddenVideos: StateFlow<List<VideoEntity>> = repository.hiddenVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folderSummaries: StateFlow<List<FolderSummary>> = repository.getFolderSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedDuplicateIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedDuplicateIds: StateFlow<Set<String>> = _selectedDuplicateIds.asStateFlow()

    private val _isScanningDuplicates = MutableStateFlow(false)
    val isScanningDuplicates: StateFlow<Boolean> = _isScanningDuplicates.asStateFlow()

    val storageStats: StateFlow<StorageStats> = repository.analyzeStorage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats(0, 0L, "0 MB", emptyMap(), emptyList(), emptyMap()))

    val duplicateGroups: StateFlow<List<DuplicateGroup>> = repository.findDuplicateVideos()
        .onEach { groups ->
            val availableIds = groups.flatMap { g -> g.videos.map { it.id } }.toSet()
            _selectedDuplicateIds.update { current -> current.intersect(availableIds) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recommendations: StateFlow<List<VideoEntity>> = repository.getSmartRecommendations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<com.example.data.database.entities.PlaylistEntity>> = repository.allPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cacheBreakdown = MutableStateFlow(CacheBreakdown(0L, 0L, 0L, 0L))
    val cacheBreakdown: StateFlow<CacheBreakdown> = _cacheBreakdown.asStateFlow()

    fun refreshCacheBreakdown() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheBreakdown.value = repository.getCacheBreakdown()
        }
    }

    // Filtered & sorted videos stream for Videos Screen
    val filteredVideos: StateFlow<List<VideoEntity>> = combine(
        rawVideos,
        _searchQuery,
        _selectedCategory,
        sortOrder
    ) { videos, query, category, sort ->
        var list = videos

        // Filter category
        if (category != "All") {
            list = list.filter { it.category.equals(category, ignoreCase = true) }
        }

        // Filter search query
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            list = list.filter {
                it.title.lowercase().contains(q) ||
                it.filename.lowercase().contains(q) ||
                it.folderName.lowercase().contains(q) ||
                it.format.lowercase().contains(q)
            }
        }

        // Sort
        when (sort) {
            VideoSortOrder.DATE_DESC -> list.sortedByDescending { it.dateAdded }
            VideoSortOrder.DATE_ASC -> list.sortedBy { it.dateAdded }
            VideoSortOrder.NAME_ASC -> list.sortedBy { it.title.lowercase() }
            VideoSortOrder.NAME_DESC -> list.sortedByDescending { it.title.lowercase() }
            VideoSortOrder.DURATION_DESC -> list.sortedByDescending { it.duration }
            VideoSortOrder.DURATION_ASC -> list.sortedBy { it.duration }
            VideoSortOrder.SIZE_DESC -> list.sortedByDescending { it.fileSize }
            VideoSortOrder.SIZE_ASC -> list.sortedBy { it.fileSize }
        }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val refreshMutex = Mutex()
    @Volatile
    private var lastRefreshTimestampMs: Long = 0L

    init {
        refreshLibrary(force = false)
        viewModelScope.launch(Dispatchers.IO) {
            delay(250L)
            _cacheBreakdown.value = repository.getCacheBreakdown()
        }
    }

    fun refreshLibrary(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastRefreshTimestampMs < 15_000L || _isRefreshing.value)) {
            return
        }
        viewModelScope.launch {
            refreshMutex.withLock {
                val lockTime = System.currentTimeMillis()
                if (!force && (lockTime - lastRefreshTimestampMs < 15_000L)) {
                    return@withLock
                }
                _isRefreshing.value = true
                try {
                    repository.refreshMediaLibrary()
                    lastRefreshTimestampMs = System.currentTimeMillis()
                    // Videos directly display native embedded artwork / MediaStore thumbnails like VLC & MX Player
                    launch(Dispatchers.IO) {
                        com.example.player.SmartThumbnailManager.getInstance(getApplication())
                            .purgeLegacyRepresentativeThumbnails()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    _isRefreshing.value = false
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun setSortOrder(order: VideoSortOrder) {
        viewModelScope.launch {
            preferencesManager.setSortOrderKey(order.name)
        }
    }

    fun setGridView(isGrid: Boolean) {
        viewModelScope.launch {
            preferencesManager.setGridView(isGrid)
        }
    }

    fun toggleViewMode() {
        viewModelScope.launch {
            preferencesManager.toggleGridView()
        }
    }

    fun setShowThumbnails(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowThumbnails(show) }
    }

    fun setShowDurationBadge(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowDurationBadge(show) }
    }

    fun setShowResolutionBadge(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowResolutionBadge(show) }
    }

    fun setShowSizeBadge(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowSizeBadge(show) }
    }

    fun setShowFormatBadge(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowFormatBadge(show) }
    }

    fun setShowFolderLabel(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowFolderLabel(show) }
    }

    fun setShowProgressBar(show: Boolean) {
        viewModelScope.launch { preferencesManager.setShowProgressBar(show) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setAccentColor(accent: String) {
        viewModelScope.launch { preferencesManager.setAccentColor(accent) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setUseDynamicColor(enabled) }
    }

    fun setMotionStyle(style: String) {
        viewModelScope.launch { preferencesManager.setMotionStyle(style) }
    }

    fun setGesturesEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setGesturesEnabled(enabled) }
    }

    fun setBrightnessGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setBrightnessGestureEnabled(enabled) }
    }

    fun setVolumeGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setVolumeGestureEnabled(enabled) }
    }

    fun setSeekGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSeekGestureEnabled(enabled) }
    }

    fun setPinchZoomEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setPinchZoomEnabled(enabled) }
    }

    fun setSwipeDismissEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSwipeDismissEnabled(enabled) }
    }

    fun setGestureSensitivity(sensitivity: String) {
        viewModelScope.launch { preferencesManager.setGestureSensitivity(sensitivity) }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch { preferencesManager.resetNonSecuritySettings() }
    }

    fun toggleVideoSelection(videoId: String) {
        val current = _selectedVideoIds.value.toMutableSet()
        if (current.contains(videoId)) {
            current.remove(videoId)
        } else {
            current.add(videoId)
        }
        _selectedVideoIds.value = current
    }

    fun selectAllVideos(videos: List<VideoEntity>) {
        _selectedVideoIds.value = videos.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedVideoIds.value = emptySet()
    }

    fun toggleFavorite(video: VideoEntity) {
        viewModelScope.launch {
            repository.setFavorite(video.id, !video.isFavorite)
        }
    }

    fun toggleWatchLater(video: VideoEntity) {
        viewModelScope.launch {
            repository.setWatchLater(video.id, !video.isWatchLater)
        }
    }

    fun toggleHideVideo(video: VideoEntity) {
        if (video.isHidden) {
            restoreVideoFromVault(video)
        } else {
            moveVideoToVault(video)
        }
    }

    fun deleteVideo(video: VideoEntity) {
        viewModelScope.launch {
            val result = repository.deleteVideosWithConsent(listOf(video))
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                        }
                    }
                )
            }
        }
    }

    fun deleteSelectedVideos() {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val targets = rawVideos.value.filter { selected.contains(it.id) }
            val result = repository.deleteVideosWithConsent(targets)
            clearSelection()
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                        }
                    }
                )
            }
        }
    }

    fun renameVideo(video: VideoEntity, newTitle: String, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val res = repository.renameVideo(video, newTitle)
            res.fold(
                onSuccess = { onResult(true, null) },
                onFailure = { onResult(false, it.message) }
            )
        }
    }

    fun moveVideo(video: VideoEntity, targetFolderPath: String, targetFolderName: String, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val res = repository.moveVideo(video, targetFolderPath, targetFolderName)
            res.fold(
                onSuccess = { onResult(true, null) },
                onFailure = { onResult(false, it.message) }
            )
        }
    }

    fun copyVideo(video: VideoEntity, targetFolderPath: String, targetFolderName: String, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val res = repository.copyVideo(video, targetFolderPath, targetFolderName)
            res.fold(
                onSuccess = { onResult(true, null) },
                onFailure = { onResult(false, it.message) }
            )
        }
    }

    fun batchMoveSelected(targetFolderPath: String, targetFolderName: String, onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val videos = rawVideos.value.filter { selected.contains(it.id) }
            val count = repository.batchMoveVideos(videos, targetFolderPath, targetFolderName)
            clearSelection()
            onComplete(count)
        }
    }

    fun batchCopySelected(targetFolderPath: String, targetFolderName: String, onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val videos = rawVideos.value.filter { selected.contains(it.id) }
            val count = repository.batchCopyVideos(videos, targetFolderPath, targetFolderName)
            clearSelection()
            onComplete(count)
        }
    }

    fun batchToggleFavoriteSelected(favorite: Boolean) {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val videos = rawVideos.value.filter { selected.contains(it.id) }
            repository.batchSetFavorite(videos, favorite)
            clearSelection()
        }
    }

    fun batchToggleWatchLaterSelected(watchLater: Boolean) {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val videos = rawVideos.value.filter { selected.contains(it.id) }
            repository.batchSetWatchLater(videos, watchLater)
            clearSelection()
        }
    }

    fun clearSelectedCaches(
        thumbnails: Boolean,
        exoPlayer: Boolean,
        screenshots: Boolean,
        tempShare: Boolean,
        onComplete: (Long) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = repository.clearSelectedCaches(thumbnails, exoPlayer, screenshots, tempShare)
            _cacheBreakdown.value = repository.getCacheBreakdown()
            withContext(Dispatchers.Main) {
                onComplete(freed)
            }
        }
    }

    fun getLibraryLocations(): List<String> {
        return repository.getLibraryLocations()
    }

    fun importExternalUri(uri: Uri, onComplete: (VideoEntity) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val video = repository.importExternalUri(uri)
                onComplete(video)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun resetInactivityTimer() {
        inactivityTimerJob?.cancel()
        if (_isPrivateVaultUnlocked.value) {
            _inactivityRemainingSeconds.value = 60
            inactivityTimerJob = viewModelScope.launch {
                while (_inactivityRemainingSeconds.value > 0) {
                    delay(1000L)
                    _inactivityRemainingSeconds.value -= 1
                }
                lockPrivateVault()
            }
        }
    }

    fun unlockPrivateVault(pin: String): Boolean {
        val savedPin = preferences.value.privateVaultPin
        val savedSalt = preferences.value.privateVaultSalt

        val verified = if (savedPin.isEmpty()) {
            viewModelScope.launch { vaultManager.savePin(pin) }
            true
        } else if (savedSalt.isEmpty()) {
            if (savedPin == pin) {
                viewModelScope.launch { vaultManager.savePin(pin) }
                true
            } else {
                false
            }
        } else {
            vaultManager.hashPin(pin, savedSalt) == savedPin
        }

        if (verified) {
            _isPrivateVaultUnlocked.value = true
            resetInactivityTimer()
        }
        return verified
    }

    fun unlockPrivateVaultWithBiometrics() {
        _isPrivateVaultUnlocked.value = true
        resetInactivityTimer()
    }

    fun lockPrivateVault() {
        _isPrivateVaultUnlocked.value = false
        inactivityTimerJob?.cancel()
        _inactivityRemainingSeconds.value = 60
        vaultManager.clearPlaybackCache()
    }

    fun moveVideoToVault(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _vaultOperationProgress.value = 0.05f
            val result = vaultManager.moveVideoToVault(video) { progress ->
                _vaultOperationProgress.value = progress
            }
            _vaultOperationProgress.value = null
            if (result.success && result.pendingDeleteIntentSender != null) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingDeleteIntentSender
                )
            }
            onComplete(result.success)
        }
    }

    fun restoreVideoFromVault(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _vaultOperationProgress.value = 0.05f
            val success = vaultManager.restoreVideoToGallery(video) { progress ->
                _vaultOperationProgress.value = progress
            }
            _vaultOperationProgress.value = null
            onComplete(success)
        }
    }

    fun deleteVaultVideo(video: VideoEntity) {
        viewModelScope.launch {
            vaultManager.deleteVaultVideo(video)
        }
    }

    suspend fun prepareVaultVideoForPlayback(video: VideoEntity): VideoEntity? {
        val tempFile = vaultManager.prepareVideoForPlayback(video) ?: return null
        return video.copy(
            uri = Uri.fromFile(tempFile).toString()
        )
    }

    fun clearVaultPlaybackCache() {
        vaultManager.clearPlaybackCache()
    }

    private fun clearContinueWatchingSuppression(videoId: String) {
        synchronized(suppressionLock) {
            suppressedContinueWatchingIds.remove(videoId)
            ++mutationSequence
        }
        playerManager.unsuppressVideo(videoId)
    }

    private fun isWriteSuppressed(videoId: String, capturedSequence: Long): Boolean {
        if (playerManager.isVideoSuppressed(videoId)) return true
        return synchronized(suppressionLock) {
            suppressedContinueWatchingIds.contains(videoId) ||
                globalClearSequence > capturedSequence ||
                (videoClearSequence[videoId] ?: -1L) > capturedSequence
        }
    }

    fun savePlaybackPosition(
        videoId: String,
        positionMs: Long,
        durationMs: Long = 0L,
        isEnded: Boolean = false
    ) {
        val normalized = ToWatchPlayerManager.normalizeProgressForPersistence(
            positionMs = positionMs,
            durationMs = durationMs,
            isEnded = isEnded
        ) ?: return

        val captureSequence = synchronized(suppressionLock) { mutationSequence }
        if (isWriteSuppressed(videoId, captureSequence)) return

        viewModelScope.launch {
            withContext(NonCancellable) {
                playbackPersistenceMutex.withLock {
                    if (!isWriteSuppressed(videoId, captureSequence)) {
                        repository.updatePlaybackPosition(videoId, normalized)
                    }
                }
            }
        }
    }

    fun removeFromContinueWatching(videoId: String) {
        synchronized(suppressionLock) {
            suppressedContinueWatchingIds.add(videoId)
            videoClearSequence[videoId] = ++mutationSequence
        }
        playerManager.suppressAndClearIfInactive(videoId)
        viewModelScope.launch {
            withContext(NonCancellable) {
                playbackPersistenceMutex.withLock {
                    repository.removeFromContinueWatching(videoId)
                }
            }
        }
    }

    fun clearAllContinueWatching() {
        val idsToSuppress = buildSet {
            continueWatching.value.forEach { add(it.id) }
            playerManager.uiState.value.currentVideo?.id?.let { add(it) }
        }
        synchronized(suppressionLock) {
            suppressedContinueWatchingIds.addAll(idsToSuppress)
            globalClearSequence = ++mutationSequence
        }
        playerManager.suppressAllAndClearIfInactive(idsToSuppress)
        viewModelScope.launch {
            withContext(NonCancellable) {
                playbackPersistenceMutex.withLock {
                    repository.clearAllContinueWatching()
                }
            }
        }
    }

    fun handlePlayerScreenExited() {
        val state = playerManager.uiState.value
        val prog = playerManager.progressState.value
        val vid = state.currentVideo?.id
        if (vid != null) {
            val pos = try { playerManager.exoPlayer.currentPosition } catch (_: Exception) { prog.positionMs }
            val dur = try { playerManager.exoPlayer.duration } catch (_: Exception) { prog.durationMs }
            val ended = try {
                playerManager.exoPlayer.playbackState == androidx.media3.common.Player.STATE_ENDED
            } catch (_: Exception) {
                state.isEnded
            }
            savePlaybackPosition(vid, pos, dur, ended)
        }
        if (ToWatchPlayerManager.shouldPausePlayback(isAudioOnly = state.isAudioOnly, isInPipMode = false)) {
            playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
        }
    }

    fun handleAppBackgrounded(isInPipMode: Boolean, isPlayerScreenActive: Boolean = true) {
        val state = playerManager.uiState.value
        val prog = playerManager.progressState.value
        val vid = state.currentVideo?.id
        val hasActivePlaybackSession = isPlayerScreenActive || state.isAudioOnly || state.isPlaying
        if (vid != null && hasActivePlaybackSession) {
            val pos = try { playerManager.exoPlayer.currentPosition } catch (_: Exception) { prog.positionMs }
            val dur = try { playerManager.exoPlayer.duration } catch (_: Exception) { prog.durationMs }
            val ended = try {
                playerManager.exoPlayer.playbackState == androidx.media3.common.Player.STATE_ENDED
            } catch (_: Exception) {
                state.isEnded
            }
            savePlaybackPosition(vid, pos, dur, ended)
        }
        if (ToWatchPlayerManager.shouldPausePlayback(isAudioOnly = state.isAudioOnly, isInPipMode = isInPipMode)) {
            playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
        }
    }

    fun handlePipDismissed() {
        val state = playerManager.uiState.value
        val prog = playerManager.progressState.value
        val vid = state.currentVideo?.id
        if (vid != null) {
            val pos = try { playerManager.exoPlayer.currentPosition } catch (_: Exception) { prog.positionMs }
            val dur = try { playerManager.exoPlayer.duration } catch (_: Exception) { prog.durationMs }
            savePlaybackPosition(vid, pos, dur, isEnded = false)
        }
        playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
    }

    fun resolveResumeVideoId(preferredId: String? = null, onResolved: (String?) -> Unit) {
        viewModelScope.launch {
            val direct = preferredId?.takeIf { it.isNotBlank() }
                ?: playerManager.uiState.value.currentVideo?.id
                ?: continueWatching.value.firstOrNull()?.id
                ?: rawVideos.value.firstOrNull()?.id
            if (direct != null) {
                onResolved(direct)
                return@launch
            }
            val dbId = withContext(Dispatchers.IO) {
                repository.continueWatchingVideos.firstOrNull()?.firstOrNull()?.id
                    ?: repository.allVisibleVideos.firstOrNull()?.firstOrNull()?.id
            }
            onResolved(dbId)
        }
    }

    // Playlists & Queue
    fun createPlaylist(name: String, description: String = "") {
        viewModelScope.launch {
            repository.createPlaylist(name, description)
        }
    }

    fun deletePlaylist(playlist: com.example.data.database.entities.PlaylistEntity) {
        viewModelScope.launch {
            repository.deletePlaylist(playlist)
        }
    }

    fun addVideoToPlaylist(playlistId: Long, videoId: String) {
        viewModelScope.launch {
            repository.addVideoToPlaylist(playlistId, videoId)
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoId: String) {
        viewModelScope.launch {
            repository.removeVideoFromPlaylist(playlistId, videoId)
        }
    }

    fun getVideosForPlaylist(playlistId: Long): Flow<List<VideoEntity>> {
        return repository.getVideosForPlaylist(playlistId)
    }

    fun playQueue(videos: List<VideoEntity>, startIndex: Int = 0, startPositionMs: Long = 0L) {
        if (videos.isNotEmpty()) {
            val targetVideo = videos[startIndex.coerceIn(0, videos.size - 1)]
            clearContinueWatchingSuppression(targetVideo.id)
            playerManager.setQueue(videos, startIndex)
            playerManager.playVideo(targetVideo, startPositionMs)
        }
    }

    fun playNext() {
        playerManager.playNextInQueue()
    }

    fun playPrevious() {
        playerManager.playPreviousInQueue()
    }

    fun captureScreenshot(context: android.content.Context, onResult: (Uri?) -> Unit) {
        viewModelScope.launch {
            val uri = playerManager.captureCurrentFrame(context)
            onResult(uri)
        }
    }

    fun toggleStorageVideoSelection(videoId: String) {
        _selectedStorageVideoIds.update { current ->
            if (current.contains(videoId)) current - videoId else current + videoId
        }
    }

    fun selectAllStorageVideos(videoIds: Collection<String>) {
        _selectedStorageVideoIds.value = videoIds.toSet()
    }

    fun clearStorageVideoSelection() {
        _selectedStorageVideoIds.value = emptySet()
    }

    fun deleteSelectedStorageVideos(allVideos: List<VideoEntity>) {
        val selectedIds = _selectedStorageVideoIds.value
        if (selectedIds.isEmpty()) return
        val targets = allVideos.filter { selectedIds.contains(it.id) }
        viewModelScope.launch {
            val result = repository.deleteVideosWithConsent(targets)
            clearStorageVideoSelection()
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                        }
                    }
                )
            }
        }
    }

    fun rescanDuplicates() {
        if (_isScanningDuplicates.value) return
        viewModelScope.launch {
            _isScanningDuplicates.value = true
            try {
                withContext(Dispatchers.IO) {
                    repository.clearDuplicateFingerprintCache()
                    repository.refreshMediaLibrary()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isScanningDuplicates.value = false
            }
        }
    }

    fun toggleDuplicateSelection(videoId: String) {
        _selectedDuplicateIds.update { current ->
            if (current.contains(videoId)) current - videoId else current + videoId
        }
    }

    fun selectRedundantDuplicates() {
        val redundant = duplicateGroups.value
            .flatMap { group -> group.videos.filter { it.id != group.recommendedKeepId }.map { it.id } }
            .toSet()
        _selectedDuplicateIds.value = redundant
    }

    fun clearDuplicateSelection() {
        _selectedDuplicateIds.value = emptySet()
    }

    fun deleteSelectedDuplicates(onComplete: (Int) -> Unit = {}) {
        val selectedIds = _selectedDuplicateIds.value
        if (selectedIds.isEmpty()) return
        val targets = duplicateGroups.value
            .flatMap { it.videos }
            .distinctBy { it.id }
            .filter { selectedIds.contains(it.id) }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val result = repository.deleteVideosWithConsent(targets)
            clearDuplicateSelection()
            onComplete(result.deletedImmediatelyIds.size)
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                        }
                    }
                )
            }
        }
    }

    // Share Hub Operations
    fun toggleShareVideoSelection(videoId: String) {
        _shareSelectedVideoIds.update { current ->
            if (current.contains(videoId)) current - videoId else current + videoId
        }
    }

    fun selectAllShareVideos(ids: Collection<String>) {
        _shareSelectedVideoIds.value = ids.toSet()
    }

    fun clearShareVideoSelection() {
        _shareSelectedVideoIds.value = emptySet()
    }

    fun startShareHosting(videos: List<VideoEntity>) {
        shareManager.startSending(videos)
    }

    fun startShareScanning() {
        shareManager.startScanning()
    }

    fun connectToSharePeer(peer: ShareDevicePeer, requireApproval: Boolean = true) {
        shareManager.connectAndReceive(peer, requireApproval = requireApproval)
    }

    fun connectToShareQr(qrPayload: String): Boolean {
        val peer = QrCodeUtils.parseShareQr(qrPayload) ?: return false
        shareManager.connectAndReceive(peer, requireApproval = false)
        return true
    }

    fun respondToIncomingShareRequest(accept: Boolean) {
        shareManager.respondToIncomingRequest(accept)
    }

    fun refreshShareDiscoveryPermissions() {
        shareManager.refreshDiscoveryPermissions()
    }

    fun clearShareNotice() {
        shareManager.clearShareNotice()
    }

    fun getShareNetworkStatus(): ShareNetworkStatus = shareManager.getNetworkStatus()

    fun retryShareLastAction(): Boolean = shareManager.retryLastAction()

    fun stopShareSession() {
        shareManager.stopSession()
    }

    private var updateCheckJob: Job? = null

    fun checkForAppUpdates(silent: Boolean = false) {
        if (silent) {
            if (_updateState.value !is AppUpdateState.Idle || updateCheckJob?.isActive == true) return
            updateCheckJob = viewModelScope.launch {
                val result = AppUpdateChecker.checkGitHubRelease(
                    installedVersion = BuildConfig.VERSION_NAME,
                    preferDebugAsset = BuildConfig.DEBUG
                )
                // Only surface silent background results when they confirm status; keep offline errors quiet
                if (result !is AppUpdateState.Error) {
                    _updateState.value = result
                    _lastUpdateCheckedAtMs.value = System.currentTimeMillis()
                }
            }
            return
        }

        if (_updateState.value is AppUpdateState.Checking) return
        updateCheckJob?.cancel()
        _updateState.value = AppUpdateState.Checking
        updateCheckJob = viewModelScope.launch {
            val result = AppUpdateChecker.checkGitHubRelease(
                installedVersion = BuildConfig.VERSION_NAME,
                preferDebugAsset = BuildConfig.DEBUG
            )
            _updateState.value = result
            _lastUpdateCheckedAtMs.value = System.currentTimeMillis()
        }
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.onSavePositionRequest = null
        playerManager.onVideoPlaybackStarted = null
        val state = playerManager.uiState.value
        if (!state.isAudioOnly) {
            playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
        }
        shareManager.release()
    }
}
