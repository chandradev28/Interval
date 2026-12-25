package com.chandradev.interval

// Static catalog data until the metadata providers are connected.
data class TitleFacts(
    val imdb: String?,
    val date: String,
    val runtime: String?,
    val score: String?,
    val tagline: String,
    val studio: String? = null,
    val seasons: List<Int> = emptyList(),
    val ongoing: Boolean = false,
    val episodeNames: List<String> = emptyList(),
    val backdropOverride: String? = null,
    val tvdbId: Int? = null,
    val anime: Boolean = false
) {
    val logo get() = imdb?.let { "https://images.metahub.space/logo/medium/$it/img" }
    val backdrop get() = backdropOverride ?: imdb?.let { "https://images.metahub.space/background/medium/$it/img" }
    val episodes = seasons.flatMapIndexed { season, count ->
        (1..count).map { episode -> "S${season + 1}E$episode" }
    }.toSet()
}

private val factsById = mapOf(
    "movie-969681" to TitleFacts("tt22084616", "Jul 31, 2026", "2h 25m", "4.2",
        "A brand new day starts now.", "Columbia Pictures · Marvel Studios",
        backdropOverride = "https://static.boxofficeturkiye.com/movie/backdrop/full/60/2017660-80396935.jpg"),
    "tv-224372" to TitleFacts("tt27497448", "Jan 19, 2026", "33m", "4.2",
        "A tall tale that became legend.", "HBO", listOf(6), ongoing = true,
        episodeNames = listOf("The Hedge Knight", "Hard Salt Beef", "The Squire", "Seven",
            "In the Name of the Mother", "The Morrow")),
    "mv-176735" to TitleFacts("tt21357150", "Dec 18, 2026", "2h 32m", null,
        "One world is no longer enough.", "Marvel Studios"),
    "mv-224797" to TitleFacts("tt38840418", "Dec 4, 2026", "2h 52m", "4.5",
        "A life told in dance.", "Maddock Films"),
    "mv-176276" to TitleFacts("tt27988879", "Nov 8, 2026", "3h 13m", null,
        "An exile that shaped an epic."),
    "mv-178178" to TitleFacts("tt0248126", "Dec 14, 2001", "3h 29m", "3.8",
        "A family divided by love.", "Dharma Productions"),
    "mv-201390" to TitleFacts("tt27610832", "Dec 4, 2026", "2h 32m", null,
        "May war rest in peace."),
    "mv-201788" to TitleFacts("tt37539573", "Nov 27, 2026", "2h 22m", "4.1",
        "An ordinary man with an extraordinary secret."),
    "mv-207332" to TitleFacts("tt31378509", "Dec 18, 2026", "2h 31m", null,
        "Every prophecy has a price.", "Legendary Pictures"),
    "mv-203156" to TitleFacts("tt32432428", "Dec 4, 2026", "1h 50m", "3.1",
        "Another long night for Santa."),
    "mv-226810" to TitleFacts("tt10794054", "2026", "1h 54m", null,
        "How far would you go to get home?"),
    "mv-242642" to TitleFacts(null, "2026", null, null,
        "Every stage has a story."),
    "movie-693134" to TitleFacts("tt15239678", "Mar 1, 2024", "2h 47m", "4.2",
        "Long live the fighters.", "Legendary Pictures"),
    "tv-1399" to TitleFacts("tt0944947", "Apr 17, 2011", "57m", "4.6",
        "Winter is coming.", "HBO", listOf(10, 10, 10, 10, 10, 10, 7, 6)),
    "movie-157336" to TitleFacts("tt0816692", "Nov 7, 2014", "2h 49m", "4.4",
        "Mankind was born on Earth. It was never meant to die here.", "Paramount Pictures"),
    "tv-1396" to TitleFacts("tt0903747", "Jan 20, 2008", "49m", "4.8",
        "Change the chemistry.", "AMC", listOf(7, 13, 13, 13, 16)),
    "movie-155" to TitleFacts("tt0468569", "Jul 18, 2008", "2h 32m", "4.6",
        "Why so serious?", "Warner Bros. Pictures"),
    "tv-66732" to TitleFacts("tt4574334", "Jul 15, 2016", "65m", "4.3",
        "One summer can change everything.", "Netflix", listOf(8, 9, 8, 9, 8))
)

internal val Title.facts: TitleFacts get() = metadata ?: factsById.getValue(id)
