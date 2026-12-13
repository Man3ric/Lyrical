package com.man3ric.lyrical.worker

import android.content.Context
import androidx.work.*
import com.man3ric.lyrical.LyricalApp
import com.man3ric.lyrical.data.storage.LrcWriteResult
import com.man3ric.lyrical.data.storage.LrcWriter
import com.man3ric.lyrical.domain.model.Song
import com.man3ric.lyrical.domain.model.SongStatus
import com.man3ric.lyrical.domain.usecase.DownloadLyricsUseCase
import com.man3ric.lyrical.domain.usecase.SearchLyricsUseCase
import kotlinx.coroutines.delay

/**
 * Background hybrid batch: auto-downloads high-confidence matches,
 * marks low-confidence as NEEDS_REVIEW. Rate-limited to be polite.
 */
class BatchDownloadWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as LyricalApp
        val dao = app.db.songDao()
        val search = SearchLyricsUseCase(app.lyricsifyClient, app.lrclibClient)
        val download = DownloadLyricsUseCase(
            app.lyricsifyClient, app.lrclibClient,
            LrcWriter(applicationContext, app.sessionStore)
        )

        val pending = dao.getSelectedByStatuses(
            listOf(
                SongStatus.PENDING.name,
                SongStatus.FAILED.name,
                SongStatus.NOT_FOUND.name,
                SongStatus.NEEDS_REVIEW.name
            )
        )
        if (pending.isEmpty()) return Result.success()

        pending.forEach { entity ->
            // Keep this as ordinary WorkManager work. Promoting to a foreground service
            // caused process-level crashes on Android 12–14 when the OS rejected the
            // service type/notification state. WorkManager schedules this safely itself.
            val song = Song(
                id = entity.id,
                contentUri = entity.contentUri,
                fileBasename = entity.fileBasename,
                fileName = entity.fileName,
                folderPath = entity.folderPath,
                metadataTitle = entity.metadataTitle,
                metadataArtist = entity.metadataArtist,
                metadataAlbum = entity.metadataAlbum,
                durationMs = entity.durationMs
            )
            try {
                val candidates = search.search(song)
                val best = candidates.firstOrNull()
                when {
                    best == null -> dao.update(entity.copy(status = SongStatus.NOT_FOUND.name, errorMessage = "No match"))
                    best.confidence >= SearchLyricsUseCase.AUTO_THRESHOLD -> {
                        val writeResult = download.download(
                            song,
                            best,
                            app.sessionStore.getOverwriteExisting()
                        )
                        dao.update(
                            entity.copy(
                                status = when (writeResult) {
                                    is LrcWriteResult.Success, is LrcWriteResult.AlreadyExists -> SongStatus.DONE.name
                                    is LrcWriteResult.Failure -> SongStatus.FAILED.name
                                },
                                confidence = best.confidence,
                                matchedUrl = best.url,
                                matchedProvider = best.provider,
                                errorMessage = (writeResult as? LrcWriteResult.Failure)?.message
                            )
                        )
                    }
                    else -> dao.update(
                        entity.copy(
                            status = SongStatus.NEEDS_REVIEW.name,
                            confidence = best.confidence,
                            matchedUrl = best.url,
                            matchedProvider = best.provider,
                            errorMessage = "Low confidence — review needed"
                        )
                    )
                }
            } catch (e: Exception) {
                dao.update(entity.copy(status = SongStatus.FAILED.name, errorMessage = e.message))
            }
            delay(1200) // polite rate limit
        }
        return Result.success()
    }

    companion object {
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<BatchDownloadWorker>()
                .addTag("lyrical-batch")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "lyrical-batch", ExistingWorkPolicy.REPLACE, request
            )
        }
    }
}
