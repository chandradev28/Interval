package com.chandradev.interval

import android.annotation.SuppressLint
import android.webkit.*
import android.util.Log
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
        <style>
          html,body,#player{margin:0;width:100%;height:100%;background:transparent;border:0;overflow:hidden;display:block}
          #player{opacity:0.01;pointer-events:none}
          #tap{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);padding:14px 22px;
            background:#191922de;border:1px solid #ffffff66;border-radius:40px;color:white;font:600 16px sans-serif}
        </style></head><body>
        <div id="player"></div><button hidden id="tap" type="button">▶ Play trailer</button>
        <script>
        let player, watchdog, probe, promptTimer, started=false, done=false, tapped=false;
        const tap=document.getElementById('tap');
        function clearTimers(){
          clearTimeout(watchdog); clearTimeout(promptTimer); clearInterval(probe);
        }
        function finish(reason){
          if(done)return;
          done=true; clearTimers(); tap.hidden=true; document.title=reason;
        }
        function fail(code){finish('error:'+code)}
        function arm(){
          clearTimeout(watchdog);
          watchdog=setTimeout(function(){fail('timeout')},12000);
        }
        function promptPlay(){
          if(started || done)return;
          clearTimers();
          if(tapped){fail('blocked');return}
          tap.hidden=false; document.title='prompt';
        }
        tap.onclick=function(){
          if(done)return;
          tapped=true; tap.hidden=true; document.title='loading'; arm();
          try{player.playVideo()}catch(e){fail('play')}
        };
        function confirmPlayback(){
          if(done || started)return;
          clearTimers(); arm();
          const position=player.getCurrentTime();
          probe=setInterval(function(){
            if(player.getPlayerState()!==YT.PlayerState.PLAYING || !(player.getCurrentTime()>position))return;
            clearTimers(); started=true; tap.hidden=true;
            const frame=player.getIframe();
            frame.style.opacity='1'; frame.style.pointerEvents='auto';
            document.title='playing';
          },150);
        }
        function onYouTubeIframeAPIReady(){
          player=new YT.Player('player',{
            width:'100%',height:'100%',videoId:'$id',
            playerVars:{origin:'$origin',playsinline:1,controls:1,fs:0,rel:0},
            events:{
              onReady:function(e){
                arm(); promptTimer=setTimeout(promptPlay,4000);
                e.target.mute(); e.target.playVideo();
              },
              onAutoplayBlocked:promptPlay,
              onError:function(e){fail(e.data)},
              onStateChange:function(e){
                if(done)return;
                if(e.data===YT.PlayerState.BUFFERING){clearTimers();arm()}
                if(e.data===YT.PlayerState.PLAYING){
                  clearTimers(); if(!started)confirmPlayback();
                }
                if(e.data===YT.PlayerState.PAUSED){
                  clearTimers(); if(!started)promptPlay();
                }
                if(e.data===YT.PlayerState.ENDED)finish('ended');
              }
            }
          });
        }
        </script><script src="https://www.youtube.com/iframe_api" onerror="fail('api')"></script></body></html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Trailer(
    id: String, onPlaying: (Boolean) -> Unit, onPrompt: (Boolean) -> Unit, onFailure: () -> Unit, close: () -> Unit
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
    val started by rememberUpdatedState(onPlaying)
    val prompt by rememberUpdatedState(onPrompt)
    val failed by rememberUpdatedState(onFailure)
    val finished by rememberUpdatedState(close)
    var waitingForTap by remember(id) { mutableStateOf(false) }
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
    fun failure(reason: String) {
        Log.w("IntervalTrailer", "Embed $id: $reason")
        stop(failed)
    }
    LaunchedEffect(id, available, waitingForTap) {
        if (!available && !waitingForTap) {
            delay(18000)
            failure("startup timeout")
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (available || waitingForTap) 1f else 0.01f },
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
                        if (stopped) return
                        when (title) {
                            "prompt", "loading" -> if (!available) {
                                waitingForTap = title == "prompt"
                                prompt(waitingForTap)
                                if (waitingForTap) Log.i("IntervalTrailer", "Embed $id: waiting for tap")
                            }
                            "playing" -> if (!available) {
                                available = true
                                waitingForTap = false
                                prompt(false)
                                started(true)
                            }
                            "ended" -> stop(finished)
                            else -> if (title?.startsWith("error:") == true) failure(title.take(30))
                        }
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) failure("WebView ${error.errorCode}")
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
        stopped = true
        view.webViewClient = WebViewClient()
        view.onPause()
        view.stopLoading()
        view.webChromeClient = null
        view.destroy()
    })
}
