# Interval

An Android movie and TV tracker built with Kotlin, Jetpack Compose and Coil.

Tap any poster to expand it into full-screen details. Hold a grid card to lift it, drag it across the screen, and release to spring back. The bookmark saves a title to the watchlist. The heart on the details page adds it to Favorites. Both lists, ratings, watched dates and episode progress are stored on this device.

Search under Movies for **Spider-Man** or under Shows for **A Knight of the Seven Kingdoms**. Tap Add to Library to bookmark a title. The arrow beside it opens watched status, star ratings and taste preferences. For shows, switch to Episodes to track individual episodes. Completing every episode marks the series watched.

Home shows your tracked movies and shows, upcoming releases and recent viewing. Use the gear to open settings. Tap the yellow binoculars to explore trending titles, theatrical releases, upcoming premieres and TV schedules. The magnifier above the binoculars opens Search. Library includes Calendar and Discover filters. Open Profile to connect TMDB and load the Home screen. See the [streaming guide notes](STREAMING.md) for the discovery and detail flows.

## Optional data sources

Open **Profile → Settings → API keys**. Expand a provider and select **Verify and save**. Each card lets you pause access, test a stored key, replace it after a successful check, or disconnect. Keys are encrypted using Android Keystore and stored outside device backups. No shared credentials are required to build the APK.

- TMDB accepts a v3 key or read access token. It powers live discovery, search, posters, cast, related titles, trailers, reviews, episodes, and Indian watch providers via JustWatch.
- MDBList adds ratings for the matching IMDb ID. Turning off audience scores also skips these requests.
- [Series Graph](https://seriesgraph.com/developers) supplies episode ratings. Missing scores fall back to TMDB. The chart averages rated regular episodes equally and excludes specials. Tap a cell to inspect the rating and votes, or share the visible chart page. Tap a thumbnail to toggle watched status and tap the episode title to read its synopsis.
- TheTVDB accepts a v4 key and an optional subscriber PIN. It fills in series information and episode names for existing season and episode numbers.

TMDB uses its authentication endpoint. The other services verify a known movie or series. Key entry is masked, and screenshots are allowed. Each service receives only its own credential. TMDB receives search queries and filters when enabled. Details are cached in memory for an hour, and tracked titles retain local metadata. Pausing a provider stops new requests to it. Uninstalling clears local credentials.

The title screen plays available YouTube trailers muted. Turn off **Autoplay muted trailers** in Profile to make playback opt-in. Reduce poster motion also disables autoplay. Embedded playback contacts YouTube and depends on network access, the device WebView and the video owner's settings.

## Build

Use JDK 17 and Android SDK 35. Set ANDROID_HOME or use Android Studio to configure the SDK.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, run `gradlew.bat testDebugUnitTest assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the tests and checks the APK signature and launcher. For builds from `android-starter` or `main`, download **Interval-Preview.apk** directly from the workflow artifacts. Open the downloaded file in the phone's Files app on Android 8 or newer. No ZIP extraction is needed. The install job downloads the same APK and checks that it installs and opens on Android 11.

**Keep the original Interval installed** if you need its data. Interval Preview uses a separate app ID (`com.chandradev.interval.preview`) and starts with an empty library. Later Preview APKs use the same signing key so they can update Preview in place. Local and pull request builds use Interval Dev.

The Preview workflow reads the debug keystore from the repository secret `INTERVAL_PREVIEW_KEYSTORE_B64` and checks the APK against its public certificate fingerprint. Preserve the same key for future Preview updates. The key is for testing only.

## Credits

Posters and title art load over the network from [District](https://www.district.in/movies), [MetaHub](https://images.metahub.space/), [Box Office Türkiye](https://boxofficeturkiye.com/film/orumcek-adam-yepyeni-bir-gun--2017660/box-office) and [TMDB](https://www.themoviedb.org/). This product uses the TMDB API but is not endorsed or certified by TMDB.

Title details use a low-resolution copy of the artwork for ambient color.

[Outfit](https://github.com/Outfitio/Outfit-Fonts) is distributed under the [SIL Open Font License](app/src/main/assets/Outfit-OFL.txt).
