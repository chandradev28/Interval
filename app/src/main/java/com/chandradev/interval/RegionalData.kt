package com.chandradev.interval

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

internal val countries: Map<String, String> by lazy {
    Locale.getISOCountries().associateWith { Locale("", it).getDisplayCountry(Locale.ENGLISH) }
        .entries.sortedBy { it.value }.associate { it.toPair() }
}

internal fun deviceCountry() = Locale.getDefault().country.takeIf { it in countries } ?: "IN"

internal data class ReleasePolicy(val region: String, val fallback: String?)
internal data class FilmDates(val theatrical: LocalDate?, val digital: LocalDate?, val digitalCountry: String?) {
    fun events(film: Title) = buildList {
        theatrical?.let { add(Release(film, it, ReleaseKind.Movie, "")) }
        digital?.let { add(Release(film, it, ReleaseKind.Movie, "Digital release · $digitalCountry")) }
    }
}

internal data class ReleaseData(val worldwide: LocalDate?, val byCountry: Map<String, Map<Int, LocalDate>>) {
    fun dates(policy: ReleasePolicy): FilmDates {
        val local = byCountry[policy.region].orEmpty()
        val release = local[3] ?: local[2] ?: local[1] ?: worldwide
        val digitalMarket = if (local[4] != null) policy.region else policy.fallback
        val digital = digitalMarket?.let { byCountry[it]?.get(4) }
        return FilmDates(release, digital, digitalMarket.takeIf { digital != null })
    }
}

private fun String?.isoDay() = this?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

internal fun JSONObject.releaseData(): ReleaseData {
    val byCountry = optJSONObject("release_dates")?.rows("results").orEmpty().associate { region ->
        val dates = mutableMapOf<Int, LocalDate>()
        for (entry in region.rows("release_dates")) {
            val type = entry.optInt("type")
            val date = entry.text("release_date").isoDay() ?: continue
            if (date < (dates[type] ?: LocalDate.MAX)) dates[type] = date
        }
        region.optString("iso_3166_1") to dates
    }
    return ReleaseData(text("release_date").isoDay(), byCountry)
}

internal fun Title.regionalDate(day: LocalDate?): Title {
    if (series || day == null) return this
    return copy(year = day.year, metadata = facts.copy(date = displayDate(day.toString()) ?: facts.date))
}

internal class ReleaseCache(private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    // A manual refresh and Home can request the same movie at the same time.
    private val locks = Array(32) { Mutex() }
    private val records = mutableMapOf<Int, Pair<Long, ReleaseData>>()
    var revision by mutableIntStateOf(0)
        private set
    fun clear() {
        records.clear()
        revision++
    }
    suspend fun get(id: Int, request: suspend (String) -> JSONObject): ReleaseData = locks[id.mod(locks.size)].withLock {
        records[id]?.let { if (it.first > clock()) return@withLock it.second }
        val generation = revision
        val data = request("movie/$id?append_to_response=release_dates").releaseData()
        if (revision == generation) {
            if (records.size >= 512) records.remove(records.keys.first())
            records[id] = clock() + 21_600_000L to data
        }
        data
    }
}

internal suspend fun Connections.releaseInfo(film: Title, policy: ReleasePolicy): FilmDates {
    val data = film.tmdbId?.let { releaseCache.get(it, ::query) }
    return data?.dates(policy) ?: FilmDates(film.releaseDay(), null, null)
}

internal suspend fun Connections.loadFilmDates(films: List<Title>, policy: ReleasePolicy,
    update: (Map<String, FilmDates>) -> Unit): Int = coroutineScope {
    var failures = 0
    for (batch in films.chunked(3)) {
        val result = batch.map { film -> async {
            try { film.id to releaseInfo(film, policy) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        } }.awaitAll()
        failures += result.count { it == null }
        update(result.filterNotNull().toMap())
    }
    failures
}

internal fun Library.trackedFilms() = titles.filter { !it.series && it.tmdbId != null &&
    (it.id in saved || it.id in favorites || it.id in liked || it.id in watched) }
