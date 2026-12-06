package com.jcm.threejd

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.jcm.threejd.data.AppDatabase
import com.jcm.threejd.data.AppPrefs
import com.jcm.threejd.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ThreeJdApp : Application() {
    lateinit var db: AppDatabase
        private set
    lateinit var prefs: AppPrefs
        private set
    lateinit var sync: SyncScheduler
        private set

    /** Changes when another account's database is opened, so the screens reload. */
    var dbGeneration by mutableIntStateOf(0)
        private set
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(this)
        sync = SyncScheduler(this)
        openDatabase()
        if (prefs.isSignedIn) {
            sync.schedulePeriodic()
            sync.requestSync()
        }
        watchForSyncChances()
    }

    /**
     * Refreshes from the website while the app is open: when it comes to the front, when the internet
     * comes back, and every 5 minutes. Android may delay background jobs (battery saver), so this does
     * not depend on them.
     */
    private fun watchForSyncChances() {
        var loop: Job? = null
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    sync.syncNow()
                    loop?.cancel()
                    loop = appScope.launch {
                        while (isActive) {
                            delay(5 * 60_000L)
                            sync.syncNow()
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> { loop?.cancel(); loop = null }
                else -> Unit
            }
        })
        runCatching {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { sync.syncNow() }
            })
        }
    }

    /** Opens the signed-in account's own database file. */
    @Synchronized
    fun openDatabase() {
        val name = prefs.dbName()
        if (::db.isInitialized) {
            if (db.openHelper.databaseName == name) return
            db.close()
        }
        db = AppDatabase.create(this, name)
        dbGeneration++
    }
}
