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
    require(Regex("https://[a-zA-Z0-9._-]+").matches(origin))
    return """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,#player{margin:0;width:100%;height:100%;background:transparent;border:0;overflow:hidden;display:block}</style>
        </head><body><div id="player"></div>
        <script>
        let timeout, player, manual = false;
        // Still allow an in-player tap when only the JS control API fails to load.
        function manualPlayer(){
          if(player || manual) return;
          manual = true;
          const frame = document.createElement('iframe');
          frame.id = 'player';
          frame.title = 'Trailer';
          frame.allow = 'autoplay; encrypted-media; picture-in-picture';
          frame.onload = function(){ document.title='ready'; };
          frame.onerror = fail;
          frame.src = 'https://www.youtube.com/embed/$id?playsinline=1&controls=1&fs=0&rel=0';
          document.getElementById('player').replaceWith(frame);
        }
        setTimeout(manualPlayer, 8500);
        function fail(){ clearTimeout(timeout); document.title='unavailable'; }
        function onYouTubeIframeAPIReady(){
          if(manual) return;
          player = new YT.Player('player',{
            width:'100%', height:'100%', videoId:'$id',
            playerVars:{origin:'$origin',playsinline:1,controls:1,fs:0,rel:0},
            events:{
              onReady:function(e){
                document.title='ready';
                e.target.mute();
                e.target.playVideo();
              },
              onAutoplayBlocked:function(){clearTimeout(timeout); document.title='ready';},
              onError:fail,
              onStateChange:function(e){
                clearTimeout(timeout);
                if(e.data===YT.PlayerState.BUFFERING) timeout=setTimeout(fail,20000);
                if(e.data===YT.PlayerState.PLAYING) document.title='playing';
                if(e.data===YT.PlayerState.ENDED) document.title='ended';
              }
            }
          });
        }
        </script><script src="https://www.youtube.com/iframe_api" onerror="manualPlayer()"></script></body></html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Trailer(
    id: String, onAvailable: () -> Unit, onFailure: () -> Unit, close: () -> Unit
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
    val started by rememberUpdatedState(onAvailable)
    val failed by rememberUpdatedState(onFailure)
    val finished by rememberUpdatedState(close)
    var available by remember(id) { mutableStateOf(false) }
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
    LaunchedEffect(id, available) {
        if (!available) {
            delay(20000)
            stop(failed)
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (available) 1f else 0.01f },
        factory = { context ->
            WebView(context).apply {
                val origin = "https://${context.packageName.lowercase()}"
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
                            "ready", "playing" -> if (!available && !stopped) {
                                available = true
                                started()
                            }
                            "unavailable" -> stop(failed)
                            "ended" -> stop(finished)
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
