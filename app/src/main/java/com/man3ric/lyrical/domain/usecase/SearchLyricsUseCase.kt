package com.man3ric.lyrical.domain.usecase

import com.man3ric.lyrical.data.lyrics.LrclibClient
import com.man3ric.lyrical.data.lyrics.LyricsifyClient
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song

/**
 * Hybrid search: Lyricsify first, LRCLIB fallback.
 * Returns candidates sorted by confidence (best first).
 */
class SearchLyricsUseCase(
    private val lyricsify: LyricsifyClient,
    private val lrclib: LrclibClient
) {
    companion object {
        /** >= this = auto-download in hybrid batch mode. */
        const val AUTO_THRESHOLD = 0.75f
    }

    suspend fun search(song: Song): List<LyricsCandidate> {
        val fromLyricsify = try {
            lyricsify.search(song.metadataArtist, song.metadataTitle)
        } catch (e: Exception) {
            emptyList()
        }
        if (fromLyricsify.isNotEmpty() && fromLyricsify.first().confidence >= 0.5f) {
            return fromLyricsify
        }
        val fromLrclib = try {
            lrclib.search(song.metadataArtist, song.metadataTitle)
        } catch (e: Exception) {
            emptyList()
        }
        // Merge, best confidence first
        return (fromLyricsify + fromLrclib)
            .sortedByDescending { it.confidence }
            .distinctBy { it.url }
    }
}
