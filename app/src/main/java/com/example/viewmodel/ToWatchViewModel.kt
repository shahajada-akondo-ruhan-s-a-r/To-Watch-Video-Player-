package com.example.viewmodel

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.database.entities.EpgEntryEntity
import com.example.data.database.entities.NetworkStreamEntity
import com.example.data.database.entities.StreamPlaylistEntity
import com.example.data.database.entities.VideoChapterEntity
import com.example.data.database.entities.VideoEntity
import com.example.data.datastore.PlayerPreferences
import com.example.data.datastore.PreferencesManager
import com.example.data.repository.*
import com.example.player.EpgXmltvParser
import com.example.player.GestureLockMode
import com.example.player.NetworkStreamUtils
import com.example.player.StreamHealthChecker
import com.example.player.StreamHealthResult
import com.example.player.StreamHealthStatus
import com.example.player.StreamProtocol
import com.example.player.ToWatchPlayerManager
import com.example.player.VideoPlaybackProfile
import com.example.player.VideoPlaybackProfileStore
import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import com.example.security.RestoreStatus
import com.example.security.SecureVaultManager
import com.example.share.*
import com.example.utils.ApkUpdateInstaller
import com.example.utils.AppUpdateChecker
import com.example.utils.AppUpdateState
import com.example.utils.BackupManager
import com.example.utils.ToWatchNotificationManager
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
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

    private val cachedPlaybackProfiles = java.util.concurrent.ConcurrentHashMap<String, VideoPlaybackProfile>()

    private val _streamLogoUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val streamLogoUrls: StateFlow<Map<String, String>> = _streamLogoUrls.asStateFlow()

    private val _streamHealthMap = MutableStateFlow<Map<String, StreamHealthResult>>(emptyMap())
    val streamHealthMap: StateFlow<Map<String, StreamHealthResult>> = _streamHealthMap.asStateFlow()

    private val _isTestingStreamHealth = MutableStateFlow(false)
    val isTestingStreamHealth: StateFlow<Boolean> = _isTestingStreamHealth.asStateFlow()

    private var streamHealthJob: Job? = null

    init {
        playerManager.onSavePositionRequest = { videoId, posMs, durMs, isEnded ->
            savePlaybackPosition(videoId, posMs, durMs, isEnded)
        }
        playerManager.onVideoPlaybackStarted = { videoId ->
            clearContinueWatchingSuppression(videoId)
        }
        playerManager.onPrepareVaultVideo = { video ->
            prepareVaultVideoForPlayback(video)
        }
        playerManager.playbackProfileLookup = { videoId ->
            cachedPlaybackProfiles[videoId]
        }
        playerManager.onPlaybackProfileChanged = { videoId, profile ->
            cachedPlaybackProfiles[videoId] = profile
            val updatedJson = VideoPlaybackProfileStore.serializeAll(cachedPlaybackProfiles)
            viewModelScope.launch {
                preferencesManager.setPlaybackProfilesJson(updatedJson)
            }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.autoPlayNextEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    playerManager.setAutoPlayNextEnabled(enabled)
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.volumeBoostEnabled to it.volumeBoostLevelPercent }
                .distinctUntilChanged()
                .collect { (enabled, percent) ->
                    playerManager.syncVolumeBoostPreference(enabled, percent)
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.notifyPlaybackControls }
                .distinctUntilChanged()
                .collect { enabled ->
                    playerManager.setNotifyPlaybackControlsEnabled(enabled)
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.preferredDecoderMode }
                .distinctUntilChanged()
                .collect { mode ->
                    playerManager.syncPreferredDecoderMode(mode)
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.autoReconnectStream }
                .distinctUntilChanged()
                .collect { enabled ->
                    playerManager.setAutoReconnectStreamEnabled(enabled)
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.gestureLockMode }
                .distinctUntilChanged()
                .collect { mode ->
                    playerManager.setGestureLockMode(GestureLockMode.fromStored(mode))
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.lastPlayerBrightness }
                .distinctUntilChanged()
                .collect { lvl ->
                    playerManager.rememberedBrightnessLevel = if (lvl >= 0.01f) lvl else null
                }
        }
        viewModelScope.launch {
            preferencesManager.preferencesFlow
                .map { it.playbackProfilesJson }
                .distinctUntilChanged()
                .collect { json ->
                    cachedPlaybackProfiles.clear()
                    cachedPlaybackProfiles.putAll(VideoPlaybackProfileStore.parseAll(json))
                }
        }
        loadPersistedStreamLogos()
    }

    private fun streamMetaPrefs() =
        getApplication<Application>().getSharedPreferences("to_watch_stream_meta", Context.MODE_PRIVATE)

    private fun loadPersistedStreamLogos() {
        val raw = streamMetaPrefs().getString("stream_logos_json", null) ?: return
        runCatching {
            val json = JSONObject(raw)
            val map = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = json.optString(k, "").trim()
                if (k.isNotBlank() && v.isNotBlank()) map[k] = v
            }
            _streamLogoUrls.value = map
        }
    }

    private fun persistStreamLogos(additions: Map<String, String>) {
        if (additions.isEmpty()) return
        val merged = LinkedHashMap<String, String>(_streamLogoUrls.value)
        additions.forEach { (url, logo) ->
            if (url.isNotBlank() && logo.isNotBlank()) merged[url] = logo
        }
        _streamLogoUrls.value = merged
        viewModelScope.launch(Dispatchers.IO) {
            val json = JSONObject()
            merged.entries.toList().takeLast(1500).forEach { (k, v) -> json.put(k, v) }
            streamMetaPrefs().edit().putString("stream_logos_json", json.toString()).apply()
        }
    }

    fun setLastPlayerBrightness(level: Float) {
        val clamped = level.coerceIn(0.01f, 1.0f)
        playerManager.rememberedBrightnessLevel = clamped
        viewModelScope.launch { preferencesManager.setLastPlayerBrightness(clamped) }
    }

    fun setGestureLockMode(mode: GestureLockMode) {
        playerManager.setGestureLockMode(mode)
        viewModelScope.launch { preferencesManager.setGestureLockMode(mode.storedValue) }
    }

    fun setAutoReconnectStream(enabled: Boolean) {
        playerManager.setAutoReconnectStreamEnabled(enabled)
        viewModelScope.launch { preferencesManager.setAutoReconnectStream(enabled) }
    }

    fun setCompactTvGridStreams(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setCompactTvGridStreams(enabled) }
    }

    fun testStreamsHealth(streams: List<NetworkStreamEntity>) {
        streamHealthJob?.cancel()
        if (streams.isEmpty()) return
        _isTestingStreamHealth.value = true
        val initial = _streamHealthMap.value.toMutableMap()
        streams.forEach { s ->
            initial[s.id] = StreamHealthResult(status = StreamHealthStatus.CHECKING)
        }
        _streamHealthMap.value = initial
        streamHealthJob = viewModelScope.launch {
            val semaphore = Semaphore(6)
            coroutineScope {
                streams.map { stream ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val headers = NetworkStreamUtils.jsonToHeaders(stream.headersJson)
                            val result = StreamHealthChecker.pingStream(stream.url, headers, stream.userAgent)
                            _streamHealthMap.update { cur -> cur + (stream.id to result) }
                        }
                    }
                }.awaitAll()
            }
            _isTestingStreamHealth.value = false
        }
    }

    fun cancelStreamHealthCheck() {
        streamHealthJob?.cancel()
        streamHealthJob = null
        _isTestingStreamHealth.value = false
    }

    fun clearStreamHealthResults() {
        cancelStreamHealthCheck()
        _streamHealthMap.value = emptyMap()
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

    data class VaultOperationUiState(
        val title: String,
        val subtitle: String,
        val progress: Float,
        val currentIndex: Int = 1,
        val totalCount: Int = 1,
        val isCancellable: Boolean = true,
        val isRestore: Boolean = true,
        val speedBytesPerSec: Long = 0L,
        val etaSeconds: Long = -1L
    )

    private class TransferSpeedTracker(private val totalBytesAllItems: Long) {
        private val startTimeMs = android.os.SystemClock.elapsedRealtime()
        private var smoothedRateBytesPerSec: Double = 0.0

        fun computeRateAndEta(completedPriorBytes: Long, currentItemBytes: Long): Pair<Long, Long> {
            val totalDone = (completedPriorBytes + currentItemBytes).coerceAtLeast(0L)
            val elapsedMs = (android.os.SystemClock.elapsedRealtime() - startTimeMs).coerceAtLeast(1L)
            if (elapsedMs < 150L || totalDone <= 0L) return 0L to -1L
            val instantRate = (totalDone * 1000.0) / elapsedMs
            smoothedRateBytesPerSec = if (smoothedRateBytesPerSec <= 0.0) {
                instantRate
            } else {
                smoothedRateBytesPerSec * 0.6 + instantRate * 0.4
            }
            val rateLong = smoothedRateBytesPerSec.toLong().coerceAtLeast(0L)
            val remainingBytes = (totalBytesAllItems - totalDone).coerceAtLeast(0L)
            val etaSec = if (rateLong > 0L && totalBytesAllItems > 0L) {
                (remainingBytes / rateLong).coerceAtLeast(0L)
            } else -1L
            return rateLong to etaSec
        }
    }

    private val _vaultOperationProgress = MutableStateFlow<Float?>(null)
    val vaultOperationProgress: StateFlow<Float?> = _vaultOperationProgress.asStateFlow()

    private val _vaultOperationLabel = MutableStateFlow<String?>(null)
    val vaultOperationLabel: StateFlow<String?> = _vaultOperationLabel.asStateFlow()

    private val _vaultOperationState = MutableStateFlow<VaultOperationUiState?>(null)
    val vaultOperationState: StateFlow<VaultOperationUiState?> = _vaultOperationState.asStateFlow()

    private val _vaultNoticeMessage = MutableStateFlow<String?>(null)
    val vaultNoticeMessage: StateFlow<String?> = _vaultNoticeMessage.asStateFlow()

    private var activeVaultOperationJob: Job? = null

    fun consumeVaultNotice() {
        _vaultNoticeMessage.value = null
    }

    fun cancelVaultOperation() {
        val job = activeVaultOperationJob ?: return
        job.cancel()
        activeVaultOperationJob = null
        clearVaultProgressState()
    }

    private fun updateVaultProgressState(state: VaultOperationUiState) {
        _vaultOperationState.value = state
        _vaultOperationProgress.value = state.progress
        _vaultOperationLabel.value = "${state.title}: ${state.subtitle}"
    }

    private fun clearVaultProgressState() {
        _vaultOperationState.value = null
        _vaultOperationProgress.value = null
        _vaultOperationLabel.value = null
    }

    @Volatile
    private var suppressVaultAutoLockUntilMs: Long = 0L

    fun suppressVaultAutoLockForExternalFlow(durationMs: Long = 120_000L) {
        suppressVaultAutoLockUntilMs = System.currentTimeMillis() + durationMs
    }

    fun clearVaultAutoLockSuppression() {
        suppressVaultAutoLockUntilMs = 0L
    }

    fun shouldLockVaultOnStop(isInPipMode: Boolean, isCurrentVideoPrivate: Boolean): Boolean {
        if (System.currentTimeMillis() < suppressVaultAutoLockUntilMs) {
            return false
        }
        return !isInPipMode || isCurrentVideoPrivate
    }

    private val _inactivityRemainingSeconds = MutableStateFlow(60)
    val inactivityRemainingSeconds: StateFlow<Int> = _inactivityRemainingSeconds.asStateFlow()
    private var inactivityTimerJob: Job? = null

    private var failedPinAttempts = 0
    private val _pinLockoutRemainingSeconds = MutableStateFlow(0)
    val pinLockoutRemainingSeconds: StateFlow<Int> = _pinLockoutRemainingSeconds.asStateFlow()
    private var pinLockoutJob: Job? = null

    val shareSessionState: StateFlow<TransferSessionState> = shareManager.sessionState
    val discoveredSharePeers: StateFlow<List<ShareDevicePeer>> = shareManager.discoveredPeers
    val shareDiscoveryStatus: StateFlow<com.example.share.ShareDiscoveryStatus> = shareManager.discoveryStatus
    val incomingShareRequest: StateFlow<com.example.share.IncomingTransferRequest?> = shareManager.incomingRequest
    val shareNotice: StateFlow<String?> = shareManager.shareNotice
    val shareDeviceName: String get() = shareManager.deviceName

    private val _shareSelectedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val shareSelectedVideoIds: StateFlow<Set<String>> = _shareSelectedVideoIds.asStateFlow()

    val isPreferencesLoaded: StateFlow<Boolean> = preferencesManager.preferencesFlow
        .map { true }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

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
        _librarySelectedTab.value = tab.coerceIn(0, 3)
    }

    private val excludedFoldersFlow: Flow<Set<String>> = preferences
        .map { it.excludedFolders.map { name -> name.lowercase() }.toSet() }
        .distinctUntilChanged()

    private fun isFolderExcluded(video: VideoEntity, excludedLower: Set<String>): Boolean {
        if (excludedLower.isEmpty()) return false
        return excludedLower.contains(video.folderName.lowercase()) ||
            excludedLower.contains(video.folderPath.lowercase())
    }

    // Base flows from repository (with non-destructive folder exclusion filter)
    val rawVideos: StateFlow<List<VideoEntity>> = combine(
        repository.allVisibleVideos,
        excludedFoldersFlow
    ) { videos, excluded ->
        if (excluded.isEmpty()) videos else videos.filterNot { isFolderExcluded(it, excluded) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<VideoEntity>> = combine(
        repository.continueWatchingVideos,
        excludedFoldersFlow
    ) { videos, excluded ->
        if (excluded.isEmpty()) videos else videos.filterNot { isFolderExcluded(it, excluded) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lastResumableVideo: StateFlow<VideoEntity?> = combine(continueWatching, rawVideos) { cw, raw ->
        cw.firstOrNull() ?: raw.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val favorites: StateFlow<List<VideoEntity>> = combine(
        repository.favoriteVideos,
        excludedFoldersFlow
    ) { videos, excluded ->
        if (excluded.isEmpty()) videos else videos.filterNot { isFolderExcluded(it, excluded) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchLater: StateFlow<List<VideoEntity>> = combine(
        repository.watchLaterVideos,
        excludedFoldersFlow
    ) { videos, excluded ->
        if (excluded.isEmpty()) videos else videos.filterNot { isFolderExcluded(it, excluded) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedVideos: StateFlow<List<VideoEntity>> = repository.trashedVideos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedWatchHistory: StateFlow<List<HistoryDayGroup>> = repository.getGroupedWatchHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchHistoryCount: StateFlow<Int> = groupedWatchHistory
        .map { groups -> groups.sumOf { it.items.size } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _selectedVaultVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedVaultVideoIds: StateFlow<Set<String>> = _selectedVaultVideoIds.asStateFlow()

    val hiddenVideos: StateFlow<List<VideoEntity>> = repository.hiddenVideos
        .onEach { items ->
            val validIds = items.map { it.id }.toSet()
            _selectedVaultVideoIds.update { current -> current.intersect(validIds) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFolderSummaries: StateFlow<List<FolderSummary>> = repository.getFolderSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folderSummaries: StateFlow<List<FolderSummary>> = combine(
        allFolderSummaries,
        excludedFoldersFlow
    ) { folders, excluded ->
        if (excluded.isEmpty()) folders else folders.filterNot {
            excluded.contains(it.folderName.lowercase()) || excluded.contains(it.folderPath.lowercase())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    val recommendations: StateFlow<List<SmartRecommendation>> = combine(
        repository.getSmartRecommendations(),
        excludedFoldersFlow
    ) { recs, excluded ->
        if (excluded.isEmpty()) recs else recs.filterNot { isFolderExcluded(it.video, excluded) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    private var lastObservedShareState: TransferSessionState = TransferSessionState.Idle

    private fun observeShareNotifications() {
        viewModelScope.launch {
            shareManager.sessionState.collect { state ->
                val enabled = preferences.value.notifyShareTransfers
                val app = getApplication<Application>()
                when (state) {
                    is TransferSessionState.Transferring -> {
                        ToWatchNotificationManager.notifyShareTransferProgress(
                            context = app,
                            progress = state.progress,
                            channelEnabled = enabled
                        )
                    }
                    is TransferSessionState.Completed -> {
                        if (lastObservedShareState !is TransferSessionState.Completed) {
                            ToWatchNotificationManager.notifyShareTransferCompleted(
                                context = app,
                                isSender = state.isSender,
                                fileCount = state.transferredVideos.size,
                                totalBytes = state.totalBytes,
                                channelEnabled = enabled
                            )
                        }
                    }
                    is TransferSessionState.Error -> {
                        if (lastObservedShareState !is TransferSessionState.Error) {
                            ToWatchNotificationManager.notifyShareTransferError(
                                context = app,
                                errorMessage = state.message,
                                channelEnabled = enabled
                            )
                        }
                    }
                    TransferSessionState.Idle -> {
                        if (lastObservedShareState is TransferSessionState.Transferring ||
                            lastObservedShareState is TransferSessionState.Reconnecting
                        ) {
                            ToWatchNotificationManager.cancelShareTransferNotification(app)
                        }
                    }
                    else -> {}
                }
                lastObservedShareState = state
            }
        }
    }

    init {
        observeShareNotifications()
        refreshLibrary(force = false)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.purgeExpiredTrash() }
            delay(250L)
            val currentPrefs = preferencesManager.preferencesFlow.first()
            if (currentPrefs.autoCleanCacheEnabled) {
                runCatching { repository.runAutoCleanCacheIfNeeded(currentPrefs.autoCleanThresholdMb) }
            }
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
                    val result = repository.refreshMediaLibraryDetailed()
                    lastRefreshTimestampMs = System.currentTimeMillis()
                    val currentPrefs = preferences.value
                    if (!currentPrefs.knownVideoBaselineInitialized) {
                        preferencesManager.setKnownVideoBaselineInitialized(true)
                    } else if (result.newlyAddedVideos.isNotEmpty()) {
                        ToWatchNotificationManager.notifyNewVideosScanned(
                            context = getApplication(),
                            newVideos = result.newlyAddedVideos,
                            channelEnabled = currentPrefs.notifyNewVideos
                        )
                    }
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

    fun setAutoPlayNextEnabled(enabled: Boolean) {
        playerManager.setAutoPlayNextEnabled(enabled)
        viewModelScope.launch { preferencesManager.setAutoPlayNextEnabled(enabled) }
    }

    fun setAmbientModeEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setAmbientModeEnabled(enabled) }
    }

    fun setVolumeBoostEnabled(enabled: Boolean) {
        val level = preferences.value.volumeBoostLevelPercent
        playerManager.syncVolumeBoostPreference(enabled, if (enabled && level <= 100) 135 else level)
        viewModelScope.launch { preferencesManager.setVolumeBoostEnabled(enabled) }
    }

    fun setVolumeBoostLevelPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        playerManager.syncVolumeBoostPreference(enabled = clamped > 100 || preferences.value.volumeBoostEnabled, levelPercent = clamped)
        viewModelScope.launch { preferencesManager.setVolumeBoostLevelPercent(clamped) }
    }

    fun setNotifyPlaybackControls(enabled: Boolean) {
        playerManager.setNotifyPlaybackControlsEnabled(enabled)
        viewModelScope.launch { preferencesManager.setNotifyPlaybackControls(enabled) }
    }

    fun setNotifyAppUpdates(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setNotifyAppUpdates(enabled) }
    }

    fun setNotifyShareTransfers(enabled: Boolean) {
        if (!enabled) {
            ToWatchNotificationManager.cancelShareTransferNotification(getApplication())
        }
        viewModelScope.launch { preferencesManager.setNotifyShareTransfers(enabled) }
    }

    fun setNotifyNewVideos(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setNotifyNewVideos(enabled) }
    }

    fun setAutoCleanCacheEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setAutoCleanCacheEnabled(enabled)
            if (enabled) {
                repository.runAutoCleanCacheIfNeeded(preferences.value.autoCleanThresholdMb)
                _cacheBreakdown.value = repository.getCacheBreakdown()
            }
        }
    }

    fun setAutoCleanThresholdMb(thresholdMb: Int) {
        viewModelScope.launch {
            preferencesManager.setAutoCleanThresholdMb(thresholdMb)
            if (preferences.value.autoCleanCacheEnabled) {
                repository.runAutoCleanCacheIfNeeded(thresholdMb)
                _cacheBreakdown.value = repository.getCacheBreakdown()
            }
        }
    }

    fun setPreferredDecoderMode(mode: String) {
        playerManager.setDecoderMode(mode)
        viewModelScope.launch { preferencesManager.setPreferredDecoderMode(mode) }
    }

    fun setGroupEpisodesEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setGroupEpisodesEnabled(enabled) }
    }

    fun setSubtitleBold(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSubtitleBold(enabled) }
    }

    fun setSubtitleEdgeStyle(style: String) {
        viewModelScope.launch { preferencesManager.setSubtitleEdgeStyle(style) }
    }

    fun setSubtitleBottomMarginDp(marginDp: Int) {
        viewModelScope.launch { preferencesManager.setSubtitleBottomMarginDp(marginDp) }
    }

    fun toggleExcludedFolder(folderName: String) {
        viewModelScope.launch { preferencesManager.toggleExcludedFolder(folderName) }
    }

    fun setExcludedFolders(folders: Set<String>) {
        viewModelScope.launch { preferencesManager.setExcludedFolders(folders) }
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

    fun removeHistoryItem(videoId: String) {
        viewModelScope.launch {
            repository.removeHistoryItem(videoId)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    fun toggleHideVideo(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        if (video.isHidden) {
            restoreVideoFromVault(video, onComplete)
        } else {
            moveVideoToVault(video, onComplete)
        }
    }

    fun deleteVideo(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            if (video.isHidden || video.id.startsWith("vault_")) {
                val deleted = vaultManager.deleteVaultVideo(video)
                onComplete(deleted)
                return@launch
            }
            if (video.isTrashed) {
                permanentlyDeleteFromTrash(video, onComplete)
                return@launch
            }
            playerManager.suppressAndClearIfInactive(video.id)
            val moved = repository.moveVideosToTrash(listOf(video))
            onComplete(moved > 0)
        }
    }

    fun deleteSelectedVideos() {
        viewModelScope.launch {
            val selected = _selectedVideoIds.value
            val targets = rawVideos.value.filter { selected.contains(it.id) }
            clearSelection()
            if (targets.isEmpty()) return@launch
            playerManager.suppressAllAndClearIfInactive(targets.map { it.id })
            repository.moveVideosToTrash(targets)
        }
    }

    fun restoreFromTrash(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            playerManager.unsuppressVideo(video.id)
            val restored = repository.restoreFromTrash(listOf(video))
            onComplete(restored > 0)
        }
    }

    fun restoreAllFromTrash(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val targets = trashedVideos.value
            targets.forEach { playerManager.unsuppressVideo(it.id) }
            val restored = repository.restoreFromTrash(targets)
            onComplete(restored)
        }
    }

    fun permanentlyDeleteFromTrash(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            playerManager.suppressAndClearIfInactive(video.id)
            val result = repository.deleteVideosWithConsent(listOf(video))
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                            onComplete(true)
                        }
                    },
                    onDenied = {
                        onComplete(false)
                    }
                )
            } else {
                onComplete(result.deletedImmediatelyIds.isNotEmpty())
            }
        }
    }

    fun emptyTrash(onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val targets = trashedVideos.value
            if (targets.isEmpty()) {
                onComplete(0)
                return@launch
            }
            playerManager.suppressAllAndClearIfInactive(targets.map { it.id })
            val result = repository.deleteVideosWithConsent(targets)
            val immediateCount = result.deletedImmediatelyIds.size
            if (result.pendingIntentSender != null && result.pendingVideos.isNotEmpty()) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            result.pendingVideos.forEach { repository.finalizeVideoRecordDeletion(it) }
                            onComplete(immediateCount + result.pendingVideos.size)
                        }
                    },
                    onDenied = {
                        onComplete(immediateCount)
                    }
                )
            } else {
                onComplete(immediateCount)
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

    fun toggleVaultVideoSelection(videoId: String) {
        _selectedVaultVideoIds.update { current ->
            if (current.contains(videoId)) current - videoId else current + videoId
        }
    }

    fun selectAllVaultVideos(videos: List<VideoEntity>) {
        _selectedVaultVideoIds.value = videos.map { it.id }.toSet()
    }

    fun clearVaultSelection() {
        _selectedVaultVideoIds.value = emptySet()
    }

    fun setPrivateVaultAutoLockSeconds(seconds: Int) {
        viewModelScope.launch {
            preferencesManager.setPrivateVaultAutoLockSeconds(seconds)
            if (_isPrivateVaultUnlocked.value) {
                resetInactivityTimer()
            }
        }
    }

    fun resetInactivityTimer() {
        inactivityTimerJob?.cancel()
        val timeoutSeconds = preferences.value.privateVaultAutoLockSeconds.coerceIn(30, 300)
        if (_isPrivateVaultUnlocked.value) {
            _inactivityRemainingSeconds.value = timeoutSeconds
            inactivityTimerJob = viewModelScope.launch {
                while (_inactivityRemainingSeconds.value > 0) {
                    delay(1000L)
                    _inactivityRemainingSeconds.value -= 1
                }
                lockPrivateVault()
            }
        } else {
            _inactivityRemainingSeconds.value = timeoutSeconds
        }
    }

    private fun startPinLockoutCountdown() {
        pinLockoutJob?.cancel()
        _pinLockoutRemainingSeconds.value = 30
        pinLockoutJob = viewModelScope.launch {
            while (_pinLockoutRemainingSeconds.value > 0) {
                delay(1000L)
                _pinLockoutRemainingSeconds.value -= 1
            }
        }
    }

    fun unlockPrivateVault(pin: String): Boolean {
        if (!isPreferencesLoaded.value) return false
        if (_pinLockoutRemainingSeconds.value > 0) return false
        if (pin.length != 4 || !pin.all { it.isDigit() }) return false

        val savedPin = preferences.value.privateVaultPin
        val savedSalt = preferences.value.privateVaultSalt
        if (savedPin.isEmpty()) return false

        val verified = if (savedSalt.isEmpty()) {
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
            failedPinAttempts = 0
            pinLockoutJob?.cancel()
            _pinLockoutRemainingSeconds.value = 0
            vaultManager.setSessionUnlocked(true)
            _isPrivateVaultUnlocked.value = true
            resetInactivityTimer()
        } else {
            failedPinAttempts += 1
            if (failedPinAttempts >= 5) {
                failedPinAttempts = 0
                startPinLockoutCountdown()
            }
        }
        return verified
    }

    fun setupPrivateVaultPin(pin: String, unlockAfterSave: Boolean = true, onComplete: () -> Unit = {}) {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return
        viewModelScope.launch {
            vaultManager.savePin(pin)
            failedPinAttempts = 0
            pinLockoutJob?.cancel()
            _pinLockoutRemainingSeconds.value = 0
            if (unlockAfterSave) {
                vaultManager.setSessionUnlocked(true)
                _isPrivateVaultUnlocked.value = true
                resetInactivityTimer()
            }
            onComplete()
        }
    }

    fun changePrivateVaultPin(currentPin: String, newPin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val changed = vaultManager.changePin(currentPin, newPin)
            onResult(changed)
        }
    }

    fun unlockPrivateVaultWithBiometrics() {
        if (!isPreferencesLoaded.value) return
        val prefs = preferences.value
        if (!prefs.privateVaultBiometric || prefs.privateVaultPin.isEmpty()) return
        failedPinAttempts = 0
        pinLockoutJob?.cancel()
        _pinLockoutRemainingSeconds.value = 0
        vaultManager.setSessionUnlocked(true)
        _isPrivateVaultUnlocked.value = true
        resetInactivityTimer()
    }

    fun lockPrivateVault() {
        vaultManager.setSessionUnlocked(false)
        _isPrivateVaultUnlocked.value = false
        _selectedVaultVideoIds.value = emptySet()
        inactivityTimerJob?.cancel()
        _inactivityRemainingSeconds.value = preferences.value.privateVaultAutoLockSeconds.coerceIn(30, 300)
        playerManager.stopAndClearHiddenPlayback()
        vaultManager.clearPlaybackCache()
    }

    fun moveVideoToVault(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        if (activeVaultOperationJob?.isActive == true) {
            _vaultNoticeMessage.value = "Another vault operation is already in progress"
            onComplete(false)
            return
        }
        activeVaultOperationJob = viewModelScope.launch {
            val tracker = TransferSpeedTracker(video.fileSize.coerceAtLeast(0L))
            var latestProgress = 0.05f
            updateVaultProgressState(
                VaultOperationUiState(
                    title = "Encrypting to Vault",
                    subtitle = video.title,
                    progress = latestProgress,
                    isCancellable = true,
                    isRestore = false
                )
            )
            val result = try {
                vaultManager.moveVideoToVault(
                    video = video,
                    onProgress = { progress ->
                        latestProgress = progress
                        val cur = _vaultOperationState.value
                        updateVaultProgressState(
                            VaultOperationUiState(
                                title = "Encrypting to Vault",
                                subtitle = video.title,
                                progress = progress,
                                isCancellable = true,
                                isRestore = false,
                                speedBytesPerSec = cur?.speedBytesPerSec ?: 0L,
                                etaSeconds = cur?.etaSeconds ?: -1L
                            )
                        )
                    },
                    onBytesProgress = { processed, _ ->
                        val (rate, eta) = tracker.computeRateAndEta(0L, processed)
                        updateVaultProgressState(
                            VaultOperationUiState(
                                title = "Encrypting to Vault",
                                subtitle = video.title,
                                progress = latestProgress,
                                isCancellable = true,
                                isRestore = false,
                                speedBytesPerSec = rate,
                                etaSeconds = eta
                            )
                        )
                    }
                )
            } catch (_: CancellationException) {
                _vaultNoticeMessage.value = "Encryption cancelled"
                onComplete(false)
                return@launch
            } finally {
                clearVaultProgressState()
                activeVaultOperationJob = null
            }
            if (result.success && result.pendingDeleteIntentSender != null) {
                _pendingMediaConsent.value = PendingMediaConsentRequest(
                    intentSender = result.pendingDeleteIntentSender,
                    onApproved = {
                        viewModelScope.launch {
                            repository.finalizeVideoRecordDeletion(video)
                            onComplete(true)
                        }
                    },
                    onDenied = {
                        viewModelScope.launch {
                            result.vaultVideo?.let { vaultManager.deleteVaultVideo(it) }
                            onComplete(false)
                        }
                    }
                )
            } else {
                onComplete(result.success)
            }
        }
    }

    fun moveVideosToVault(videos: List<VideoEntity>, onComplete: (movedCount: Int, pendingConsentCount: Int) -> Unit = { _, _ -> }) {
        if (videos.isEmpty()) {
            onComplete(0, 0)
            return
        }
        if (activeVaultOperationJob?.isActive == true) {
            _vaultNoticeMessage.value = "Another vault operation is already in progress"
            onComplete(0, 0)
            return
        }
        activeVaultOperationJob = viewModelScope.launch {
            var completedCount = 0
            val pendingPairs = mutableListOf<Pair<VideoEntity, VideoEntity>>()
            val total = videos.size.coerceAtLeast(1)
            val batchBuffers = SecureVaultManager.CipherIoBuffers()
            val tracker = TransferSpeedTracker(videos.sumOf { it.fileSize.coerceAtLeast(0L) })
            var completedBytes = 0L
            try {
                videos.forEachIndexed { idx, video ->
                    var latestSingleProgress = 0.03f
                    updateVaultProgressState(
                        VaultOperationUiState(
                            title = "Encrypting to Vault",
                            subtitle = video.title,
                            progress = ((idx.toFloat() / total) + 0.03f).coerceIn(0f, 0.99f),
                            currentIndex = idx + 1,
                            totalCount = total,
                            isCancellable = true,
                            isRestore = false
                        )
                    )
                    val res = vaultManager.moveVideoToVault(
                        video = video,
                        ioBuffers = batchBuffers,
                        onProgress = { singleProgress ->
                            latestSingleProgress = singleProgress
                            val cur = _vaultOperationState.value
                            updateVaultProgressState(
                                VaultOperationUiState(
                                    title = "Encrypting to Vault",
                                    subtitle = video.title,
                                    progress = ((idx + singleProgress) / total).coerceIn(0f, 0.99f),
                                    currentIndex = idx + 1,
                                    totalCount = total,
                                    isCancellable = true,
                                    isRestore = false,
                                    speedBytesPerSec = cur?.speedBytesPerSec ?: 0L,
                                    etaSeconds = cur?.etaSeconds ?: -1L
                                )
                            )
                        },
                        onBytesProgress = { processed, _ ->
                            val (rate, eta) = tracker.computeRateAndEta(completedBytes, processed)
                            updateVaultProgressState(
                                VaultOperationUiState(
                                    title = "Encrypting to Vault",
                                    subtitle = video.title,
                                    progress = ((idx + latestSingleProgress) / total).coerceIn(0f, 0.99f),
                                    currentIndex = idx + 1,
                                    totalCount = total,
                                    isCancellable = true,
                                    isRestore = false,
                                    speedBytesPerSec = rate,
                                    etaSeconds = eta
                                )
                            )
                        }
                    )
                    completedBytes += video.fileSize.coerceAtLeast(0L)
                    if (res.success) {
                        if (res.pendingDeleteIntentSender != null && res.vaultVideo != null) {
                            pendingPairs.add(video to res.vaultVideo)
                        } else {
                            completedCount++
                        }
                    }
                }
            } catch (_: CancellationException) {
                _vaultNoticeMessage.value = if (completedCount > 0) {
                    "Encryption cancelled after $completedCount video(s)"
                } else {
                    "Encryption cancelled"
                }
                onComplete(completedCount, 0)
                return@launch
            } finally {
                clearVaultProgressState()
                activeVaultOperationJob = null
            }

            if (pendingPairs.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = pendingPairs.map { Uri.parse(it.first.uri) }
                val sender = runCatching {
                    MediaStore.createDeleteRequest(getApplication<Application>().contentResolver, uris).intentSender
                }.getOrNull()
                if (sender != null) {
                    _pendingMediaConsent.value = PendingMediaConsentRequest(
                        intentSender = sender,
                        onApproved = {
                            viewModelScope.launch {
                                pendingPairs.forEach { (orig, _) ->
                                    repository.finalizeVideoRecordDeletion(orig)
                                }
                                onComplete(completedCount + pendingPairs.size, 0)
                            }
                        },
                        onDenied = {
                            viewModelScope.launch {
                                pendingPairs.forEach { (_, vaultVid) ->
                                    vaultManager.deleteVaultVideo(vaultVid)
                                }
                                onComplete(completedCount, 0)
                            }
                        }
                    )
                    onComplete(completedCount, pendingPairs.size)
                    return@launch
                }
            }
            onComplete(completedCount, 0)
        }
    }

    fun importExternalUrisToVault(uris: List<Uri>, onComplete: (Int) -> Unit = {}) {
        if (uris.isEmpty()) {
            onComplete(0)
            return
        }
        if (activeVaultOperationJob?.isActive == true) {
            _vaultNoticeMessage.value = "Another vault operation is already in progress"
            onComplete(0)
            return
        }
        activeVaultOperationJob = viewModelScope.launch {
            var imported = 0
            val total = uris.size.coerceAtLeast(1)
            try {
                uris.forEachIndexed { idx, uri ->
                    updateVaultProgressState(
                        VaultOperationUiState(
                            title = "Importing to Vault",
                            subtitle = "Video ${idx + 1} of $total",
                            progress = ((idx.toFloat() / total) + 0.03f).coerceIn(0f, 0.99f),
                            currentIndex = idx + 1,
                            totalCount = total,
                            isCancellable = true,
                            isRestore = false
                        )
                    )
                    val entity = vaultManager.importExternalUriToVault(uri) { singleProgress ->
                        updateVaultProgressState(
                            VaultOperationUiState(
                                title = "Importing to Vault",
                                subtitle = "Video ${idx + 1} of $total",
                                progress = ((idx + singleProgress) / total).coerceIn(0f, 0.99f),
                                currentIndex = idx + 1,
                                totalCount = total,
                                isCancellable = true,
                                isRestore = false
                            )
                        )
                    }
                    if (entity != null) {
                        imported++
                    }
                }
            } catch (_: CancellationException) {
                _vaultNoticeMessage.value = if (imported > 0) {
                    "Import cancelled after $imported video(s)"
                } else {
                    "Import cancelled"
                }
                onComplete(imported)
                return@launch
            } finally {
                clearVaultProgressState()
                activeVaultOperationJob = null
            }
            onComplete(imported)
        }
    }

    fun restoreVideoFromVault(video: VideoEntity, onComplete: (Boolean) -> Unit = {}) {
        if (activeVaultOperationJob?.isActive == true) {
            _vaultNoticeMessage.value = "Another vault operation is already in progress"
            onComplete(false)
            return
        }
        activeVaultOperationJob = viewModelScope.launch {
            val tracker = TransferSpeedTracker(video.fileSize.coerceAtLeast(0L))
            var latestProgress = 0.04f
            updateVaultProgressState(
                VaultOperationUiState(
                    title = "Restoring Video",
                    subtitle = video.title,
                    progress = latestProgress,
                    currentIndex = 1,
                    totalCount = 1,
                    isCancellable = true,
                    isRestore = true
                )
            )
            var wasCancelled = false
            val outcome = try {
                vaultManager.restoreVideoToGalleryDetailed(
                    vaultVideo = video,
                    onProgress = { progress ->
                        latestProgress = progress
                        val cur = _vaultOperationState.value
                        updateVaultProgressState(
                            VaultOperationUiState(
                                title = "Restoring Video",
                                subtitle = video.title,
                                progress = progress,
                                currentIndex = 1,
                                totalCount = 1,
                                isCancellable = true,
                                isRestore = true,
                                speedBytesPerSec = cur?.speedBytesPerSec ?: 0L,
                                etaSeconds = cur?.etaSeconds ?: -1L
                            )
                        )
                    },
                    onBytesProgress = { processed, _ ->
                        val (rate, eta) = tracker.computeRateAndEta(0L, processed)
                        updateVaultProgressState(
                            VaultOperationUiState(
                                title = "Restoring Video",
                                subtitle = video.title,
                                progress = latestProgress,
                                currentIndex = 1,
                                totalCount = 1,
                                isCancellable = true,
                                isRestore = true,
                                speedBytesPerSec = rate,
                                etaSeconds = eta
                            )
                        )
                    }
                )
            } catch (_: CancellationException) {
                wasCancelled = true
                _vaultNoticeMessage.value = "Unhide cancelled — encrypted video kept safe"
                onComplete(false)
                return@launch
            } finally {
                clearVaultProgressState()
                activeVaultOperationJob = null
            }
            if (!wasCancelled) {
                if (outcome.success) {
                    if (outcome.restoredVideo?.id?.startsWith("restored_") == true) {
                        viewModelScope.launch { runCatching { repository.refreshMediaLibrary() } }
                    }
                    _vaultNoticeMessage.value = "Restored to ${outcome.destinationLabel}"
                } else {
                    _vaultNoticeMessage.value = when (outcome.status) {
                        RestoreStatus.INSUFFICIENT_STORAGE -> "Not enough free storage space to unhide"
                        RestoreStatus.SOURCE_MISSING -> "Encrypted vault file not found"
                        else -> outcome.errorDetail ?: "Failed to restore video"
                    }
                }
                onComplete(outcome.success)
            }
        }
    }

    fun restoreVaultVideos(videos: List<VideoEntity>, onComplete: (restored: Int, total: Int) -> Unit = { _, _ -> }) {
        if (videos.isEmpty()) {
            onComplete(0, 0)
            return
        }
        if (activeVaultOperationJob?.isActive == true) {
            _vaultNoticeMessage.value = "Another vault operation is already in progress"
            onComplete(0, videos.size)
            return
        }
        activeVaultOperationJob = viewModelScope.launch {
            var restored = 0
            var needsBackgroundSync = false
            var storageError = false
            var lastDest = "Movies"
            val total = videos.size
            var wasCancelled = false
            val batchBuffers = SecureVaultManager.CipherIoBuffers()
            val tracker = TransferSpeedTracker(videos.sumOf { it.fileSize.coerceAtLeast(0L) })
            var completedBytes = 0L
            try {
                videos.forEachIndexed { idx, vid ->
                    var latestSingleProgress = 0.02f
                    updateVaultProgressState(
                        VaultOperationUiState(
                            title = "Restoring Videos",
                            subtitle = vid.title,
                            progress = ((idx.toFloat() / total) + 0.02f).coerceIn(0f, 0.99f),
                            currentIndex = idx + 1,
                            totalCount = total,
                            isCancellable = true,
                            isRestore = true
                        )
                    )
                    val outcome = vaultManager.restoreVideoToGalleryDetailed(
                        vaultVideo = vid,
                        ioBuffers = batchBuffers,
                        onProgress = { singleProgress ->
                            latestSingleProgress = singleProgress
                            val cur = _vaultOperationState.value
                            updateVaultProgressState(
                                VaultOperationUiState(
                                    title = "Restoring Videos",
                                    subtitle = vid.title,
                                    progress = ((idx + singleProgress) / total).coerceIn(0f, 0.99f),
                                    currentIndex = idx + 1,
                                    totalCount = total,
                                    isCancellable = true,
                                    isRestore = true,
                                    speedBytesPerSec = cur?.speedBytesPerSec ?: 0L,
                                    etaSeconds = cur?.etaSeconds ?: -1L
                                )
                            )
                        },
                        onBytesProgress = { processed, _ ->
                            val (rate, eta) = tracker.computeRateAndEta(completedBytes, processed)
                            updateVaultProgressState(
                                VaultOperationUiState(
                                    title = "Restoring Videos",
                                    subtitle = vid.title,
                                    progress = ((idx + latestSingleProgress) / total).coerceIn(0f, 0.99f),
                                    currentIndex = idx + 1,
                                    totalCount = total,
                                    isCancellable = true,
                                    isRestore = true,
                                    speedBytesPerSec = rate,
                                    etaSeconds = eta
                                )
                            )
                        }
                    )
                    completedBytes += vid.fileSize.coerceAtLeast(0L)
                    if (outcome.success) {
                        restored++
                        lastDest = outcome.destinationLabel
                        if (outcome.restoredVideo?.id?.startsWith("restored_") == true) {
                            needsBackgroundSync = true
                        }
                    } else if (outcome.status == RestoreStatus.INSUFFICIENT_STORAGE) {
                        storageError = true
                    }
                }
            } catch (_: CancellationException) {
                wasCancelled = true
                if (restored > 0 && needsBackgroundSync) {
                    viewModelScope.launch {
                        runCatching { repository.refreshMediaLibrary() }
                    }
                }
                _vaultNoticeMessage.value = if (restored > 0) {
                    "Unhide cancelled — $restored restored, remaining kept encrypted"
                } else {
                    "Unhide cancelled — encrypted videos kept safe"
                }
                onComplete(restored, total)
                return@launch
            } finally {
                clearVaultProgressState()
                activeVaultOperationJob = null
                _selectedVaultVideoIds.value = emptySet()
            }
            if (!wasCancelled) {
                if (restored > 0 && needsBackgroundSync) {
                    viewModelScope.launch {
                        runCatching { repository.refreshMediaLibrary() }
                    }
                }
                _vaultNoticeMessage.value = when {
                    storageError && restored == 0 -> "Not enough free storage space to unhide"
                    restored == 1 && total == 1 -> "Restored to $lastDest"
                    restored > 0 -> "Restored $restored of $total videos to Gallery"
                    else -> "Failed to restore selected videos"
                }
                onComplete(restored, total)
            }
        }
    }

    fun deleteVaultVideo(video: VideoEntity) {
        viewModelScope.launch {
            vaultManager.deleteVaultVideo(video)
        }
    }

    fun deleteVaultVideos(videos: List<VideoEntity>, onComplete: (Int) -> Unit = {}) {
        if (videos.isEmpty()) {
            onComplete(0)
            return
        }
        viewModelScope.launch {
            var deleted = 0
            videos.forEach { vid ->
                if (vaultManager.deleteVaultVideo(vid)) deleted++
            }
            _selectedVaultVideoIds.value = emptySet()
            onComplete(deleted)
        }
    }

    suspend fun prepareVaultVideoForPlayback(video: VideoEntity): VideoEntity? {
        if (!video.uri.endsWith(".enc", ignoreCase = true) && !vaultManager.hasEncryptedVaultFile(video)) {
            return video
        }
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
        if (NetworkStreamUtils.isStreamVideoId(videoId)) {
            val isLive = playerManager.uiState.value.isLiveStream
            if (isLive) return
            val streamId = NetworkStreamUtils.streamIdFromVideoId(videoId)
            val safePos = if (isEnded) 0L else positionMs.coerceAtLeast(0L)
            viewModelScope.launch {
                withContext(NonCancellable) {
                    runCatching {
                        repository.updateNetworkStreamPlayback(
                            id = streamId,
                            positionMs = safePos,
                            durationMs = durationMs.coerceAtLeast(0L),
                            isLive = false
                        )
                    }
                }
            }
            return
        }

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
        val isPrivate = state.currentVideo?.let { it.isHidden || it.id.startsWith("vault_") } == true
        if (!isPrivate && state.isMiniPopupActive) {
            return
        }
        if (ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = state.isAudioOnly,
                isInPipMode = false,
                backgroundPlaybackEnabled = false,
                isPrivateVideo = isPrivate
            )
        ) {
            playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
        }
    }

    fun setAutoEnterPipEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setAutoEnterPipEnabled(enabled)
        }
    }

    fun handleAppBackgrounded(isInPipMode: Boolean, isPlayerScreenActive: Boolean = true) {
        val state = playerManager.uiState.value
        val prog = playerManager.progressState.value
        val vid = state.currentVideo?.id
        val isPrivate = state.currentVideo?.let { it.isHidden || it.id.startsWith("vault_") } == true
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
        val allowBgPlayback = preferences.value.backgroundPlayback || preferences.value.autoEnterPipEnabled && isInPipMode
        if (ToWatchPlayerManager.shouldPausePlayback(
                isAudioOnly = state.isAudioOnly,
                isInPipMode = isInPipMode,
                backgroundPlaybackEnabled = allowBgPlayback,
                isPrivateVideo = isPrivate
            )
        ) {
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
    private var updateDownloadJob: Job? = null

    fun checkForAppUpdates(silent: Boolean = false) {
        val current = _updateState.value
        if (current is AppUpdateState.Downloading || current is AppUpdateState.ReadyToInstall) {
            return
        }
        if (silent) {
            if (current !is AppUpdateState.Idle || updateCheckJob?.isActive == true) return
            updateCheckJob = viewModelScope.launch {
                val result = AppUpdateChecker.checkGitHubRelease(
                    installedVersion = BuildConfig.VERSION_NAME,
                    preferDebugAsset = BuildConfig.DEBUG
                )
                // Only surface silent background results when they confirm status; keep offline errors quiet
                if (result !is AppUpdateState.Error) {
                    _updateState.value = result
                    _lastUpdateCheckedAtMs.value = System.currentTimeMillis()
                    if (result is AppUpdateState.UpdateAvailable) {
                        maybeNotifyAppUpdate(result)
                    }
                }
            }
            return
        }

        if (current is AppUpdateState.Checking) return
        updateCheckJob?.cancel()
        _updateState.value = AppUpdateState.Checking
        updateCheckJob = viewModelScope.launch {
            val result = AppUpdateChecker.checkGitHubRelease(
                installedVersion = BuildConfig.VERSION_NAME,
                preferDebugAsset = BuildConfig.DEBUG
            )
            _updateState.value = result
            _lastUpdateCheckedAtMs.value = System.currentTimeMillis()
            if (result is AppUpdateState.UpdateAvailable) {
                maybeNotifyAppUpdate(result)
            }
        }
    }

    private suspend fun maybeNotifyAppUpdate(update: AppUpdateState.UpdateAvailable) {
        val currentPrefs = preferences.value
        if (ToWatchNotificationManager.shouldNotifyForUpdate(
                latestVersion = update.latestVersion,
                lastNotifiedVersion = currentPrefs.lastNotifiedUpdateVersion,
                notifyUpdatesEnabled = currentPrefs.notifyAppUpdates
            )
        ) {
            val dispatched = ToWatchNotificationManager.notifyAppUpdateAvailable(
                context = getApplication(),
                update = update,
                channelEnabled = currentPrefs.notifyAppUpdates
            )
            if (dispatched) {
                preferencesManager.setLastNotifiedUpdateVersion(update.latestVersion)
            }
        }
    }

    fun startApkDownload(update: AppUpdateState.UpdateAvailable) {
        if (_updateState.value is AppUpdateState.Downloading) return
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        _updateState.value = AppUpdateState.Downloading(
            update = update,
            bytesDownloaded = 0L,
            totalBytes = update.apkSizeBytes
        )
        updateDownloadJob = viewModelScope.launch {
            val outcome = ApkUpdateInstaller.downloadAndVerifyApk(
                context = getApplication(),
                update = update
            ) { downloaded, total ->
                if (_updateState.value is AppUpdateState.Downloading) {
                    _updateState.value = AppUpdateState.Downloading(
                        update = update,
                        bytesDownloaded = downloaded,
                        totalBytes = total
                    )
                }
            }
            when (outcome) {
                is ApkUpdateInstaller.DownloadOutcome.Success -> {
                    _updateState.value = AppUpdateState.ReadyToInstall(
                        update = update,
                        apkFilePath = outcome.apkFile.absolutePath,
                        fileSizeBytes = outcome.apkFile.length()
                    )
                }
                is ApkUpdateInstaller.DownloadOutcome.Failure -> {
                    _updateState.value = AppUpdateState.Error(
                        message = outcome.message,
                        failedUpdate = update
                    )
                }
            }
        }
    }

    fun cancelApkDownload() {
        val current = _updateState.value
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        ApkUpdateInstaller.clearPendingPartFiles(getApplication())
        if (current is AppUpdateState.Downloading) {
            _updateState.value = current.update
        }
    }

    fun retryUpdateAction() {
        val current = _updateState.value
        val failedUpdate = (current as? AppUpdateState.Error)?.failedUpdate
        if (failedUpdate != null) {
            startApkDownload(failedUpdate)
        } else {
            checkForAppUpdates(silent = false)
        }
    }

    @VisibleForTesting
    fun clearForTesting() {
        onCleared()
        viewModelScope.coroutineContext[Job]?.cancelChildren()
        playerManager.resetTimersForTesting()
    }

    override fun onCleared() {
        super.onCleared()
        inactivityTimerJob?.cancel()
        inactivityTimerJob = null
        pinLockoutJob?.cancel()
        pinLockoutJob = null
        updateCheckJob?.cancel()
        updateCheckJob = null
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        activeVaultOperationJob?.cancel()
        activeVaultOperationJob = null
        playerManager.onSavePositionRequest = null
        playerManager.onVideoPlaybackStarted = null
        playerManager.onPrepareVaultVideo = null
        val state = playerManager.uiState.value
        if (!state.isAudioOnly) {
            playerManager.pausePlayback(resetAudioOnly = false, saveProgress = false)
        }
        shareManager.release()
    }

    val networkStreams: StateFlow<List<NetworkStreamEntity>> = repository.allNetworkStreams
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val streamPlaylists: StateFlow<List<StreamPlaylistEntity>> = repository.allStreamPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val epgEntries: StateFlow<List<EpgEntryEntity>> = repository.allEpgEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val favoriteOrPinnedStreams: StateFlow<List<NetworkStreamEntity>> = networkStreams
        .map { list -> list.filter { it.isPinned || it.isFavorite } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    fun observeChapters(videoId: String): Flow<List<VideoChapterEntity>> =
        repository.observeChaptersForVideo(videoId)

    fun addVideoChapter(videoId: String, title: String, timestampMs: Long, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val id = repository.addVideoChapter(videoId, title, timestampMs)
            onDone(id)
        }
    }

    fun deleteVideoChapter(chapterId: Long) {
        viewModelScope.launch {
            repository.deleteVideoChapter(chapterId)
        }
    }

    fun saveAndPlayNetworkStream(
        existingId: String? = null,
        url: String,
        title: String? = null,
        groupTitle: String? = null,
        userAgent: String? = null,
        headersText: String = "",
        isLiveHint: Boolean = false,
        saveToLibrary: Boolean = true,
        playImmediately: Boolean = true,
        onResult: (Result<VideoEntity>) -> Unit = {}
    ) {
        val validation = NetworkStreamUtils.validateStreamUrl(url)
        if (!validation.isValid) {
            onResult(Result.failure(IllegalArgumentException(validation.errorMessage ?: "Invalid stream URL")))
            return
        }
        val headersMap = NetworkStreamUtils.parseCustomHeaders(headersText)
        val headersJson = NetworkStreamUtils.headersToJson(headersMap)
        val resolvedTitle = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: NetworkStreamUtils.deriveTitleFromUrl(validation.normalizedUrl)
        val resolvedId = existingId?.takeIf { it.isNotBlank() }
            ?: "ns_${validation.normalizedUrl.hashCode().toUInt().toString(16)}"
        val resolvedLive = isLiveHint || validation.protocol == StreamProtocol.RTSP

        val entity = NetworkStreamEntity(
            id = resolvedId,
            url = validation.normalizedUrl,
            title = resolvedTitle,
            protocol = validation.protocol.name,
            groupTitle = groupTitle?.trim()?.takeIf { it.isNotEmpty() },
            userAgent = userAgent?.trim()?.takeIf { it.isNotEmpty() },
            headersJson = headersJson,
            isLive = resolvedLive,
            lastPlayedAt = if (playImmediately) System.currentTimeMillis() else 0L
        )

        viewModelScope.launch {
            val finalEntity = if (saveToLibrary) {
                repository.upsertNetworkStream(entity)
            } else {
                entity
            }
            val videoEntity = MediaRepository.networkStreamToVideoEntity(finalEntity)
            if (playImmediately) {
                val mergedHeaders = NetworkStreamUtils.jsonToHeaders(finalEntity.headersJson)
                val resumePos = if (finalEntity.isLive) 0L else finalEntity.lastPositionMs
                playerManager.registerStreamQueueMetadata(listOf(finalEntity))
                playerManager.setQueue(listOf(videoEntity), 0)
                playerManager.playNetworkStream(
                    video = videoEntity,
                    userAgent = finalEntity.userAgent,
                    headers = mergedHeaders,
                    isLiveHint = finalEntity.isLive,
                    startPositionMs = resumePos
                )
            }
            onResult(Result.success(videoEntity))
        }
    }

    fun playSavedNetworkStream(stream: NetworkStreamEntity, onReady: (VideoEntity) -> Unit) {
        playStreamQueue(listOf(stream), 0, onReady)
    }

    fun playStreamQueue(
        streams: List<NetworkStreamEntity>,
        startIndex: Int,
        onReady: (VideoEntity) -> Unit = {}
    ) {
        if (streams.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, streams.lastIndex)
        val target = streams[safeIdx]
        viewModelScope.launch {
            val updatedTarget = target.copy(lastPlayedAt = System.currentTimeMillis())
            repository.upsertNetworkStream(updatedTarget)
            preferencesManager.setLastStreamId(updatedTarget.id)
            val updatedList = streams.mapIndexed { idx, s -> if (idx == safeIdx) updatedTarget else s }
            val videoQueue = updatedList.map { MediaRepository.networkStreamToVideoEntity(it) }
            val videoEntity = videoQueue[safeIdx]
            val headers = NetworkStreamUtils.jsonToHeaders(updatedTarget.headersJson)
            val startPos = if (updatedTarget.isLive) 0L else updatedTarget.lastPositionMs
            playerManager.registerStreamQueueMetadata(updatedList)
            playerManager.setQueue(videoQueue, safeIdx)
            playerManager.playNetworkStream(
                video = videoEntity,
                userAgent = updatedTarget.userAgent,
                headers = headers,
                isLiveHint = updatedTarget.isLive,
                startPositionMs = startPos
            )
            onReady(videoEntity)
        }
    }

    suspend fun resolveStreamVideoById(streamVideoId: String): NetworkStreamEntity? {
        if (!NetworkStreamUtils.isStreamVideoId(streamVideoId)) return null
        val streamId = NetworkStreamUtils.streamIdFromVideoId(streamVideoId)
        return repository.getNetworkStreamById(streamId)
    }

    fun toggleNetworkStreamFavorite(stream: NetworkStreamEntity) {
        viewModelScope.launch {
            repository.setNetworkStreamFavorite(stream.id, !stream.isFavorite)
        }
    }

    fun toggleNetworkStreamPinned(stream: NetworkStreamEntity) {
        viewModelScope.launch {
            repository.setNetworkStreamPinned(stream.id, !stream.isPinned)
        }
    }

    fun deleteNetworkStream(stream: NetworkStreamEntity) {
        viewModelScope.launch {
            repository.deleteNetworkStream(stream.id)
        }
    }

    fun deleteStreamsBatch(ids: Collection<String>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteNetworkStreamsByIds(ids)
            onDone()
        }
    }

    fun setStreamsFavoriteBatch(ids: Collection<String>, isFavorite: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.setNetworkStreamsFavoriteBatch(ids, isFavorite)
            onDone()
        }
    }

    fun setStreamsPinnedBatch(ids: Collection<String>, isPinned: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.setNetworkStreamsPinnedBatch(ids, isPinned)
            onDone()
        }
    }

    fun importM3uPlaylistFromContent(
        content: String,
        baseUrl: String? = null,
        playlistName: String? = null,
        epgUrl: String? = null,
        existingPlaylistId: String? = null,
        onComplete: (Result<Int>) -> Unit
    ) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) {
                NetworkStreamUtils.parseM3uPlaylist(content, baseUrl)
            }
            if (parsed.isEmpty()) {
                onComplete(Result.failure(IllegalStateException("No playable stream entries found in playlist.")))
                return@launch
            }
            val now = System.currentTimeMillis()
            val resolvedPlaylistId = existingPlaylistId?.takeIf { it.isNotBlank() }
                ?: if (!playlistName.isNullOrBlank() || !baseUrl.isNullOrBlank()) {
                    "pl_${(playlistName ?: baseUrl ?: now.toString()).hashCode().toUInt().toString(16)}"
                } else null

            if (resolvedPlaylistId != null) {
                val safeName = playlistName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: baseUrl?.let { NetworkStreamUtils.deriveTitleFromUrl(it) }
                    ?: "IPTV Playlist"
                val existing = repository.getStreamPlaylistById(resolvedPlaylistId)
                repository.upsertStreamPlaylist(
                    StreamPlaylistEntity(
                        id = resolvedPlaylistId,
                        name = safeName,
                        sourceUrl = baseUrl ?: existing?.sourceUrl,
                        epgUrl = epgUrl?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.epgUrl,
                        userAgent = existing?.userAgent,
                        headersJson = existing?.headersJson.orEmpty(),
                        lastRefreshedAt = now,
                        createdAt = existing?.createdAt ?: now
                    )
                )
            }

            val entities = parsed.mapIndexed { index, entry ->
                NetworkStreamEntity(
                    id = "ns_${entry.url.hashCode().toUInt().toString(16)}",
                    url = entry.url,
                    title = entry.title,
                    protocol = entry.protocol.name,
                    groupTitle = entry.groupTitle,
                    userAgent = entry.userAgent,
                    headersJson = NetworkStreamUtils.headersToJson(entry.headers),
                    isLive = entry.isLive,
                    createdAt = now - index,
                    playlistId = resolvedPlaylistId,
                    epgChannelId = entry.epgChannelId
                )
            }
            val logoAdditions = LinkedHashMap<String, String>()
            parsed.forEach { entry ->
                val logo = entry.logoUrl?.trim()
                if (!logo.isNullOrEmpty()) logoAdditions[entry.url] = logo
            }
            if (logoAdditions.isNotEmpty()) {
                persistStreamLogos(logoAdditions)
            }
            if (resolvedPlaylistId != null && existingPlaylistId != null) {
                repository.replaceStreamsForPlaylist(resolvedPlaylistId, entities)
            } else {
                repository.upsertNetworkStreams(entities)
            }

            val targetEpg = epgUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (resolvedPlaylistId != null && targetEpg != null) {
                refreshEpgForPlaylistInternal(resolvedPlaylistId, targetEpg, null, emptyMap())
            }

            onComplete(Result.success(entities.size))
        }
    }

    fun importM3uPlaylistFromUrl(
        playlistUrl: String,
        playlistName: String? = null,
        epgUrl: String? = null,
        userAgent: String? = null,
        headersText: String = "",
        existingPlaylistId: String? = null,
        onComplete: (Result<Int>) -> Unit
    ) {
        val validation = NetworkStreamUtils.validateStreamUrl(playlistUrl)
        if (!validation.isValid) {
            onComplete(Result.failure(IllegalArgumentException(validation.errorMessage ?: "Invalid playlist URL")))
            return
        }
        val headers = NetworkStreamUtils.parseCustomHeaders(headersText)
        viewModelScope.launch {
            val fetched = repository.fetchRemoteText(
                url = validation.normalizedUrl,
                userAgent = userAgent,
                headers = headers
            )
            fetched.fold(
                onSuccess = { body ->
                    importM3uPlaylistFromContent(
                        content = body,
                        baseUrl = validation.normalizedUrl,
                        playlistName = playlistName,
                        epgUrl = epgUrl,
                        existingPlaylistId = existingPlaylistId,
                        onComplete = onComplete
                    )
                },
                onFailure = { err ->
                    onComplete(Result.failure(err))
                }
            )
        }
    }

    fun refreshStreamPlaylist(playlist: StreamPlaylistEntity, onComplete: (Result<Int>) -> Unit) {
        val sourceUrl = playlist.sourceUrl?.takeIf { it.isNotBlank() }
        if (sourceUrl == null) {
            onComplete(Result.failure(IllegalStateException("This playlist was imported from a local file.")))
            return
        }
        val headers = NetworkStreamUtils.jsonToHeaders(playlist.headersJson)
        viewModelScope.launch {
            val fetched = repository.fetchRemoteText(
                url = sourceUrl,
                userAgent = playlist.userAgent,
                headers = headers
            )
            fetched.fold(
                onSuccess = { body ->
                    importM3uPlaylistFromContent(
                        content = body,
                        baseUrl = sourceUrl,
                        playlistName = playlist.name,
                        epgUrl = playlist.epgUrl,
                        existingPlaylistId = playlist.id,
                        onComplete = onComplete
                    )
                },
                onFailure = { err -> onComplete(Result.failure(err)) }
            )
        }
    }

    fun refreshEpgForPlaylist(playlist: StreamPlaylistEntity, onComplete: (Result<Int>) -> Unit) {
        val epgUrl = playlist.epgUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (epgUrl == null) {
            onComplete(Result.failure(IllegalStateException("No XMLTV EPG URL configured for this playlist.")))
            return
        }
        viewModelScope.launch {
            val headers = NetworkStreamUtils.jsonToHeaders(playlist.headersJson)
            val result = refreshEpgForPlaylistInternal(playlist.id, epgUrl, playlist.userAgent, headers)
            onComplete(result)
        }
    }

    private suspend fun refreshEpgForPlaylistInternal(
        playlistId: String,
        epgUrl: String,
        userAgent: String?,
        headers: Map<String, String>
    ): Result<Int> {
        val validation = NetworkStreamUtils.validateStreamUrl(epgUrl)
        if (!validation.isValid) {
            return Result.failure(IllegalArgumentException(validation.errorMessage ?: "Invalid EPG URL"))
        }
        val fetched = repository.fetchRemoteText(validation.normalizedUrl, userAgent, headers)
        return fetched.mapCatching { xml ->
            val now = System.currentTimeMillis()
            val guide = withContext(Dispatchers.Default) {
                EpgXmltvParser.parseXmltv(
                    xmlContent = xml,
                    windowStartMs = now - 6 * 3600_000L,
                    windowEndMs = now + 24 * 3600_000L
                )
            }
            val rows = guide.programmes.map { p ->
                EpgEntryEntity(
                    playlistId = playlistId,
                    channelId = p.channelId,
                    title = p.title,
                    description = p.description,
                    startMs = p.startMs,
                    stopMs = p.stopMs
                )
            }
            repository.replaceEpgEntriesForPlaylist(playlistId, rows)
            rows.size
        }
    }

    fun deleteStreamPlaylist(playlistId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteStreamPlaylistWithStreams(playlistId)
            onDone()
        }
    }

    // Portable JSON Backup & Restore (excludes Private Vault PIN/salt/keys/files)
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val prefs = preferencesManager.preferencesFlow.first()
        val plNames = repository.getAllPlaylistsSnapshot().map { it.name }
        val spList = repository.allStreamPlaylists.firstOrNull().orEmpty()
        val streams = repository.allNetworkStreams.firstOrNull().orEmpty()
        val payload = BackupManager.buildPayload(prefs, plNames, spList, streams)
        BackupManager.serialize(payload)
    }

    fun restoreBackupJson(jsonText: String, onComplete: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) { BackupManager.deserialize(jsonText) }
            parsed.fold(
                onSuccess = { payload ->
                    withContext(Dispatchers.IO) {
                        preferencesManager.setThemeMode(payload.themeMode)
                        preferencesManager.setAccentColor(payload.accentColor)
                        preferencesManager.setDefaultSpeed(payload.defaultSpeed)
                        preferencesManager.setDefaultResizeMode(payload.defaultResizeMode)
                        preferencesManager.setAutoResume(payload.autoResume)
                        preferencesManager.setAutoPlayNextEnabled(payload.autoPlayNextEnabled)
                        preferencesManager.setBackgroundPlayback(payload.backgroundPlayback)
                        preferencesManager.setAutoEnterPipEnabled(payload.autoEnterPipEnabled)
                        preferencesManager.setPreferredDecoderMode(payload.preferredDecoderMode)
                        preferencesManager.setGroupEpisodesEnabled(payload.groupEpisodesEnabled)
                        preferencesManager.setSubtitleFontSize(payload.subtitleFontSizeSp)
                        preferencesManager.setSubtitleFontColor(payload.subtitleFontColor)
                        preferencesManager.setSubtitleBgOpacity(payload.subtitleBgOpacity)
                        preferencesManager.setSubtitleBold(payload.subtitleBold)
                        preferencesManager.setSubtitleEdgeStyle(payload.subtitleEdgeStyle)
                        preferencesManager.setSubtitleBottomMarginDp(payload.subtitleBottomMarginDp)
                        preferencesManager.setExcludedFolders(payload.excludedFolders)
                        repository.upsertStreamPlaylists(payload.streamPlaylists)
                        repository.upsertNetworkStreams(payload.networkStreams)
                    }
                    playerManager.syncPreferredDecoderMode(payload.preferredDecoderMode)
                    val summary = "Restored settings, ${payload.streamPlaylists.size} playlists, and ${payload.networkStreams.size} streams."
                    onComplete(Result.success(summary))
                },
                onFailure = { err -> onComplete(Result.failure(err)) }
            )
        }
    }
}
