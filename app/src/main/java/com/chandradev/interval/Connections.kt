package com.chandradev.interval

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal val LocalConnections = staticCompositionLocalOf<Connections> { error("Missing connections") }

internal class Connections(context: Context) {
    private val vault = ProviderVault(context)
    private val prefs = context.getSharedPreferences("provider_options", Context.MODE_PRIVATE)
    private val configured = mutableStateMapOf<Provider, Boolean>()
    private val cache = mutableMapOf<Pair<Provider, String>, Pair<Long, Enrichment>>()

    init {
        Provider.entries.filter(vault::contains).forEach {
            configured[it] = prefs.getBoolean(it.name, true)
        }
    }

    val count get() = configured.values.count { it }
    fun saved(provider: Provider) = configured.containsKey(provider)
    fun enabled(provider: Provider) = configured[provider] == true

    fun enable(provider: Provider, value: Boolean) {
        if (!saved(provider)) return
        configured[provider] = value
        prefs.edit().putBoolean(provider.name, value).apply()
        cache.keys.removeAll { it.first == provider }
    }

    private fun credential(provider: Provider) = try {
        vault.read(provider)
    } catch (_: Exception) {
        throw ProviderFailure("Cannot read this key. Replace or remove it.")
    }

    suspend fun verify(provider: Provider, candidate: Credential?) {
        withContext(Dispatchers.IO) {
            ProviderApi.verify(provider, candidate ?: credential(provider))
        }
        if (candidate != null) {
            // Verify before replacing the last working configuration.
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) { vault.put(provider, candidate) }
                configured[provider] = true
                enable(provider, true)
            }
        }
    }

    suspend fun remove(provider: Provider) {
        withContext(NonCancellable) {
            withContext(Dispatchers.IO) { vault.delete(provider) }
            configured.remove(provider)
            cache.keys.removeAll { it.first == provider }
            prefs.edit().remove(provider.name).apply()
        }
    }

    suspend fun details(provider: Provider, title: Title): Enrichment {
        val key = provider to title.id
        cache[key]?.let { (expires, value) -> if (SystemClock.elapsedRealtime() < expires) return value }
        val result = withContext(Dispatchers.IO) {
            ProviderApi.load(provider, credential(provider), title)
        }
        cache[key] = (SystemClock.elapsedRealtime() + 60 * 60 * 1000L) to result
        return result
    }
}

@Composable
internal fun rememberEnrichment(title: Title, showScores: Boolean): Map<Provider, Enrichment> {
    val connections = LocalConnections.current
    val loaded = remember(title.id) { mutableStateMapOf<Provider, Enrichment>() }
    if (title.facts.imdb != null) {
        Provider.entries.forEach { provider ->
            if (connections.enabled(provider) &&
                (provider != Provider.MDBLIST || showScores) &&
                (provider != Provider.TVDB || title.series)) {
                key(provider) {
                    LaunchedEffect(title.id, connections) {
                        try {
                            loaded[provider] = connections.details(provider, title)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Keep the local title usable when a provider is offline.
                        }
                    }
                }
            }
        }
    }
    return loaded
}
