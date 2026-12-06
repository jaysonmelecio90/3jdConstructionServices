package com.jcm.threejd.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Sign in / sign out against the website: {server}/api/v1/auth.php. */
object Api {
    const val DEFAULT_SERVER = "https://3jdcs.strucexpro.com"

    data class Account(val token: String, val expiresAt: String, val email: String, val name: String, val role: String)

    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>
        data class Fail(val message: String) : Result<Nothing>
    }

    internal val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
    internal val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    /** https:// always; plain http only for a test server on the home network / emulator. */
    fun normalizeServer(raw: String): String? {
        val url = raw.trim().trimEnd('/')
        val ok = url.startsWith("https://") || url.startsWith("http://10.") || url.startsWith("http://192.168.")
        return if (ok && url.length > 10) url else null
    }

    suspend fun signIn(server: String, email: String, password: String, deviceName: String, deviceId: String): Result<Account> =
        post("$server/api/v1/auth.php", buildJsonObject {
            put("action", "login"); put("email", email.trim()); put("password", password)
            put("device_name", deviceName); put("device_id", deviceId)
        }).let { r ->
            when (r) {
                is Result.Fail -> r
                is Result.Ok -> {
                    val u = r.value["user"] as? JsonObject
                    val token = r.value.str("token")
                    if (token.isEmpty() || u == null) Result.Fail("Unexpected answer from the website.")
                    else Result.Ok(Account(token, r.value.str("expires_at"), u.str("email"), u.str("name"), u.str("role")))
                }
            }
        }

    /** Ends this phone's login on the website. Best effort. */
    suspend fun signOut(server: String, token: String) = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(
                Request.Builder().url("$server/api/v1/auth.php").header("Authorization", "Bearer $token")
                    .post("""{"action":"logout"}""".toRequestBody(JSON_TYPE)).build(),
            ).execute().close()
        }
    }

    internal fun JsonObject.str(k: String): String = (this[k] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content ?: ""

    private suspend fun post(url: String, body: JsonObject): Result<JsonObject> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).post(body.toString().toRequestBody(JSON_TYPE)).build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body.string()
                val json = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                when {
                    json == null -> Result.Fail("The website did not answer correctly (${resp.code}).")
                    resp.isSuccessful -> Result.Ok(json)
                    else -> Result.Fail(json["error"]?.jsonPrimitive?.content ?: "Website error ${resp.code}")
                }
            }
        } catch (e: Exception) {
            Result.Fail("Cannot reach the website. Check the internet connection.")
        }
    }
}
