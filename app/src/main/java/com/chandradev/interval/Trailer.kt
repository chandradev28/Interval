package com.chandradev.interval

import android.annotation.SuppressLint
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        <style>html,body,#player{margin:0;width:100%;height:100%;background:#08080a;border:0}</style>
        </head><body><div id="player"></div><script>
        function onYouTubeIframeAPIReady(){
          new YT.Player('player',{videoId:'$id',width:'100%',height:'100%',
            playerVars:{origin:'$origin',playsinline:1,controls:1,fs:0,rel:0},
            events:{
              onReady:function(e){document.title='ready'; e.target.mute(); e.target.playVideo();},
              onError:function(){document.title='unavailable';},
              onStateChange:function(e){if(e.data===0)document.title='ended';}
            }
          });
        }
        </script><script src="https://www.youtube.com/iframe_api"></script></body></html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Trailer(id: String, visible: Boolean, close: () -> Unit) {
    val lifecycle = (LocalActivity.current as? ComponentActivity)?.lifecycle
    var resumed by remember { mutableStateOf(lifecycle?.currentState == Lifecycle.State.RESUMED) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed = true
            if (event == Lifecycle.Event.ON_PAUSE) resumed = false
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    if (!visible || !resumed) return
    val uri = LocalUriHandler.current
    var failed by remember(id) { mutableStateOf(false) }
    var ready by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        delay(15000)
        if (!ready) failed = true
    }
    if (failed) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.6f)), contentAlignment = Alignment.Center) {
            GlassButton({ uri.openUri("https://www.youtube.com/watch?v=$id") }) { Text("Watch trailer on YouTube") }
        }
        return
    }
    AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
        WebView(context).apply {
            val origin = "https://${context.packageName}"
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) {
                    when (title) {
                        "ready" -> ready = true
                        "unavailable" -> failed = true
                        "ended" -> close()
                    }
                }
            }
            webViewClient = object : WebViewClient() {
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
        view.stopLoading()
        view.webChromeClient = null
        view.destroy()
    })
}
