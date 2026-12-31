package com.chandradev.interval

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class TrackingLoginTest {
    private val redirect = "com.chandradev.interval.preview://login/oauth/trakt"
    private val login = BrowserLogin(Tracker.Trakt, "public-id", redirect, "state-value",
        "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", 1000L)

    @Test fun traktUsesS256AndKeepsTheVerifierOffTheBrowserUrl() {
        val url = login.authorizeUrl().toHttpUrl()
        assertEquals("auth.trakt.tv", url.host)
        assertEquals("/oauth/authorize", url.encodedPath)
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", url.queryParameter("code_challenge"))
        assertEquals(redirect, url.queryParameter("redirect_uri"))
        assertNull(url.queryParameter("code_verifier"))
        assertNull(url.queryParameter("client_secret"))
    }

    @Test fun simklUsesBrowserConsentAndSeparateRequests() {
        fun loginUrl() = BrowserLogin(Tracker.Simkl, "simkl-id", "https://example.org/oauth/simkl").authorizeUrl().toHttpUrl()
        val first = loginUrl()
        val second = loginUrl()
        assertEquals("simkl.com", first.host)
        assertEquals("/oauth2/authorize", first.encodedPath)
        assertEquals("media:read media:write", first.queryParameter("scope"))
        assertNotEquals(first.queryParameter("state"), second.queryParameter("state"))
        assertNotEquals(first.queryParameter("code_challenge"), second.queryParameter("code_challenge"))
    }

    @Test fun restoredSessionBindsCodeToOriginalCallbackAndVerifier() {
        val restored = BrowserLogin.decode(login.encode())
        val fields = requireNotNull(restored.exchangeFields("$redirect?code=a%2Bb&state=state-value", 999L))
        assertEquals("a+b", fields.getString("code"))
        assertEquals("public-id", fields.getString("client_id"))
        assertEquals("authorization_code", fields.getString("grant_type"))
        assertEquals(redirect, fields.getString("redirect_uri"))
        assertFalse(fields.has("client_secret"))
        assertEquals("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", fields.getString("code_verifier"))
    }

    @Test fun malformedOrCrossProviderCallbacksCannotCompleteSignIn() {
        for (query in listOf("code=a", "state=wrong&code=a", "state=state-value&code=",
            "state=state-value&code=a&code=b", "state=state-value&state=other&code=a",
            "code=%ZZ&state=state-value", "state=state-value&code=a#fragment")) {
            assertNull(login.exchangeFields("$redirect?$query", 500L))
        }
        assertNull(login.exchangeFields("https://example.org/oauth/trakt?state=state-value&code=a", 500L))
        assertNull(login.exchangeFields(redirect.replace("trakt", "simkl") + "?state=state-value&code=a", 500L))
    }

    @Test fun expiredAndDeniedRequestsStopBeforeTokenExchange() {
        assertThrows(TrackFailure::class.java) {
            login.exchangeFields("$redirect?state=state-value&code=a", 1000L)
        }
        assertThrows(TrackFailure::class.java) {
            login.exchangeFields("$redirect?state=state-value&error=access_denied", 500L)
        }
    }
}
