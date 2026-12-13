# Interval

An Android movie and TV tracker built with Kotlin, Jetpack Compose and Coil.

Browse six sample titles, filter by format, search by title, and open a poster for details. Bookmarks and watched status are independent and saved on this device. Posters load from TMDB over the network. Catalog data is a fixture. Live metadata, ratings, episode tracking and account sync are future work.

## Build

Use JDK 17 and Android SDK 35. Set ANDROID_HOME or use Android Studio to configure the SDK.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, run `gradlew.bat testDebugUnitTest assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the tests and publishes **Interval-debug** as a workflow artifact. Extract the ZIP to install the debug APK. Debug signing keys can differ between builds.

## Credits

Poster artwork is served by TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.
