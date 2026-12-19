package com.chandradev.interval

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.GZIPInputStream

// The country view is a fast set of entry points. A-Z and search use the full
// daily index, including companies that have no country or logo assigned.
internal val networkGroups = linkedMapOf(
    "Global Streamers" to linkedMapOf(2552 to "Apple TV", 2739 to "Disney+", 3186 to "HBO Max", 213 to "Netflix",
        1024 to "Prime Video"),
    "Other Streamers" to linkedMapOf(1112 to "Crunchyroll", 453 to "Hulu", 4330 to "Paramount+", 3353 to "Peacock",
        247 to "YouTube"),
    "United Kingdom" to linkedMapOf(99 to "5", 4 to "BBC One", 332 to "BBC Two", 3 to "BBC Three",
        26 to "Channel 4", 9 to "ITV1", 149 to "ITV2", 261 to "ITV4",
        1063 to "Sky Atlantic", 214 to "Sky One"),
    "Argentina" to linkedMapOf(368 to "eltrece", 96 to "Telefe"),
    "Australia" to linkedMapOf(38 to "10", 2854 to "ABC Kids", 18 to "ABC TV", 66 to "Nine Network",
        118 to "Seven Network"),
    "Brazil" to linkedMapOf(128 to "SBT", 60 to "TV Globo"),
    "Canada" to linkedMapOf(23 to "CBC Television", 92 to "Citytv", 110 to "CTV", 83 to "Teletoon"),
    "China" to linkedMapOf(1605 to "bilibili", 11 to "CCTV", 1330 to "iQiyi", 2007 to "Tencent Video",
        1419 to "Youku"),
    "Denmark" to linkedMapOf(391 to "DR1"),
    "Finland" to linkedMapOf(630 to "Yle TV1"),
    "France" to linkedMapOf(662 to "ARTE", 285 to "Canal+", 361 to "France 2", 290 to "TF1"),
    "Germany" to linkedMapOf(308 to "Das Erste", 334 to "ProSieben", 207 to "RTL", 31 to "ZDF"),
    "India" to linkedMapOf(524 to "Colors", 8036 to "JioHotstar", 2964 to "MX Player", 676 to "Sony Entertainment Television",
        159 to "StarPlus", 817 to "Sun TV", 526 to "Zee TV", 2590 to "ZEE5"),
    "Italy" to linkedMapOf(537 to "Canale 5", 533 to "Rai 1"),
    "Japan" to linkedMapOf(1 to "Fuji TV", 94 to "MBS", 469 to "NHK G", 57 to "Nippon TV",
        103 to "tv asahi", 98 to "TV Tokyo", 614 to "TOKYO MX"),
    "Mexico" to linkedMapOf(487 to "Las Estrellas", 9310 to "Televisa"),
    "Netherlands" to linkedMapOf(1433 to "NPO 1"),
    "Norway" to linkedMapOf(379 to "NRK1"),
    "Poland" to linkedMapOf(483 to "TVP1"),
    "Russia" to linkedMapOf(496 to "Channel One", 412 to "Russia-1"),
    "South Africa" to linkedMapOf(2438 to "SABC 1"),
    "South Korea" to linkedMapOf(885 to "JTBC", 342 to "KBS2", 97 to "MBC", 627 to "OCN",
        156 to "SBS", 504 to "TVN"),
    "Spain" to linkedMapOf(400 to "Antena 3", 443 to "La 1", 53 to "Telecinco"),
    "Sweden" to linkedMapOf(356 to "SVT1"),
    "Turkey" to linkedMapOf(439 to "Kanal D", 750 to "Show TV", 869 to "TRT 1"),
    "United States" to linkedMapOf(2 to "ABC", 80 to "Adult Swim", 174 to "AMC", 56 to "Cartoon Network",
        16 to "CBS", 64 to "Discovery", 54 to "Disney Channel", 19 to "FOX",
        88 to "FX", 49 to "HBO", 65 to "History", 33 to "MTV",
        43 to "National Geographic", 6 to "NBC", 13 to "Nickelodeon", 67 to "Showtime",
        318 to "STARZ", 77 to "Syfy", 71 to "The CW", 21 to "The WB",
        30 to "USA Network")
)

