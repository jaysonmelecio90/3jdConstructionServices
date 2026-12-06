package com.jcm.threejd.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.jcm.threejd.security.BiometricKey
import com.jcm.threejd.security.PasswordHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

private const val MAX_TRIES = 5

fun biometricAvailable(activity: FragmentActivity) =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

/** Shows the system fingerprint / face prompt bound to [cipher]; only a real biometric unlocks the key. */
fun showBiometricPrompt(
    activity: FragmentActivity,
    title: String,
    cipher: Cipher,
    onSuccess: (Cipher) -> Unit,
    onError: (String) -> Unit,
) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            val c = result.cryptoObject?.cipher
            if (c != null) onSuccess(c) else onError("Biometric unlock failed.")
        }
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onError(errString.toString())
    })
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle("3J&D Construction")
        .setNegativeButtonText("Use password")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()
    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
}

/** Every time the app opens: website password (works offline) or fingerprint / face. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val app = LocalApp.current
    val prefs = app.prefs
    val activity = LocalContext.current as FragmentActivity
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lockedFor = ((prefs.lockoutUntil - now) / 1000).coerceAtLeast(0)

    LaunchedEffect(lockedFor > 0) {
        while (prefs.lockoutUntil > System.currentTimeMillis()) { delay(1000); now = System.currentTimeMillis() }
        now = System.currentTimeMillis()
    }

    fun tryBiometric() {
        val blob = prefs.biometricBlob
        if (!prefs.biometricEnabled || blob.isEmpty() || !biometricAvailable(activity)) return
        val cipher = BiometricKey.decryptCipher(blob)
        if (cipher == null) {
            prefs.biometricEnabled = false; prefs.biometricBlob = ""
            error = "Fingerprint/face changed on this phone. Use your password, then turn biometric on again in Settings."
            return
        }
        showBiometricPrompt(activity, "Unlock", cipher, onSuccess = { c ->
            if (BiometricKey.open(c, blob)) { prefs.failedAttempts = 0; onUnlocked() } else error = "Biometric unlock failed. Use your password."
        }, onError = { /* person chose password or cancelled */ })
    }

    LaunchedEffect(Unit) { tryBiometric() }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.size(72.dp).background(Palette.brand, androidx.compose.foundation.shape.RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            Icon(LogoIcon, null, Modifier.size(44.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
        Spacer(Modifier.height(14.dp))
        Text("3J & D Construction", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(prefs.accountName.ifBlank { prefs.accountEmail }, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Field("Password", pw, { pw = it }, password = true, enabled = lockedFor == 0L)
        ErrorText(if (lockedFor > 0) "Too many wrong tries. Try again in $lockedFor s." else error)
        Button(
            enabled = !busy && lockedFor == 0L && pw.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(50.dp),
            onClick = {
                busy = true
                scope.launch {
                    val ok = withContext(Dispatchers.Default) { PasswordHasher.verify(pw.toCharArray(), prefs.passwordHash) }
                    busy = false
                    if (ok) {
                        prefs.failedAttempts = 0; prefs.lockoutUntil = 0; pw = ""; onUnlocked()
                    } else {
                        val n = prefs.failedAttempts + 1
                        prefs.failedAttempts = n
                        if (n >= MAX_TRIES) {
                            // 30 s, then doubling, up to 1 hour.
                            val secs = (30L shl (n - MAX_TRIES).coerceAtMost(7)).coerceAtMost(3600)
                            prefs.lockoutUntil = System.currentTimeMillis() + secs * 1000
                            now = System.currentTimeMillis()
                        }
                        error = "Wrong password."
                        pw = ""
                    }
                }
            },
        ) { Text(if (busy) "Checking…" else "Unlock", fontWeight = FontWeight.SemiBold) }
        if (prefs.biometricEnabled) {
            TextButton(onClick = { tryBiometric() }, enabled = lockedFor == 0L) { Text("Use fingerprint / face") }
        }
    }
}
