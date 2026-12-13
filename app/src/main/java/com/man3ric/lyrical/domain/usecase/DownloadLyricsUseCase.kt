package com.man3ric.lyrical.domain.usecase

import com.man3ric.lyrical.data.lyrics.LrclibClient
import com.man3ric.lyrical.data.lyrics.LyricsifyClient
import com.man3ric.lyrical.data.storage.LrcWriteResult
import com.man3ric.lyrical.data.storage.LrcWriter
import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.Song

/** Downloads lyrics and returns a verified storage result with its actual location. */
class DownloadLyricsUseCase(
    private val lyricsify: LyricsifyClient,
    private val lrclib: LrclibClient,
    private val lrcWriter: LrcWriter
) {
    suspend fun download(
        song: Song,
        candidate: LyricsCandidate,
        overwrite: Boolean
    ): LrcWriteResult {
        val result = if (candidate.provider == "lrclib") {
            lrclib.download(candidate)
        } else {
            lyricsify.download(candidate)
        }
        return lrcWriter.writeLrc(song, result.lrcContent, overwrite)
    }
}