internal val studioGroups = linkedMapOf(
    "United Kingdom" to listOf(297, 82996, 288, 80893, 443, 6196, 284, 2650, 7576, 6705, 437, 24546, 5100, 221513),
    "Australia" to listOf(8089, 79),
    "Brazil" to listOf(13969, 345),
    "Canada" to listOf(13240, 256670, 1023),
    "China" to listOf(30148, 2270, 3393),
    "Denmark" to listOf(76),
    "France" to listOf(104, 6896, 9, 7981, 694),
    "Germany" to listOf(1704, 47, 264),
    "India" to listOf(2140, 3750, 19146, 2934, 111627, 115477, 35124, 66728, 2343, 7294, 22486, 7135, 1569, 86347),
    "Italy" to listOf(1042, 6246, 155990),
    "Japan" to listOf(2849, 5438, 3464, 21444, 529, 2918, 10342, 5542, 882, 5887, 31058),
    "Russia" to listOf(344),
    "South Korea" to listOf(7036, 7819, 3491, 86418),
    "Spain" to listOf(281730, 49, 3631),
    "United States" to listOf(127928, 41077, 210099, 20580, 56, 23242, 3172, 9383, 1081, 5, 184898, 521, 7,
        10146, 3268, 6704, 923, 1632, 1, 420, 21, 178464, 12, 4, 3, 127929, 34, 33, 6125, 2, 174, 1957)
)

internal class DirectoryIndex(private val cache: File) {
    private val lock = Mutex()
    private val checked = mutableMapOf<String, LocalDate>()

    // One local, paged index per directory. No API token goes to the export host.
    suspend fun page(kind: Directory, letter: String, search: String, offset: Int): List<BrowseOption> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val name = if (kind == Directory.Network) "tv_network" else "production_company"
                val file = File(cache, "browse-$name.db")
                SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                    val yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1)
                    if (db.version == 0 || checked[name] != yesterday) {
                        if (db.version < yesterday.toEpochDay().toInt()) {
                            try {
                                // Finish one atomic refresh even if the search text changes while indexing.
                                withContext(NonCancellable) { populate(db, name, yesterday) }
                            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (db.version == 0) throw e }
                        }
                        checked[name] = yesterday
                        currentCoroutineContext().ensureActive()
                    }
                    val value = search.trim().lowercase(Locale.ROOT)
                    val where = when {
                        value.isNotEmpty() -> "instr(folded, ?) > 0"
                        letter == "#" -> "folded NOT GLOB '[a-z]*'"
                        else -> "folded GLOB ?"
                    }
                    val args = when {
                        value.isNotEmpty() -> arrayOf(value)
                        letter == "#" -> emptyArray<String>()
                        else -> arrayOf(letter.lowercase(Locale.ROOT) + "*")
                    }
                    db.rawQuery("SELECT id,name FROM brands WHERE $where ORDER BY folded,id LIMIT 60 OFFSET $offset", args)
                        .use { rows ->
                            buildList {
                                while (rows.moveToNext()) add(BrowseOption(rows.getInt(0), rows.getString(1)))
                            }
                        }
                }
            }
        }

    private suspend fun populate(db: SQLiteDatabase, name: String, day: LocalDate) {
        val stamp = day.format(DateTimeFormatter.ofPattern("MM_dd_yyyy", Locale.US))
        val url = URL("https://files.tmdb.org/p/exports/${name}_ids_$stamp.json.gz")
        val connection = url.openConnection().apply {
            connectTimeout = 12000
            readTimeout = 30000
            setRequestProperty("Accept-Encoding", "identity")
        }
        GZIPInputStream(connection.getInputStream().buffered()).bufferedReader().use { input ->
            db.beginTransaction()
            try {
                db.execSQL("DROP TABLE IF EXISTS brands")
                db.execSQL("CREATE TABLE brands(id INTEGER PRIMARY KEY,name TEXT,folded TEXT)")
                db.compileStatement("INSERT OR REPLACE INTO brands VALUES(?,?,?)").use { insert ->
                    var count = 0
                    while (true) {
                        val row = JSONObject(input.readLine() ?: break)
                        val label = row.text("name")?.trim() ?: continue
                        if (count++ % 256 == 0) currentCoroutineContext().ensureActive()
                        insert.bindLong(1, row.getLong("id"))
                        insert.bindString(2, label)
                        insert.bindString(3, label.lowercase(Locale.ROOT))
                        insert.executeInsert()
                    }
                    check(count > 0)
                }
                db.execSQL("CREATE INDEX by_name ON brands(folded)")
                db.version = day.toEpochDay().toInt()
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }
}
