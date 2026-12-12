package com.man3ric.lyrical.ui.login

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.man3ric.lyrical.LyricalApp

/**
 * One-time Lyricsify login in a WebView.
 * The user solves any reCAPTCHA/Cloudflare challenge themselves —
 * we never automate the login POST. After login we save ONLY the
 * session cookie (encrypted) and reuse it for downloads.
 */
@Composable
fun LoginWebViewScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LyricalApp
    var status by remember { mutableStateOf("Log in to Lyricsify below. Solve any captcha, then tap Done.") }

    Column(Modifier.padding(16.dp)) {
        Text("Lyricsify login", style = MaterialTheme.typography.headlineSmall)
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            // Heuristic: if we're no longer on /login, login likely succeeded.
                            if (url != null && !url.contains("/login")) {
                                val cookie = CookieManager.getInstance().getCookie("https://www.lyricsify.com")
                                if (!cookie.isNullOrBlank()) {
                                    app.sessionStore.saveCookie(cookie)
                                    status = "✓ Logged in — session saved."
                                }
                            }
                        }
                    }
                    loadUrl("https://www.lyricsify.com/login")
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text("Done")
        }
    }
}
