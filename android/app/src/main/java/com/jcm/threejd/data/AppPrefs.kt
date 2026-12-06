package com.jcm.threejd.data

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import com.jcm.threejd.sync.Api
import java.security.MessageDigest
import java.util.UUID

/** Small settings. No plaintext password is ever stored: only a salted PBKDF2 hash. */
class AppPrefs(private val context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("threejd_prefs", Context.MODE_PRIVATE)

    val isDebugBuild: Boolean get() = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** The website. Fixed in release builds; a debug build may point at a test server (e.g. http://10.0.2.2:8090). */
    var serverUrl: String
        get() = if (isDebugBuild) p.getString("server_url", Api.DEFAULT_SERVER)!! else Api.DEFAULT_SERVER
        set(v) { if (isDebugBuild) p.edit().putString("server_url", v).apply() }

    var apiToken: String
        get() = p.getString("api_token", "")!!
        set(v) = p.edit().putString("api_token", v).apply()

    /** Website login (email) of the signed-in account; "" = not signed in. */
    var accountEmail: String
        get() = p.getString("account_email", "")!!
        set(v) = p.edit().putString("account_email", v).apply()

    var accountName: String
        get() = p.getString("account_name", "")!!
        set(v) = p.edit().putString("account_name", v).apply()

    /** "admin" or "staff", as on the website. */
    var accountRole: String
        get() = p.getString("account_role", "")!!
        set(v) = p.edit().putString("account_role", v).apply()

    /** When the website login runs out (30 days after sign-in), "yyyy-MM-dd HH:mm:ss". */
    var tokenExpiresAt: String
        get() = p.getString("token_expires_at", "")!!
        set(v) = p.edit().putString("token_expires_at", v).apply()

    val isSignedIn: Boolean get() = accountEmail.isNotEmpty() && apiToken.isNotEmpty()
    val isAdmin: Boolean get() = accountRole == "admin"

    /** Database file for the signed-in account (one per account, so accounts never mix). */
    fun dbName(): String {
        if (accountEmail.isEmpty()) return "threejd-none.db"
        val h = MessageDigest.getInstance("SHA-256").digest(accountEmail.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }
        return "threejd-${h.take(16)}.db"
    }

    /** Where the last download from the website stopped (per account). */
    var syncCursor: String
        get() = p.getString("sync_cursor_" + accountEmail.lowercase(), "")!!
        set(v) = p.edit().putString("sync_cursor_" + accountEmail.lowercase(), v).apply()

    /** Website said this app version is too old to sync. */
    var updateRequired: Boolean
        get() = p.getBoolean("update_required", false)
        set(v) = p.edit().putBoolean("update_required", v).apply()

    /** The website rejected the saved login (expired after 30 days, or signed out on the website). */
    var signInNeeded: Boolean
        get() = p.getBoolean("sign_in_needed", false)
        set(v) = p.edit().putBoolean("sign_in_needed", v).apply()

    /** Sign out: forget the website login and the unlock password. The phone's copy of the data stays. */
    fun signOut() {
        p.edit().remove("api_token").remove("account_email").remove("account_name").remove("account_role")
            .remove("token_expires_at").remove("password_hash").remove("biometric_enabled").remove("biometric_blob")
            .remove("sign_in_needed").apply()
    }

    var passwordHash: String
        get() = p.getString("password_hash", "")!!
        set(v) = p.edit().putString("password_hash", v).apply()

    val isSetUp: Boolean get() = passwordHash.isNotEmpty() && isSignedIn

    var biometricEnabled: Boolean
        get() = p.getBoolean("biometric_enabled", false)
        set(v) = p.edit().putBoolean("biometric_enabled", v).apply()

    var biometricBlob: String
        get() = p.getString("biometric_blob", "")!!
        set(v) = p.edit().putString("biometric_blob", v).apply()

    var lockTimeoutSeconds: Int
        get() = p.getInt("lock_timeout", 60)
        set(v) = p.edit().putInt("lock_timeout", v).apply()

    var blockScreenshots: Boolean
        get() = p.getBoolean("block_screenshots", true)
        set(v) = p.edit().putBoolean("block_screenshots", v).apply()

    var failedAttempts: Int
        get() = p.getInt("failed_attempts", 0)
        set(v) = p.edit().putInt("failed_attempts", v).apply()

    var lockoutUntil: Long
        get() = p.getLong("lockout_until", 0)
        set(v) = p.edit().putLong("lockout_until", v).apply()

    var lastSyncAt: Long
        get() = p.getLong("last_sync_at", 0)
        set(v) = p.edit().putLong("last_sync_at", v).apply()

    var lastSyncError: String
        get() = p.getString("last_sync_error", "")!!
        set(v) = p.edit().putString("last_sync_error", v).apply()

    val deviceId: String
        get() = p.getString("device_id", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device_id", it).apply() }
}
