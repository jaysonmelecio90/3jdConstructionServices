package com.jcm.threejd.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jcm.threejd.ThreeJdApp
import com.jcm.threejd.security.PasswordHasher
import com.jcm.threejd.sync.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saves a signed-in account. The same password also unlocks the app when there is no internet. */
suspend fun ThreeJdApp.saveAccount(server: String, a: Api.Account, password: String) {
    val switchingAccount = prefs.accountEmail.isNotEmpty() && !prefs.accountEmail.equals(a.email, ignoreCase = true)
    prefs.serverUrl = server
    prefs.apiToken = a.token
    prefs.accountEmail = a.email
    prefs.accountName = a.name
    prefs.accountRole = a.role
    prefs.tokenExpiresAt = a.expiresAt
    prefs.signInNeeded = false
    prefs.passwordHash = withContext(Dispatchers.Default) { PasswordHasher.hash(password.toCharArray()) }
    if (switchingAccount) prefs.biometricEnabled = false
    openDatabase() // this account's own copy of the data
    sync.requestSync()
    sync.schedulePeriodic()
}

/** First screen on a new phone, and after the 30-day website login runs out. */
@Composable
fun SignInScreen(onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Box(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Palette.ink, Palette.ink2)))
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            Column {
                Text("3J & D CONSTRUCTION", color = Palette.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Sign in", style = MaterialTheme.typography.displaySmall, color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp))
                Text("Use the same email and password as the website.", color = Color.White.copy(alpha = 0.75f))
            }
        }
        SignInForm(Modifier.padding(20.dp), onSignedIn = onDone)
    }
}

@Composable
fun SignInForm(modifier: Modifier = Modifier, onSignedIn: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf(app.prefs.accountEmail) }
    var pw by remember { mutableStateOf("") }
    var server by remember { mutableStateOf(app.prefs.serverUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Email", email, { email = it.trim() }, keyboard = KeyboardType.Email)
        Field("Password", pw, { pw = it }, password = true)
        if (app.prefs.isDebugBuild) {
            Field("Website (test build only)", server, { server = it.trim() }, keyboard = KeyboardType.Uri,
                supporting = "Emulator + XAMPP: http://10.0.2.2:8090")
        } else {
            Text("Website: ${server.removePrefix("https://")}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ErrorText(error)
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            onClick = {
                val url = Api.normalizeServer(server)
                error = when {
                    url == null -> "Website address must start with https://"
                    email.isBlank() || pw.isEmpty() -> "Enter your email and password."
                    else -> null
                }
                if (error != null || url == null) return@Button
                busy = true
                scope.launch {
                    when (val r = Api.signIn(url, email, pw, "${Build.MANUFACTURER} ${Build.MODEL}".trim(), app.prefs.deviceId)) {
                        is Api.Result.Ok -> { app.saveAccount(url, r.value, pw); pw = ""; onSignedIn() }
                        is Api.Result.Fail -> error = r.message
                    }
                    busy = false
                }
            },
        ) { Text(if (busy) "Signing in…" else "Sign in", fontWeight = FontWeight.SemiBold) }
        Text(
            "The first sign-in downloads the company records to this phone so they open without internet. " +
                "Your login lasts 30 days, then the app asks for the password again.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
