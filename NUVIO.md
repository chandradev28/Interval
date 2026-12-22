# Nuvio Mobile player
The player sources in app/src/main/java/com/nuvio/app/features/player are a modified Android port of [NuvioMobile](https://github.com/NuvioMedia/NuvioMobile/tree/6ae08514ce0bbc2cef23fd3263691d74188f4b57/composeApp/src/commonMain/kotlin/com/nuvio/app/features) by the Nuvio contributors, distributed under [GNU GPL v3](NUVIO-LICENSE.txt).
Interval combines the trailer surface, state and overlay with the full player gesture recognizers, layout, time and center controls. The Android host replaces multiplatform resources, platform bindings, slider and track selection. The Media3 configuration is adapted from PlayerEngine.android.kt at 2fa1c87ae. Keep the notices and provide corresponding source for distributed builds under the GPL.

The MPV fallback uses NuvioMobile's TextureView path from MpvSurfaceView.android.kt (6ae0851), adapted for the Android-only native bindings in mpv-android-lib 0.1.12. See the [binding project](https://github.com/abdallahmehiz/mpv-android-lib) for its license and native dependencies.

Interval also adapts the full Android YouTube extractor, request platform and letterbox detector from NuvioMobile 6ae0851 under the same license. Interval uses OkHttp DNS, shorter trailer timeouts and its own Media3 playback and fallback flow.
