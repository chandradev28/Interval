package com.chandradev.interval

data class Title(
    val id: String, val name: String, val year: Int, val series: Boolean,
    val genre: String, val poster: String, val overview: String,
    val listing: Listing? = null,
    val tmdbId: Int? = null, val metadata: TitleFacts? = null
)

// Release metadata for the sample catalog.
data class Listing(
    val certificate: String, val languages: List<String>,
    val upcoming: Boolean = false
)

val Title.posterUrl: String
    get() = when {
        poster.isBlank() -> ""
        poster.startsWith("https://") -> poster
        listing == null -> "https://image.tmdb.org/t/p/w500/$poster.jpg"
        else -> "https://cdn.district.in/movies-assets/images/cinema/$poster"
    }

private val hindi = listOf("Hindi")
private val english = listOf("English")
private val dubbed = listOf("English", "Hindi")

private val releases = listOf(
    Title("mv-176735", "Avengers: Doomsday", 2026, false, "Action",
        "avenger-%20(1)-3e6ab470-d6ae-11f1-9d08-63dbb7fa7e8c.jpg",
        "Heroes from across the multiverse come together to face Doctor Doom.",
        Listing("UA13+", dubbed, upcoming = true)),
    Title("mv-224797", "Eetha", 2026, false, "Drama",
        "eetha-8a5e70b0-e7e8-11f1-b756-af9d8eac9fe6.jpg",
        "A young performer's love of Lavani takes her from a small village to the stage.",
        Listing("UA16+", hindi)),
    Title("mv-176276", "Ramayana", 2026, false, "Adventure",
        "ramyana%20(1)%20(1)-795b1200-d45b-11f1-bcfc-6d9ff8f3eae0.jpg",
        "A prince goes into exile with his wife and brother in this retelling of the Indian epic.",
        Listing("U", hindi)),
    Title("mv-178178", "Kabhi Khushi Kabhie Gham", 2001, false, "Drama",
        "kabhi--khusi-kaabhie-gham-451dd100-f2f4-11f1-9b6c-c7e2e5fe05cf.jpg",
        "A younger brother travels to London to reunite a family divided by an old disagreement.",
        Listing("U", hindi)),
    Title("mv-201390", "Maatrubhumi: May War Rest in Peace", 2026, false, "Drama",
        "maatrubhumi-4351bfe0-e317-11f1-8f5c-63061ed68a3c.png",
        "A soldier's family and his fellow troops face the personal cost of a border conflict.",
        Listing("UA16+", hindi)),
    Title("mv-201788", "Gunmaaster G9", 2026, false, "Action",
        "gum-master-G9-1287a910-df34-11f1-a060-bd63b5e9a502.jpg",
        "A dairy farmer is pulled into a dangerous conspiracy that puts his family at risk.",
        Listing("A", hindi)),
    Title("mv-207332", "Dune: Part Three", 2026, false, "Sci-Fi",
        "poster-vertical%20(21)-23da5a10-f54f-11f1-86c6-7d86ab8253b4.jpg",
        "Paul Atreides faces the consequences of his rise to power on Arrakis.",
        Listing("UA16+", dubbed, upcoming = true)),
    Title("mv-203156", "Violent Night 2", 2026, false, "Action",
        "_Poster-00bd4d20-909c-11f1-9ee4-17362d63e72d.jpg",
        "Santa finds himself in trouble again on his Christmas rounds.",
        Listing("A", english)),
    Title("mv-226810", "The Weight", 2026, false, "Thriller",
        "poster-vertical%20(13)-07c4da00-f3a9-11f1-900f-2f5458ec117e.jpg",
        "A father takes on a risky job during the Depression to find his way back to his daughter.",
        Listing("UA16+", english)),
    Title("mv-242642", "Desi Kalakaar", 2026, false, "Comedy",
        "desi--kalakar--4e4f2cb0-f39e-11f1-900f-2f5458ec117e.jpg",
        "A Garhwali comedy about performers chasing a place in the spotlight.",
        Listing("UA", listOf("Garhwali"))),
    Title("movie-969681", "Spider-Man: Brand New Day", 2026, false, "Adventure",
        "https://images.metahub.space/poster/medium/tt22084616/img",
        "No one remembers Peter Parker. Four years after he gave up his old life to save his friends, Peter spends his days protecting New York. When his powers begin to change, he has to decide who he can trust with his secret.",
        Listing("UA13+", dubbed))
)

