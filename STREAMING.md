# Streaming discovery in Interval

The [JustWatch overview](https://www.justwatch.com/) and [India catalog](https://www.justwatch.com/in) organize discovery around two decisions. What fits tonight, and which of my services has it? Interval keeps personal watch history next to those choices.

## Browse and search

| Observed pattern | Interval implementation |
| --- | --- |
| [India catalog](https://www.justwatch.com/in) combines provider selection with filters. | A horizontal provider selector shares choices between Movies and TV Shows. Combine it with price category, original language, genre, score and year. Reset clears those filters. |
| The [new arrivals](https://www.justwatch.com/in/new) and [upcoming](https://www.justwatch.com/in/upcoming) pages organize changes by date. | This week uses Monday through Sunday. New releases covers the last 30 days. Upcoming covers the next 120 days. These use movie release and show premiere dates. A streaming service may add an older title much later. |
| JustWatch gives popular titles a prominent position and connects multiple services through a common search. | Popular and Top rated use TMDB data. Combined search covers movies and series. Watchlist, Watched and Favorites search local records. |
| The [movie view](https://www.justwatch.com/in/movie/dune-part-two) distinguishes subscriptions, free offers and transactions. | Where to watch groups subscription, free, advertising, rental and purchase providers. Tapping an offer opens TMDB's watch page for India. The panel identifies JustWatch as the availability source. |
| The [series view](https://www.justwatch.com/in/tv-show/breaking-bad) adds season and episode navigation. | Episodes displays names and dates for the chosen season. The tracker keeps season and episode numbers stable, excludes specials from totals, and shows the next air date when supplied. |

## Interaction and data choices

The reference image guides the poster transition, artwork behind translucent controls, centered title logo, personal stars, tracking buttons and floating dock. Interval uses the same rounded surfaces, highlights and tints in filters, library menus, profile, dialogs and provider settings. Video controls stay inside the YouTube player. The poster is retained when there is no valid trailer.

All current locations are in India. [TMDB watch providers](https://developer.themoviedb.org/reference/movie-watch-providers) supply country-level availability through JustWatch. A missing offer means nothing was listed for that title and country. Prices, 4K and subtitle flags, direct playback links, paid promotions, exact dates of new service additions and JustWatch's own chart positions are not supplied by this integration.

Use [TMDB application authentication](https://developer.themoviedb.org/docs/authentication-application) and [key validation](https://developer.themoviedb.org/reference/authentication-validate-key). The client retries transport failures on TMDB's alternate host. HTTP authentication failures surface in the provider card. The app never sends provider credentials to the [YouTube player](https://developers.google.com/youtube/iframe_api_reference).

TMDB scores are displayed out of five on the detail screen. The five selectable stars record the viewer's own rating. MDBList adds individual sources where available. Reviews are up to ten entries from TMDB, in the order returned. An IMDb link opens external reviews for titles with a matching identifier.

## Checks for the next authorized APK

1. Test a v3 key and a bearer token. Verify that an invalid replacement leaves a working key intact. Capture the settings screen and check that no credential appears.
2. Pick a service, change tabs, then restart. Check that the selection persists. Search for a title outside the offline selections, bookmark it, then confirm that its library card survives restart.
3. Compare an Indian movie and a series across cast, trailers, provider categories and metadata. Try a title without offers and a trailer with embedding restricted.
4. Scroll the video away, close the title and background the app. Confirm playback stops in each case. Repeat with autoplay disabled.
5. Mark episodes watched, open a related title and return. Verify ratings and history still belong to the correct title.
