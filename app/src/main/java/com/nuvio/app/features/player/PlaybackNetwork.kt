// SPDX-License-Identifier: GPL-3.0-only
// Adapted from NuvioMobile PlayerPlaybackNetworking d1f88ea. See NUVIO.md.
package com.nuvio.app.features.player

import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

internal const val PLAYBACK_AGENT = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
    "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

internal fun credentialHeader(name: String) =
    name.equals("Authorization", true) || name.equals("Cookie", true)

internal fun sameMediaOrigin(source: String, target: String): Boolean {
    val a = source.toHttpUrlOrNull() ?: return false
    val b = target.toHttpUrlOrNull() ?: return false
    return a.isHttps && b.isHttps && a.host == b.host && a.port == b.port
}

private val playbackClient by lazy {
    OkHttpClient.Builder()
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String) = okhttp3.Dns.SYSTEM.lookup(hostname)
                .sortedByDescending { it is Inet4Address }
        })
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()
}

internal fun playbackHttp(url: String, headers: Map<String, String>): OkHttpDataSource.Factory {
    val privateHeaders = headers.filterKeys(::credentialHeader)
    val client = playbackClient.newBuilder()
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            // A redirect or child playlist can change origin. Scope credentials to the original server.
            if (sameMediaOrigin(url, request.url.toString())) {
                privateHeaders.forEach { (name, value) -> builder.header(name, value) }
            } else {
                builder.removeHeader("Authorization").removeHeader("Cookie")
            }
            chain.proceed(builder.build())
        }
        .addInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            if (response.code in listOf(403, 428) && request.header("User-Agent") == PLAYBACK_AGENT) {
                response.close()
                chain.proceed(request.newBuilder().header("User-Agent", "Interval/1.0").build())
            } else response
        }.build()
    return OkHttpDataSource.Factory(client).apply {
        setDefaultRequestProperties(headers.filterKeys { !credentialHeader(it) })
        setUserAgent(headers["User-Agent"] ?: PLAYBACK_AGENT)
    }
}
