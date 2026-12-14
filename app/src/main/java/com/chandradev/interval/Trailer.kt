package com.chandradev.interval

import android.annotation.SuppressLint
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

// Only a validated YouTube video ID is inserted. No Android JavaScript bridge or provider key.
internal fun trailerPage(id: String, origin: String): String {
    require(videoId.matches(id))
    return """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,#player{margin:0;width:100%;height:100%;background:transparent;border:0;overflow:hidden;display:block}</style>
        </head><body>
        <iframe id="player" title="Trailer" allow="autoplay; encrypted-media; picture-in-picture"
          src="https://www.youtube.com/embed/$id?enablejsapi=1&amp;origin=$origin&amp;playsinline=1&amp;controls=1&amp;fs=0&amp;rel=0"></iframe>
        <script>
        function onYouTubeIframeAPIReady(){
          let timeout;
          new YT.Player('player',{
            events:{
              onReady:function(e){e.target.mute(); e.target.playVideo();},
              onAutoplayBlocked:function(){document.title='blocked';},
              onError:function(){document.title='unavailable';},
              onStateChange:function(e){
                clearTimeout(timeout);
                if(e.data===YT.PlayerState.BUFFERING) {
                  timeout=setTimeout(function(){document.title='unavailable';},12000);
                }
                if(e.data===YT.PlayerState.PLAYING)document.title='playing';
                if(e.data===YT.PlayerState.ENDED)document.title='ended';
              }
            }
          });
        }
        </script><script src="https://www.youtube.com/iframe_api"></script></body></html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Trailer(
    id: String, onStarted: () -> Unit, onFailure: () -> Unit, close: () -> Unit
) {
    val lifecycle = (LocalActivity.current as? ComponentActivity)?.lifecycle
    val uri by rememberUpdatedState(LocalUriHandler.current)
    var resumed by remember { mutableStateOf(lifecycle?.currentState == Lifecycle.State.RESUMED) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val started by rememberUpdatedState(onStarted)
    val failed by rememberUpdatedState(onFailure)
    val finished by rememberUpdatedState(close)
    var playing by remember(id) { mutableStateOf(false) }
    var stopped by remember(id) { mutableStateOf(false) }
    fun stop(action: () -> Unit) {
        if (!stopped) {
            stopped = true
            action()
        }
    }
    if (!resumed) {
        LaunchedEffect(Unit) { stop(finished) }
        return
    }
    LaunchedEffect(id, playing) {
        if (!playing) {
            delay(12000)
            stop(failed)
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (playing) 1f else 0f },
        factory = { context ->
            WebView(context).apply {
                val origin = "https://${context.packageName}"
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                webChromeClient = object : WebChromeClient() {
                    override fun onReceivedTitle(view: WebView, title: String?) {
                        when (title) {
                            "playing" -> if (!playing && !stopped) {
                                playing = true
                                started()
                            }
                            "unavailable" -> stop(failed)
                            "blocked", "ended" -> stop(finished)
                        }
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) stop(failed)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        if (!request.isForMainFrame) return false
                        val url = request.url
                        if (request.hasGesture() && url.scheme == "https" &&
                            (url.host == "youtube.com" || url.host?.endsWith(".youtube.com") == true)) {
                            runCatching { uri.openUri(url.toString()) }
                        }
                        return true
                    }
                }
                loadDataWithBaseURL("$origin/", trailerPage(id, origin), "text/html", "UTF-8", null)
            }
    }, onReset = null, onRelease = { view ->
        view.webViewClient = WebViewClient()
        view.onPause()
        view.stopLoading()
        view.webChromeClient = null
        view.destroy()
    })
}