val catalog = releases + listOf(
    Title("tv-224372", "A Knight of the Seven Kingdoms", 2026, true, "Action & Adventure",
        "https://images.metahub.space/poster/medium/tt27497448/img",
        "A century before Game of Thrones, a hedge knight named Dunk sets out for a tournament at Ashford. A boy calling himself Egg offers to be his squire. Neither expects to find himself caught in a quarrel between Targaryen princes."),
    Title("movie-693134", "Dune: Part Two", 2024, false, "Sci-Fi",
        "1pdfLvkbY9ohJlCjQH2CZjjYVvJ",
        "On Arrakis, Paul finds a home among the Fremen as a prophecy threatens to take his future out of his hands."),
    Title("tv-1399", "Game of Thrones", 2011, true, "Fantasy",
        "7WUHnWGx5OO145IRxPDUkQSh4C7",
        "Rival houses fight for the Iron Throne while an ancient threat stirs beyond the Wall."),
    Title("movie-157336", "Interstellar", 2014, false, "Sci-Fi",
        "gEU2QniE6E77NI6lCU6MxlNBvIx",
        "A pilot leaves his children on a failing Earth to look for a new home on the far side of a wormhole."),
    Title("tv-1396", "Breaking Bad", 2008, true, "Crime",
        "ggFHVNu6YYI5L9pCfOacjizRGt",
        "A chemistry teacher facing a life-changing diagnosis teams up with a former student and enters the drug trade."),
    Title("movie-155", "The Dark Knight", 2008, false, "Crime",
        "qJ2tW6WMUDux911r6m7haRef0WH",
        "As Gotham begins to believe in its new district attorney, the Joker puts the city's loyalties to the test."),
    Title("tv-66732", "Stranger Things", 2016, true, "Mystery",
        "uKvVjHNqB5VmOrdxqAt2F7J78ED",
        "A boy vanishes in a small Indiana town. His friends meet a girl who may know how to bring him back.")
)

enum class Shelf(val label: String) { All("All"), Movies("Movies"), Shows("TV Shows") }

fun selectTitles(shelf: Shelf, query: String, library: Set<String>?) = catalog.filter {
    (library == null || it.id in library) &&
        it.name.replace("-", "").contains(query.trim().replace("-", ""), ignoreCase = true) &&
        (shelf == Shelf.All || it.series == (shelf == Shelf.Shows))
}

fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

fun movieListings(upcoming: Boolean, languages: Set<String>, newOnly: Boolean): List<Title> =
    catalog.filter { title ->
        val info = title.listing
        !title.series &&
            (!upcoming || info?.upcoming == true) &&
            (!newOnly || (title.year == 2026 && info?.upcoming != true)) &&
            (languages.isEmpty() || (info?.languages ?: english).any { it in languages })
    }

internal enum class SearchTab(val label: String) {
    All("All"), Shows("Shows"), Movies("Movies"), Upcoming("Upcoming"),
    Watchlist("Watchlist"), Favorites("Favorites"), Watched("Watched")
}

internal fun searchTitles(
    tab: SearchTab, query: String, saved: Set<String>, favorites: Set<String>, watched: Set<String>
): List<Title> {
    val scope = when (tab) {
        SearchTab.Watchlist -> saved
        SearchTab.Watched -> watched
        SearchTab.Favorites -> favorites
        else -> null
    }
    val shelf = when (tab) {
        SearchTab.Shows -> Shelf.Shows
        SearchTab.Movies, SearchTab.Upcoming -> Shelf.Movies
        else -> Shelf.All
    }
    return selectTitles(shelf, query, scope).filter {
        tab != SearchTab.Upcoming || it.listing?.upcoming == true
    }
}

// Sample city selections until regional discovery feeds are connected.
internal fun cityPicks(titles: List<Title>, city: String): List<Title> {
    val ids = when (city) {
        "Mumbai" -> listOf("mv-224797", "mv-201788", "mv-178178", "tv-1396")
        "Bengaluru" -> listOf("movie-969681", "mv-207332", "tv-224372", "movie-157336")
        else -> listOf("mv-176735", "mv-224797", "mv-176276", "mv-201390")
    }
    return titles.sortedBy { ids.indexOf(it.id).takeIf { index -> index >= 0 } ?: ids.size }
}
