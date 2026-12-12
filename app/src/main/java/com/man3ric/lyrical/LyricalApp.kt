package com.man3ric.lyrical

import android.app.Application
import androidx.room.Room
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
        db = Room.databaseBuilder(this, AppDatabase::class.java, "lyrical.db")
            .fallbackToDestructiveMigration()
            .build()
        sessionStore = SessionStore(this)
        _smokedMode.value = sessionStore.getSmokedMode()
        val okHttp = NetworkModule.provideOkHttp(sessionStore)
        lyricsifyClient = LyricsifyClient(okHttp)
        lrclibClient = LrclibClient(NetworkModule.provideRetrofit())
    }

    fun setSmokedMode(enabled: Boolean) {
        sessionStore.saveSmokedMode(enabled)
        _smokedMode.value = enabled
    }
}
