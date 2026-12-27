# Nuvio Mobile player
The player sources in app/src/main/java/com/nuvio/app/features/player are a modified Android port of [NuvioMobile](https://github.com/NuvioMedia/NuvioMobile/tree/6ae08514ce0bbc2cef23fd3263691d74188f4b57/composeApp/src/commonMain/kotlin/com/nuvio/app/features) by the Nuvio contributors, distributed under [GNU GPL v3](NUVIO-LICENSE.txt).
Interval combines the trailer surface, state and overlay with the full player gesture recognizers, layout, time and center controls. The Android host replaces multiplatform resources, platform bindings, slider and track selection. The Media3 configuration is adapted from PlayerEngine.android.kt at 2fa1c87ae. Keep the notices and provide corresponding source for distributed builds under the GPL.

The MPV fallback uses NuvioMobile's TextureView path from MpvSurfaceView.android.kt (6ae0851), adapted for the Android-only native bindings in mpv-android-lib 0.1.12. See the [binding project](https://github.com/abdallahmehiz/mpv-android-lib) for its license and native dependencies.

The Android stream transport adapts [PlayerPlaybackNetworking.kt](https://github.com/NuvioMedia/NuvioMobile/blob/d1f88ea796741f3196017aa3026efc6de9c62970/composeApp/src/androidMain/kotlin/com/nuvio/app/features/player/PlayerPlaybackNetworking.kt) and MPV certificate setup from PlayerEngine.android.kt at the same revision. Interval verifies TLS certificates and uses Media3 for streams that require cookies or authorization so credentials stay on the original HTTPS origin.

PlayerOptions and ExternalPlayback adapt the engine selection rules and Android intent conventions from NuvioMobile's AutoPlaybackEngineResolver, ExternalPlayerPlatform.android and ExternalPlayerActivityContract at d1f88ea. Interval uses its own title metadata for anime detection. The external player controls which subtitles, resume points and playback results it supports.

Interval also adapts the full Android YouTube extractor, request platform and letterbox detector from NuvioMobile 6ae0851 under the same license. Interval uses OkHttp DNS, shorter trailer timeouts and its own Media3 playback and fallback flow.

The ASS/SSA overlay uses the unchanged [NuvioMobile libass AAR](https://github.com/NuvioMedia/NuvioMobile/blob/d1f88ea796741f3196017aa3026efc6de9c62970/composeApp/libs/nuvio-libass-release.aar) (Git blob a4bcd07b88fad4a10dd142b6c8f065534d37fe64). See [nuvio-libass source](https://github.com/NuvioMedia/nuvio-libass) and [attribution](app/libs/ATTRIBUTION.md). The existing MPV dependency supplies libc++_shared.

## Plugin providers

The Android plugin bridge adapts [NuvioMobile's full plugin runtime](https://github.com/NuvioMedia/NuvioMobile/tree/c6079736356ff3294dc3fb44216215f82eada23d/composeApp/src/fullCommonMain/kotlin/com/nuvio/app/features/plugins/runtime) and [Android bindings](https://github.com/NuvioMedia/NuvioMobile/tree/c6079736356ff3294dc3fb44216215f82eada23d/composeApp/src/androidFull/kotlin/com/nuvio/app/features/plugins) by the Nuvio contributors under [GPL v3](NUVIO-LICENSE.txt). Interval uses OkHttp, jsoup and its own local settings, source selection and stream parsing.

The unchanged [QuickJS Android library from NuvioMobile](https://github.com/NuvioMedia/NuvioMobile/blob/c6079736356ff3294dc3fb44216215f82eada23d/composeApp/libs/quickjs-kt-android-1.0.5-nuvio.aar) has Git blob ID `3d9346854c4c9f359339b3619f97dc6f20a952ed`. See [quickjs-kt](https://github.com/dokar3/quickjs-kt), its [Apache 2.0 license](app/libs/QuickJS-Kt-License.txt) and the [QuickJS license](app/libs/QuickJS-License.txt).

Install a trusted HTTPS repository or manifest URL in Settings → Content and Discovery → Plugins. Enable plugin providers globally to search. Interval fetches enabled scripts on demand, runs up to four providers at once and passes the TMDB ID, media type and optional season and episode to `getStreams`. Refresh the selected repository to reload its source list and invalidate cached scripts. A repository switch preserves individual source choices.

Scripts have network access to public HTTPS endpoints. They receive no Interval API keys or account credentials. Providers that require a private API key, custom script settings, local servers, unsupported DRM or torrent playback may not return playable streams.

## Fusion stream badges

Interval adapts the [Fusion rules and chip presentation](https://github.com/NuvioMedia/NuvioMobile/tree/c6079736356ff3294dc3fb44216215f82eada23d/composeApp/src/commonMain/kotlin/com/nuvio/app/features/streams) and [playback match text](https://github.com/NuvioMedia/NuvioMobile/blob/c6079736356ff3294dc3fb44216215f82eada23d/composeApp/src/commonMain/kotlin/com/nuvio/app/features/player/PlaybackMatchText.kt) by the Nuvio contributors under [GPL v3](NUVIO-LICENSE.txt).

Open Settings → Layout → Stream Badges → Fusion badge URLs. Import up to three trusted public HTTPS JSON packs. Tap a pack to activate it for add-ons and plugins. Preview includes disabled badges. Only enabled rules appear on matching streams. Refresh downloads a new copy, and editing a URL preserves its assignments. No badge pack or artwork is bundled.

Size badges use the reported file size independently of imported packs. Turn on Show in player to follow the active pack or choose a separate pack. The internal player prefers the current video and audio tracks and uses source metadata for other groups. External players control their own overlays.
