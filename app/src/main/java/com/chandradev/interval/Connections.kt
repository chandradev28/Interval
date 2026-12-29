package com.chandradev.interval

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val LocalConnections = staticCompositionLocalOf<Connections> { error("Missing connections") }

internal class Connections(context: Context) {
    val releaseCache = ReleaseCache()
    fun refreshDates() {
        cache.keys.removeAll { it.first == Provider.TMDB }
        releaseCache.clear()
    }

    internal val firstPages = mutableMapOf<Discover, CachedShelf>()
    internal val collections = CollectionCache()
    internal val directoryIndex = DirectoryIndex(context.cacheDir)
    internal val heroArtwork = android.util.LruCache<String, Pair<String?, String?>>(40)
    internal val browseArtwork = android.util.LruCache<String, String>(200)
    internal val directoryCache = mutableMapOf<String, BrowseOption>()
    private val graphs = mutableMapOf<Int, Pair<Long, SeriesRatings>>()
    private val seasonLocks = Array(16) { Mutex() }
    private val seasons = SeasonCache(java.io.File(context.cacheDir, "seasons-v1"))
    private val vault = ProviderVault(context)
    private val prefs = context.getSharedPreferences("provider_options", Context.MODE_PRIVATE)
    private val configured = mutableStateMapOf<Provider, Boolean>()
    private val cache = mutableMapOf<Pair<Provider, String>, Pair<Long, Enrichment>>()

    init {
        Provider.entries.filter(vault::contains).forEach {
            configured[it] = prefs.getBoolean(it.name, true)
        }
    }

    var revision by mutableIntStateOf(0)
        private set

    suspend fun query(path: String) = withContext(Dispatchers.IO) {
        ProviderApi.tmdb(credential(Provider.TMDB), path)
    }

    suspend fun airDates(show: Int, season: Int): org.json.JSONObject? {
        if (!enabled(Provider.MDBLIST)) return null
        return try {
            withContext(Dispatchers.IO) { ProviderApi.airDates(credential(Provider.MDBLIST), show, season) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A missing broadcast time should never hide the episode's published date.
            null
        }
    }

    suspend fun awards(tv: Boolean, entries: List<Title>): Map<Int, String> {
        if (!enabled(Provider.MDBLIST)) throw ProviderFailure("Connect MDBList in Settings to filter by awards.")
        val ids = entries.mapNotNull { it.tmdbId }
        if (ids.isEmpty()) return emptyMap()
        return withContext(Dispatchers.IO) { ProviderApi.awardSummaries(credential(Provider.MDBLIST), tv, ids) { ensureActive() } }
    }

    private fun invalidateBrowseCache() {
        releaseCache.clear()
        graphs.clear()
        firstPages.clear()
        directoryCache.clear()
        browseArtwork.evictAll()
        heroArtwork.evictAll()
        collections.clear()
        revision++
    }

    val count get() = configured.values.count { it }
    fun saved(provider: Provider) = configured.containsKey(provider)
    fun enabled(provider: Provider) = configured[provider] == true

    fun enable(provider: Provider, value: Boolean) {
        if (!saved(provider)) return
        configured[provider] = value
        prefs.edit().putBoolean(provider.name, value).apply()
        cache.keys.removeAll { it.first == provider }
        invalidateBrowseCache()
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
                try {
                    withContext(Dispatchers.IO) {
                        vault.put(provider, candidate)
                        check(vault.read(provider).key == candidate.key)
                    }
                } catch (_: Exception) {
                    throw ProviderFailure("Verified, but could not save. Check free space and device security.")
                }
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
            invalidateBrowseCache()
            prefs.edit().remove(provider.name).apply()
        }
    }

    suspend fun ratingsForShow(show: Int): SeriesRatings {
        val provider = Provider.SERIESGRAPH
        check(enabled(provider))
        val now = SystemClock.elapsedRealtime()
        graphs.entries.removeAll { it.value.first <= now }
        graphs[show]?.let { return it.second }
        val generation = revision
        val result = withContext(Dispatchers.IO) {
            parseSeriesRatings(ProviderApi.seriesGraph(credential(provider), show), show)
        }
        if (generation == revision && enabled(provider)) {
            if (graphs.size >= 24) graphs.remove(graphs.keys.first())
            graphs[show] = (now + 3600000L) to result
        }
        return result
    }

    suspend fun season(provider: Provider, series: Int, number: Int) = withContext(Dispatchers.IO) {
        // An expanded season and its ratings grid can request the same metadata together.
        seasonLocks[(series + number + provider.ordinal) and 15].withLock {
            seasons.load(provider, series, number) {
                val key = credential(provider)
                when (provider) {
                    Provider.TMDB -> tmdbSeason(ProviderApi.tmdb(key, "tv/$series/season/$number"), number)
                    Provider.TVDB -> ProviderApi.tvSeason(key, series, number) { ensureActive() }
                    else -> error("Unsupported episode provider")
                }
            }
        }
    }

    fun cachedDetails(provider: Provider, title: Title, market: String, language: String): Enrichment? {
        val cached = cache[provider to "${title.id}-$market-$language"] ?: return null
        return cached.second.takeIf { SystemClock.elapsedRealtime() < cached.first }
    }

    suspend fun details(provider: Provider, title: Title, market: String, language: String = "en-US"): Enrichment {
        val key = provider to "${title.id}-$market-$language"
        cachedDetails(provider, title, market, language)?.let { return it }
        val result = withContext(Dispatchers.IO) {
            ProviderApi.load(provider, credential(provider), title, market, language)
        }
        if (cache.size >= 48) cache.remove(cache.keys.first())
        cache[key] = (SystemClock.elapsedRealtime() + 60 * 60 * 1000L) to result
        return result
    }
}

internal fun providerHint(error: Exception) = when (error) {
    is ProviderFailure -> error.hint
    is java.io.IOException -> networkHint(error)
    else -> "Unexpected response from this service. Please retry."
}

internal class LiveDetails {
    val data = mutableStateMapOf<Provider, Enrichment>()
    val errors = mutableStateMapOf<Provider, String>()
    var retry by mutableIntStateOf(0)
}

@Composable
internal fun rememberEnrichment(title: Title, market: String, language: String = "en-US"): LiveDetails {
    val connections = LocalConnections.current
    // Restore the full scroll range before the first measure on return from a related title.
    // Waiting even one frame can clamp a saved offset to the shorter loading layout.
    val live = remember(title.id, market, language, connections.revision, connections.releaseCache.revision) {
        LiveDetails().apply {
            for (provider in Provider.entries) {
                if (connections.enabled(provider)) {
                    connections.cachedDetails(provider, title, market, language)?.let { data[provider] = it }
                }
            }
        }
    }
    val resolved = live.data[Provider.TMDB]?.title ?: title
    Provider.entries.forEach { provider ->
        if (provider != Provider.SERIESGRAPH && connections.enabled(provider) &&
            (provider == Provider.TMDB || resolved.facts.imdb != null) &&
            (provider != Provider.TVDB || (resolved.series &&
                (resolved.facts.tvdbId == null || resolved.overview.isBlank())))) {
            key(provider) {
                val target = if (provider == Provider.TMDB) title else resolved
                LaunchedEffect(live, live.retry, target.facts.imdb) {
                    live.errors.remove(provider)
                    try {
                        live.data[provider] = connections.details(provider, target, market, language)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        live.errors[provider] = providerHint(error)
                    }
                }
            }
        }
    }
    return live
}
