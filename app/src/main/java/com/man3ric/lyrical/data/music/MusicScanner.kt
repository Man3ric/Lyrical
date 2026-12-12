package com.man3ric.lyrical.data.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans MediaStore for audio files and maps them to [Song] models.
 * Also detects whether a sidecar .lrc already exists next to the file.
 */
class MusicScanner(private val context: Context) {

    /**
     * @param ignoreShortSongs omit clips whose duration is 60 seconds or less.
     * @param onlyMissingLrc omit audio that already has a same-basename .lrc sidecar.
     * @param addedAfterEpochSeconds when set, query only files MediaStore added later.
     */
    suspend fun scan(
        ignoreShortSongs: Boolean = true,
        onlyMissingLrc: Boolean = true,
        addedAfterEpochSeconds: Long? = null
    ): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        // Avoid listing the same directory once per song. A large library often has
        // hundreds of tracks in a handful of folders; each folder is read only once.
        val lrcNamesByFolder = mutableMapOf<String, Set<String>>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATA
        )
        val selection = if (addedAfterEpochSeconds != null && addedAfterEpochSeconds > 0L) {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
                "${MediaStore.Audio.Media.DATE_ADDED} > ?"
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        }
        val selectionArgs = addedAfterEpochSeconds
            ?.takeIf { it > 0L }
            ?.let { arrayOf(it.toString()) }
        val sortOrder = "${MediaStore.Audio.Media.DISPLAY_NAME} ASC"

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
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
                val durationMs = cursor.getLong(durCol)
                val hasExistingLrc = hasSidecarLrc(dataPath, lrcNamesByFolder)

                // Settings are applied during scanning, so ignored items are never queued for batch work.
                if (ignoreShortSongs && durationMs <= MIN_SONG_DURATION_MS) continue
                if (onlyMissingLrc && hasExistingLrc) continue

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
                        durationMs = durationMs,
                        dateAddedSeconds = cursor.getLong(addedCol),
                        dateModifiedSeconds = cursor.getLong(modifiedCol),
                        fileSizeBytes = cursor.getLong(sizeCol),
                        mimeType = cursor.getString(mimeCol),
                        hasExistingLrc = hasExistingLrc,
                        status = if (hasExistingLrc) SongStatus.SKIPPED else SongStatus.PENDING
                    )
                )
            }
        }
        songs
    }

    private fun hasSidecarLrc(
        audioPath: String,
        lrcNamesByFolder: MutableMap<String, Set<String>>
    ): Boolean {
        if (audioPath.isEmpty()) return false
        val audioFile = File(audioPath)
        val folder = audioFile.parentFile ?: return false
        val lrcNames = lrcNamesByFolder.getOrPut(folder.absolutePath) {
            folder.listFiles()
                ?.asSequence()
                ?.filter { it.isFile && it.extension.equals("lrc", ignoreCase = true) }
                ?.map { it.name.lowercase() }
                ?.toSet()
                .orEmpty()
        }
        return (audioFile.nameWithoutExtension + ".lrc").lowercase() in lrcNames
    }

    /** "Artist - Title" -> (artist, title); otherwise (null, basename). */
    fun parseFilename(basename: String): Pair<String?, String?> {
        val parts = basename.split(" - ", limit = 2)
        return if (parts.size == 2) parts[0].trim() to parts[1].trim()
        else null to basename.trim()
    }

    companion object {
        const val MIN_SONG_DURATION_MS = 60_000L
    }
}
