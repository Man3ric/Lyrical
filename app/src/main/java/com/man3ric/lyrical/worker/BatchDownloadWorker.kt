package com.man3ric.lyrical.worker

import android.content.Context
import androidx.work.*
import com.man3ric.lyrical.LyricalApp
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

        pending.forEachIndexed { index, entity ->
            setForegroundAsync(
                ForegroundInfo(
                    1,
                    androidx.core.app.NotificationCompat.Builder(applicationContext, "batch")
                        .setContentTitle("Lyrical")
                        .setContentText("Downloading ${index + 1}/${pending.size}")
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .build()
                )
            )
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
                        val ok = download.download(song, best, app.sessionStore.getOverwriteExisting())
                        dao.update(
                            entity.copy(
                                status = if (ok) SongStatus.DONE.name else SongStatus.FAILED.name,
                                confidence = best.confidence,
                                matchedUrl = best.url,
                                matchedProvider = best.provider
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
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag("lyrical-batch")
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "lyrical-batch", ExistingWorkPolicy.REPLACE, request
            )
        }
    }
}
