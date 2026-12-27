package com.chandradev.interval

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

internal fun publicPluginAddress(ip: InetAddress): Boolean {
    if (ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress ||
        ip.isSiteLocalAddress || ip.isMulticastAddress) return false
    val bytes = ip.address
    val first = bytes[0].toInt() and 255
    return if (bytes.size == 16) first in 32..63
    else first in 1..223 && !(first == 100 && (bytes[1].toInt() and 255) in 64..127)
}

// Use a separate client with no app cookies, credentials, proxy or HTTP downgrade redirects.
private val pluginClient = OkHttpClient.Builder()
    .proxy(Proxy.NO_PROXY)
    .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            Dns.SYSTEM.lookup(hostname).filter(::publicPluginAddress).ifEmpty { throw UnknownHostException() }
    })
    .addNetworkInterceptor { chain ->
        val ip = chain.connection()?.route()?.socketAddress?.address
        if (ip == null || !publicPluginAddress(ip)) throw IOException("Restricted address")
        chain.proceed(chain.request())
    }
    .connectTimeout(10, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS)
    .followRedirects(false).build()

internal fun badgeImageClient() = pluginClient.newBuilder()
    .followRedirects(true).followSslRedirects(false).build()

internal data class PluginResponse(val status: Int, val statusText: String, val url: String,
    val headers: Map<String, String>, val bodyBytes: ByteArray) {
    val body get() = bodyBytes.toString(Charsets.UTF_8)
}

private suspend fun fetchPlugin(request: Request): PluginResponse = suspendCancellableCoroutine { result ->
    val call = pluginClient.newCall(request)
    result.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) {
            try {
                val value = response.use {
                    val source = it.body?.source()
                    if (source?.request(4_000_001) == true) throw IOException("Response too large")
                    PluginResponse(it.code, it.message, it.request.url.toString(),
                        it.headers.names().associateWith { name -> it.headers.values(name).joinToString(", ") },
                        source?.readByteArray() ?: byteArrayOf())
                }
                result.resume(value)
            } catch (e: Exception) {
                result.resumeWithException(e)
            }
        }
    })
}

internal suspend fun httpRequestRaw(method: String, url: String, headers: Map<String, String>,
    body: String, followRedirects: Boolean, bodyBytes: ByteArray?): PluginResponse {
    val target = httpsUrl(url).toString().toHttpUrl()
    val verb = method.uppercase()
    require(verb in listOf("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"))
    val builder = Request.Builder().url(target)
    for ((key, value) in headers) {
        if (key.lowercase() !in setOf("host", "content-length", "transfer-encoding", "connection",
                "accept-encoding", "proxy-authorization", "upgrade")) builder.header(key, value)
    }
    val type = headers.entries.find { it.key.equals("content-type", true) }?.value?.toMediaTypeOrNull()
    val bytes = bodyBytes ?: body.toByteArray()
    require(bytes.size <= 2_000_000)
    var request = builder.method(verb, if (verb in listOf("GET", "HEAD")) null else bytes.toRequestBody(type)).build()
    repeat(6) {
        val response = fetchPlugin(request)
        val location = response.headers.entries.find { it.key.equals("location", true) }?.value
        if (!followRedirects || location == null || response.status !in listOf(301,302,303,307,308)) return response
        val next = requireNotNull(request.url.resolve(location))
        require(next.isHttps && next.username.isEmpty() && next.password.isEmpty())
        val sameOrigin = next.host == request.url.host && next.port == request.url.port
        val preserve = response.status in listOf(307, 308)
        require(sameOrigin || !preserve || request.body == null)
        val redirect = if (sameOrigin) request.newBuilder() else Request.Builder()
        if (!preserve || !sameOrigin) {
            if (request.method == "HEAD") redirect.head() else redirect.get()
        }
        request = redirect.url(next).build()
    }
    throw IOException("Too many redirects")
}

internal suspend fun pluginText(url: String): String {
    val response = httpRequestRaw("GET", url, emptyMap(), "", true, null)
    if (response.status !in 200..299) throw responseFailure(response.status)
    return response.body.trimStart('\uFEFF')
}
