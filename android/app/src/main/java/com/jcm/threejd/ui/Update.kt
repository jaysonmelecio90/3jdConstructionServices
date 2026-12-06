package com.jcm.threejd.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jcm.threejd.sync.AppUpdater
import kotlinx.coroutines.launch
import java.io.File

/** Checked whenever the app comes to the screen and every 30 minutes while it is open. */
object UpdateState {
    var lastCheck = 0L
    var available by mutableStateOf<AppUpdater.Latest?>(null)
    var dismissed by mutableStateOf(false)
}

private const val RECHECK_MS = 30 * 60 * 1000L

/**
 * Warns automatically when the website has a newer APK: a dialog each time the app is opened or
 * brought back, and a banner above the tabs after "Later". Downloads, verifies and opens the installer.
 */
@Composable
fun UpdatePrompt() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val server = AppUpdater.serverFor(app.prefs.serverUrl)
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var foregrounds by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) foregrounds++
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(foregrounds) {
        if (foregrounds > 0) UpdateState.dismissed = false // warn again each time the app is opened
        while (true) {
            if (System.currentTimeMillis() - UpdateState.lastCheck > 60_000L || UpdateState.available == null) {
                UpdateState.lastCheck = System.currentTimeMillis()
                AppUpdater.check(ctx, server)?.let { UpdateState.available = it }
            }
            kotlinx.coroutines.delay(RECHECK_MS)
            UpdateState.lastCheck = 0L
        }
    }
    val latest = UpdateState.available ?: return
    if (latest.versionCode <= AppUpdater.currentVersionCode(ctx)) return
    if (UpdateState.dismissed) return
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }

    AlertDialog(
        onDismissRequest = { if (progress == null) UpdateState.dismissed = true },
        title = { Text("Update available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Version ${latest.versionName} is ready (you have ${AppUpdater.currentVersionName(ctx)}). Your data on this phone stays.")
                if (latest.notes.isNotBlank()) Text(latest.notes, style = MaterialTheme.typography.bodySmall)
                if (latest.size > 0) Text("Download: %.1f MB".format(latest.size / 1048576.0), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                ErrorText(error)
                if (file != null && AppUpdater.needsInstallPermission(ctx)) {
                    Text("Allow this app to install updates: tap Allow, switch it on, come back and tap Install.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            val f = file
            when {
                f != null && AppUpdater.needsInstallPermission(ctx) ->
                    Row {
                        TextButton(onClick = { AppUpdater.openInstallPermission(ctx) }) { Text("Allow") }
                        TextButton(onClick = { if (!AppUpdater.needsInstallPermission(ctx)) AppUpdater.install(ctx, f) }) { Text("Install") }
                    }
                f != null -> TextButton(onClick = { AppUpdater.install(ctx, f) }) { Text("Install") }
                else -> TextButton(enabled = progress == null, onClick = {
                    error = null; progress = 0f
                    scope.launch {
                        runCatching { AppUpdater.download(ctx, server, latest) { p -> progress = p } }
                            .onSuccess { file = it; progress = null; if (!AppUpdater.needsInstallPermission(ctx)) AppUpdater.install(ctx, it) }
                            .onFailure { error = it.message ?: "Download failed."; progress = null }
                    }
                }) { Text(if (progress != null) "Downloading…" else "Update now") }
            }
        },
        dismissButton = { if (progress == null) TextButton(onClick = { UpdateState.dismissed = true }) { Text("Later") } },
    )
}

/** Stays above the tabs while an update is waiting and the dialog was closed with "Later". */
@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val latest = UpdateState.available ?: return
    if (!UpdateState.dismissed || latest.versionCode <= AppUpdater.currentVersionCode(ctx)) return
    Surface(color = Palette.brand, contentColor = Palette.brandInk, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("New version ${latest.versionName} is ready", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { UpdateState.dismissed = false }) { Text("Update", color = Palette.brandInk) }
        }
    }
}

/** Settings row: current version + manual check. */
@Composable
fun UpdateCheckRow() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    KeyValue("App version", AppUpdater.currentVersionName(ctx))
    OutlinedButton(enabled = !busy, onClick = {
        busy = true
        scope.launch {
            val l = AppUpdater.check(ctx, AppUpdater.serverFor(app.prefs.serverUrl))
            busy = false
            if (l == null) ctx.toast("You have the latest version.") else { UpdateState.available = l; UpdateState.dismissed = false }
        }
    }) { Text(if (busy) "Checking…" else "Check for updates") }
}
