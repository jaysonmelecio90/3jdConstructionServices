package com.jcm.threejd.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.jcm.threejd.security.BiometricKey
import com.jcm.threejd.sync.Api
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(onLockNow: () -> Unit, onSecureChanged: (Boolean) -> Unit, onSignedOut: () -> Unit) {
    val app = LocalApp.current
    val prefs = app.prefs
    val ctx = LocalContext.current
    val activity = ctx as FragmentActivity
    val scope = rememberCoroutineScope()

    var timeout by remember { mutableStateOf(prefs.lockTimeoutSeconds.toString()) }
    var bio by remember { mutableStateOf(prefs.biometricEnabled) }
    var secure by remember { mutableStateOf(prefs.blockScreenshots) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var signingIn by remember { mutableStateOf(false) }
    val runs by app.sync.runs.collectAsState()
    val busy by app.sync.busy.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ScreenTitle("Settings")

        SectionTitle("Account")
        Panel {
            KeyValue("Signed in as", prefs.accountName.ifBlank { prefs.accountEmail })
            KeyValue("Email", prefs.accountEmail)
            KeyValue("Role", prefs.accountRole.replaceFirstChar { it.uppercase() })
            KeyValue("Website", prefs.serverUrl.removePrefix("https://"))
            val expires = remember(runs) { prefs.tokenExpiresAt }
            if (expires.isNotBlank()) KeyValue("Login valid until", fmtDate(expires.take(10)))
        }
        val needSignIn = remember(runs) { prefs.signInNeeded }
        if (needSignIn) {
            ErrorText("The website login has expired (logins last 30 days). Sign in again to keep the data up to date.")
            Button(onClick = { signingIn = true }) { Text("Sign in again") }
        }
        OutlinedButton(onClick = { confirmSignOut = true }) { Text("Sign out") }

        SectionTitle("Security")
        Field("Lock after (seconds in background)", timeout, { timeout = it }, keyboard = KeyboardType.Number)
        Button(onClick = {
            val t = timeout.toIntOrNull()
            if (t == null || t < 0 || t > 3600) ctx.toast("Enter 0 to 3600 seconds.") else { prefs.lockTimeoutSeconds = t; ctx.toast("Saved.") }
        }) { Text("Save lock time") }
        SwitchRow("Fingerprint / face unlock", bio) { on ->
            if (!on) {
                prefs.biometricEnabled = false; prefs.biometricBlob = ""; BiometricKey.deleteKey(); bio = false
            } else if (!biometricAvailable(activity)) {
                ctx.toast("No fingerprint or face is set up on this phone.")
            } else {
                runCatching { BiometricKey.encryptCipher() }.onSuccess { cipher ->
                    showBiometricPrompt(activity, "Turn on biometric unlock", cipher, onSuccess = { c ->
                        prefs.biometricBlob = BiometricKey.seal(c); prefs.biometricEnabled = true; bio = true
                        ctx.toast("Biometric unlock is on.")
                    }, onError = { ctx.toast(it) })
                }.onFailure { ctx.toast("Could not set up biometric: ${it.message}") }
            }
        }
        SwitchRow("Block screenshots and screen recording", secure) { secure = it; prefs.blockScreenshots = it; onSecureChanged(it) }
        Button(onClick = onLockNow) { Text("🔒 Lock now") }

        SectionTitle("Website sync")
        Text(
            "The company records are kept on this phone, so the app opens without internet. " +
                "It refreshes from the website whenever there is a connection.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Panel {
            val last = remember(runs) { prefs.lastSyncAt }
            val err = remember(runs) { prefs.lastSyncError }
            KeyValue("Last update", if (last > 0) SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US).format(Date(last)) else "never")
            if (err.isNotBlank()) ErrorText("Last problem: $err")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !busy, onClick = { app.sync.requestSync() }) { Text(if (busy) "Syncing…" else "Sync now") }
            OutlinedButton(enabled = !busy, onClick = {
                prefs.syncCursor = ""; app.sync.requestSync(); ctx.toast("Downloading everything again…")
            }) { Text("Download all again") }
        }

        SectionTitle("App update")
        UpdateCheckRow()
        Text("3J & D Construction · data stays on this phone and the company website.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("The app will ask for the email and password again. The website keeps all records.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    val server = prefs.serverUrl; val token = prefs.apiToken
                    scope.launch { Api.signOut(server, token) }
                    BiometricKey.deleteKey()
                    prefs.signOut()
                    onSignedOut()
                }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }

    if (signingIn) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { signingIn = false }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SignInForm(Modifier.padding(16.dp), onSignedIn = { signingIn = false; ctx.toast("Signed in. Updating…") })
                }
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
