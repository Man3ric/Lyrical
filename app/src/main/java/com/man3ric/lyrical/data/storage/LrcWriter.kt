package com.man3ric.lyrical.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.man3ric.lyrical.domain.model.Song
import java.io.File

/**
 * Writes .lrc files next to their audio files using the SAME basename,
 * so music players (Poweramp, GoneMAD, Musicolet, Symfonium…) find them.
 *
 * Two paths:
 *  - Direct File I/O when the audio path is on external storage and writable
 *    (works on most devices with READ_MEDIA_AUDIO + legacy access).
 *  - SAF DocumentFile when the user picked a Music folder tree URI
 *    (required on Android 10+ scoped storage for reliable writes).
 */
class LrcWriter(private val context: Context, private val sessionStore: SessionStore) {

    fun writeLrc(song: Song, lrcContent: String, overwrite: Boolean = false): File? {
        val lrcName = song.fileBasename + ".lrc"

        // Path 1: SAF tree URI (preferred on Android 10+)
        val treeUri = sessionStore.getMusicFolderUri()?.let { Uri.parse(it) }
        if (treeUri != null) {
            val written = writeViaSaf(treeUri, song, lrcName, lrcContent, overwrite)
            if (written != null) return written
        }

        // Path 2: direct file (fallback)
        return writeDirect(song, lrcName, lrcContent, overwrite)
    }

    private fun writeViaSaf(
        treeUri: Uri, song: Song, lrcName: String, content: String, overwrite: Boolean
    ): File? {
        return try {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            // Find the folder matching the song's folder name (last segment)
            val folderName = song.folderPath.substringAfterLast("/")
            val folder = findFolder(root, folderName) ?: root
            val existing = folder.findFile(lrcName)
            if (existing != null && !overwrite) return File("exists") // signal skip
            val target = existing ?: folder.createFile("application/octet-stream", lrcName)
                ?: return null
            context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            File("saf:$lrcName")
        } catch (e: Exception) {
            null
        }
    }

    private fun findFolder(root: DocumentFile, name: String): DocumentFile? {
        if (name.isBlank()) return root
        root.listFiles().forEach { child ->
            if (child.isDirectory && child.name == name) return child
        }
        return root
    }

    private fun writeDirect(song: Song, lrcName: String, content: String, overwrite: Boolean): File? {
        if (song.folderPath.isBlank()) return null
        val dir = File(song.folderPath)
        if (!dir.exists()) return null
        val target = File(dir, lrcName)
        if (target.exists() && !overwrite) return File("exists")
        target.writeText(content, Charsets.UTF_8)
        return target
    }
}
