package com.man3ric.lyrical.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted persistent storage for the Lyricsify session and app settings.
 * Only the session cookie is saved — never the user's password.
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "lyrical_session",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveCookie(cookie: String) {
        prefs.edit().putString(KEY_COOKIE, cookie).apply()
    }

    fun getCookie(): String? = prefs.getString(KEY_COOKIE, null)

    /** Clears login state without resetting unrelated app settings. */
    fun clear() {
        prefs.edit().remove(KEY_COOKIE).apply()
    }

    fun isLoggedIn(): Boolean = !getCookie().isNullOrBlank()

    /** SAF tree URI of the user-picked Music folder (for writing .lrc files). */
    fun saveMusicFolderUri(uri: String) {
        prefs.edit().putString(KEY_FOLDER_URI, uri).apply()
    }

    fun getMusicFolderUri(): String? = prefs.getString(KEY_FOLDER_URI, null)

    fun saveOverwriteExisting(value: Boolean) {
        prefs.edit().putBoolean(KEY_OVERWRITE, value).apply()
    }

    fun getOverwriteExisting(): Boolean = prefs.getBoolean(KEY_OVERWRITE, false)

    fun saveIgnoreShortSongs(value: Boolean) {
        prefs.edit().putBoolean(KEY_IGNORE_SHORT, value).apply()
    }

    /** Enabled by default: clips lasting 60 seconds or less are not listed or processed. */
    fun getIgnoreShortSongs(): Boolean = prefs.getBoolean(KEY_IGNORE_SHORT, true)

    fun saveShowOnlyMissingLrc(value: Boolean) {
        prefs.edit().putBoolean(KEY_ONLY_MISSING_LRC, value).apply()
    }

    /** Enabled by default: songs that already have a same-basename sidecar are hidden. */
    fun getShowOnlyMissingLrc(): Boolean = prefs.getBoolean(KEY_ONLY_MISSING_LRC, true)

    fun saveSmokedMode(value: Boolean) {
        prefs.edit().putBoolean(KEY_SMOKED_MODE, value).apply()
    }

    fun getSmokedMode(): Boolean = prefs.getBoolean(KEY_SMOKED_MODE, false)

    /** MediaStore DATE_ADDED is expressed as Unix epoch seconds. */
    fun saveLastMusicScanEpochSeconds(value: Long) {
        prefs.edit().putLong(KEY_LAST_MUSIC_SCAN_SECONDS, value).apply()
    }

    fun getLastMusicScanEpochSeconds(): Long =
        prefs.getLong(KEY_LAST_MUSIC_SCAN_SECONDS, 0L)

    fun saveOnboardingCompleted(value: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()
    }

    fun getOnboardingCompleted(): Boolean =
        prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)

    fun markLegacyBackgroundWorkRecovered() {
        prefs.edit().putBoolean(KEY_WORK_RECOVERY_V5, true).apply()
    }

    fun isLegacyBackgroundWorkRecovered(): Boolean =
        prefs.getBoolean(KEY_WORK_RECOVERY_V5, false)

    /** Forces one full metadata refresh after file-property columns were introduced. */
    fun preparePropertyMetadataBackfill() {
        if (!prefs.getBoolean(KEY_PROPERTY_BACKFILL_V6, false)) {
            prefs.edit()
                .putLong(KEY_LAST_MUSIC_SCAN_SECONDS, 0L)
                .putBoolean(KEY_PROPERTY_BACKFILL_V6, true)
                .apply()
        }
    }

    companion object {
        private const val KEY_COOKIE = "lyricsify_cookie"
        private const val KEY_FOLDER_URI = "music_folder_uri"
        private const val KEY_OVERWRITE = "overwrite_existing"
        private const val KEY_IGNORE_SHORT = "ignore_short_songs"
        private const val KEY_ONLY_MISSING_LRC = "show_only_missing_lrc"
        private const val KEY_SMOKED_MODE = "smoked_mode"
        private const val KEY_LAST_MUSIC_SCAN_SECONDS = "last_music_scan_seconds"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_WORK_RECOVERY_V5 = "work_recovery_v5"
        private const val KEY_PROPERTY_BACKFILL_V6 = "property_backfill_v6"
    }
}
