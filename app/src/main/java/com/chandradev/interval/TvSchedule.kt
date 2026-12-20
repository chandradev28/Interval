package com.chandradev.interval

import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

internal fun guideWeek(today: LocalDate, monday: Boolean): List<LocalDate> {
    val sunday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    return ((if (monday) 1 else 0)..6).map { sunday.plusDays(it.toLong()) }
}

// A network is a broadcaster. A service is a regional catalog. The two ID spaces overlap.
internal data class GuideSource(val id: Int, val name: String, val logo: String?, val provider: Boolean, val country: String? = null) {
    fun path(day: LocalDate, market: String, timed: Boolean, page: Int): String {
        val margin = if (timed) 1L else 0L
        val filter = if (provider) "with_watch_providers=$id&watch_region=${country ?: market}" else "with_networks=$id"
        return "discover/tv?air_date.gte=${day.minusDays(margin)}&air_date.lte=${day.plusDays(margin)}" +
            "&include_adult=false&$filter&sort_by=popularity.desc&page=$page"
    }

    val brand: String get() = when (val key = name.lowercase().filter(Char::isLetterOrDigit)) {
        "amazonprimevideo" -> "primevideo"
        "appletvplus" -> "appletv"
        else -> key
    }
}

internal data class GuideGroup(val source: GuideSource, val episodes: List<Release>)
internal data class GuideDay(val groups: List<GuideGroup>, val empty: Int, val issue: Boolean)

internal fun groupGuideDay(day: LocalDate, sources: List<GuideSource>, shows: Map<GuideSource, Set<String>>,
    releases: Map<String, List<Release>>, failed: Set<GuideSource>, providerError: Boolean): GuideDay {
    var empty = 0
    val networks = sources.filterNot { it.provider }.associateBy { it.brand }
    val groups = sources.groupBy { if (it.provider) networks[it.brand] ?: it else it }.mapNotNull { (source, matches) ->
        val ids = matches.flatMap { shows[it].orEmpty() }.distinct()
        val rows = ids.flatMap { releases[it].orEmpty() }
            .filter { it.day == day && it.episode != null }
            .distinctBy { Triple(it.title.id, it.season, it.episode) }
            .sortedWith(compareBy<Release> { it.airtime?.toInstant() ?: Instant.MAX }
                .thenBy { it.title.name }.thenBy { it.season }.thenBy { it.episode })
        if (rows.isEmpty()) {
            if (matches.none { it in failed } && ids.all { it in releases }) empty++
            null
        } else GuideGroup(source, rows)
    }
    return GuideDay(groups, empty, providerError || failed.isNotEmpty() || shows.values.any { ids ->
        ids.any { it !in releases }
    })
}

private suspend fun <T> tryGuideRequest(request: suspend () -> T): T? = try {
    request()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

// Each instance is scoped to one week, region and set of favorites. Fetch only the
// selected day and share season lookups when a show airs on several days or services.
internal class GuideSchedule(
    private val networks: List<BrowseOption>,
    private val providers: List<Int>,
    private val market: String,
    private val timed: Boolean,
    private val query: suspend (String) -> JSONObject,
    private val additional: Map<String, List<Int>> = emptyMap(),
    private val episodes: suspend (Title) -> List<Release>
) {
    private val releases = mutableMapOf<String, List<Release>>()
    private val days = mutableMapOf<LocalDate, GuideDay>()
    private var services: List<Service>? = null
    private val selections = (additional + (market to providers)).filterValues { it.isNotEmpty() }

    suspend fun load(day: LocalDate, publish: (GuideDay) -> Unit): GuideDay = coroutineScope {
        days[day]?.let { return@coroutineScope it }
        if (services == null) {
            services = selections.flatMap { (code, selected) ->
                tryGuideRequest {
                    query("watch/providers/tv?watch_region=$code&language=en-US").rows("results")
                        .mapNotNull { it.service() }.filter { it.id in selected }.distinctBy { it.id }
                        .map { it.copy(market = code) }
                }.orEmpty()
            }
        }
        val providerError = services.orEmpty().size != selections.values.sumOf { it.size }
        val sources = networks.map { GuideSource(it.id, it.label.ifBlank { "Network #${it.id}" }, it.image, false) } +
            services.orEmpty().map {
                val name = if (selections.size > 1) "${it.name} · ${it.market}" else it.name
                GuideSource(it.id, name, it.logo, true, it.market)
            }
        if (providerError) services = null
        val failed = mutableSetOf<GuideSource>()
        val shows = mutableMapOf<GuideSource, Set<String>>()
        val titles = linkedMapOf<String, Title>()
        fun snapshot() = groupGuideDay(day, sources, shows, releases, failed, providerError)
        for (batch in sources.chunked(3)) {
            // Collect each page privately. Merge on the caller in selection order.
            val batches = batch.map { source -> async {
                val found = linkedMapOf<String, Title>()
                var page = 1
                var complete = false
                while (page <= 500) {
                    val data = tryGuideRequest { query(source.path(day, market, timed, page)) } ?: break
                    if (data.optJSONArray("results") == null) break
                    for (row in data.rows("results")) {
                        val title = row.asTitle(true) ?: continue
                        found[title.id] = title
                    }
                    if (page >= data.optInt("total_pages", 1)) {
                        complete = true
                        break
                    }
                    page++
                }
                Triple(source, found, complete)
            } }.awaitAll()
            for ((source, found, complete) in batches) {
                if (!complete) failed.add(source)
                shows[source] = found.keys.toSet()
                titles.putAll(found)
            }
        }
        for (batch in titles.values.filter { it.id !in releases }.chunked(3)) {
            val rows = batch.map { title -> async {
                title.id to tryGuideRequest { episodes(title) }
            } }.awaitAll()
            for ((id, events) in rows) if (events != null) releases[id] = events
            publish(snapshot())
        }
        snapshot().also { if (!it.issue) days[day] = it }
    }
}
