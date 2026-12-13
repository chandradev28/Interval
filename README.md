# Interval

An Android movie and TV tracker built with Kotlin, Jetpack Compose and Coil.

Tap a poster for details. Hold a card to lift it, drag it across the screen, and release to spring back. Tap the flame to save a title. The profile menu opens the watchlist, watched history, and TV shows. These lists are stored on the device.

Movies and Upcoming use a sample catalog with illustrative offers and hype counts. The location picker changes the theatre search in Maps. It doesn't request GPS access or change the sample catalog. Search includes both movies and shows. Live metadata, ratings, episode tracking and account sync are future work.

## Build

Use JDK 17 and Android SDK 35. Set ANDROID_HOME or use Android Studio to configure the SDK.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, run `gradlew.bat testDebugUnitTest assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the tests and publishes **Interval-debug** as a workflow artifact. Extract the ZIP to install the debug APK. Debug signing keys can differ between builds.

## Credits

Posters load over the network from [District](https://www.district.in/movies) and [TMDB](https://www.themoviedb.org/). This product uses the TMDB API but is not endorsed or certified by TMDB.

[Outfit](https://github.com/Outfitio/Outfit-Fonts) is distributed under the [SIL Open Font License](app/src/main/assets/Outfit-OFL.txt).
