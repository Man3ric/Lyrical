package com.man3ric.lyrical.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.man3ric.lyrical.LyricalApp
import com.man3ric.lyrical.data.db.SongEntity
import com.man3ric.lyrical.data.music.MusicScanner
import com.man3ric.lyrical.data.storage.LrcWriteResult
import com.man3ric.lyrical.data.storage.LrcWriter
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus
import com.man3ric.lyrical.domain.usecase.DownloadLyricsUseCase
import com.man3ric.lyrical.domain.usecase.SearchLyricsUseCase
import com.man3ric.lyrical.worker.BatchDownloadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DownloadConfirmation(
    val songName: String,
    val savedPath: String,
    val bytesWritten: Int,
    val alreadyExisted: Boolean = false
)

data class LibraryUiState(
    val songs: List<Song> = emptyList(),
    val isScanning: Boolean = false,
    val isLoggedIn: Boolean = false,
    val message: String? = null,
    val manualSong: Song? = null,
    val manualCandidates: List<LyricsCandidate> = emptyList(),
    val isManualSearching: Boolean = false,
    val manualError: String? = null,
    val downloadConfirmation: DownloadConfirmation? = null
) {
    val selectedCount: Int get() = songs.count { it.isSelected }
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LyricalApp
    private val scanner = MusicScanner(application)
    private val searchUseCase = SearchLyricsUseCase(app.lyricsifyClient, app.lrclibClient)
    private val downloadUseCase = DownloadLyricsUseCase(
        app.lyricsifyClient, app.lrclibClient,
        LrcWriter(application, app.sessionStore)
    )

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state

    init {
        refreshLoginState()
        loadCachedLibrary()
    }

    fun refreshLoginState() {
        _state.value = _state.value.copy(isLoggedIn = app.sessionStore.isLoggedIn())
    }

    /** Show the Room cache immediately, then refresh only MediaStore additions. */
    private fun loadCachedLibrary() {
        viewModelScope.launch {
            try {
                val ignoreShort = app.sessionStore.getIgnoreShortSongs()
                val onlyMissing = app.sessionStore.getShowOnlyMissingLrc()
                val savedEntities = app.db.songDao().getAll()
                val cached = savedEntities
                    .map { it.toSong() }
                    .filter { !ignoreShort || it.durationMs > MusicScanner.MIN_SONG_DURATION_MS }
                    .filter {
                        !onlyMissing || (it.status != SongStatus.DONE && it.status != SongStatus.SKIPPED)
                    }
                if (savedEntities.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        songs = cached,
                        message = "Loaded ${cached.size} saved songs"
                    )
                    scan()
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "Could not load saved songs: ${e.message}")
            }
        }
    }

    fun scan() {
        if (_state.value.isScanning) return
        viewModelScope.launch {
            val previousScanSeconds = app.sessionStore.getLastMusicScanEpochSeconds()
            val incremental = previousScanSeconds > 0L
            val scanStartedSeconds = System.currentTimeMillis() / 1000L
            _state.value = _state.value.copy(
                isScanning = true,
                message = if (incremental) "Checking for new songs…" else "Scanning music…"
            )
            try {
                val ignoreShort = app.sessionStore.getIgnoreShortSongs()
                val onlyMissing = app.sessionStore.getShowOnlyMissingLrc()
                val discovered = scanner.scan(
                    ignoreShortSongs = ignoreShort,
                    onlyMissingLrc = onlyMissing,
                    addedAfterEpochSeconds = previousScanSeconds.takeIf { incremental }
                )
                val existingById = _state.value.songs.associateBy { it.id }
                val newSongs = discovered.filter { it.id !in existingById }
                val merged = if (incremental) {
                    (existingById.values + newSongs).sortedBy { it.fileBasename.lowercase() }
                } else {
                    discovered
                }

                if (incremental) {
                    app.db.songDao().upsertAll(newSongs.map { it.toEntity() })
                } else {
                    app.db.songDao().deleteAll()
                    app.db.songDao().upsertAll(discovered.map { it.toEntity() })
                }
                // Keep a one-second overlap because MediaStore DATE_ADDED has second precision;
                // ID de-duplication prevents duplicates while avoiding boundary misses.
                app.sessionStore.saveLastMusicScanEpochSeconds(maxOf(0L, scanStartedSeconds - 1L))

                val activeFilters = buildList {
                    if (ignoreShort) add("over 1 minute")
                    if (onlyMissing) add("missing .lrc only")
                }.joinToString(", ")
                _state.value = _state.value.copy(
                    songs = merged,
                    isScanning = false,
                    message = if (incremental) {
                        "Added ${newSongs.size} new songs • ${merged.size} saved"
                    } else {
                        "Found ${merged.size} songs" +
                            if (activeFilters.isBlank()) "" else " ($activeFilters)"
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isScanning = false,
                    message = "Scan failed: ${e.message ?: "unknown error"}"
                )
            }
        }
    }

    private fun Song.toEntity() = SongEntity(
        id = id,
        contentUri = contentUri,
        fileBasename = fileBasename,
        fileName = fileName,
        folderPath = folderPath,
        metadataTitle = metadataTitle,
        metadataArtist = metadataArtist,
        metadataAlbum = metadataAlbum,
        durationMs = durationMs,
        dateAddedSeconds = dateAddedSeconds,
        dateModifiedSeconds = dateModifiedSeconds,
        fileSizeBytes = fileSizeBytes,
        mimeType = mimeType,
        isSelected = isSelected,
        status = status.name,
        confidence = confidence,
        matchedUrl = matchedUrl,
        matchedProvider = null,
        errorMessage = errorMessage,
        lastScannedAt = System.currentTimeMillis()
    )

    private fun SongEntity.toSong() = Song(
        id = id,
        contentUri = contentUri,
        fileBasename = fileBasename,
        fileName = fileName,
        folderPath = folderPath,
        metadataTitle = metadataTitle,
        metadataArtist = metadataArtist,
        metadataAlbum = metadataAlbum,
        durationMs = durationMs,
        dateAddedSeconds = dateAddedSeconds,
        dateModifiedSeconds = dateModifiedSeconds,
        fileSizeBytes = fileSizeBytes,
        mimeType = mimeType,
        hasExistingLrc = status == SongStatus.SKIPPED.name || status == SongStatus.DONE.name,
        isSelected = isSelected,
        status = runCatching { SongStatus.valueOf(status) }.getOrDefault(SongStatus.PENDING),
        confidence = confidence,
        matchedUrl = matchedUrl,
        errorMessage = errorMessage
    )

    fun setSongSelected(songId: Long, selected: Boolean) {
        _state.value = _state.value.copy(
            songs = _state.value.songs.map {
                if (it.id == songId) it.copy(isSelected = selected) else it
            }
        )
        viewModelScope.launch {
            app.db.songDao().setSelected(songId, selected)
        }
    }

    fun setAllSelected(selected: Boolean) {
        _state.value = _state.value.copy(
            songs = _state.value.songs.map { it.copy(isSelected = selected) }
        )
        viewModelScope.launch {
            app.db.songDao().setAllSelected(selected)
        }
    }

    /** Hybrid batch: auto-download high-confidence, leave low-confidence as NEEDS_REVIEW. */
    fun startHybridBatch() {
        viewModelScope.launch {
            val pending = _state.value.songs.filter {
                it.isSelected && it.status != SongStatus.DONE && it.status != SongStatus.SKIPPED
            }
            if (pending.isEmpty()) {
                _state.value = _state.value.copy(message = "Check at least one song to download")
                return@launch
            }
            var autoDone = 0
            var needsReview = 0
            for (song in pending) {
                try {
                    val candidates = withContext(Dispatchers.IO) { searchUseCase.search(song) }
                    val best = candidates.firstOrNull()
                    if (best == null) {
                        updateStatus(song, SongStatus.NOT_FOUND, null, null, "No match found")
                    } else if (best.confidence >= SearchLyricsUseCase.AUTO_THRESHOLD) {
                        val writeResult = withContext(Dispatchers.IO) {
                            downloadUseCase.download(
                                song, best, app.sessionStore.getOverwriteExisting()
                            )
                        }
                        when (writeResult) {
                            is LrcWriteResult.Success, is LrcWriteResult.AlreadyExists -> {
                                updateStatus(song, SongStatus.DONE, best.confidence, best.url, null)
                                autoDone++
                            }
                            is LrcWriteResult.Failure -> updateStatus(
                                song,
                                SongStatus.FAILED,
                                best.confidence,
                                best.url,
                                writeResult.message
                            )
                        }
                    } else {
                        updateStatus(song, SongStatus.NEEDS_REVIEW, best.confidence, best.url, "Low confidence — review needed")
                        needsReview++
                    }
                } catch (e: Exception) {
                    updateStatus(song, SongStatus.FAILED, null, null, e.message)
                }
                // Be polite to the server
                kotlinx.coroutines.delay(1200)
            }
            _state.value = _state.value.copy(
                message = "Batch done: $autoDone downloaded, $needsReview need review"
            )
        }
    }

    /** Start the WorkManager background batch (survives app close). */
    fun startBackgroundBatch() {
        val selectedIds = _state.value.songs.filter { it.isSelected }.map { it.id }
        if (selectedIds.isEmpty()) {
            _state.value = _state.value.copy(message = "Check at least one song to download")
            return
        }
        viewModelScope.launch {
            // Persist the exact current selection before WorkManager reads the database.
            app.db.songDao().setAllSelected(false)
            selectedIds.forEach { app.db.songDao().setSelected(it, true) }
            BatchDownloadWorker.enqueue(getApplication())
            _state.value = _state.value.copy(
                message = "Background batch started for ${selectedIds.size} checked songs"
            )
        }
    }

    /** Search one track now, then let the user confirm a candidate in the UI. */
    fun checkTrackNow(song: Song) {
        if (_state.value.isManualSearching) return
        viewModelScope.launch {
            _state.value = _state.value.copy(
                manualSong = song,
                manualCandidates = emptyList(),
                isManualSearching = true,
                manualError = null
            )
            try {
                val candidates = withContext(Dispatchers.IO) { searchUseCase.search(song) }
                _state.value = _state.value.copy(
                    manualCandidates = candidates,
                    isManualSearching = false,
                    manualError = if (candidates.isEmpty()) "No lyric matches found" else null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isManualSearching = false,
                    manualError = e.message ?: "Search failed"
                )
            }
        }
    }

    /** Download the candidate explicitly confirmed by the user. */
    fun confirmManualDownload(candidate: LyricsCandidate) {
        val song = _state.value.manualSong ?: return
        if (_state.value.isManualSearching) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isManualSearching = true, manualError = null)
            try {
                val writeResult = withContext(Dispatchers.IO) {
                    downloadUseCase.download(song, candidate, app.sessionStore.getOverwriteExisting())
                }
                when (writeResult) {
                    is LrcWriteResult.Success -> {
                        updateStatus(song, SongStatus.DONE, candidate.confidence, candidate.url, null)
                        dismissManualDialog()
                        _state.value = _state.value.copy(
                            message = "Download verified",
                            downloadConfirmation = DownloadConfirmation(
                                songName = song.fileBasename,
                                savedPath = writeResult.displayPath,
                                bytesWritten = writeResult.bytesWritten
                            )
                        )
                    }
                    is LrcWriteResult.AlreadyExists -> {
                        updateStatus(song, SongStatus.DONE, candidate.confidence, candidate.url, null)
                        dismissManualDialog()
                        _state.value = _state.value.copy(
                            message = "Lyrics file already exists",
                            downloadConfirmation = DownloadConfirmation(
                                songName = song.fileBasename,
                                savedPath = writeResult.displayPath,
                                bytesWritten = 0,
                                alreadyExisted = true
                            )
                        )
                    }
                    is LrcWriteResult.Failure -> {
                        _state.value = _state.value.copy(
                            isManualSearching = false,
                            manualError = writeResult.message
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isManualSearching = false,
                    manualError = e.message ?: "Download failed"
                )
            }
        }
    }

    fun dismissManualDialog() {
        _state.value = _state.value.copy(
            manualSong = null,
            manualCandidates = emptyList(),
            isManualSearching = false,
            manualError = null
        )
    }

    fun dismissDownloadConfirmation() {
        _state.value = _state.value.copy(downloadConfirmation = null)
    }

    private suspend fun updateStatus(
        song: Song, status: SongStatus, confidence: Float?, url: String?, error: String?
    ) {
        val updated = song.copy(status = status, confidence = confidence, matchedUrl = url, errorMessage = error)
        val list = _state.value.songs.map { if (it.id == song.id) updated else it }
        _state.value = _state.value.copy(songs = list)
        val entity = app.db.songDao().getById(song.id)?.copy(
            status = status.name, confidence = confidence, matchedUrl = url, errorMessage = error
        )
        if (entity != null) app.db.songDao().update(entity)
    }
}
