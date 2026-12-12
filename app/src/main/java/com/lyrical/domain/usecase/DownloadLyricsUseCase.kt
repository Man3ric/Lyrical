package com.lyrical.domain.usecase

import com.lyrical.data.lyrics.LrclibClient
import com.lyrical.data.lyrics.LyricsifyClient
import com.lyrical.data.storage.LrcWriter
import com.lyrical.domain.model.LyricsCandidate
import com.lyrical.domain.model.Song

/**
 * Downloads the LRC for [candidate] and writes it next to [song]
 * with the same basename. Returns true on success.
 */
class DownloadLyricsUseCase(
    private val lyricsify: LyricsifyClient,
    private val lrclib: LrclibClient,
    private val lrcWriter: LrcWriter
) {
    suspend fun download(song: Song, candidate: LyricsCandidate, overwrite: Boolean): Boolean {
        val result = if (candidate.provider == "lrclib") {
            lrclib.download(candidate)
        } else {
            lyricsify.download(candidate)
        }
        val written = lrcWriter.writeLrc(song, result.lrcContent, overwrite)
        return written != null
    }
}
