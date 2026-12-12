package com.man3ric.lyrical.data.lyrics

import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.LyricsResult
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * LRCLIB fallback provider — free public API, no auth, no captcha.
 * Docs: https://lrclib.net/docs
 */
class LrclibClient(retrofit: Retrofit) {

    private val api: LrclibApi = retrofit.create(LrclibApi::class.java)

    suspend fun search(artist: String?, title: String?): List<LyricsCandidate> {
        if (title.isNullOrBlank()) return emptyList()
        return try {
            val response = api.search(artist, title)
            response.map { track ->
                LyricsCandidate(
                    title = track.name,
                    artist = track.artistName,
                    album = track.albumName,
                    durationSec = track.duration?.toInt(),
                    url = "lrclib:${track.id}",
                    provider = "lrclib",
                    confidence = if (track.syncedLyrics != null) 0.9f else 0.5f
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun download(candidate: LyricsCandidate): LyricsResult {
        val id = candidate.url.removePrefix("lrclib:").toLongOrNull()
            ?: throw IllegalArgumentException("Invalid LRCLIB id")
        val track = api.getById(id)
        val lrc = track.syncedLyrics ?: track.plainLyrics
            ?: throw IllegalStateException("No lyrics for this track")
        return LyricsResult(
            lrcContent = lrc,
            title = track.name,
            artist = track.artistName,
            provider = "lrclib"
        )
    }

    interface LrclibApi {
        @GET("api/search")
        suspend fun search(
            @Query("artist_name") artist: String?,
            @Query("track_name") trackName: String?
        ): List<LrclibTrack>

        // LRCLIB resolves IDs as a path segment, not as ?id= query data.
        @GET("api/get/{id}")
        suspend fun getById(@Path("id") id: Long): LrclibTrack
    }

    data class LrclibTrack(
        val id: Long,
        val name: String,
        val artistName: String,
        val albumName: String?,
        val duration: Double?,
        val syncedLyrics: String?,
        val plainLyrics: String?
    )
}
