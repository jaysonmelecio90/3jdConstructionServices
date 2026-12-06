package com.jcm.threejd.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Self-update from the website: GET {server}/api/v1/app.php?action=latest, download the APK into the app's
 * private cache, check its SHA-256, package name and version, then hand it to the Android installer
 * (the phone always asks the person to confirm; Android never installs silently).
 */
object AppUpdater {
    data class Latest(val versionCode: Long, val versionName: String, val notes: String, val sha256: String, val size: Long)

    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    fun currentVersionCode(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    fun currentVersionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    fun serverFor(saved: String): String = Api.normalizeServer(saved) ?: Api.DEFAULT_SERVER

    /** The website only hands the app to signed-in users, so send this phone's login. */
    private fun authed(ctx: Context, url: String): Request {
        val token = (ctx.applicationContext as com.jcm.threejd.ThreeJdApp).prefs.apiToken
        return Request.Builder().url(url).apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }.build()
    }

    /** The newer version on the website, or null when this phone is up to date / offline. */
    suspend fun check(ctx: Context, server: String): Latest? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(authed(ctx, "$server/api/v1/app.php?action=latest")).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val j = Json.parseToJsonElement(r.body.string()).jsonObject
                val l = Latest(
                    j["version_code"]!!.jsonPrimitive.long, j["version_name"]?.jsonPrimitive?.content ?: "",
                    j["notes"]?.jsonPrimitive?.content ?: "", j["sha256"]!!.jsonPrimitive.content, j["size"]?.jsonPrimitive?.long ?: 0,
                )
                l.takeIf { it.versionCode > currentVersionCode(ctx) }
            }
        }.getOrNull()
    }

    /** Downloads and verifies the APK. [progress] gets 0..1. Throws with a readable message on failure. */
    suspend fun download(ctx: Context, server: String, latest: Latest, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "3jd-construction-${latest.versionCode}.apk")
        val md = MessageDigest.getInstance("SHA-256")
        client.newCall(authed(ctx, "$server/api/v1/app.php?action=download")).execute().use { r ->
            if (!r.isSuccessful) error("Download failed (${r.code}).")
            val total = r.body.contentLength().takeIf { it > 0 } ?: latest.size
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        }
        val hash = md.digest().joinToString("") { "%02x".format(it) }
        if (!hash.equals(latest.sha256, ignoreCase = true)) { file.delete(); error("The download was damaged. Try again.") }
        val info = ctx.packageManager.getPackageArchiveInfo(file.path, 0)
        if (info == null || info.packageName != ctx.packageName || PackageInfoCompat.getLongVersionCode(info) <= currentVersionCode(ctx)) {
            file.delete(); error("That file is not a newer version of this app.")
        }
        file
    }

    /** True when the person must first allow "Install unknown apps" for this app. */
    fun needsInstallPermission(ctx: Context) = !ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) =
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
