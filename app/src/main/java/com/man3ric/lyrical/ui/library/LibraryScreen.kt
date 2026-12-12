package com.man3ric.lyrical.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
        Column(modifier = Modifier.padding(padding).padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.scan() }, enabled = !state.isScanning) {
                    Text(if (state.isScanning) "Scanning…" else "Scan Music folder")
                }
                Button(onClick = { viewModel.startHybridBatch() }) {
                    Text("Download missing (hybrid)")
                }
            }
            TextButton(onClick = { viewModel.startBackgroundBatch() }) {
                Text("Run batch in background")
            }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(8.dp))
            if (state.songs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No songs yet. Tap “Scan Music folder” to begin.")
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(state.songs, key = { it.id }) { song ->
                        SongRow(song = song)
                    }
                }
            }
        }
    }
}

@Composable
fun SongRow(song: Song) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(song.fileBasename, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${song.metadataArtist ?: "Unknown"} — ${song.metadataTitle ?: "Unknown"}",
                    style = MaterialTheme.typography.bodySmall
                )
                song.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            StatusBadge(song.status)
        }
    }
}

@Composable
fun StatusBadge(status: SongStatus) {
    val (label, color) = when (status) {
        SongStatus.DONE -> "✓ Lyrics" to MaterialTheme.colorScheme.primary
        SongStatus.SKIPPED -> "Has .lrc" to MaterialTheme.colorScheme.onSurfaceVariant
        SongStatus.NEEDS_REVIEW -> "Review" to MaterialTheme.colorScheme.tertiary
        SongStatus.NOT_FOUND -> "Not found" to MaterialTheme.colorScheme.error
        SongStatus.FAILED -> "Failed" to MaterialTheme.colorScheme.error
        SongStatus.SEARCHING, SongStatus.DOWNLOADING -> "…" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> "Pending" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    AssistChip(onClick = {}, label = { Text(label) })
}
