# Interval

An Android movie and TV tracker built with Kotlin, Jetpack Compose and Coil.

Tap a poster for full-screen details. Hold a card to lift it, drag it across the screen, and release to spring back. The flame saves a title to the watchlist. The heart on the details page adds it to Favorites. Both lists, ratings, watched dates and episode progress are stored on this device.

Search for **Spider-Man** or **A Knight of the Seven Kingdoms** to see the two layouts. Tap a star to rate a title or open the three-dot menu to clear the rating. For shows, switch to Episodes to track individual episodes. Completing every episode marks the series watched. The profile menu opens TV shows and saved lists.

Movies and Upcoming use a sample catalog with illustrative offers, audience scores, taglines and hype counts. The location picker changes the theatre search in Maps. It doesn't request GPS access or change the sample catalog. Live metadata, ratings from external services and account sync are future work.

## Build

Use JDK 17 and Android SDK 35. Set ANDROID_HOME or use Android Studio to configure the SDK.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, run `gradlew.bat testDebugUnitTest assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the tests and publishes **Interval-debug** as a workflow artifact. Extract the ZIP to install the debug APK. Debug signing keys can differ between builds.

## Credits

Posters and title art load over the network from [District](https://www.district.in/movies), [MetaHub](https://images.metahub.space/), [Box Office Türkiye](https://boxofficeturkiye.com/film/orumcek-adam-yepyeni-bir-gun--2017660/box-office) and [TMDB](https://www.themoviedb.org/). This product uses the TMDB API but is not endorsed or certified by TMDB.

The dock uses [Haze](https://github.com/chrisbanes/haze) for background blur with a translucent fallback. The screen also uses a low-resolution copy of the artwork for ambient color.

[Outfit](https://github.com/Outfitio/Outfit-Fonts) is distributed under the [SIL Open Font License](app/src/main/assets/Outfit-OFL.txt).
