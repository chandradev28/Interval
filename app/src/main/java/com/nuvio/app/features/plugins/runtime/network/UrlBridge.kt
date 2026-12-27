// Adapted from NuvioMobile c607973 (GPL-3.0). See NUVIO.md.
package com.nuvio.app.features.plugins.runtime.network

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import com.nuvio.app.features.plugins.runtime.host.HostModule
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class UrlBridge : HostModule {
    override fun register(runtime: QuickJs) {
        runtime.function("__parse_url") { args ->
            val urlString = args.getOrNull(0)?.toString() ?: ""
            parseUrl(urlString)
        }
    }

    private fun parseUrl(urlString: String): String {
        return try {
            val parsed = java.net.URI(urlString).toURL()
            JsonObject(
                mapOf(
                    "protocol" to JsonPrimitive("${parsed.protocol}:"),
                    "host" to JsonPrimitive(
                        if (parsed.port != -1 && parsed.port != parsed.defaultPort) {
                            "${parsed.host}:${parsed.port}"
                        } else {
                            parsed.host
                        },
                    ),
                    "hostname" to JsonPrimitive(parsed.host),
                    "port" to JsonPrimitive(
                        if (parsed.port != -1 && parsed.port != parsed.defaultPort) parsed.port.toString() else "",
                    ),
                    "pathname" to JsonPrimitive(parsed.path.ifBlank { "/" }),
                    "search" to JsonPrimitive(parsed.query?.let { "?$it" } ?: ""),
                    "hash" to JsonPrimitive(parsed.ref?.let { "#$it" } ?: ""),
                ),
            ).toString()
        } catch (_: Exception) {
            JsonObject(
                mapOf(
                    "protocol" to JsonPrimitive(""),
                    "host" to JsonPrimitive(""),
                    "hostname" to JsonPrimitive(""),
                    "port" to JsonPrimitive(""),
                    "pathname" to JsonPrimitive("/"),
                    "search" to JsonPrimitive(""),
                    "hash" to JsonPrimitive(""),
                ),
            ).toString()
        }
    }
}
