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
    "Global Streamers" to listOf(2552, 1112, 2739, 3186, 453, 213, 4330, 3353, 1024, 247),
    "United Kingdom" to listOf(99, 4, 332, 3, 26, 9, 149, 261, 1063, 214),
    "Argentina" to listOf(368, 96),
    "Australia" to listOf(38, 2854, 18, 66, 118),
    "Brazil" to listOf(128, 60),
    "Canada" to listOf(23, 92, 110, 83),
    "China" to listOf(1605, 11, 1330, 2007, 1419),
    "Denmark" to listOf(391),
    "Finland" to listOf(630),
    "France" to listOf(662, 285, 361, 290),
    "Germany" to listOf(308, 334, 207, 31),
    "India" to listOf(524, 8036, 2964, 676, 159, 817, 526, 2590),
    "Italy" to listOf(537, 533),
    "Japan" to listOf(1, 94, 469, 57, 103, 98, 614),
    "Mexico" to listOf(487, 9310),
    "Netherlands" to listOf(1433),
    "Norway" to listOf(379),
    "Poland" to listOf(483),
    "Russia" to listOf(496, 412),
    "South Africa" to listOf(2438),
    "South Korea" to listOf(885, 342, 97, 627, 156, 504),
    "Spain" to listOf(400, 443, 53),
    "Sweden" to listOf(356),
    "Turkey" to listOf(439, 750, 869),
    "United States" to listOf(2, 80, 174, 56, 16, 64, 54, 19, 88, 49, 65, 33, 43, 6, 13, 67, 318, 77, 71, 21, 30)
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
