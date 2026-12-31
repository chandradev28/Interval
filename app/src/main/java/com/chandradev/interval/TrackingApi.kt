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

internal enum class Tracker(val label: String, val host: String) {
    Trakt("Trakt", "api.trakt.tv"),
    Simkl("SIMKL", "api.simkl.com"),
    Mdb("MDBList", "api.mdblist.com")
}

internal class LinkCode(val url: String, val display: String, val device: String, val interval: Int, val expires: Long)
internal class TrackFailure(val reason: String, val status: Int = 0) : IOException(reason)
internal class TrackerReply(val body: Any, val pages: Int, val status: Int, val cursor: String?) {
    fun obj() = body as? JSONObject ?: throw TrackFailure("Invalid provider response")
}
private val trackingClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .callTimeout(35, TimeUnit.SECONDS).build()

// Use fixed provider origins for API and token requests. Never log URLs, tokens or server bodies.
internal class TrackingApi(val provider: Tracker, private val config: JSONObject,
    private val renewed: (JSONObject) -> Unit = {}) {
    private val client get() = config.getString("client")

    private fun call(path: String, body: JSONObject? = null, login: Boolean = false): TrackerReply {
        val host = if (login && provider == Tracker.Trakt) "auth.trakt.tv" else provider.host
        val base = "https://$host$path".toHttpUrl()
        val url = if (provider == Tracker.Simkl && !login) base.newBuilder()
            .addQueryParameter("client_id", client).addQueryParameter("app-name", "Interval")
            .addQueryParameter("app-version", "0.11.0").build() else base
        require(url.host == host && url.port == 443)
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
            val data = if (raw.isBlank()) JSONObject() else runCatching { JSONTokener(raw).nextValue() }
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

    fun exchange(fields: JSONObject) {
        val path = when (provider) {
            Tracker.Trakt -> "/oauth/token"
            Tracker.Simkl -> "/oauth2/token"
            Tracker.Mdb -> error("MDBList uses device approval")
        }
        val result = call(path, fields, login = true)
        if (result.status !in 200..299) throw problem(result.status)
        accept(result.obj())
        config.put("redirect", fields.getString("redirect_uri"))
    }

    fun begin(): LinkCode {
        require(provider == Tracker.Mdb)
        val result = call("/oauth/device-authorization/", JSONObject().put("client_id", client).put("scope", "write"), true)
        if (result.status !in 200..299) throw problem(result.status)
        val json = result.obj()
        val code = json.text("user_code") ?: throw TrackFailure("No approval code returned")
        val url = (json.text("verification_uri_complete") ?: json.text("verification_uri")
            ?: json.text("verification_url"))?.toHttpUrlOrNull() ?: throw TrackFailure("Invalid verification link")
        if (!url.isHttps || url.port != 443 || (url.host != "mdblist.com" && !url.host.endsWith(".mdblist.com")))
            throw TrackFailure("Untrusted verification link")
        return LinkCode(url.toString(), code, json.text("device_code") ?: throw TrackFailure("Missing device code"),
            json.optInt("interval", 5).coerceIn(3, 60),
            System.currentTimeMillis() + json.optLong("expires_in", 600).coerceIn(30L, 3600L) * 1000L)
    }

    fun poll(code: LinkCode): Boolean {
        require(provider == Tracker.Mdb)
        val reply = call("/oauth/token/", JSONObject().put("client_id", client)
            .put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .put("device_code", code.device).put("scope", "write"), true)
        val obj = reply.obj()
        if (obj.text("access_token") != null && reply.status in 200..299) {
            accept(obj)
            return true
        }
        if (obj.text("error") == "slow_down" || reply.status == 429) throw problem(429)
        if (obj.text("error") == "authorization_pending") return false
        if (reply.status >= 500) throw problem(reply.status)
        throw TrackFailure("Authorization expired or denied. Connect again.")
    }

    private fun accept(tokens: JSONObject) {
        val scope = tokens.text("scope")
        val required = when (provider) {
            Tracker.Trakt -> null
            Tracker.Simkl -> "media:write"
            Tracker.Mdb -> "write"
        }
        if (scope != null && required != null && required !in scope.split(' ', ','))
            throw TrackFailure("Write permission required. Connect again and allow updates.")
        config.put("access_token", tokens.text("access_token") ?: throw problem(401))
        tokens.text("refresh_token")?.let { config.put("refresh_token", it) }
        config.put("expires", tokens.optLong("expires_in").takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 1000 })
    }

    private fun refresh() {
        val token = config.text("refresh_token") ?: throw problem(401)
        val request = JSONObject().put("client_id", client).put("refresh_token", token).put("grant_type", "refresh_token")
        if (provider == Tracker.Trakt) config.text("redirect")?.let { request.put("redirect_uri", it) }
        val reply = call(when (provider) {
            Tracker.Mdb -> "/oauth/token/"
            Tracker.Simkl -> "/oauth2/token"
            Tracker.Trakt -> "/oauth/token"
        }, request, true)
        if (reply.status !in 200..299) throw problem(if (reply.status == 400) 401 else reply.status)
        config.remove("secret")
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
            Tracker.Simkl, Tracker.Trakt -> request("/users/settings")
        }.obj()
        val user = root.optJSONObject("user") ?: root
        val name = user.text("username") ?: user.text("name") ?: user.text("id") ?: user.text("user_id") ?: root.optJSONObject("account")?.text("id") ?: throw TrackFailure("Account unavailable")
        val image = user.optJSONObject("images")?.optJSONObject("avatar")?.text("full")
            ?: user.text("avatar") ?: user.text("avatar_url")
        return name to image?.takeIf { it.startsWith("https://") }
    }
}
