package com.jcm.threejd

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.jcm.threejd.ui.AppRoot
import com.jcm.threejd.ui.LocalApp
import com.jcm.threejd.ui.LockScreen
import com.jcm.threejd.ui.SignInScreen
import com.jcm.threejd.ui.ThreeJdTheme

/** Lock state lives for the process: a rotation does not relock, a killed app always does. */
object LockState {
    var unlocked by mutableStateOf(false)
    var backgroundedAt = 0L
}

class MainActivity : FragmentActivity() {
    private var setUp by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ThreeJdApp
        setUp = app.prefs.isSetUp
        applySecureFlag(app.prefs.blockScreenshots)

        setContent {
            ThreeJdTheme {
                CompositionLocalProvider(LocalApp provides app) {
                    when {
                        !setUp -> SignInScreen(onDone = { setUp = true; LockState.unlocked = true })
                        !LockState.unlocked -> LockScreen(onUnlocked = { LockState.unlocked = true })
                        else -> key(app.dbGeneration) {
                            AppRoot(
                                onLockNow = { LockState.unlocked = false },
                                onSecureChanged = ::applySecureFlag,
                                onSignedOut = { LockState.unlocked = false; setUp = false },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) LockState.backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        val away = LockState.backgroundedAt
        val timeoutMs = (application as ThreeJdApp).prefs.lockTimeoutSeconds * 1000L
        if (away > 0 && SystemClock.elapsedRealtime() - away > timeoutMs) LockState.unlocked = false
        LockState.backgroundedAt = 0
    }

    fun applySecureFlag(block: Boolean) {
        if (block) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
