package com.chandradev.interval

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

internal enum class Tracker(val label: String, val host: String, val developer: String) {
    Trakt("Trakt", "api.trakt.tv", "https://trakt.tv/oauth/applications"),
    Simkl("SIMKL", "api.simkl.com", "https://simkl.com/settings/developer/"),
    Mdb("MDBList", "api.mdblist.com", "https://mdblist.com/preferences/")
}

internal class LinkCode(val url: String, val display: String, val device: String, val interval: Int, val expires: Long)
internal class TrackFailure(val reason: String, val status: Int = 0) : IOException(reason)
internal class TrackerReply(val body: Any, val pages: Int, val status: Int, val cursor: String?) {
    fun obj() = body as? JSONObject ?: throw TrackFailure("Invalid provider response")
}
private val trackingClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .callTimeout(35, TimeUnit.SECONDS).build()

// This transport only talks to the three fixed API origins. Never log a URL, token or server body.
internal class TrackingApi(val provider: Tracker, private val config: JSONObject,
    private val renewed: (JSONObject) -> Unit = {}) {
    private val client get() = config.getString("client")
    private val secret get() = config.optString("secret")
    private fun call(path: String, body: JSONObject? = null, login: Boolean = false): TrackerReply {
        val base = "https://${provider.host}$path".toHttpUrl()
        val url = if (provider == Tracker.Simkl && !login) base.newBuilder()
            .addQueryParameter("client_id", client).addQueryParameter("app-name", "Interval")
            .addQueryParameter("app-version", "0.11.0").build() else base
        require(url.host == provider.host && url.port == 443)
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "Interval/0.11.0 (Android)")
        if (!login) request.header("Authorization", "Bearer " + config.getString("access_token"))
        when (provider) {
            Tracker.Trakt -> request.header("trakt-api-version", "2").header("trakt-api-key", client)
            Tracker.Simkl -> request.header("simkl-api-key", client).header("app-name", "Interval").header("app-version", "0.11.0")
            Tracker.Mdb -> Unit
        }
        if (body != null) request.post(if (login && provider != Tracker.Trakt) {
            FormBody.Builder().apply { for (k in body.keys()) add(k, body.getString(k)) }.build()
        } else body.toString().toRequestBody("application/json".toMediaType()))
        trackingClient.newCall(request.build()).execute().use { response ->
            if (!response.isSuccessful && !login) throw problem(response.code)
            val raw = response.body?.string().orEmpty()
            val data = if (raw.isBlank() || path == "/oauth/device/token" && response.code == 400 && !raw.trimStart().startsWith("{")) JSONObject() else runCatching { JSONTokener(raw).nextValue() }
                .getOrNull() ?: throw problem(response.code)
            if (data !is JSONObject && data !is JSONArray) throw problem(response.code)
            return TrackerReply(data, response.header("X-Pagination-Page-Count")?.toIntOrNull() ?: 1, response.code,
                response.header("X-Next-Cursor")?.takeIf { it.isNotBlank() })
        }
    }

    private fun problem(status: Int) = TrackFailure(when (status) {
        401, 403 -> "Authorization failed. Reconnect your account."
        429 -> "Rate limited. Try again later."
        in 500..599 -> "Service temporarily unavailable"
        else -> "Provider request failed (HTTP $status)"
    }, status)

    fun begin(): LinkCode {
        val fields = JSONObject().put("client_id", client)
        val result = when (provider) {
            Tracker.Trakt -> call("/oauth/device/code", fields, true)
            Tracker.Simkl -> {
                val v2 = call("/oauth2/device", fields.put("scope", "media:read media:write"), true)
                if (v2.status == 400 || v2.status == 401) {
                    config.put("legacy", true)
                    call("/oauth/pin?client_id=$client", login = true)
                } else v2
            }
            Tracker.Mdb -> call("/oauth/device-authorization/", fields.put("scope", "write"), true)
        }
        if (result.status !in 200..299) throw problem(result.status)
        val json = result.obj()
        val code = json.text("user_code")?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]+")) } ?: throw TrackFailure("Check the application client ID")
        val url = (json.text("verification_uri_complete") ?: json.text("verification_url")
            ?: json.text("verification_uri") ?: when (provider) {
                Tracker.Simkl -> "https://simkl.com/pin/"
                Tracker.Trakt -> "https://trakt.tv/activate"
                Tracker.Mdb -> "https://mdblist.com/"
            }).toHttpUrlOrNull() ?: throw TrackFailure("Invalid verification link")
        val host = provider.host.removePrefix("api.")
        if (!url.isHttps || (url.host != host && !url.host.endsWith(".$host"))) throw TrackFailure("Untrusted verification link")
        return LinkCode(url.toString(), code, json.text("device_code") ?: code,
            json.optInt("interval", 5).coerceIn(3, 60),
            System.currentTimeMillis() + json.optLong("expires_in", 600).coerceIn(30L, 3600L) * 1000L)
    }

    fun poll(code: LinkCode): Boolean {
        val fields = JSONObject().put("client_id", client)
        val reply = when (provider) {
            Tracker.Trakt -> call("/oauth/device/token", fields.put("code", code.device).put("client_secret", secret), true)
            Tracker.Simkl -> if (config.optBoolean("legacy")) {
                call("/oauth/pin/${code.display}?client_id=$client", login = true)
            } else call("/oauth2/token", fields.put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .put("device_code", code.device), true)
            Tracker.Mdb -> call("/oauth/token/", fields.put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .put("device_code", code.device).put("scope", "write"), true)
        }
        val obj = reply.obj()
        if (obj.text("access_token") != null && reply.status in 200..299) {
            accept(obj)
            return true
        }
        if (provider == Tracker.Simkl && obj.has("device_code")) throw TrackFailure("Code expired. Connect again.")
        if (obj.text("error") == "slow_down" || reply.status == 429) throw problem(429)
        if (obj.text("error") == "authorization_pending" ||
            provider == Tracker.Trakt && reply.status == 400 && !obj.has("error") ||
            provider == Tracker.Simkl && reply.status in 200..299 && !obj.has("error")) return false
        throw TrackFailure("Authorization expired or denied. Check your app credentials.")
    }

    private fun accept(tokens: JSONObject) {
        val scope = tokens.text("scope")
        if (scope != null && provider != Tracker.Trakt && "write" !in scope) throw TrackFailure("Write permission required")
        config.put("access_token", tokens.text("access_token") ?: throw problem(401))
        tokens.text("refresh_token")?.let { config.put("refresh_token", it) }
        config.put("expires", tokens.optLong("expires_in").takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 1000 })
    }

    private fun refresh() {
        val token = config.text("refresh_token") ?: throw problem(401)
        val request = JSONObject().put("client_id", client).put("refresh_token", token).put("grant_type", "refresh_token")
        if (provider == Tracker.Trakt) request.put("client_secret", secret).put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob")
        val reply = call(when (provider) {
            Tracker.Mdb -> "/oauth/token/"
            Tracker.Simkl -> "/oauth2/token"
            Tracker.Trakt -> "/oauth/token"
        }, request, true)
        if (reply.status !in 200..299) throw problem(401)
        accept(reply.obj())
        renewed(config)
    }

    fun request(path: String, body: JSONObject? = null): TrackerReply {
        if (config.optLong("expires", Long.MAX_VALUE) < System.currentTimeMillis() + 30_000L) refresh()
        return try { call(path, body) } catch (error: TrackFailure) {
            if (error.status != 401 || config.text("refresh_token") == null) throw error
            refresh()
            call(path, body)
        }
    }

    fun account(): Pair<String, String?> {
        val root = when (provider) {
            Tracker.Mdb -> request("/user")
            Tracker.Simkl -> request("/users/settings", JSONObject())
            Tracker.Trakt -> request("/users/settings")
        }.obj()
        val user = root.optJSONObject("user") ?: root
        val name = user.text("username") ?: user.text("name") ?: user.text("id") ?: user.text("user_id") ?: root.optJSONObject("account")?.text("id") ?: throw TrackFailure("Account unavailable")
        val image = user.optJSONObject("images")?.optJSONObject("avatar")?.text("full")
            ?: user.text("avatar") ?: user.text("avatar_url")
        return name to image?.takeIf { it.startsWith("https://") }
    }
}
