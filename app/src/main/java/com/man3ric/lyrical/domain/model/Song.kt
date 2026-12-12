package com.man3ric.lyrical.domain.model

/**
 * A single audio file found on the device.
 *
 * [fileBasename] is the storage filename WITHOUT extension
 * (e.g. "Mariah Carey - All I Want for Christmas Is You").
 * This is what the .lrc file must be named so music players pick it up.
 * [metadataTitle]/[metadataArtist] are the ID3 tags, used only for searching.
 */
data class Song(
    val id: Long,
    val contentUri: String,
    val fileBasename: String,
    val fileName: String,
    val folderPath: String,
    val metadataTitle: String?,
    val metadataArtist: String?,
    val metadataAlbum: String?,
    val durationMs: Long,
    val dateAddedSeconds: Long = 0L,
    val dateModifiedSeconds: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val hasExistingLrc: Boolean = false,
    val isSelected: Boolean = true,
    val status: SongStatus = SongStatus.PENDING,
    val confidence: Float? = null,
    val matchedUrl: String? = null,
    val errorMessage: String? = null
)

enum class SongStatus {
    PENDING,        // not searched yet
    SEARCHING,
    FOUND,          // high-confidence match, ready to download
    NEEDS_REVIEW,   // low-confidence / ambiguous — user must pick
    NOT_FOUND,
    DOWNLOADING,
    DONE,           // .lrc saved next to audio
    FAILED,
    SKIPPED         // .lrc already exists
}

data class LyricsCandidate(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val url: String,
    val provider: String, // "lyricsify" | "lrclib"
    val confidence: Float // 0..1
)

data class LyricsResult(
    val lrcContent: String,
    val title: String,
    val artist: String,
    val provider: String
)
