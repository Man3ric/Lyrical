package com.man3ric.lyrical.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.man3ric.lyrical.domain.model.Song
import java.io.File

sealed interface LrcWriteResult {
    data class Success(
        val displayPath: String,
        val bytesWritten: Int
    ) : LrcWriteResult

    data class AlreadyExists(val displayPath: String) : LrcWriteResult
    data class Failure(val message: String) : LrcWriteResult
}

/**
 * Writes a verified .lrc sidecar next to its audio file using the SAME basename.
 * SAF is preferred on scoped-storage devices, with direct file I/O as a fallback.
 */
class LrcWriter(private val context: Context, private val sessionStore: SessionStore) {

    fun writeLrc(
        song: Song,
        lrcContent: String,
        overwrite: Boolean = false
    ): LrcWriteResult {
        if (lrcContent.isBlank()) return LrcWriteResult.Failure("The provider returned empty lyrics")
        val lrcName = song.fileBasename + ".lrc"
        var safFailure: String? = null

        sessionStore.getMusicFolderUri()?.let { savedUri ->
            val result = writeViaSaf(Uri.parse(savedUri), song, lrcName, lrcContent, overwrite)
            when (result) {
                is LrcWriteResult.Success, is LrcWriteResult.AlreadyExists -> return result
                is LrcWriteResult.Failure -> safFailure = result.message
            }
        }

        val direct = writeDirect(song, lrcName, lrcContent, overwrite)
        return if (direct is LrcWriteResult.Failure && safFailure != null) {
            LrcWriteResult.Failure("$safFailure Direct write also failed: ${direct.message}")
        } else {
            direct
        }
    }

    private fun writeViaSaf(
        treeUri: Uri,
        song: Song,
        lrcName: String,
        content: String,
        overwrite: Boolean
    ): LrcWriteResult {
        return try {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: return LrcWriteResult.Failure("The selected Music folder is no longer accessible.")
            if (!root.canWrite()) {
                return LrcWriteResult.Failure("Lyrical no longer has write access to the selected Music folder.")
            }

            val folder = resolveSongFolder(root, treeUri, song.folderPath)
                ?: return LrcWriteResult.Failure(
                    "Could not locate the song subfolder inside the selected Music folder. " +
                        "Pick the common parent Music folder again in Settings."
                )
            val displayPath = if (song.folderPath.isBlank()) {
                "${folder.name ?: "Music"}/$lrcName"
            } else {
                "${song.folderPath}/$lrcName"
            }
            val folderFiles = folder.listFiles()
            var existing = folderFiles.firstOrNull {
                it.isFile && it.name.equals(lrcName, ignoreCase = true)
            }

            // Repair files created by v0.1.6, where text/plain allowed some document
            // providers to silently append .txt to the requested .lrc display name.
            if (existing == null) {
                val legacyTxt = folderFiles.firstOrNull {
                    it.isFile && it.name.equals("$lrcName.txt", ignoreCase = true)
                }
                if (legacyTxt != null && legacyTxt.renameTo(lrcName)) {
                    existing = legacyTxt
                }
            }
            if (existing != null && !overwrite) {
                return LrcWriteResult.AlreadyExists(displayPath)
            }

            // application/octet-stream prevents providers from inferring and appending .txt.
            val target = existing ?: folder.createFile("application/octet-stream", lrcName)
                ?: return LrcWriteResult.Failure("Android could not create $displayPath")
            if (!target.name.equals(lrcName, ignoreCase = true)) {
                val renamed = target.renameTo(lrcName)
                if (!renamed || !target.name.equals(lrcName, ignoreCase = true)) {
                    return LrcWriteResult.Failure(
                        "Android changed the filename to ${target.name}. Could not enforce $lrcName."
                    )
                }
            }
            val bytes = content.toByteArray(Charsets.UTF_8)
            val output = context.contentResolver.openOutputStream(target.uri, "wt")
                ?: return LrcWriteResult.Failure("Android opened no output stream for $displayPath")
            output.use { stream ->
                stream.write(bytes)
                stream.flush()
            }

            // Do not claim success until the file can be opened and contains data.
            val firstByte = context.contentResolver.openInputStream(target.uri)?.use { it.read() } ?: -1
            if (bytes.isNotEmpty() && firstByte < 0) {
                return LrcWriteResult.Failure("Verification failed: $displayPath is empty or unreadable")
            }
            LrcWriteResult.Success(displayPath, bytes.size)
        } catch (e: SecurityException) {
            LrcWriteResult.Failure(
                "Storage permission was rejected. Pick the Music folder again. (${e.message})"
            )
        } catch (e: Exception) {
            LrcWriteResult.Failure("SAF write failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Resolve every path segment below the SAF tree instead of falling back to its root. */
    private fun resolveSongFolder(
        root: DocumentFile,
        treeUri: Uri,
        songFolderPath: String
    ): DocumentFile? {
        if (songFolderPath.isBlank()) return root
        val songSegments = songFolderPath.replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() }

        val treeDocumentPath = runCatching {
            DocumentsContract.getTreeDocumentId(treeUri).substringAfter(':')
        }.getOrDefault("")
        val treeSegments = treeDocumentPath.split('/').filter { it.isNotBlank() }
        val rootName = root.name ?: treeSegments.lastOrNull()

        val rootIndex = rootName?.let { name ->
            songSegments.indexOfLast { it.equals(name, ignoreCase = true) }
        } ?: -1
        val relativeSegments = when {
            rootIndex >= 0 -> songSegments.drop(rootIndex + 1)
            treeSegments.isNotEmpty() && songSegments.size >= treeSegments.size -> {
                val candidate = songSegments.takeLast(treeSegments.size)
                if (candidate.map { it.lowercase() } == treeSegments.map { it.lowercase() }) {
                    emptyList()
                } else {
                    return null
                }
            }
            else -> return null
        }

        var current = root
        for (segment in relativeSegments) {
            current = current.listFiles().firstOrNull {
                it.isDirectory && it.name.equals(segment, ignoreCase = true)
            } ?: return null
        }
        return current
    }

    private fun writeDirect(
        song: Song,
        lrcName: String,
        content: String,
        overwrite: Boolean
    ): LrcWriteResult {
        return try {
            if (song.folderPath.isBlank()) {
                return LrcWriteResult.Failure("The song's storage folder is unknown")
            }
            val dir = File(song.folderPath)
            if (!dir.isDirectory) {
                return LrcWriteResult.Failure("Song folder does not exist: ${song.folderPath}")
            }
            val target = File(dir, lrcName)
            if (target.exists() && !overwrite) {
                return LrcWriteResult.AlreadyExists(target.absolutePath)
            }
            val bytes = content.toByteArray(Charsets.UTF_8)
            target.outputStream().use { output ->
                output.write(bytes)
                output.flush()
            }
            if (!target.isFile || target.length() <= 0L) {
                return LrcWriteResult.Failure("Verification failed: ${target.absolutePath} is empty")
            }
            LrcWriteResult.Success(target.absolutePath, bytes.size)
        } catch (e: Exception) {
            LrcWriteResult.Failure(e.message ?: "Direct storage write failed")
        }
    }
}
