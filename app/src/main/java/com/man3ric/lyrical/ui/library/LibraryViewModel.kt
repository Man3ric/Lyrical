package com.man3ric.lyrical.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.man3ric.lyrical.LyricalApp
import com.man3ric.lyrical.data.db.SongEntity
import com.man3ric.lyrical.data.music.MusicScanner
import com.man3ric.lyrical.data.storage.LrcWriter
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus
import com.man3ric.lyrical.domain.usecase.DownloadLyricsUseCase
import com.man3ric.lyrical.domain.usecase.SearchLyricsUseCase
import com.man3ric.lyrical.worker.BatchDownloadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class LibraryUiState(
    val songs: List<Song> = emptyList(),
    val isScanning: Boolean = false,
    val isLoggedIn: Boolean = false,
    val message: String? = null
)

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
    }

    fun refreshLoginState() {
        _state.value = _state.value.copy(isLoggedIn = app.sessionStore.isLoggedIn())
    }

    fun scan() {
        if (_state.value.isScanning) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isScanning = true, message = "Scanning music…")
            try {
                val ignoreShort = app.sessionStore.getIgnoreShortSongs()
                val onlyMissing = app.sessionStore.getShowOnlyMissingLrc()
                // MusicScanner performs its MediaStore query and filesystem work on Dispatchers.IO.
                val songs = scanner.scan(
                    ignoreShortSongs = ignoreShort,
                    onlyMissingLrc = onlyMissing
                )
                val entities = songs.map { song ->
                    SongEntity(
                        id = song.id,
                        contentUri = song.contentUri,
                        fileBasename = song.fileBasename,
                        fileName = song.fileName,
                        folderPath = song.folderPath,
                        metadataTitle = song.metadataTitle,
                        metadataArtist = song.metadataArtist,
                        metadataAlbum = song.metadataAlbum,
                        durationMs = song.durationMs,
                        status = if (song.hasExistingLrc) SongStatus.SKIPPED.name else SongStatus.PENDING.name,
                        confidence = null,
                        matchedUrl = null,
                        matchedProvider = null,
                        errorMessage = null,
                        lastScannedAt = System.currentTimeMillis()
                    )
                }
                // Replace the previous scan so background work respects the active filters too.
                app.db.songDao().deleteAll()
                app.db.songDao().upsertAll(entities)
                val activeFilters = buildList {
                    if (ignoreShort) add("over 1 minute")
                    if (onlyMissing) add("missing .lrc only")
                }.joinToString(", ")
                _state.value = _state.value.copy(
                    songs = songs,
                    isScanning = false,
                    message = "Found ${songs.size} songs" +
                        if (activeFilters.isBlank()) "" else " ($activeFilters)"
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

    /** Hybrid batch: auto-download high-confidence, leave low-confidence as NEEDS_REVIEW. */
    fun startHybridBatch() {
        viewModelScope.launch {
            val pending = _state.value.songs.filter {
                it.status == SongStatus.PENDING || it.status == SongStatus.FAILED
            }
            var autoDone = 0
            var needsReview = 0
            for (song in pending) {
                try {
                    val candidates = searchUseCase.search(song)
                    val best = candidates.firstOrNull()
                    if (best == null) {
                        updateStatus(song, SongStatus.NOT_FOUND, null, null, "No match found")
                    } else if (best.confidence >= SearchLyricsUseCase.AUTO_THRESHOLD) {
                        val ok = downloadUseCase.download(
                            song, best, app.sessionStore.getOverwriteExisting()
                        )
                        if (ok) {
                            updateStatus(song, SongStatus.DONE, best.confidence, best.url, null)
                            autoDone++
                        } else {
                            updateStatus(song, SongStatus.FAILED, best.confidence, best.url, "Write failed")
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
        BatchDownloadWorker.enqueue(getApplication())
        _state.value = _state.value.copy(message = "Background batch started")
    }

    fun downloadSingle(song: Song, candidateUrl: String, provider: String) {
        viewModelScope.launch {
            val candidate = com.man3ric.lyrical.domain.model.LyricsCandidate(
                title = song.metadataTitle ?: "",
                artist = song.metadataArtist ?: "",
                url = candidateUrl,
                provider = provider,
                confidence = 1f
            )
            try {
                val ok = downloadUseCase.download(song, candidate, app.sessionStore.getOverwriteExisting())
                updateStatus(
                    song,
                    if (ok) SongStatus.DONE else SongStatus.FAILED,
                    1f, candidateUrl, if (ok) null else "Write failed"
                )
            } catch (e: Exception) {
                updateStatus(song, SongStatus.FAILED, null, candidateUrl, e.message)
            }
        }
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
