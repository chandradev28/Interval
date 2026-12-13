package com.chandradev.interval

data class Title(
    val id: String, val name: String, val year: Int, val series: Boolean,
    val genre: String, val poster: String, val overview: String
)

val catalog = listOf(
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
        it.name.contains(query.trim(), ignoreCase = true) &&
        (shelf == Shelf.All || it.series == (shelf == Shelf.Shows))
}

fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id
