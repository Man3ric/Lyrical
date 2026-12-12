package com.lyrical

import android.app.Application
import androidx.room.Room
import com.lyrical.data.db.AppDatabase
import com.lyrical.data.lyrics.LrclibClient
import com.lyrical.data.lyrics.LyricsifyClient
import com.lyrical.data.network.NetworkModule
import com.lyrical.data.storage.SessionStore

class LyricalApp : Application() {

    lateinit var db: AppDatabase
        private set

    lateinit var sessionStore: SessionStore
        private set

    lateinit var lyricsifyClient: LyricsifyClient
        private set

    lateinit var lrclibClient: LrclibClient
        private set

    override fun onCreate() {
        super.onCreate()
        db = Room.databaseBuilder(this, AppDatabase::class.java, "lyrical.db")
            .fallbackToDestructiveMigration()
            .build()
        sessionStore = SessionStore(this)
        val okHttp = NetworkModule.provideOkHttp(sessionStore)
        lyricsifyClient = LyricsifyClient(okHttp)
        lrclibClient = LrclibClient(NetworkModule.provideRetrofit())
    }
}
