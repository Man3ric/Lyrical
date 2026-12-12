package com.man3ric.lyrical

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.room.Room
import androidx.work.WorkManager
import com.man3ric.lyrical.data.db.AppDatabase
import com.man3ric.lyrical.data.lyrics.LrclibClient
import com.man3ric.lyrical.data.lyrics.LyricsifyClient
import com.man3ric.lyrical.data.network.NetworkModule
import com.man3ric.lyrical.data.storage.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class LyricalApp : Application() {

    lateinit var db: AppDatabase
        private set

    lateinit var sessionStore: SessionStore
        private set

    lateinit var lyricsifyClient: LyricsifyClient
        private set

    lateinit var lrclibClient: LrclibClient
        private set

    private val _smokedMode = MutableStateFlow(false)
    val smokedMode: StateFlow<Boolean> = _smokedMode

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        db = Room.databaseBuilder(this, AppDatabase::class.java, "lyrical.db")
            .addMigrations(AppDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
        sessionStore = SessionStore(this)
        sessionStore.preparePropertyMetadataBackfill()
        // Version 0.1.3 created an expedited/foreground work request that can remain
        // persisted and crash the process again after restart. Cancel that legacy job once.
        if (!sessionStore.isLegacyBackgroundWorkRecovered()) {
            WorkManager.getInstance(this).cancelUniqueWork("lyrical-batch")
            sessionStore.markLegacyBackgroundWorkRecovered()
        }
        _smokedMode.value = sessionStore.getSmokedMode()
        val okHttp = NetworkModule.provideOkHttp(sessionStore)
        lyricsifyClient = LyricsifyClient(okHttp)
        lrclibClient = LrclibClient(NetworkModule.provideRetrofit())
    }

    fun setSmokedMode(enabled: Boolean) {
        sessionStore.saveSmokedMode(enabled)
        _smokedMode.value = enabled
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "batch",
                "Lyrics downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress for background lyrics downloads"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
