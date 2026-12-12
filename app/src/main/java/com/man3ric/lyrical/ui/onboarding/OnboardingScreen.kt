package com.man3ric.lyrical.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.man3ric.lyrical.LyricalApp

@Composable
fun OnboardingScreen(onFinished: () -> Unit, onLogin: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LyricalApp
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_MEDIA_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var folderPicked by remember { mutableStateOf(app.sessionStore.getMusicFolderUri() != null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasAudioPermission = granted }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            app.sessionStore.saveMusicFolderUri(uri.toString())
            folderPicked = true
        }
    }

    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Welcome to Lyrical", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Lyrical scans your Music folder, finds synced lyrics on Lyricsify " +
            "(with LRCLIB fallback), and saves .lrc files next to your songs " +
            "so your music player shows them automatically."
        )
        Text("Step 1 — Grant audio access", style = MaterialTheme.typography.titleMedium)
        Button(onClick = { permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO) }) {
            Text(if (hasAudioPermission) "✓ Granted" else "Grant audio access")
        }
        Text("Step 2 — Pick your Music folder (for writing .lrc files)", style = MaterialTheme.typography.titleMedium)
        Button(onClick = { folderLauncher.launch(null) }) {
            Text(if (folderPicked) "✓ Folder picked — change" else "Pick Music folder")
        }
        Text("Step 3 — Log in to Lyricsify (one-time, solves captcha)", style = MaterialTheme.typography.titleMedium)
        Button(onClick = onLogin) { Text("Log in to Lyricsify") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                app.sessionStore.saveOnboardingCompleted(true)
                onFinished()
            },
            enabled = hasAudioPermission
        ) { Text("Continue to library") }
    }
}
