package com.man3ric.lyrical.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    viewModel: LibraryViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var propertySong by remember { mutableStateOf<Song?>(null) }
    val visibleSongs = remember(state.songs, searchQuery) {
        val query = searchQuery.trim().lowercase(Locale.getDefault())
        if (query.isBlank()) {
            state.songs
        } else {
            state.songs.filter { song ->
                listOfNotNull(
                    song.fileName,
                    song.metadataTitle,
                    song.metadataArtist,
                    song.metadataAlbum,
                    song.folderPath
                ).any { it.lowercase(Locale.getDefault()).contains(query) }
            }
        }
    }

    propertySong?.let { song ->
        TrackPropertiesDialog(song = song, onDismiss = { propertySong = null })
    }

    state.downloadConfirmation?.let { confirmation ->
        DownloadCompleteDialog(
            confirmation = confirmation,
            onDismiss = viewModel::dismissDownloadConfirmation
        )
    }

    state.manualSong?.let { song ->
        ManualDownloadDialog(
            song = song,
            candidates = state.manualCandidates,
            loading = state.isManualSearching,
            error = state.manualError,
            onCandidateConfirmed = viewModel::confirmManualDownload,
            onDismiss = viewModel::dismissManualDialog
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lyrical") },
                actions = {
                    TextButton(onClick = {
                        searchVisible = !searchVisible
                        if (!searchVisible) searchQuery = ""
                    }) { Text(if (searchVisible) "Close" else "Search") }
                    if (!state.isLoggedIn) {
                        TextButton(onClick = onOpenLogin) { Text("Log in") }
                    } else {
                        Text("Lyricsify ✓", modifier = Modifier.padding(end = 8.dp))
                    }
                    TextButton(onClick = onOpenSettings) { Text("Settings") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(horizontal = 16.dp)) {
            Button(
                onClick = viewModel::scan,
                enabled = !state.isScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isScanning) "Scanning…" else "Scan Music folder")
            }

            if (searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search scanned songs") },
                    placeholder = { Text("Title, artist, album, filename or folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (searchQuery.isNotBlank()) {
                    Text(
                        "${visibleSongs.size} matches",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (state.songs.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${state.selectedCount} of ${state.songs.size} checked",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall
                    )
                    TextButton(onClick = { viewModel.setAllSelected(state.selectedCount != state.songs.size) }) {
                        Text(if (state.selectedCount == state.songs.size) "Uncheck all" else "Check all")
                    }
                }
                Button(
                    onClick = viewModel::startHybridBatch,
                    enabled = state.selectedCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Download checked (${state.selectedCount})")
                }
                TextButton(
                    onClick = viewModel::startBackgroundBatch,
                    enabled = state.selectedCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Download checked in background")
                }
            }

            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))

            if (state.songs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No songs yet. Tap “Scan Music folder” to begin.")
                }
            } else if (visibleSongs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No scanned songs match “$searchQuery”.")
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(visibleSongs, key = { it.id }) { song ->
                        SongRow(
                            song = song,
                            manualSearchActive = state.isManualSearching && state.manualSong?.id == song.id,
                            onSelectedChange = { viewModel.setSongSelected(song.id, it) },
                            onManualDownload = { viewModel.checkTrackNow(song) },
                            onShowProperties = { propertySong = song }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(
    song: Song,
    manualSearchActive: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    onManualDownload: () -> Unit,
    onShowProperties: () -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClick = onShowProperties
            )
    ) {
        Column(Modifier.padding(10.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = song.isSelected,
                    onCheckedChange = onSelectedChange
                )
                Column(Modifier.weight(1f)) {
                    Text(song.fileBasename, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${song.metadataArtist ?: "Unknown"} — ${song.metadataTitle ?: "Unknown"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Long-press for properties",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    song.errorMessage?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                StatusBadge(song.status)
            }
            OutlinedButton(
                onClick = onManualDownload,
                enabled = !manualSearchActive,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (manualSearchActive) "Checking…" else "Check & download this track")
            }
        }
    }
}

@Composable
private fun DownloadCompleteDialog(
    confirmation: DownloadConfirmation,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (confirmation.alreadyExisted) "Lyrics already exist" else "Download complete")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(confirmation.songName, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (confirmation.alreadyExisted) {
                        "No new file was written because overwrite is disabled and this .lrc already exists."
                    } else {
                        "The .lrc file was written and verified (${confirmation.bytesWritten} bytes)."
                    }
                )
                PropertyRow("Saved location", confirmation.savedPath)
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("OK") }
        }
    )
}

