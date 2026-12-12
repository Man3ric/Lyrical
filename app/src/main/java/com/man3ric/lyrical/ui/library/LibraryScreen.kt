package com.man3ric.lyrical.ui.library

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    viewModel: LibraryViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.songs, key = { it.id }) { song ->
                        SongRow(
                            song = song,
                            manualSearchActive = state.isManualSearching && state.manualSong?.id == song.id,
                            onSelectedChange = { viewModel.setSongSelected(song.id, it) },
                            onManualDownload = { viewModel.checkTrackNow(song) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    manualSearchActive: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    onManualDownload: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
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
