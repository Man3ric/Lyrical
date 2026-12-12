package com.lyrical.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores the Lyricsify session cookie (NOT the password) encrypted
 * with Android Keystore. The user logs in once via WebView (solving
 * any captcha themselves); we reuse the cookie for API calls.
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

    companion object {
        private const val KEY_COOKIE = "lyricsify_cookie"
        private const val KEY_FOLDER_URI = "music_folder_uri"
        private const val KEY_OVERWRITE = "overwrite_existing"
    }
}