@Composable
private fun TrackPropertiesDialog(song: Song, onDismiss: () -> Unit) {
    val fullPath = if (song.folderPath.isBlank()) song.fileName else "${song.folderPath}/${song.fileName}"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Track properties") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { PropertyRow("File name", song.fileName) }
                item { PropertyRow("Storage location", fullPath) }
                item { PropertyRow("Duration", formatDuration(song.durationMs)) }
                item { PropertyRow("File size", formatFileSize(song.fileSizeBytes)) }
                item { PropertyRow("File type", song.mimeType ?: "Unknown") }
                item { PropertyRow("Date created / added", formatDate(song.dateAddedSeconds)) }
                item { PropertyRow("Last modified", formatDate(song.dateModifiedSeconds)) }
                item { PropertyRow("Title metadata", song.metadataTitle ?: "Unknown") }
                item { PropertyRow("Artist metadata", song.metadataArtist ?: "Unknown") }
                item { PropertyRow("Album metadata", song.metadataAlbum ?: "Unknown") }
                item { PropertyRow("MediaStore ID", song.id.toString()) }
                item { PropertyRow("Content URI", song.contentUri) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "Unknown"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val megabytes = bytes / (1024.0 * 1024.0)
    return if (megabytes >= 1.0) {
        String.format(Locale.getDefault(), "%.2f MB (%,d bytes)", megabytes, bytes)
    } else {
        String.format(Locale.getDefault(), "%.1f KB (%,d bytes)", bytes / 1024.0, bytes)
    }
}

private fun formatDate(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return "Unknown — refresh the library to update"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(epochSeconds * 1000L))
}

@Composable
private fun ManualDownloadDialog(
    song: Song,
    candidates: List<LyricsCandidate>,
    loading: Boolean,
    error: String?,
    onCandidateConfirmed: (LyricsCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("Confirm lyrics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(song.fileBasename, style = MaterialTheme.typography.titleSmall)
                when {
                    loading -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    error != null -> Text(error, color = MaterialTheme.colorScheme.error)
                    candidates.isNotEmpty() -> {
                        Text("Choose the correct match to download:")
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(candidates.take(10), key = { it.url }) { candidate ->
                                CandidateButton(candidate, onCandidateConfirmed)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !loading) { Text("Cancel") }
        }
    )
}

@Composable
private fun CandidateButton(
    candidate: LyricsCandidate,
    onConfirmed: (LyricsCandidate) -> Unit
) {
    OutlinedButton(
        onClick = { onConfirmed(candidate) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(candidate.title, style = MaterialTheme.typography.titleSmall)
            Text(
                "${candidate.artist} • ${candidate.provider} • ${(candidate.confidence * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall
            )
            Text("Download this match", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StatusBadge(status: SongStatus) {
    val label = when (status) {
        SongStatus.DONE -> "✓ Lyrics"
        SongStatus.SKIPPED -> "Has .lrc"
        SongStatus.NEEDS_REVIEW -> "Review"
        SongStatus.NOT_FOUND -> "Not found"
        SongStatus.FAILED -> "Failed"
        SongStatus.SEARCHING, SongStatus.DOWNLOADING -> "…"
        else -> "Pending"
    }
    AssistChip(onClick = {}, label = { Text(label) })
}
