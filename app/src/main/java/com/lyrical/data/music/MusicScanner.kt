package com.lyrical.data.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.lyrical.domain.model.Song
import com.lyrical.domain.model.SongStatus
import java.io.File

/**
 * Scans MediaStore for audio files and maps them to [Song] models.
 * Also detects whether a sidecar .lrc already exists next to the file.
 */
class MusicScanner(private val context: Context) {

    fun scan(): List<Song> {
        val songs = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.DISPLAY_NAME} ASC"

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val fileName = cursor.getString(nameCol) ?: continue
                val uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                ).toString()
                val basename = fileName.substringBeforeLast(".", "")
                val dataPath = cursor.getString(dataCol) ?: ""
                val folderPath = if (dataPath.isNotEmpty()) File(dataPath).parent ?: "" else ""

                // Parse "Artist - Title" from filename as fallback when tags are missing
                val (fallbackArtist, fallbackTitle) = parseFilename(basename)
                val metaTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: fallbackTitle
                val metaArtist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() } ?: fallbackArtist

                songs.add(
                    Song(
                        id = id,
                        contentUri = uri,
                        fileBasename = basename,
                        fileName = fileName,
                        folderPath = folderPath,
                        metadataTitle = metaTitle,
                        metadataArtist = metaArtist,
                        metadataAlbum = cursor.getString(albumCol),
                        durationMs = cursor.getLong(durCol),
                        hasExistingLrc = hasSidecarLrc(dataPath),
                        status = SongStatus.PENDING
                    )
                )
            }
        }
        return songs
    }

    private fun hasSidecarLrc(audioPath: String): Boolean {
        if (audioPath.isEmpty()) return false
        val audioFile = File(audioPath)
        val lrc = File(audioFile.parent, audioFile.nameWithoutExtension + ".lrc")
        return lrc.exists()
    }

    /** "Artist - Title" -> (artist, title); otherwise (null, basename). */
    fun parseFilename(basename: String): Pair<String?, String?> {
        val parts = basename.split(" - ", limit = 2)
        return if (parts.size == 2) parts[0].trim() to parts[1].trim()
        else null to basename.trim()
    }
}
