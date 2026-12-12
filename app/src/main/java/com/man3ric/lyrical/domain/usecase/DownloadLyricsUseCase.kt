package com.man3ric.lyrical.domain.usecase

import com.man3ric.lyrical.data.lyrics.LrclibClient
import com.man3ric.lyrical.data.lyrics.LyricsifyClient
import com.man3ric.lyrical.data.storage.LrcWriter
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song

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
