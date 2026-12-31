package com.chandradev.interval

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal val Tracker.clientId: String get() = when (this) {
    Tracker.Trakt -> BuildConfig.TRAKT_CLIENT_ID
    Tracker.Simkl -> BuildConfig.SIMKL_CLIENT_ID
    Tracker.Mdb -> BuildConfig.MDBLIST_CLIENT_ID
}

internal val Tracker.redirect: String get() = BuildConfig.OAUTH_BASE + when (this) {
    Tracker.Trakt -> "/trakt"
    Tracker.Simkl -> "/simkl"
    Tracker.Mdb -> error("MDBList uses device approval")
}

private val random = SecureRandom()
private fun nonce() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

internal class BrowserLogin(val provider: Tracker, val client: String, val redirect: String,
    private val state: String = nonce(), private val verifier: String = nonce(),
    val expires: Long = System.currentTimeMillis() + 15 * 60_000L) {
    fun authorizeUrl(): String {
        val endpoint = when (provider) {
            Tracker.Trakt -> "https://auth.trakt.tv/oauth/authorize"
            Tracker.Simkl -> "https://simkl.com/oauth2/authorize"
            Tracker.Mdb -> error("MDBList uses device approval")
        }
        val challenge = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", client)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", redirect)
            .addQueryParameter("state", state)
            .addQueryParameter("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(challenge))
            .addQueryParameter("code_challenge_method", "S256")
            .apply { if (provider == Tracker.Simkl) addQueryParameter("scope", "media:read media:write") }
            .build().toString()
    }

    // A mismatched link must not consume the legitimate pending request.
    fun exchangeFields(callback: String, now: Long = System.currentTimeMillis()): JSONObject? {
        if (callback.length > 8192 || '#' in callback || callback.substringBefore('?') != redirect) return null
        val params = mutableMapOf<String,String>()
        try {
            for (pair in callback.substringAfter('?', "").split('&')) {
                val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                val value = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
                if (params.put(name, value) != null) return null
            }
        } catch (_: IllegalArgumentException) { return null }
        if (params["state"] != state) return null
        if (now >= expires) throw TrackFailure("Sign-in expired. Connect again.")
        if ("error" in params) throw TrackFailure("Access was declined. You can connect again.")
        val code = params["code"]?.takeIf { it.isNotBlank() } ?: return null
        return JSONObject().put("client_id", client).put("redirect_uri", redirect)
            .put("grant_type", "authorization_code").put("code", code).put("code_verifier", verifier)
    }

    fun encode(): String = JSONObject().put("provider", provider.name).put("client", client)
        .put("redirect", redirect).put("state", state).put("verifier", verifier).put("expires", expires).toString()

    companion object {
        fun decode(raw: String) = with(JSONObject(raw)) {
            BrowserLogin(Tracker.valueOf(getString("provider")), getString("client"), getString("redirect"),
                getString("state"), getString("verifier"), getLong("expires"))
        }
    }
}

class TrackingCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val callback = intent.dataString
        if (intent.action == Intent.ACTION_VIEW && callback != null) {
            val provider = listOf(Tracker.Trakt, Tracker.Simkl).find { callback.substringBefore('?') == it.redirect }
            if (provider != null) {
                TrackingStore.get(applicationContext).receive(provider, callback)
                // Only bring Interval forward. Never forward the code or the browser's extras.
                startActivity(Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
        }
        finish()
    }
}
