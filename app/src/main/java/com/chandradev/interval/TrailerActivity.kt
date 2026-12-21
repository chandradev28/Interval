package com.chandradev.interval

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import com.nuvio.app.features.player.*

// The iframe remains interactive even if the API script fails to load.
internal fun selectedTrailerPage(id: String, origin: String): String {
    require(videoId.matches(id))
    require(Regex("https://[a-z0-9._-]+").matches(origin))
    return """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,iframe{margin:0;width:100%;height:100%;background:black;border:0;display:block;overflow:hidden}</style>
        </head><body>
        <iframe id="video" title="YouTube trailer" allow="autoplay; encrypted-media; picture-in-picture"
          src="https://www.youtube.com/embed/$id?autoplay=1&amp;controls=1&amp;playsinline=1&amp;rel=0&amp;fs=0&amp;enablejsapi=1&amp;origin=$origin"></iframe>
        <script>
          let player, suspended=false;
          function pauseTrailer() {
            suspended=true;
            if (player && player.pauseVideo) player.pauseVideo();
          }
          function onYouTubeIframeAPIReady() {
            player=new YT.Player('video',{events:{
              onReady:e=>{
                document.title='ready';
                if(suspended)e.target.pauseVideo();
                else if(e.target.getPlayerState()===-1 || e.target.getPlayerState()===5)e.target.playVideo();
              },
              onAutoplayBlocked:()=>{document.title='tap'},
              onStateChange:e=>{
                if(e.data===1){
                  if(suspended)e.target.pauseVideo();
                  else {
                    const start=e.target.getCurrentTime();
                    setTimeout(()=>{
                      if(e.target.getPlayerState()===1 && e.target.getCurrentTime()>start)
                        document.title='playing';
                    },750);
                  }
                }
                if(e.data===3)document.title='buffering';
                if(e.data===2||e.data===0)document.title='paused';
              },
              onError:e=>{document.title='error:'+e.data}
            }});
          }
        </script><script src="https://www.youtube.com/iframe_api"></script>
        </body></html>
    """.trimIndent()
}

internal fun watchTrailerUrl(id: String): String {
    require(videoId.matches(id))
    return "https://www.youtube.com/watch?v=$id"
}

class TrailerActivity : ComponentActivity() {
    companion object {
        fun intentFor(context: Context, video: String, name: String): Intent {
            require(videoId.matches(video))
            return Intent(context, TrailerActivity::class.java)
                .putExtra("video", video).putExtra("name", name)
        }
    }

    private var externalAttempted = false
    private var player: WebView? = null
    private var status by mutableStateOf("loading")
    private var attempt by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = intent.getStringExtra("video")
        if (video == null || !videoId.matches(video)) {
            finish()
            return
        }
        val name = intent.getStringExtra("name").orEmpty().ifBlank { "Trailer" }
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xffffec32))) {
                var embedded by remember { mutableStateOf(false) }
                if (!embedded) {
                    val state = remember { TrailerPlaybackState() }
                    var source by remember { mutableStateOf<TrailerPlaybackSource?>(null) }
                    LaunchedEffect(video) {
                        val streams = try {
                            withTimeoutOrNull(3200) { withContext(Dispatchers.IO) { resolveTrailer(video) } }
                        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                        if (streams == null) embedded = true
                        else source = TrailerPlaybackSource(streams.video, streams.audio)
                    }
                    LaunchedEffect(state.error, state.snapshot.rendered) {
                        if (state.error != null) embedded = true
                        else if (!state.snapshot.rendered) {
                            delay(7500)
                            if (!state.snapshot.rendered) embedded = true
                        }
                    }
                    TrailerPlayer(source, state, source == null, null, null, Modifier.fillMaxSize(), name) { finish() }
                    return@MaterialTheme
                }
                Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ finish() }, Modifier.background(Color(0xff232326), CircleShape)) {
                            Icon(Icons.Rounded.Close, "Close trailer", tint = Color.White)
                        }
                        Text(name, Modifier.weight(1f).padding(horizontal = 12.dp), color = Color.White,
                            fontFamily = outfit, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton({ openUrl(Uri.parse(watchTrailerUrl(video))) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open in YouTube", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    val waiting = status in listOf("loading", "buffering", "ready")
                    LaunchedEffect(attempt, waiting) {
                        if (waiting) {
                            delay(8500)
                            if (status in listOf("loading", "buffering", "ready")) status = "error:timeout"
                        }
                    }
                    LaunchedEffect(status) {
                        if (status.startsWith("error:") && !externalAttempted &&
                            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                            externalAttempted = true
                            openUrl(Uri.parse(watchTrailerUrl(video)))
                        }
                    }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val videoHeight = (maxWidth * 9f / 16f).coerceAtLeast(200.dp).coerceAtMost(maxHeight)
                        if (!status.startsWith("error:")) {
                            key(attempt) {
                                AndroidView(factory = { context -> createPlayer(context, video) },
                                    modifier = Modifier.fillMaxWidth().height(videoHeight), onReset = null,
                                    onRelease = { view ->
                                        if (player === view) player = null
                                        view.destroy()
                                    })
                            }
                        } else {
                            Text(if (status in listOf("error:101", "error:150"))
                                "This trailer can only play on YouTube."
                            else "Couldn’t play this trailer here.",
                                Modifier.padding(24.dp), fontFamily = outfit, color = Color.White)
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        when (status) {
                            "loading", "buffering", "ready" -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            "tap", "paused" -> {
                                Text("Tap Play to watch", color = muted, fontFamily = outfit)
                                TextButton({ openUrl(Uri.parse(watchTrailerUrl(video))) }) {
                                    Text("Open in YouTube", fontFamily = outfit)
                                }
                            }
                            "playing" -> TextButton({ openUrl(Uri.parse(watchTrailerUrl(video))) }) {
                                Text("Open in YouTube", fontFamily = outfit)
                            }
                            else -> {
                                TextButton({ status = "loading"; attempt++ }) { Text("Retry", fontFamily = outfit) }
                                Button({ openUrl(Uri.parse(watchTrailerUrl(video))) }) {
                                    Text("Open in YouTube", fontFamily = outfit)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun openUrl(uri: Uri) {
        externalAttempted = true
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure {
            Toast.makeText(this, "No app available to open this video", Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createPlayer(context: Context, id: String): WebView {
        val origin = "https://${packageName.lowercase()}"
        return WebView(context).apply {
            player = this
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String?) {
                    if (view !== player || title == null || status.startsWith("error:")) return
                    if (title in listOf("ready", "playing", "paused", "tap", "buffering") || title.startsWith("error:"))
                        status = title
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    val uri = request.url
                    if (request.hasGesture() && uri.scheme == "https" &&
                        (uri.host == "youtube.com" || uri.host?.endsWith(".youtube.com") == true)) openUrl(uri)
                    return true
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (view === player && request.isForMainFrame) status = "error:network"
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (view === player) {
                        player = null
                        status = "error:renderer"
                    }
                    return true
                }
            }
            loadDataWithBaseURL("$origin/", selectedTrailerPage(id, origin), "text/html", "UTF-8", null)
        }
    }

    override fun onPause() {
        player?.evaluateJavascript("if(window.pauseTrailer) pauseTrailer()", null)
        player?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        player?.onResume()
        player?.evaluateJavascript("if(window.pauseTrailer) suspended=false", null)
    }
}
