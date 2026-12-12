package com.man3ric.lyrical.ui.detail

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.man3ric.lyrical.LyricalApp
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.usecase.SearchLyricsUseCase
import kotlinx.coroutines.launch

/**
 * Manual review screen for NEEDS_REVIEW songs:
 * shows candidates, user picks the correct one.
 */
@Composable
fun SongDetailScreen(song: Song, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as LyricalApp
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf<List<LyricsCandidate>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(song.id) {
        val search = SearchLyricsUseCase(app.lyricsifyClient, app.lrclibClient)
        candidates = search.search(song)
        loading = false
    }

    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(song.fileBasename, style = MaterialTheme.typography.headlineSmall)
        Text("${song.metadataArtist ?: "?"} — ${song.metadataTitle ?: "?"}")
        if (loading) {
            CircularProgressIndicator()
        } else if (candidates.isEmpty()) {
            Text("No matches found. Try editing the metadata or searching manually on lyricsify.com.")
        } else {
            Text("Pick the correct match:")
            candidates.forEach { c ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title)
                            Text("${c.artist} • ${c.provider} • ${(c.confidence * 100).toInt()}% match")
                        }
                        Button(onClick = {
                            scope.launch {
                                val download = com.man3ric.lyrical.domain.usecase.DownloadLyricsUseCase(
                                    app.lyricsifyClient, app.lrclibClient,
                                    com.man3ric.lyrical.data.storage.LrcWriter(context, app.sessionStore)
                                )
                                download.download(song, c, app.sessionStore.getOverwriteExisting())
                                onBack()
                            }
                        }) { Text("Download") }
                    }
                }
            }
        }
        Button(onClick = onBack) { Text("Back") }
    }
}
