package com.lyrical.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lyrical.LyricalApp

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LyricalApp
    var overwrite by remember { mutableStateOf(app.sessionStore.getOverwriteExisting()) }
    var loggedIn by remember { mutableStateOf(app.sessionStore.isLoggedIn()) }

    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Row {
            Text("Overwrite existing .lrc files", Modifier.weight(1f))
            Switch(checked = overwrite, onCheckedChange = {
                overwrite = it
                app.sessionStore.saveOverwriteExisting(it)
            })
        }
        Text(
            "Hybrid batch auto-downloads matches with confidence ≥ 0.75. " +
            "Lower-confidence matches are queued for your review instead of downloading wrong lyrics.",
            style = MaterialTheme.typography.bodySmall
        )
        if (loggedIn) {
            OutlinedButton(onClick = {
                app.sessionStore.clear()
                loggedIn = false
            }) { Text("Log out of Lyricsify") }
        }
        Button(onClick = onBack) { Text("Back") }
    }
}
