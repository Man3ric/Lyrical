package com.man3ric.lyrical.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.man3ric.lyrical.LyricalApp

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LyricalApp
    var overwrite by remember { mutableStateOf(app.sessionStore.getOverwriteExisting()) }
    var ignoreShort by remember { mutableStateOf(app.sessionStore.getIgnoreShortSongs()) }
    var onlyMissing by remember { mutableStateOf(app.sessionStore.getShowOnlyMissingLrc()) }
    var smokedMode by remember { mutableStateOf(app.sessionStore.getSmokedMode()) }
    var loggedIn by remember { mutableStateOf(app.sessionStore.isLoggedIn()) }
    var musicFolderUri by remember { mutableStateOf(app.sessionStore.getMusicFolderUri()) }
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            app.sessionStore.saveMusicFolderUri(uri.toString())
            musicFolderUri = uri.toString()
        }
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Lyrical settings", style = MaterialTheme.typography.headlineSmall)

        SettingSwitch(
            title = "Ignore songs 1 minute or shorter",
            description = "Only list and process songs longer than 60 seconds. Useful for hiding notifications and short audio clips.",
            checked = ignoreShort,
            onCheckedChange = {
                ignoreShort = it
                app.sessionStore.saveIgnoreShortSongs(it)
            }
        )

        SettingSwitch(
            title = "Show only songs missing lyrics",
            description = "Hide a song when a same-basename .lrc file already exists in that song’s subfolder.",
            checked = onlyMissing,
            onCheckedChange = {
                onlyMissing = it
                app.sessionStore.saveShowOnlyMissingLrc(it)
            }
        )

        Text(
            "Song filters take effect the next time you scan the Music folder.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )

        HorizontalDivider()

        SettingSwitch(
            title = "Smoked dark mode",
            description = "Use Lyrical’s low-glare charcoal color scheme.",
            checked = smokedMode,
            onCheckedChange = {
                smokedMode = it
                app.setSmokedMode(it)
            }
        )

        Text("Lyrics storage", style = MaterialTheme.typography.titleMedium)
        Text(
            if (musicFolderUri == null) {
                "No writable Music folder selected."
            } else {
                "Writable Music folder access is saved. Re-select it if downloads fail."
            },
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(
            onClick = { folderLauncher.launch(null) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (musicFolderUri == null) "Select Music folder" else "Change Music folder")
        }

        SettingSwitch(
            title = "Overwrite existing .lrc files",
            description = "Replace an existing lyrics sidecar when downloading again.",
            checked = overwrite,
            onCheckedChange = {
                overwrite = it
                app.sessionStore.saveOverwriteExisting(it)
            }
        )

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

        Spacer(Modifier.height(4.dp))
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
